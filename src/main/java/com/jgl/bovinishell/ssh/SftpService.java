package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.core.progress.ProgressTask;
import java.io.File;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * SFTP 核心服务接口。
 * 负责抽象所有的 SFTP 文件传输与目录管理网络 IO 逻辑，
 * 与 UI 组件 (SftpBrowserWidget) 彻底解耦。
 */
public interface SftpService {
    
    /**
     * 获取规范化绝对路径 (处理 '..' 等符号)。
     * @param path 目标路径
     * @return 包含规范化绝对路径的 CompletableFuture 对象
     */
    CompletableFuture<String> canonicalPath(String path);

    /**
     * 异步读取远程目录列表。
     * @param path 远程目录路径
     * @return 包含文件列表的 CompletableFuture 对象
     */
    CompletableFuture<List<SftpFileItem>> listDir(String path);

    /**
     * 创建远程目录。
     * @param path 要创建的远程目录路径
     * @return 表示操作完成的 CompletableFuture 对象
     */
    CompletableFuture<Void> mkdir(String path);

    /**
     * 递归删除远程文件或目录。
     * @param path 要删除的远程路径
     * @return 表示操作完成的 CompletableFuture 对象
     */
    CompletableFuture<Void> delete(String path);

    /**
     * 重命名文件或目录。
     * @param oldPath 旧路径
     * @param newPath 新路径
     * @return 表示操作完成的 CompletableFuture 对象
     */
    CompletableFuture<Void> rename(String oldPath, String newPath);

    /**
     * 修改文件权限。
     * @param path 目标路径
     * @param permissions 新的权限位数字
     * @param recursive 是否递归修改子目录
     * @param targetFlag 目标标志位 (用于区分文件和目录的权限递归)
     * @return 表示操作完成的 CompletableFuture 对象
     */
    CompletableFuture<Void> chmod(String path, int permissions, boolean recursive, int targetFlag);

    /**
     * 异步批量上传本地文件或文件夹到远程目录。
     * @param localFiles 本地文件列表
     * @param remoteDir 远程目标目录
     * @param parentTask 进度任务对象
     * @return 表示操作完成的 CompletableFuture 对象
     */
    CompletableFuture<Void> uploadFiles(List<File> localFiles, String remoteDir, ProgressTask parentTask);

    /**
     * 异步批量下载远程文件或文件夹到本地目录。
     * @param remoteFiles 远程文件列表
     * @param remoteBaseDir 远程基础目录
     * @param localBaseDir 本地基础目录
     * @param parentTask 进度任务对象
     * @return 表示操作完成的 CompletableFuture 对象
     */
    CompletableFuture<Void> downloadFiles(List<SftpFileItem> remoteFiles, String remoteBaseDir, File localBaseDir, ProgressTask parentTask);

    /**
     * 读取小文件的文本内容 (用于远程编辑)。
     * @param remotePath 远程文件路径
     * @return 包含文件文本内容的 CompletableFuture 对象
     */
    CompletableFuture<String> readTextFile(String remotePath);

    /**
     * 将文本内容写入小文件 (用于远程编辑)。
     * @param remotePath 远程文件路径
     * @param content 要写入的文本内容
     * @return 表示操作完成的 CompletableFuture 对象
     */
    CompletableFuture<Void> writeTextFile(String remotePath, String content);

    /**
     * 获取远程目录或文件的总大小。
     * @param remotePath 远程文件或目录路径
     * @return 包含总大小的 CompletableFuture 对象
     */
    CompletableFuture<Long> calculateSize(String remotePath);

    /**
     * 释放服务相关资源。
     */
    void shutdown();
}
