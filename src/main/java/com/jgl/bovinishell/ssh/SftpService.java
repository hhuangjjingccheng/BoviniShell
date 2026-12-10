package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.core.progress.ProgressTask;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * SFTP 核心服务接口。
 * <p>
 * 负责抽象所有的 SFTP 文件传输与目录管理网络 IO 逻辑，
 * <p>
 * 与 UI 组件 (SftpBrowserWidget) 彻底解耦。
 */

public interface SftpService {
    /**
     * 获取规范化绝对路径 (处理 '..' 等符号)
     */
    CompletableFuture<String> canonicalPath(String path);

    /**
     * 异步读取远程目录列表
     */
    CompletableFuture<List<SftpFileItem>> listDir(String path);

    /**
     * 创建远程目录
     */
    CompletableFuture<Void> mkdir(String path);

    /**
     * 递归删除远程文件或目录
     */
    CompletableFuture<Void> delete(String path);

    /**
     * 批量递归删除远程文件或目录 (自动复用单一 SFTP 通道，内置容错与系统保护路径校验)
     */
    CompletableFuture<BatchDeleteResult> deleteBatch(List<String> paths);

    /**
     * 批量递归删除远程文件或目录 (带进度监听与中断能力)
     */
    CompletableFuture<BatchDeleteResult> deleteBatch(List<String> paths, BatchDeleteListener listener);

    /**
     * 重命名文件或目录
     */
    CompletableFuture<Void> rename(String oldPath, String newPath);

    /**
     * 修改文件权限
     */
    CompletableFuture<Void> chmod(String path, int permissions, boolean recursive, int targetFlag);

    /**
     * 批量修改远程文件或目录权限（自动复用单一 SFTP 通道，内置单条目容错与文件/目录递归类型智能判别）
     */
    default CompletableFuture<BatchChmodResult> chmodBatch(List<String> paths, int permissions, boolean recursive, int targetFlag) {
        if (paths == null || paths.isEmpty()) {
            return CompletableFuture.completedFuture(new BatchChmodResult(List.of(), Map.of()));
        }
        return CompletableFuture.supplyAsync(() -> {
            List<String> succeeded = new ArrayList<>();
            Map<String, String> failed = new LinkedHashMap<>();
            for (String path : paths) {
                if (path == null || path.isBlank()) {
                    continue;
                }
                try {
                    chmod(path, permissions, recursive, targetFlag).join();
                    succeeded.add(path);
                } catch (Throwable ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    failed.put(path, cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName());
                }
            }
            return new BatchChmodResult(succeeded, failed);
        });
    }

    /**
     * 异步批量上传本地文件或文件夹到远程目录
     */
    CompletableFuture<Void> uploadFiles(List<File> localFiles, String remoteDir);

    /**
     * 异步批量上传本地文件或文件夹到远程目录（带旧版 ProgressTask 兼容）
     */
    CompletableFuture<Void> uploadFiles(List<File> localFiles, String remoteDir, ProgressTask parentTask);

    /**
     * 异步批量下载远程文件或文件夹到本地目录
     */
    CompletableFuture<Void> downloadFiles(List<SftpFileItem> remoteFiles, String remoteBaseDir, File localBaseDir);

    /**
     * 异步批量下载远程文件或文件夹到本地目录（带旧版 ProgressTask 兼容）
     */
    CompletableFuture<Void> downloadFiles(List<SftpFileItem> remoteFiles, String remoteBaseDir, File localBaseDir, ProgressTask parentTask);

    /**
     * 读取小文件的文本内容 (用于远程编辑)
     */
    CompletableFuture<String> readTextFile(String remotePath);

    /**
     * 将文本内容写入小文件 (用于远程编辑)
     */
    CompletableFuture<Void> writeTextFile(String remotePath, String content);

    /**
     * 获取远程目录/文件的总大小
     */
    CompletableFuture<Long> calculateSize(String remotePath);

    /**
     * 释放服务相关资源
     */
    void shutdown();
}
