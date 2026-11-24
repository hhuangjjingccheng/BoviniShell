package com.jgl.bovinishell.ssh;

import com.google.inject.Inject;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.progress.ProgressTask;
import com.jgl.bovinishell.core.transfer.TransferManager;
import com.jgl.bovinishell.core.transfer.TransferTask;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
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
                throw new RuntimeException(e);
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
                throw new RuntimeException(e);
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
                throw new RuntimeException(e);
            }
        }, executor);
    }

    private static final Set<String> PROTECTED_SYSTEM_PATHS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "/", "/bin", "/boot", "/dev", "/etc", "/lib", "/lib64", "/proc", "/root", "/sys", "/usr", "/var"
    )));

    public static boolean isProtectedSystemPath(String rawPath) {
        if (rawPath == null) return true;
        String trimmed = rawPath.trim();
        if (trimmed.isEmpty() || ".".equals(trimmed) || "..".equals(trimmed)) {
            return true;
        }
        while (trimmed.length() > 1 && trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return PROTECTED_SYSTEM_PATHS.contains(trimmed);
    }

    @Override
    public CompletableFuture<Void> delete(String path) {
        return CompletableFuture.runAsync(() -> {
            if (isProtectedSystemPath(path)) {
                throw new IllegalArgumentException("Cannot delete protected system path: " + path);
            }
            try (SftpClient client = createClient()) {
                deletePath(client, path);
            } catch (IOException e) {
                logSftpError("delete", path, e);
                throw new RuntimeException(e);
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

            int total = paths.size();
            List<String> validPaths = new ArrayList<>();

            for (int i = 0; i < total; i++) {
                if (listener != null && listener.isCancelled()) {
                    result.setCancelled(true);
                    log.info("Batch delete cancelled by user at item {}/{}", i + 1, total);
                    break;
                }

                String path = paths.get(i);
                if (listener != null) {
                    listener.onProgress(i + 1, total, path);
                }

                if (isProtectedSystemPath(path)) {
                    log.warn("Skipping protected system path from deletion: {}", path);
                    result.addProtected(path);
                } else {
                    validPaths.add(path);
                }
            }

            if (result.isCancelled() || validPaths.isEmpty()) {
                return result;
            }

            try (SftpClient client = createClient()) {
                for (String path : validPaths) {
                    if (listener != null && listener.isCancelled()) {
                        result.setCancelled(true);
                        log.info("Batch delete cancelled by user during execution");
                        break;
                    }
                    try {
                        deletePath(client, path);
                        result.addSuccess(path);
                    } catch (Exception e) {
                        String errMsg = e.getMessage() != null ? e.getMessage() : e.toString();
                        log.error("Failed to delete item: {}", path, e);
                        result.addFailure(path, errMsg);
                    }
                }
            } catch (Exception e) {
                logSftpError("deleteBatch", String.join(", ", validPaths), e);
                for (String path : validPaths) {
                    if (!result.getSucceededPaths().contains(path)
                            && !result.getFailedPaths().containsKey(path)) {
                        result.addFailure(path, e.getMessage() != null ? e.getMessage() : e.toString());
                    }
                }
            }
            return result;
        }, executor);
    }

    private void deletePath(SftpClient client, String path) throws IOException {
        SftpClient.Attributes attrs;
        try {
            attrs = client.lstat(path);
        } catch (IOException e) {
            try {
                attrs = client.stat(path);
            } catch (IOException ex) {
                // If neither lstat nor stat succeeds, fallback to remove directly
                client.remove(path);
                return;
            }
        }

        if (attrs != null && attrs.isDirectory()) {
            Iterable<SftpClient.DirEntry> entries = client.readDir(path);
            for (SftpClient.DirEntry entry : entries) {
                String childName = entry.getFilename();
                if (".".equals(childName) || "..".equals(childName)) {
                    continue;
                }
                String childPath = path.endsWith("/") ? path + childName : path + "/" + childName;
                deletePath(client, childPath);
            }
            client.rmdir(path);
        } else {
            client.remove(path);
        }
    }

    @Override
    public CompletableFuture<Void> rename(String oldPath, String newPath) {
        return CompletableFuture.runAsync(() -> {
            try (SftpClient client = createClient()) {
                client.rename(oldPath, newPath);
            } catch (IOException e) {
                logSftpError("rename", oldPath + " -> " + newPath, e);
                throw new RuntimeException(e);
            }
        }, executor);
    }

    @Override
    public CompletableFuture<Void> chmod(String path, int permissions, boolean recursive, int targetFlag) {
        return CompletableFuture.runAsync(() -> {
            try (SftpClient client = createClient()) {
                SftpClient.Attributes attrs = client.stat(path);
                attrs.setPermissions(permissions);
                client.setStat(path, attrs);
                if (recursive) {
                    chmodRecursive(client, path, permissions, targetFlag);
                }
            } catch (IOException e) {
                logSftpError("chmod", path, e);
                throw new RuntimeException(e);
            }
        }, executor);
    }

    private void chmodRecursive(SftpClient client, String path, int permissions, int targetFlag) throws IOException {
        Iterable<SftpClient.DirEntry> entries = client.readDir(path);
        for (SftpClient.DirEntry entry : entries) {
            String childName = entry.getFilename();
            if (".".equals(childName) || "..".equals(childName)) {
                continue;
            }
            String fullPath = path.endsWith("/") ? path + childName : path + "/" + childName;
            if (entry.getAttributes() != null && entry.getAttributes().isDirectory()) {
                if ((targetFlag & 2) != 0) { // directories
                    SftpClient.Attributes attrs = client.stat(fullPath);
                    attrs.setPermissions(permissions);
                    client.setStat(fullPath, attrs);
                }
                chmodRecursive(client, fullPath, permissions, targetFlag);
            } else {
                if ((targetFlag & 1) != 0) { // files
                    SftpClient.Attributes attrs = client.stat(fullPath);
                    attrs.setPermissions(permissions);
                    client.setStat(fullPath, attrs);
                }
            }
        }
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
                    throw new RuntimeException(e);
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
                    throw new RuntimeException(e);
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
                    java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream(8192);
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
                    return baos.toString(java.nio.charset.StandardCharsets.UTF_8);
                }
            } catch (IOException e) {
                logSftpError("read text file", remotePath, e);
                throw new RuntimeException(e);
            }
        }, executor);
    }

    @Override
    public CompletableFuture<Void> writeTextFile(String remotePath, String content) {
        return CompletableFuture.runAsync(() -> {
            try (SftpClient client = createClient();
                 OutputStream out = client.write(remotePath)) {
                out.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (IOException e) {
                logSftpError("write text file", remotePath, e);
                throw new RuntimeException(e);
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
                throw new RuntimeException(e);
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
