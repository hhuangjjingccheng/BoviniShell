package com.jgl.bovinishell.ssh;

import com.google.inject.Inject;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.progress.ProgressTask;
import com.jgl.bovinishell.core.transfer.TransferManager;
import com.jgl.bovinishell.core.transfer.TransferTask;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;
import org.apache.sshd.sftp.common.SftpConstants;
import org.apache.sshd.sftp.common.SftpException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.ClosedChannelException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

/**
 * SFTP 服务实现类。
 */

public class SftpServiceImpl implements SftpService {
    private static final Logger log = LoggerFactory.getLogger(SftpServiceImpl.class);
    private final SshService sshService;
    private final ExecutorService executor = AppExecutors.io();

    @Inject
    public SftpServiceImpl(SshService sshService) {
        this.sshService = sshService;
    }

    @Override
    public CompletableFuture<String> canonicalPath(String path) {
        return CompletableFuture.supplyAsync(() -> {
            try (SftpClient client = createClient()) {
                return client.canonicalPath(path);
            } catch (IOException e) {
                logSftpError("get canonical path", path, e);
                throw new ServerException(ErrorCode.SERVER_SFTP_TRANSFER_ERROR, e);
            }
        }, executor);
    }

    @Override
    public CompletableFuture<List<SftpFileItem>> listDir(String path) {
        return CompletableFuture.supplyAsync(() -> {
            try (SftpClient client = createClient()) {
                Iterable<SftpClient.DirEntry> entries = client.readDir(path);
                List<SftpFileItem> items = new ArrayList<>();
                for (SftpClient.DirEntry entry : entries) {
                    items.add(SftpFileItem.from(entry));
                }
                return items;
            } catch (IOException e) {
                logSftpError("list directory", path, e);
                throw new ServerException(ErrorCode.SERVER_SFTP_TRANSFER_ERROR, e);
            }
        }, executor);
    }

    @Override
    public CompletableFuture<Void> mkdir(String path) {
        return CompletableFuture.runAsync(() -> {
            try (SftpClient client = createClient()) {
                client.mkdir(path);
            } catch (IOException e) {
                logSftpError("create directory", path, e);
                throw new ServerException(ErrorCode.SERVER_SFTP_TRANSFER_ERROR, e);
            }
        }, executor);
    }

    private static final Set<String> PROTECTED_SYSTEM_PATHS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "/", "/bin", "/boot", "/dev", "/etc", "/lib", "/lib32", "/lib64", "/libx32",
            "/proc", "/root", "/sbin", "/sys", "/usr", "/var"
    )));

    /**
     * 规范化 POSIX 远程路径：折叠多余斜杠并解析 "." 与 ".." 段，保留文件名中的有效空格。
     */
    public static String normalizeRemotePath(String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) {
            return "";
        }
        boolean absolute = rawPath.startsWith("/");
        String[] segments = rawPath.split("/");
        Deque<String> stack = new ArrayDeque<>();
        for (String seg : segments) {
            if (seg.isEmpty() || ".".equals(seg)) {
                continue;
            }
            if ("..".equals(seg)) {
                if (!stack.isEmpty() && !"..".equals(stack.peekLast())) {
                    stack.removeLast();
                } else if (!absolute) {
                    stack.addLast("..");
                }
            } else {
                stack.addLast(seg);
            }
        }
        if (absolute) {
            return stack.isEmpty() ? "/" : "/" + String.join("/", stack);
        }
        return stack.isEmpty() ? "." : String.join("/", stack);
    }

    public static boolean isProtectedSystemPath(String rawPath) {
        if (rawPath == null) return true;
        String trimmed = rawPath.trim();
        if (trimmed.isEmpty() || ".".equals(trimmed) || "..".equals(trimmed)) {
            return true;
        }
        String normalized = normalizeRemotePath(trimmed);
        if (normalized.isEmpty() || ".".equals(normalized) || "..".equals(normalized)) {
            return true;
        }
        return PROTECTED_SYSTEM_PATHS.contains(normalized);
    }

    /**
     * 对批量删除的目标路径进行规范化去重与祖先-后代路径裁剪。
     * <p>
     * 若批量请求同时包含父目录与子项（如 {@code /tmp/a} 与 {@code /tmp/a/b.txt}），
     * 删除父目录时会自动删除子项，裁剪掉冗余子项可避免第二次删除触发 {@code SSH_FX_NO_SUCH_FILE} 误报。
     */
    public static List<String> pruneRedundantDeletePaths(List<String> paths) {
        if (paths == null || paths.isEmpty()) {
            return Collections.emptyList();
        }
        LinkedHashSet<String> deduplicated = new LinkedHashSet<>();
        for (String p : paths) {
            if (p == null || p.isBlank()) {
                continue;
            }
            String normalized = normalizeRemotePath(p);
            if (!normalized.isEmpty()) {
                deduplicated.add(normalized);
            }
        }
        if (deduplicated.size() <= 1) {
            return new ArrayList<>(deduplicated);
        }
        // 按路径由短到长扫描，识别所有已被祖先路径覆盖的冗余后代
        List<String> sortedByLen = new ArrayList<>(deduplicated);
        sortedByLen.sort(Comparator.comparingInt(String::length));
        Set<String> retainedAncestors = new HashSet<>();
        Set<String> pruned = new HashSet<>();
        for (String candidate : sortedByLen) {
            if (hasAncestorInSet(candidate, retainedAncestors)) {
                pruned.add(candidate);
            } else {
                retainedAncestors.add(candidate);
            }
        }
        List<String> planned = new ArrayList<>(deduplicated.size() - pruned.size());
        for (String p : deduplicated) {
            if (!pruned.contains(p)) {
                planned.add(p);
            }
        }
        return planned;
    }

    private static boolean hasAncestorInSet(String path, Set<String> ancestors) {
        for (String ancestor : ancestors) {
            if ("/".equals(ancestor)) {
                if (path.startsWith("/") && path.length() > 1) {
                    return true;
                }
            } else if (path.length() > ancestor.length()
                    && path.startsWith(ancestor)
                    && path.charAt(ancestor.length()) == '/') {
                return true;
            }
        }
        return false;
    }

    private static String parentOf(String normalizedPath) {
        if (normalizedPath == null || normalizedPath.isEmpty() || "/".equals(normalizedPath)) {
            return null;
        }
        int idx = normalizedPath.lastIndexOf('/');
        if (idx < 0) {
            return null;
        }
        return idx == 0 ? "/" : normalizedPath.substring(0, idx);
    }

    private static String joinChildPath(String dirPath, String childName) {
        if ("/".equals(dirPath)) {
            return "/" + childName;
        }
        return dirPath.endsWith("/") ? dirPath + childName : dirPath + "/" + childName;
    }

    @Override
    public CompletableFuture<Void> delete(String path) {
        return CompletableFuture.runAsync(() -> {
            if (isProtectedSystemPath(path)) {
                throw new IllegalArgumentException("Cannot delete protected system path: " + path);
            }
            String normalized = normalizeRemotePath(path);
            try (SftpClient client = createClient()) {
                deletePathIterative(client, normalized, null, false);
            } catch (IOException e) {
                logSftpError("delete", normalized, e);
                throw new ServerException(ErrorCode.SERVER_SFTP_TRANSFER_ERROR, e);
            }
        }, executor);
    }

    @Override
    public CompletableFuture<BatchDeleteResult> deleteBatch(List<String> paths) {
        return deleteBatch(paths, null);
    }

    @Override
    public CompletableFuture<BatchDeleteResult> deleteBatch(List<String> paths, BatchDeleteListener listener) {
        return CompletableFuture.supplyAsync(() -> {
            BatchDeleteResult result = new BatchDeleteResult();
            if (paths == null || paths.isEmpty()) {
                return result;
            }

            // 1. 预检：规范化去重，先分离系统保护路径（保护路径不会裁剪其合法子路径）
            LinkedHashSet<String> seenProtected = new LinkedHashSet<>();
            List<String> candidateValid = new ArrayList<>();
            for (String raw : paths) {
                if (raw == null || raw.isBlank()) {
                    continue;
                }
                String normalized = normalizeRemotePath(raw);
                if (isProtectedSystemPath(normalized)) {
                    if (seenProtected.add(normalized)) {
                        log.warn("Skipping protected system path from deletion: {}", normalized);
                        result.addProtected(normalized);
                    }
                } else {
                    candidateValid.add(normalized);
                }
            }

            // 2. 裁剪已被同批父目录覆盖的冗余后代路径，消除重复删除导致的 No such file 误报
            List<String> validPaths = pruneRedundantDeletePaths(candidateValid);
            int totalToReport = result.getProtectedCount() + validPaths.size();
            int progressIndex = 0;

            for (String protectedPath : seenProtected) {
                if (listener != null && listener.isCancelled()) {
                    result.setCancelled(true);
                    log.info("Batch delete cancelled by user before execution");
                    return result;
                }
                progressIndex++;
                if (listener != null) {
                    listener.onProgress(progressIndex, Math.max(1, totalToReport), protectedPath);
                }
            }

            if (validPaths.isEmpty()) {
                return result;
            }

            SftpClient client = null;
            try {
                client = createClient();
                for (String path : validPaths) {
                    if (listener != null && listener.isCancelled()) {
                        result.setCancelled(true);
                        log.info("Batch delete cancelled by user during execution");
                        break;
                    }
                    progressIndex++;
                    if (listener != null) {
                        listener.onProgress(progressIndex, Math.max(1, totalToReport), path);
                    }

                    boolean deleted = false;
                    Exception lastError = null;
                    for (int attempt = 0; attempt < 2; attempt++) {
                        try {
                            if (!isClientHealthy(client)) {
                                closeQuietly(client);
                                client = createClient();
                            }
                            deletePathIterative(client, path, listener, attempt > 0);
                            deleted = true;
                            break;
                        } catch (DeleteCancelledException cancelled) {
                            result.setCancelled(true);
                            log.info("Batch delete cancelled by user while deleting: {}", path);
                            break;
                        } catch (Exception e) {
                            lastError = e;
                            // 若底层 SFTP 通道在删除过程中意外断开/句柄异常且 SSH 会话仍活跃，自动重建通道重试 1 次
                            if (attempt == 0 && isRecoverableChannelError(client, e) && isSessionActive()) {
                                log.warn("SFTP channel interrupted while deleting '{}', reopening channel and retrying once: {}",
                                        path, e.getMessage());
                                closeQuietly(client);
                                client = null;
                                continue;
                            }
                            break;
                        }
                    }

                    if (result.isCancelled()) {
                        break;
                    }
                    if (deleted) {
                        result.addSuccess(path);
                    } else {
                        String errMsg = formatDeleteError(lastError);
                        log.error("Failed to delete item: {} -> {}", path, errMsg, lastError);
                        result.addFailure(path, errMsg);
                    }
                }
            } catch (Exception e) {
                logSftpError("deleteBatch", String.join(", ", validPaths), e);
                String errMsg = formatDeleteError(e);
                for (String path : validPaths) {
                    if (!result.getSucceededPaths().contains(path)
                            && !result.getFailedPaths().containsKey(path)) {
                        result.addFailure(path, errMsg);
                    }
                }
            } finally {
                closeQuietly(client);
            }
            return result;
        }, executor);
    }

    private static final class DeleteCancelledException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    private static final class DirDeleteFrame {
        final String path;
        final String parentPath;
        final boolean isRoot;
        boolean expanded;
        boolean rescanned;

        DirDeleteFrame(String path, String parentPath, boolean isRoot) {
            this.path = path;
            this.parentPath = parentPath;
            this.isRoot = isRoot;
        }
    }

    /**
     * 迭代后序 DFS 递归删除远程文件、符号链接或非空目录。
     * <p>
     * 关键可靠性设计：
     * <ol>
     *   <li>严格使用 {@code openDir + try-with-resources} 先完整读取并关闭目录句柄，再删除子项与递归子目录，
     *       彻底消除同时打开多个目录句柄导致的句柄耗尽、并发修改跳过条目以及 NFS/OpenSSH 句柄锁冲突；</li>
     *   <li>符号链接优先判定（{@code isSymbolicLink()}），无论指向文件、目录还是失效目标，均直接 {@code remove}，严禁追踪进入目标目录；</li>
     *   <li>利用 {@code DirEntry} 自带属性跳过普通文件的冗余 {@code lstat} 往返，显著降低深目录删除耗时与超时风险；</li>
     *   <li>针对只读目录/文件（如 {@code .git/objects}、{@code pkg/mod}）在权限拒绝时尝试补齐属主 {@code u+rwx} 后重试；</li>
     *   <li>针对 {@code rmdir} 偶发非空失败，执行一次有界重扫清理后再重试；</li>
     *   <li>迭代栈实现零栈溢出风险，并在每个节点响应取消信号。</li>
     * </ol>
     */
    private void deletePathIterative(SftpClient client, String rootPath, BatchDeleteListener listener,
                                     boolean ignoreRootNotFound) throws IOException {
        checkCancelled(listener);
        String rootParent = parentOf(rootPath);
        SftpClient.Attributes rootAttrs;
        try {
            rootAttrs = resolveLstatAttributes(client, rootPath);
        } catch (SftpException e) {
            if (ignoreRootNotFound && isNotFound(e)) {
                return;
            }
            throw e;
        }

        // 符号链接或非目录（普通文件/管道/套接字等）直接 remove，严禁递归进入
        if (rootAttrs == null || rootAttrs.isSymbolicLink() || !rootAttrs.isDirectory()) {
            removeFileWithRetry(client, rootPath, rootParent, ignoreRootNotFound);
            return;
        }

        Deque<DirDeleteFrame> stack = new ArrayDeque<>();
        stack.push(new DirDeleteFrame(rootPath, rootParent, true));

        while (!stack.isEmpty()) {
            checkCancelled(listener);
            DirDeleteFrame frame = stack.peek();

            if (!frame.expanded) {
                frame.expanded = true;
                List<SftpClient.DirEntry> entries;
                try {
                    entries = listDirectoryEntriesAndCloseHandle(client, frame.path, frame.parentPath);
                } catch (SftpException e) {
                    if ((!frame.isRoot || ignoreRootNotFound) && isNotFound(e)) {
                        stack.pop();
                        continue;
                    }
                    throw wrapSubPathError(frame.path, e);
                }

                // 句柄已关闭：先删除本层非目录子项（普通文件与符号链接），再压栈子目录
                for (SftpClient.DirEntry entry : entries) {
                    checkCancelled(listener);
                    String childName = entry.getFilename();
                    if (childName == null || ".".equals(childName) || "..".equals(childName)) {
                        continue;
                    }
                    String childPath = joinChildPath(frame.path, childName);
                    boolean childIsRealDir = isChildRealDirectory(client, childPath, entry);
                    if (childIsRealDir) {
                        stack.push(new DirDeleteFrame(childPath, frame.path, false));
                    } else {
                        try {
                            removeFileWithRetry(client, childPath, frame.path, true);
                        } catch (IOException e) {
                            throw wrapSubPathError(childPath, e);
                        }
                    }
                }
            } else {
                // 所有子项与子目录均已处理，弹出并 rmdir 当前空目录
                stack.pop();
                try {
                    removeDirWithRetry(client, frame, stack, listener, ignoreRootNotFound);
                } catch (IOException e) {
                    throw wrapSubPathError(frame.path, e);
                }
            }
        }
    }

    private void checkCancelled(BatchDeleteListener listener) {
        if (listener != null && listener.isCancelled()) {
            throw new DeleteCancelledException();
        }
    }

    private SftpClient.Attributes resolveLstatAttributes(SftpClient client, String path) throws IOException {
        try {
            return client.lstat(path);
        } catch (SftpException e) {
            if (e.getStatus() == SftpConstants.SSH_FX_OP_UNSUPPORTED) {
                return client.stat(path);
            }
            throw e;
        }
    }

    /**
     * 完整读取目录内所有分页条目并立即关闭远端目录句柄，避免在删除子项期间持有打开的目录句柄。
     */
    private List<SftpClient.DirEntry> listDirectoryEntriesAndCloseHandle(
            SftpClient client, String dirPath, String parentPath) throws IOException {
        try {
            return readAllDirEntries(client, dirPath);
        } catch (SftpException e) {
            if (isPermissionError(e)) {
                // 某些只读/无列举权限目录（如 0500/0300/0100）尝试为属主补齐 rwx 后重试一次
                if (tryEnsureOwnerRwx(client, dirPath) || tryEnsureOwnerRwx(client, parentPath)) {
                    return readAllDirEntries(client, dirPath);
                }
            }
            throw e;
        }
    }

    private List<SftpClient.DirEntry> readAllDirEntries(SftpClient client, String dirPath) throws IOException {
        List<SftpClient.DirEntry> allEntries = new ArrayList<>();
        try (SftpClient.CloseableHandle handle = client.openDir(dirPath)) {
            List<SftpClient.DirEntry> page;
            while ((page = client.readDir(handle)) != null && !page.isEmpty()) {
                allEntries.addAll(page);
            }
        }
        return allEntries;
    }

    /**
     * 精准判定目录条目是否为真实子目录（符号链接无论是否指向目录均返回 false）。
     */
    private boolean isChildRealDirectory(SftpClient client, String childPath, SftpClient.DirEntry entry) throws IOException {
        SftpClient.Attributes attrs = entry.getAttributes();
        String longName = entry.getLongFilename();
        if (longName != null && !longName.isEmpty() && longName.charAt(0) == 'l') {
            return false;
        }
        if (attrs != null) {
            if (attrs.isSymbolicLink()) {
                return false;
            }
            if (attrs.isRegularFile() || attrs.isOther()) {
                return false;
            }
            if (attrs.isDirectory()) {
                // 对极少数在 readdir 中追踪符号链接的非标准 SFTP 服务端，用 lstat 二次确认非符号链接
                try {
                    SftpClient.Attributes lstatAttrs = resolveLstatAttributes(client, childPath);
                    return lstatAttrs != null && !lstatAttrs.isSymbolicLink() && lstatAttrs.isDirectory();
                } catch (SftpException e) {
                    if (isNotFound(e)) {
                        return false;
                    }
                    throw e;
                }
            }
        }
        try {
            SftpClient.Attributes lstatAttrs = resolveLstatAttributes(client, childPath);
            return lstatAttrs != null && !lstatAttrs.isSymbolicLink() && lstatAttrs.isDirectory();
        } catch (SftpException e) {
            if (isNotFound(e)) {
                return false;
            }
            throw e;
        }
    }

    private void removeFileWithRetry(SftpClient client, String filePath, String parentPath,
                                     boolean ignoreNotFound) throws IOException {
        try {
            client.remove(filePath);
        } catch (SftpException e) {
            if (ignoreNotFound && isNotFound(e)) {
                return;
            }
            if (isPermissionError(e)) {
                boolean adjusted = tryEnsureOwnerRwx(client, parentPath) | tryEnsureOwnerWritable(client, filePath);
                if (adjusted) {
                    try {
                        client.remove(filePath);
                        return;
                    } catch (SftpException retryEx) {
                        if (ignoreNotFound && isNotFound(retryEx)) {
                            return;
                        }
                        throw retryEx;
                    }
                }
            }
            throw e;
        }
    }

    private void removeDirWithRetry(SftpClient client, DirDeleteFrame frame, Deque<DirDeleteFrame> stack,
                                    BatchDeleteListener listener, boolean ignoreRootNotFound) throws IOException {
        boolean ignoreNotFound = !frame.isRoot || ignoreRootNotFound;
        try {
            client.rmdir(frame.path);
            return;
        } catch (SftpException e) {
            if (ignoreNotFound && isNotFound(e)) {
                return;
            }
            if (isPermissionError(e)) {
                boolean adjusted = tryEnsureOwnerRwx(client, frame.parentPath) | tryEnsureOwnerRwx(client, frame.path);
                if (adjusted) {
                    try {
                        client.rmdir(frame.path);
                        return;
                    } catch (SftpException retryEx) {
                        if (ignoreNotFound && isNotFound(retryEx)) {
                            return;
                        }
                        e = retryEx;
                    }
                }
            }
            // 若 rmdir 报非空或通用失败，执行一次有界重扫以清理残留隐藏项/延迟可见条目
            if (!frame.rescanned && isDirNotEmptyOrFailure(e)) {
                checkCancelled(listener);
                List<SftpClient.DirEntry> remaining;
                try {
                    remaining = listDirectoryEntriesAndCloseHandle(client, frame.path, frame.parentPath);
                } catch (SftpException listEx) {
                    if (ignoreNotFound && isNotFound(listEx)) {
                        return;
                    }
                    throw e;
                }
                boolean hasResidual = false;
                for (SftpClient.DirEntry entry : remaining) {
                    String name = entry.getFilename();
                    if (name != null && !".".equals(name) && !"..".equals(name)) {
                        hasResidual = true;
                        break;
                    }
                }
                if (hasResidual) {
                    frame.rescanned = true;
                    frame.expanded = false;
                    stack.push(frame);
                    return;
                }
            }
            throw e;
        }
    }

    private boolean tryEnsureOwnerRwx(SftpClient client, String dirPath) {
        if (dirPath == null || dirPath.isEmpty() || isProtectedSystemPath(dirPath)) {
            return false;
        }
        try {
            SftpClient.Attributes attrs = client.lstat(dirPath);
            if (attrs == null || attrs.isSymbolicLink() || !attrs.isDirectory()) {
                return false;
            }
            int currentPerms = attrs.getPermissions();
            int desiredPerms = currentPerms | 0700;
            if (desiredPerms == currentPerms) {
                return false;
            }
            SftpClient.Attributes update = new SftpClient.Attributes();
            update.setPermissions(desiredPerms);
            client.setStat(dirPath, update);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private boolean tryEnsureOwnerWritable(SftpClient client, String filePath) {
        if (filePath == null || filePath.isEmpty() || isProtectedSystemPath(filePath)) {
            return false;
        }
        try {
            SftpClient.Attributes attrs = client.lstat(filePath);
            if (attrs == null || attrs.isSymbolicLink()) {
                return false;
            }
            int currentPerms = attrs.getPermissions();
            int desiredPerms = currentPerms | 0200;
            if (desiredPerms == currentPerms) {
                return false;
            }
            SftpClient.Attributes update = new SftpClient.Attributes();
            update.setPermissions(desiredPerms);
            client.setStat(filePath, update);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean isNotFound(SftpException e) {
        int status = e.getStatus();
        return status == SftpConstants.SSH_FX_NO_SUCH_FILE
                || status == SftpConstants.SSH_FX_NO_SUCH_PATH;
    }

    private static boolean isPermissionError(SftpException e) {
        int status = e.getStatus();
        return status == SftpConstants.SSH_FX_PERMISSION_DENIED
                || status == SftpConstants.SSH_FX_WRITE_PROTECT
                || status == SftpConstants.SSH_FX_CANNOT_DELETE;
    }

    private static boolean isDirNotEmptyOrFailure(SftpException e) {
        int status = e.getStatus();
        return status == SftpConstants.SSH_FX_DIR_NOT_EMPTY
                || status == SftpConstants.SSH_FX_FAILURE;
    }

    private static boolean isClientHealthy(SftpClient client) {
        return client != null && client.isOpen() && !client.isClosing();
    }

    private boolean isSessionActive() {
        ClientSession session = sshService != null ? sshService.getSession() : null;
        return session != null && session.isOpen() && !session.isClosed() && !session.isClosing();
    }

    private static boolean isRecoverableChannelError(SftpClient client, Throwable error) {
        if (!isClientHealthy(client)) {
            return true;
        }
        Throwable cur = error;
        while (cur != null) {
            if (cur instanceof EOFException || cur instanceof ClosedChannelException) {
                return true;
            }
            if (cur instanceof SftpException se) {
                int st = se.getStatus();
                if (st == SftpConstants.SSH_FX_CONNECTION_LOST
                        || st == SftpConstants.SSH_FX_NO_CONNECTION
                        || st == SftpConstants.SSH_FX_INVALID_HANDLE) {
                    return true;
                }
            }
            cur = cur.getCause();
        }
        return false;
    }

    private static IOException wrapSubPathError(String subPath, IOException e) {
        if (e.getMessage() != null && e.getMessage().contains(subPath)) {
            return e;
        }
        if (e instanceof SftpException se) {
            return new SftpException(se.getStatus(), subPath + ": " + describeSftpStatus(se));
        }
        return new IOException(subPath + ": " + e.getMessage(), e);
    }

    private static String describeSftpStatus(SftpException se) {
        String raw = se.getMessage();
        return switch (se.getStatus()) {
            case SftpConstants.SSH_FX_PERMISSION_DENIED, SftpConstants.SSH_FX_WRITE_PROTECT ->
                    "权限不足 (" + (raw != null ? raw : "Permission denied") + ")";
            case SftpConstants.SSH_FX_NO_SUCH_FILE, SftpConstants.SSH_FX_NO_SUCH_PATH ->
                    "文件或目录不存在 (" + (raw != null ? raw : "No such file") + ")";
            case SftpConstants.SSH_FX_DIR_NOT_EMPTY ->
                    "目录非空 (" + (raw != null ? raw : "Directory not empty") + ")";
            case SftpConstants.SSH_FX_LOCK_CONFLICT, SftpConstants.SSH_FX_DELETE_PENDING ->
                    "文件正在被占用 (" + (raw != null ? raw : "Locked") + ")";
            default -> raw != null && !raw.isBlank() ? raw : ("SFTP status=" + se.getStatus());
        };
    }

    private static String formatDeleteError(Throwable e) {
        if (e == null) {
            return "Unknown error";
        }
        if (e instanceof SftpException se) {
            return describeSftpStatus(se);
        }
        return e.getMessage() != null && !e.getMessage().isBlank() ? e.getMessage() : e.toString();
    }

    private static void closeQuietly(SftpClient client) {
        if (client != null) {
            try {
                client.close();
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public CompletableFuture<Void> rename(String oldPath, String newPath) {
        return CompletableFuture.runAsync(() -> {
            try (SftpClient client = createClient()) {
                client.rename(oldPath, newPath);
            } catch (IOException e) {
                logSftpError("rename", oldPath + " -> " + newPath, e);
                throw new ServerException(ErrorCode.SERVER_SFTP_TRANSFER_ERROR, e);
            }
        }, executor);
    }

    @Override
    public CompletableFuture<Void> chmod(String path, int permissions, boolean recursive, int targetFlag) {
        return CompletableFuture.runAsync(() -> {
            try (SftpClient client = createClient()) {
                chmodSingleTarget(client, path, permissions, recursive, targetFlag);
            } catch (IOException e) {
                logSftpError("chmod", path, e);
                throw new ServerException(ErrorCode.SERVER_SFTP_TRANSFER_ERROR, e);
            }
        }, executor);
    }

    @Override
    public CompletableFuture<BatchChmodResult> chmodBatch(List<String> paths, int permissions, boolean recursive, int targetFlag) {
        if (paths == null || paths.isEmpty()) {
            return CompletableFuture.completedFuture(new BatchChmodResult(List.of(), Map.of()));
        }
        return CompletableFuture.supplyAsync(() -> {
            List<String> succeeded = new ArrayList<>();
            Map<String, String> failed = new LinkedHashMap<>();
            try (SftpClient client = createClient()) {
                for (String path : paths) {
                    if (path == null || path.isBlank()) {
                        continue;
                    }
                    try {
                        chmodSingleTarget(client, path, permissions, recursive, targetFlag);
                        succeeded.add(path);
                    } catch (IOException itemEx) {
                        logSftpError("chmod", path, itemEx);
                        String msg = itemEx.getMessage() != null ? itemEx.getMessage() : itemEx.getClass().getSimpleName();
                        failed.put(path, msg);
                    }
                }
            } catch (IOException channelEx) {
                logSftpError("chmodBatch", String.valueOf(paths), channelEx);
                throw new ServerException(ErrorCode.SERVER_SFTP_TRANSFER_ERROR, channelEx);
            }
            return new BatchChmodResult(succeeded, failed);
        }, executor);
    }

    static void chmodSingleTarget(SftpClient client, String path, int permissions, boolean recursive, int targetFlag) throws IOException {
        if (!recursive) {
            applyPermissions(client, path, permissions);
            return;
        }
        SftpClient.Attributes attrs = client.stat(path);
        boolean isDir = attrs != null && attrs.isDirectory();
        if (isDir) {
            if ((targetFlag & 2) != 0) {
                applyPermissions(client, path, permissions);
            }
            chmodRecursive(client, path, permissions, targetFlag);
        } else if ((targetFlag & 1) != 0) {
            applyPermissions(client, path, permissions);
        }
    }

    private static void chmodRecursive(SftpClient client, String path, int permissions, int targetFlag) throws IOException {
        Iterable<SftpClient.DirEntry> entries = client.readDir(path);
        for (SftpClient.DirEntry entry : entries) {
            String childName = entry.getFilename();
            if (".".equals(childName) || "..".equals(childName)) {
                continue;
            }
            String fullPath = path.endsWith("/") ? path + childName : path + "/" + childName;
            SftpClient.Attributes entryAttrs = entry.getAttributes();
            if (entryAttrs != null && entryAttrs.isSymbolicLink()) {
                continue;
            }
            boolean isChildDir = entryAttrs != null ? entryAttrs.isDirectory() : isDirectorySafe(client, fullPath);
            if (isChildDir) {
                if ((targetFlag & 2) != 0) { // directories
                    applyPermissions(client, fullPath, permissions);
                }
                chmodRecursive(client, fullPath, permissions, targetFlag);
            } else {
                if ((targetFlag & 1) != 0) { // files
                    applyPermissions(client, fullPath, permissions);
                }
            }
        }
    }

    private static boolean isDirectorySafe(SftpClient client, String fullPath) throws IOException {
        SftpClient.Attributes attrs = client.lstat(fullPath);
        return attrs != null && !attrs.isSymbolicLink() && attrs.isDirectory();
    }

    private static void applyPermissions(SftpClient client, String targetPath, int permissions) throws IOException {
        SftpClient.Attributes update = new SftpClient.Attributes();
        update.setPermissions(permissions);
        client.setStat(targetPath, update);
    }

    @Override
    public CompletableFuture<Void> uploadFiles(List<File> localFiles, String remoteDir) {
        return uploadFiles(localFiles, remoteDir, null);
    }

    @Override
    public CompletableFuture<Void> uploadFiles(List<File> localFiles, String remoteDir, ProgressTask parentTask) {
        if (localFiles == null || localFiles.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        for (File localFile : localFiles) {
            if (parentTask != null && parentTask.isCancelled()) break;
            long totalSize = localFile.isDirectory() ? calculateLocalDirectorySize(localFile) : localFile.length();
            String targetRemotePath = remoteDir.endsWith("/") ? remoteDir + localFile.getName() : remoteDir + "/" + localFile.getName();

            TransferTask task = new TransferTask(
                    localFile.getName(),
                    TransferTask.Type.UPLOAD,
                    localFile.getAbsolutePath(),
                    targetRemotePath,
                    totalSize,
                    localFile.isDirectory()
            );

            CompletableFuture<Void> taskFuture = new CompletableFuture<>();
            futures.add(taskFuture);

            TransferManager.getInstance().submitTask(task, t -> {
                try (SftpClient client = createClient()) {
                    uploadFileRecursive(client, localFile, remoteDir, t, parentTask, localFile.getAbsolutePath());
                    taskFuture.complete(null);
                } catch (Throwable e) {
                    logSftpError("upload", localFile.getName(), e instanceof Exception ? (Exception) e : new IOException(e));
                    taskFuture.completeExceptionally(e);
                    if (e instanceof RuntimeException re) throw re;
                    throw new ServerException(ErrorCode.SERVER_SFTP_TRANSFER_ERROR, e);
                } finally {
                    t.ensureSubItemsDiscovered();
                }
            });
        }

        return CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]));
    }

    private static final int BUFFER_SIZE = 32 * 1024; // 32KB SFTP 优化吞吐块

    private void uploadFileRecursive(SftpClient client, File localFile, String remoteDir, TransferTask task, ProgressTask parentTask, String rootLocalPath) throws IOException {
        if (task.isCancelRequested()) return;
        String remotePath = remoteDir.endsWith("/") ? remoteDir + localFile.getName() : remoteDir + "/" + localFile.getName();

        TransferTask.TransferSubItem currentSubItem = null;
        if (!localFile.getAbsolutePath().equals(rootLocalPath)) {
            String relPath = localFile.getAbsolutePath().substring(rootLocalPath.length());
            if (relPath.startsWith(File.separator) || relPath.startsWith("/")) {
                relPath = relPath.substring(1);
            }
            currentSubItem = new TransferTask.TransferSubItem(
                    localFile.getName(),
                    relPath,
                    localFile.isDirectory(),
                    localFile.isDirectory() ? 0 : localFile.length()
            );
            task.addSubItem(currentSubItem);
        }

        if (localFile.isDirectory()) {
            try {
                client.mkdir(remotePath);
                if (currentSubItem != null) {
                    currentSubItem.setCompleted(true);
                }
            } catch (IOException e) {
                // 若远程目录已存在，静默忽略并继续上传子项
                try {
                    SftpClient.Attributes attrs = client.stat(remotePath);
                    if (!attrs.isDirectory()) {
                        if (currentSubItem != null) currentSubItem.setFailed(true);
                        throw e;
                    }
                    if (currentSubItem != null) currentSubItem.setCompleted(true);
                } catch (IOException ex) {
                    log.trace("检测远程目录状态异常 [{}]: {}", remotePath, ex.getMessage());
                }
            }
            File[] children = localFile.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (task.isCancelRequested()) break;
                    uploadFileRecursive(client, child, remotePath, task, parentTask, rootLocalPath);
                }
            }
        } else {
            try (InputStream in = Files.newInputStream(localFile.toPath());
                 OutputStream out = client.write(remotePath)) {
                byte[] buffer = new byte[BUFFER_SIZE];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    if (task.isCancelRequested()) break;
                    out.write(buffer, 0, read);
                    task.addTransferredBytes(read);
                    if (currentSubItem != null) {
                        currentSubItem.setTransferredBytes(currentSubItem.getTransferredBytes() + read);
                    }
                    TransferManager.getInstance().reportTaskProgress(task);
                    if (parentTask != null) {
                        parentTask.setProgress(task.getProgress());
                        parentTask.setStatusMessage("Upload: " + localFile.getName() + " (" + task.getPercent() + "%)");
                    }
                }
                if (currentSubItem != null && !task.isCancelRequested()) {
                    currentSubItem.setCompleted(true);
                }
            } catch (IOException e) {
                if (currentSubItem != null) {
                    currentSubItem.setFailed(true);
                    currentSubItem.setErrorMessage(e.getMessage());
                }
                throw e;
            }
        }
    }

    private long calculateLocalDirectorySize(File dir) {
        long size = 0;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isDirectory()) {
                    size += calculateLocalDirectorySize(f);
                } else {
                    size += f.length();
                }
            }
        }
        return size;
    }

    @Override
    public CompletableFuture<Void> downloadFiles(List<SftpFileItem> remoteFiles, String remoteBaseDir, File localBaseDir) {
        return downloadFiles(remoteFiles, remoteBaseDir, localBaseDir, null);
    }

    @Override
    public CompletableFuture<Void> downloadFiles(List<SftpFileItem> remoteFiles, String remoteBaseDir, File localBaseDir, ProgressTask parentTask) {
        if (remoteFiles == null || remoteFiles.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        for (SftpFileItem remoteFile : remoteFiles) {
            if (parentTask != null && parentTask.isCancelled()) break;
            String remotePath = remoteBaseDir.endsWith("/") ? remoteBaseDir + remoteFile.getFilename() : remoteBaseDir + "/" + remoteFile.getFilename();
            File localFile = new File(localBaseDir, remoteFile.getFilename());

            TransferTask task = new TransferTask(
                    remoteFile.getFilename(),
                    TransferTask.Type.DOWNLOAD,
                    localFile.getAbsolutePath(),
                    remotePath,
                    remoteFile.getSize(),
                    remoteFile.isDirectory()
            );

            CompletableFuture<Void> taskFuture = new CompletableFuture<>();
            futures.add(taskFuture);

            TransferManager.getInstance().submitTask(task, t -> {
                try (SftpClient client = createClient()) {
                    downloadFileRecursive(client, remotePath, localFile, remoteFile.isDirectory(), t, parentTask, remotePath);
                    taskFuture.complete(null);
                } catch (Throwable e) {
                    logSftpError("download", remoteFile.getFilename(), e instanceof Exception ? (Exception) e : new IOException(e));
                    taskFuture.completeExceptionally(e);
                    if (e instanceof RuntimeException re) throw re;
                    throw new ServerException(ErrorCode.SERVER_SFTP_TRANSFER_ERROR, e);
                } finally {
                    t.ensureSubItemsDiscovered();
                }
            });
        }

        return CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]));
    }

    private void downloadFileRecursive(SftpClient client, String remotePath, File localFile, boolean isDirectory, TransferTask task, ProgressTask parentTask, String rootRemotePath) throws IOException {
        if (task.isCancelRequested()) return;

        TransferTask.TransferSubItem currentSubItem = null;
        if (!remotePath.equals(rootRemotePath)) {
            String relPath = remotePath.substring(rootRemotePath.length());
            if (relPath.startsWith("/")) relPath = relPath.substring(1);
            currentSubItem = new TransferTask.TransferSubItem(
                    localFile.getName(),
                    relPath,
                    isDirectory,
                    isDirectory ? 0 : localFile.length()
            );
            task.addSubItem(currentSubItem);
        }

        if (isDirectory) {
            localFile.mkdirs();
            if (currentSubItem != null) currentSubItem.setCompleted(true);
            Iterable<SftpClient.DirEntry> entries = client.readDir(remotePath);
            for (SftpClient.DirEntry entry : entries) {
                if (task.isCancelRequested()) break;
                String childName = entry.getFilename();
                // 关键防死循环修复：严格跳过当前目录 '.' 与父目录 '..'
                if (".".equals(childName) || "..".equals(childName)) {
                    continue;
                }
                String childRemotePath = remotePath.endsWith("/") ? remotePath + childName : remotePath + "/" + childName;
                File childLocalFile = new File(localFile, childName);
                boolean childIsDir = entry.getAttributes() != null && entry.getAttributes().isDirectory();
                downloadFileRecursive(client, childRemotePath, childLocalFile, childIsDir, task, parentTask, rootRemotePath);
            }
        } else {
            localFile.getParentFile().mkdirs();
            try (InputStream in = client.read(remotePath);
                 OutputStream out = Files.newOutputStream(localFile.toPath())) {
                byte[] buffer = new byte[BUFFER_SIZE];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    if (task.isCancelRequested()) break;
                    out.write(buffer, 0, read);
                    task.addTransferredBytes(read);
                    if (currentSubItem != null) {
                        currentSubItem.setTransferredBytes(currentSubItem.getTransferredBytes() + read);
                    }
                    TransferManager.getInstance().reportTaskProgress(task);
                    if (parentTask != null) {
                        parentTask.setProgress(task.getProgress());
                        parentTask.setStatusMessage("Download: " + localFile.getName() + " (" + task.getPercent() + "%)");
                    }
                }
                if (currentSubItem != null && !task.isCancelRequested()) {
                    currentSubItem.setCompleted(true);
                }
            } catch (IOException e) {
                if (currentSubItem != null) {
                    currentSubItem.setFailed(true);
                    currentSubItem.setErrorMessage(e.getMessage());
                }
                throw e;
            }
        }
    }

    /**
     * 内置文本编辑器允许读取的远程文件最大体积（10 MB），防止误点超大日志或二进制文件引发 JVM 堆内存溢出。
     */
    public static final long MAX_READ_TEXT_FILE_BYTES = 10L * 1024 * 1024;

    @Override
    public CompletableFuture<String> readTextFile(String remotePath) {
        return CompletableFuture.supplyAsync(() -> {
            try (SftpClient client = createClient()) {
                try {
                    SftpClient.Attributes attrs = client.stat(remotePath);
                    if (attrs != null && attrs.getSize() > MAX_READ_TEXT_FILE_BYTES) {
                        throw new IOException(String.format(
                                "远程文件体积过大 (%.2f MB)，超过编辑器安全上限 (10 MB)，请使用下载功能查看",
                                attrs.getSize() / (1024.0 * 1024.0)));
                    }
                } catch (IOException statEx) {
                    if (statEx.getMessage() != null && statEx.getMessage().contains("超过编辑器安全上限")) {
                        throw statEx;
                    }
                    // 部分虚拟文件系统（如 /proc）stat 大小为 0 或不支持 stat，继续通过受限流式读取兜底
                }
                try (InputStream in = client.read(remotePath)) {
                    ByteArrayOutputStream baos = new ByteArrayOutputStream(8192);
                    byte[] buf = new byte[8192];
                    long total = 0;
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        total += n;
                        if (total > MAX_READ_TEXT_FILE_BYTES) {
                            throw new IOException("远程文件体积超过编辑器安全上限 (10 MB)，已中止读取以防止内存溢出");
                        }
                        baos.write(buf, 0, n);
                    }
                    return baos.toString(StandardCharsets.UTF_8);
                }
            } catch (IOException e) {
                logSftpError("read text file", remotePath, e);
                throw new ServerException(ErrorCode.SERVER_SFTP_TRANSFER_ERROR, e);
            }
        }, executor);
    }

    @Override
    public CompletableFuture<Void> writeTextFile(String remotePath, String content) {
        return CompletableFuture.runAsync(() -> {
            try (SftpClient client = createClient();
                 OutputStream out = client.write(remotePath)) {
                out.write(content.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                logSftpError("write text file", remotePath, e);
                throw new ServerException(ErrorCode.SERVER_SFTP_TRANSFER_ERROR, e);
            }
        }, executor);
    }

    @Override
    public CompletableFuture<Long> calculateSize(String remotePath) {
        return CompletableFuture.supplyAsync(() -> {
            try (SftpClient client = createClient()) {
                return calculateSizeRecursive(client, remotePath);
            } catch (IOException e) {
                logSftpError("calculate size", remotePath, e);
                throw new ServerException(ErrorCode.SERVER_SFTP_TRANSFER_ERROR, e);
            }
        }, executor);
    }

    private long calculateSizeRecursive(SftpClient client, String path) throws IOException {
        SftpClient.Attributes attrs;
        try {
            attrs = client.stat(path);
        } catch (IOException e) {
            return 0;
        }
        if (attrs == null || !attrs.isDirectory()) {
            return attrs != null ? attrs.getSize() : 0;
        }
        long total = 0;
        Iterable<SftpClient.DirEntry> entries = client.readDir(path);
        for (SftpClient.DirEntry entry : entries) {
            String childName = entry.getFilename();
            if (".".equals(childName) || "..".equals(childName)) {
                continue;
            }
            String fullPath = path.endsWith("/") ? path + childName : path + "/" + childName;
            total += calculateSizeRecursive(client, fullPath);
        }
        return total;
    }

    @Override
    public void shutdown() {
        // 全局共享的 AppExecutors.io() 生命周期由 AppExecutors.shutdown() 统一托管，
        // 单会话 SftpService 实例销毁时严禁关闭全局共享线程池。
    }

    private void logSftpError(String action, String target, Exception e) {
        if ("SSH session is not active".equals(e.getMessage())) {
            log.warn("Failed to {}: {} (SSH session is not active)", action, target);
        } else {
            log.error("Failed to {}: {}", action, target, e);
        }
    }

    private SftpClient createClient() throws IOException {
        ClientSession session = sshService != null ? sshService.getSession() : null;
        if (session == null || session.isClosed()) {
            throw new IOException("SSH session is not active");
        }
        return SftpClientFactory.instance().createSftpClient(session);
    }
}
