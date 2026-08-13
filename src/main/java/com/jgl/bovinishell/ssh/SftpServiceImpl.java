package com.jgl.bovinishell.ssh;

import com.google.inject.Inject;
import com.jgl.bovinishell.core.progress.ProgressTask;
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
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * SFTP 服务实现类。
 */
public class SftpServiceImpl implements SftpService {
    private static final Logger log = LoggerFactory.getLogger(SftpServiceImpl.class);
    
    private final SshService sshService;
    private final ExecutorService executor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "sftp-worker");
        t.setDaemon(true);
        return t;
    });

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
                log.error("Failed to get canonical path: {}", path, e);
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
                log.error("Failed to list directory: {}", path, e);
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
                log.error("Failed to create directory: {}", path, e);
                throw new RuntimeException(e);
            }
        }, executor);
    }

    @Override
    public CompletableFuture<Void> delete(String path) {
        return CompletableFuture.runAsync(() -> {
            try (SftpClient client = createClient()) {
                deleteRecursive(client, path);
            } catch (IOException e) {
                log.error("Failed to delete: {}", path, e);
                throw new RuntimeException(e);
            }
        }, executor);
    }

    private void deleteRecursive(SftpClient client, String path) throws IOException {
        Iterable<SftpClient.DirEntry> entries = client.readDir(path);
        for (SftpClient.DirEntry entry : entries) {
            String fullPath = path + "/" + entry.getFilename();
            if (entry.getAttributes().isDirectory()) {
                deleteRecursive(client, fullPath);
            } else {
                client.remove(fullPath);
            }
        }
        client.rmdir(path);
    }

    @Override
    public CompletableFuture<Void> rename(String oldPath, String newPath) {
        return CompletableFuture.runAsync(() -> {
            try (SftpClient client = createClient()) {
                client.rename(oldPath, newPath);
            } catch (IOException e) {
                log.error("Failed to rename: {} -> {}", oldPath, newPath, e);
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
                log.error("Failed to chmod: {}", path, e);
                throw new RuntimeException(e);
            }
        }, executor);
    }

    private void chmodRecursive(SftpClient client, String path, int permissions, int targetFlag) throws IOException {
        Iterable<SftpClient.DirEntry> entries = client.readDir(path);
        for (SftpClient.DirEntry entry : entries) {
            String fullPath = path + "/" + entry.getFilename();
            if (entry.getAttributes().isDirectory()) {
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
    public CompletableFuture<Void> uploadFiles(List<File> localFiles, String remoteDir, ProgressTask parentTask) {
        return CompletableFuture.runAsync(() -> {
            try (SftpClient client = createClient()) {
                for (File localFile : localFiles) {
                    if (parentTask != null && parentTask.isCancelled()) break;
                    uploadFile(client, localFile, remoteDir, parentTask);
                }
            } catch (IOException e) {
                log.error("Failed to upload files", e);
                throw new RuntimeException(e);
            }
        }, executor);
    }

    private void uploadFile(SftpClient client, File localFile, String remoteDir, ProgressTask parentTask) throws IOException {
        String remotePath = remoteDir + "/" + localFile.getName();
        if (localFile.isDirectory()) {
            client.mkdir(remotePath);
            File[] children = localFile.listFiles();
            if (children != null) {
                for (File child : children) {
                    uploadFile(client, child, remotePath, parentTask);
                }
            }
        } else {
            try (InputStream in = Files.newInputStream(localFile.toPath());
                 OutputStream out = client.write(remotePath)) {
                byte[] buffer = new byte[8192];
                int read;
                long total = 0;
                long size = localFile.length();
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                    total += read;
                    if (parentTask != null) {
                        parentTask.setProgress((double) total / size);
                        parentTask.setStatusMessage("上传: " + localFile.getName() + " (" + total + "/" + size + ")");
                    }
                }
            }
        }
    }

    @Override
    public CompletableFuture<Void> downloadFiles(List<SftpFileItem> remoteFiles, String remoteBaseDir, File localBaseDir, ProgressTask parentTask) {
        return CompletableFuture.runAsync(() -> {
            try (SftpClient client = createClient()) {
                for (SftpFileItem remoteFile : remoteFiles) {
                    if (parentTask != null && parentTask.isCancelled()) break;
                    downloadFile(client, remoteFile, remoteBaseDir, localBaseDir, parentTask);
                }
            } catch (IOException e) {
                log.error("Failed to download files", e);
                throw new RuntimeException(e);
            }
        }, executor);
    }

    private void downloadFile(SftpClient client, SftpFileItem remoteFile, String remoteBaseDir, File localBaseDir, ProgressTask parentTask) throws IOException {
        String remotePath = remoteBaseDir + "/" + remoteFile.getFilename();
        File localFile = new File(localBaseDir, remoteFile.getFilename());
        
        if (remoteFile.isDirectory()) {
            localFile.mkdirs();
            List<SftpFileItem> children = listDir(remotePath).join();
            for (SftpFileItem child : children) {
                downloadFile(client, child, remotePath, localFile, parentTask);
            }
        } else {
            localFile.getParentFile().mkdirs();
            try (InputStream in = client.read(remotePath);
                 OutputStream out = Files.newOutputStream(localFile.toPath())) {
                byte[] buffer = new byte[8192];
                int read;
                long total = 0;
                long size = remoteFile.getSize();
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                    total += read;
                    if (parentTask != null) {
                        parentTask.setProgress((double) total / size);
                        parentTask.setStatusMessage("下载: " + remoteFile.getFilename() + " (" + total + "/" + size + ")");
                    }
                }
            }
        }
    }

    @Override
    public CompletableFuture<String> readTextFile(String remotePath) {
        return CompletableFuture.supplyAsync(() -> {
            try (SftpClient client = createClient();
                 InputStream in = client.read(remotePath)) {
                return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            } catch (IOException e) {
                log.error("Failed to read text file: {}", remotePath, e);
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
                log.error("Failed to write text file: {}", remotePath, e);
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
                log.error("Failed to calculate size: {}", remotePath, e);
                throw new RuntimeException(e);
            }
        }, executor);
    }

    private long calculateSizeRecursive(SftpClient client, String path) throws IOException {
        SftpClient.Attributes attrs = client.stat(path);
        if (!attrs.isDirectory()) {
            return attrs.getSize();
        }
        long total = 0;
        Iterable<SftpClient.DirEntry> entries = client.readDir(path);
        for (SftpClient.DirEntry entry : entries) {
            String fullPath = path + "/" + entry.getFilename();
            total += calculateSizeRecursive(client, fullPath);
        }
        return total;
    }

    @Override
    public void shutdown() {
        executor.shutdown();
    }

    private SftpClient createClient() throws IOException {
        ClientSession session = sshService.getSession();
        if (session == null || session.isClosed()) {
            throw new IOException("SSH session is not active");
        }
        return SftpClientFactory.instance().createSftpClient(session);
    }
}