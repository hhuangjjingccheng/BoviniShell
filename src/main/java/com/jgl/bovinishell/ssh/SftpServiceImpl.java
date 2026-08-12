package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.core.progress.ProgressTask;
import javafx.application.Platform;
import org.apache.sshd.sftp.client.SftpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.Callable;

import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.exception.BaseException;

/**
 * SFTP 核心服务接口的具体实现类。
 * 负责执行文件传输与目录管理等网络 IO 逻辑。
 */
public class SftpServiceImpl implements SftpService {
    private static final Logger log = LoggerFactory.getLogger(SftpServiceImpl.class);

    private final SshService sshService;
    private SftpClient primarySftpClient;
    
    // 串行化所有元数据操作，防止 MINA Sshd 抛出 WritePendingException
    private final ExecutorService serialExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "SFTP-Serial-Worker");
        t.setDaemon(true);
        return t;
    });

    /**
     * 构造一个新的 SftpServiceImpl 实例。
     * @param sshService 关联的 SSH 服务对象
     */
    public SftpServiceImpl(SshService sshService) {
        this.sshService = sshService;
        try {
            this.primarySftpClient = sshService.createSftpClient();
        } catch (Exception e) {
            log.error("Failed to initialize primary SftpClient", e);
        }
    }

    private <T> CompletableFuture<T> submitSerial(Callable<T> task) {
        CompletableFuture<T> future = new CompletableFuture<>();
        serialExecutor.execute(() -> {
            try {
                if (primarySftpClient == null || !primarySftpClient.isOpen()) {
                    primarySftpClient = sshService.createSftpClient();
                }
                T result = task.call();
                future.complete(result);
            } catch (Exception e) {
                if (e instanceof BaseException) {
                    future.completeExceptionally(e);
                } else {
                    future.completeExceptionally(new ServerException(ErrorCode.SERVER_SFTP_TRANSFER_ERROR, "SFTP operation error: " + e.getMessage(), e));
                }
            }
        });
        return future;
    }

    /**
     * 获取规范化绝对路径 (处理 '..' 等符号)。
     * @param path 目标路径
     * @return 包含规范化绝对路径的 CompletableFuture 对象
     */
    @Override
    public CompletableFuture<String> canonicalPath(String path) {
        return submitSerial(() -> primarySftpClient.canonicalPath(path));
    }

    /**
     * 异步读取远程目录列表。
     * @param path 远程目录路径
     * @return 包含文件列表的 CompletableFuture 对象
     */
    @Override
    public CompletableFuture<List<SftpFileItem>> listDir(String path) {
        return submitSerial(() -> {
            List<SftpFileItem> items = new ArrayList<>();
            for (SftpClient.DirEntry entry : primarySftpClient.readDir(path)) {
                items.add(SftpFileItem.from(entry));
            }
            return items;
        });
    }

    /**
     * 创建远程目录。
     * @param path 要创建的远程目录路径
     * @return 表示操作完成的 CompletableFuture 对象
     */
    @Override
    public CompletableFuture<Void> mkdir(String path) {
        return submitSerial(() -> {
            primarySftpClient.mkdir(path);
            return null;
        });
    }

    /**
     * 递归删除远程文件或目录。
     * @param path 要删除的远程路径
     * @return 表示操作完成的 CompletableFuture 对象
     */
    @Override
    public CompletableFuture<Void> delete(String path) {
        return submitSerial(() -> {
            deleteRecursiveSync(path);
            return null;
        });
    }

    private void deleteRecursiveSync(String remotePath) throws IOException {
        SftpClient.Attributes attrs = primarySftpClient.stat(remotePath);
        if (attrs.isDirectory()) {
            for (SftpClient.DirEntry child : primarySftpClient.readDir(remotePath)) {
                if (".".equals(child.getFilename()) || "..".equals(child.getFilename())) continue;
                deleteRecursiveSync(remotePath + "/" + child.getFilename());
            }
            primarySftpClient.rmdir(remotePath);
        } else {
            primarySftpClient.remove(remotePath);
        }
    }

    /**
     * 重命名文件或目录。
     * @param oldPath 旧路径
     * @param newPath 新路径
     * @return 表示操作完成的 CompletableFuture 对象
     */
    @Override
    public CompletableFuture<Void> rename(String oldPath, String newPath) {
        return submitSerial(() -> {
            primarySftpClient.rename(oldPath, newPath);
            return null;
        });
    }

    /**
     * 修改文件权限。
     * @param path 目标路径
     * @param permissions 新的权限位数字
     * @param recursive 是否递归修改子目录
     * @param targetFlag 目标标志位
     * @return 表示操作完成的 CompletableFuture 对象
     */
    @Override
    public CompletableFuture<Void> chmod(String path, int permissions, boolean recursive, int targetFlag) {
        return submitSerial(() -> {
            applyPermissionsRecursively(path, permissions, recursive, targetFlag);
            return null;
        });
    }

    private void applyPermissionsRecursively(String path, int perms, boolean recursive, int targetFlag) throws Exception {
        SftpClient.Attributes attrs = primarySftpClient.stat(path);
        boolean isDir = attrs.isDirectory();
        
        if (targetFlag == 0 || (targetFlag == 1 && !isDir) || (targetFlag == 2 && isDir)) {
            attrs.setPermissions(perms);
            primarySftpClient.setStat(path, attrs);
        }
        
        if (recursive && isDir) {
            for (SftpClient.DirEntry entry : primarySftpClient.readDir(path)) {
                String name = entry.getFilename();
                if (!name.equals(".") && !name.equals("..")) {
                    applyPermissionsRecursively(path + "/" + name, perms, true, targetFlag);
                }
            }
        }
    }

    /**
     * 读取小文件的文本内容 (用于远程编辑)。
     * @param remotePath 远程文件路径
     * @return 包含文件文本内容的 CompletableFuture 对象
     */
    @Override
    public CompletableFuture<String> readTextFile(String remotePath) {
        return submitSerial(() -> {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (InputStream in = primarySftpClient.read(remotePath)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    baos.write(buffer, 0, read);
                }
            }
            return baos.toString("UTF-8");
        });
    }

    /**
     * 将文本内容写入小文件 (用于远程编辑)。
     * @param remotePath 远程文件路径
     * @param content 要写入的文本内容
     * @return 表示操作完成的 CompletableFuture 对象
     */
    @Override
    public CompletableFuture<Void> writeTextFile(String remotePath, String content) {
        return submitSerial(() -> {
            try (OutputStream out = primarySftpClient.write(remotePath)) {
                out.write(content.getBytes("UTF-8"));
            }
            return null;
        });
    }

    /**
     * 获取远程目录或文件的总大小。
     * @param remotePath 远程文件或目录路径
     * @return 包含总大小的 CompletableFuture 对象
     */
    @Override
    public CompletableFuture<Long> calculateSize(String remotePath) {
        return submitSerial(() -> calculateRemoteFolderSizeSync(remotePath));
    }

    private long calculateRemoteFolderSizeSync(String path) throws IOException {
        long total = 0;
        for (SftpClient.DirEntry child : primarySftpClient.readDir(path)) {
            if (".".equals(child.getFilename()) || "..".equals(child.getFilename())) continue;
            if (child.getAttributes().isDirectory()) {
                total += calculateRemoteFolderSizeSync(path + "/" + child.getFilename());
            } else {
                total += child.getAttributes().getSize();
            }
        }
        return total;
    }

    /**
     * 异步批量上传本地文件或文件夹到远程目录。
     * @param localFiles 本地文件列表
     * @param remoteDir 远程目标目录
     * @param parentTask 进度任务对象
     * @return 表示操作完成的 CompletableFuture 对象
     */
    @Override
    public CompletableFuture<Void> uploadFiles(List<File> localFiles, String remoteDir, ProgressTask parentTask) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        Thread t = new Thread(() -> {
            try {
                try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                    Semaphore semaphore = new Semaphore(5);
                    for (File file : localFiles) {
                        if (parentTask.isCancelled()) break;
                        if (file.isDirectory()) {
                            uploadFolderSync(file, remoteDir, parentTask, executor, semaphore);
                        } else {
                            executor.submit(() -> {
                                try {
                                    semaphore.acquire();
                                    try {
                                        uploadFileSync(file, remoteDir, parentTask);
                                    } finally {
                                        semaphore.release();
                                    }
                                } catch (Exception e) {
                                    if (!"Cancelled".equals(e.getMessage())) {
                                        log.error(e.getMessage(), e);
                                    }
                                }
                            });
                        }
                    }
                }
                future.complete(null);
            } catch (Exception e) {
                future.completeExceptionally(e);
            }
        }, "SFTP-Upload-Coordinator");
        t.setDaemon(true);
        t.start();
        return future;
    }

    private void uploadFolderSync(File localFolder, String remoteBaseDir, ProgressTask task, ExecutorService executor, Semaphore semaphore) throws Exception {
        if (task.isCancelled()) throw new RuntimeException("Cancelled");
        String newRemoteDir = remoteBaseDir + "/" + localFolder.getName();
        // 按顺序串行创建目录
        try {
            submitSerial(() -> { primarySftpClient.mkdir(newRemoteDir); return null; }).get();
        } catch (Exception ignored) {} 
        
        File[] children = localFolder.listFiles();
        if (children != null) {
            for (File child : children) {
                if (child.isDirectory()) {
                    uploadFolderSync(child, newRemoteDir, task, executor, semaphore);
                } else {
                    executor.submit(() -> {
                        try {
                            semaphore.acquire();
                            try {
                                uploadFileSync(child, newRemoteDir, task);
                            } finally {
                                semaphore.release();
                            }
                        } catch (Exception e) {
                            if (!"Cancelled".equals(e.getMessage())) {
                                log.error(e.getMessage(), e);
                            }
                        }
                    });
                }
            }
        }
    }

    private void uploadFileSync(File localFile, String remoteDir, ProgressTask parentTask) throws Exception {
        if (parentTask.isCancelled()) throw new RuntimeException("Cancelled");
        
        ProgressTask task = new ProgressTask("Uploading " + localFile.getName(), localFile.length());
        task.setParentTask(parentTask);
        Platform.runLater(() -> parentTask.getSubTasks().add(task));

        String remotePath = remoteDir + "/" + localFile.getName();
        try (SftpClient localSftpClient = sshService.createSftpClient();
             InputStream in = new FileInputStream(localFile);
             OutputStream out = localSftpClient.write(remotePath)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (parentTask.isCancelled() || task.isCancelled()) {
                    task.fail();
                    throw new RuntimeException("Cancelled");
                }
                out.write(buffer, 0, read);
                task.addProgress(read);
            }
            task.complete();
        } catch (Exception e) {
            task.fail();
            throw e;
        }
    }

    /**
     * 异步批量下载远程文件或文件夹到本地目录。
     * @param remoteFiles 远程文件列表
     * @param remoteBaseDir 远程基础目录
     * @param localBaseDir 本地基础目录
     * @param parentTask 进度任务对象
     * @return 表示操作完成的 CompletableFuture 对象
     */
    @Override
    public CompletableFuture<Void> downloadFiles(List<SftpFileItem> remoteFiles, String remoteBaseDir, File localBaseDir, ProgressTask parentTask) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        Thread t = new Thread(() -> {
            try {
                try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                    Semaphore semaphore = new Semaphore(5);
                    for (SftpFileItem entry : remoteFiles) {
                        if (parentTask.isCancelled()) break;
                        if (entry.isDirectory()) {
                            downloadFolderSync(entry.getFilename(), remoteBaseDir, localBaseDir, parentTask, executor, semaphore);
                        } else {
                            executor.submit(() -> {
                                try {
                                    semaphore.acquire();
                                    try {
                                        downloadFileSync(entry.getFilename(), remoteBaseDir, localBaseDir, parentTask, entry.getSize());
                                    } finally {
                                        semaphore.release();
                                    }
                                } catch (Exception e) {
                                    if (!"Cancelled".equals(e.getMessage())) {
                                        log.error(e.getMessage(), e);
                                    }
                                }
                            });
                        }
                    }
                }
                future.complete(null);
            } catch (Exception e) {
                future.completeExceptionally(e);
            }
        }, "SFTP-Download-Coordinator");
        t.setDaemon(true);
        t.start();
        return future;
    }

    private void downloadFolderSync(String folderName, String remoteBaseDir, File localBaseDir, ProgressTask task, ExecutorService executor, Semaphore semaphore) throws Exception {
        if (task.isCancelled()) throw new RuntimeException("Cancelled");
        String remotePath = remoteBaseDir + "/" + folderName;
        File localDir = new File(localBaseDir, folderName);
        if (!localDir.exists()) {
            localDir.mkdirs();
        }
        
        List<SftpFileItem> children = listDir(remotePath).get();
        for (SftpFileItem child : children) {
            if (task.isCancelled()) break;
            String childName = child.getFilename();
            if (".".equals(childName) || "..".equals(childName)) continue;
            
            if (child.isDirectory()) {
                downloadFolderSync(childName, remotePath, localDir, task, executor, semaphore);
            } else {
                executor.submit(() -> {
                    try {
                        semaphore.acquire();
                        try {
                            downloadFileSync(childName, remotePath, localDir, task, child.getSize());
                        } finally {
                            semaphore.release();
                        }
                    } catch (Exception e) {
                        if (!"Cancelled".equals(e.getMessage())) {
                            log.error(e.getMessage(), e);
                        }
                    }
                });
            }
        }
    }

    private void downloadFileSync(String filename, String remoteBaseDir, File localBaseDir, ProgressTask parentTask, long fileSize) throws Exception {
        if (parentTask.isCancelled()) throw new RuntimeException("Cancelled");
        
        ProgressTask task = new ProgressTask("Downloading " + filename, fileSize);
        task.setParentTask(parentTask);
        Platform.runLater(() -> parentTask.getSubTasks().add(task));

        String remotePath = remoteBaseDir + "/" + filename;
        File localFile = new File(localBaseDir, filename);
        try (SftpClient localSftpClient = sshService.createSftpClient();
             InputStream in = localSftpClient.read(remotePath);
             OutputStream out = new FileOutputStream(localFile)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (parentTask.isCancelled() || task.isCancelled()) {
                    task.fail();
                    throw new RuntimeException("Cancelled");
                }
                out.write(buffer, 0, read);
                task.addProgress(read);
            }
            task.complete();
        } catch (Exception e) {
            task.fail();
            throw e;
        }
    }

    /**
     * 释放服务相关资源。
     */
    @Override
    public void shutdown() {
        serialExecutor.shutdownNow();
        if (primarySftpClient != null) {
            try {
                primarySftpClient.close();
            } catch (IOException e) {
                log.error("Error closing primary sftp client", e);
            }
        }
    }
}
