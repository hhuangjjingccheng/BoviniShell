package com.jgl.bovinishell.sync;

import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportResult;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportStrategy;
import com.jgl.bovinishell.sync.model.ConflictResolution;
import com.jgl.bovinishell.sync.model.RepoMetadata;
import com.jgl.bovinishell.sync.model.SyncConflictInfo;
import com.jgl.bovinishell.sync.model.SyncResult;
import com.jgl.bovinishell.sync.model.SyncStatus;

import java.io.File;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * 无服务器端到端加密云同步编排服务接口。
 */
public interface CloudSyncService {

    /**
     * 获取当前内存中的最新云同步状态。
     *
     * @return SyncStatus 枚举
     */
    SyncStatus getCurrentStatus();

    /**
     * 获取当前状态的简短展示说明。
     *
     * @return 状态详情字符串
     */
    String getLastStatusMessage();

    /**
     * 同步验证给定草稿配置的后端连通性与鉴权有效性（不修改持久化配置）。
     * 若失败则抛出 {@link com.jgl.bovinishell.exception.ServerException}。
     *
     * @param draftConfig 待验证的云同步配置
     */
    void testConnection(CloudSyncConfig draftConfig);

    /**
     * 异步验证给定草稿配置的后端连通性与鉴权有效性。
     *
     * @param draftConfig 待验证的云同步配置
     * @return 异步完成句柄
     */
    CompletableFuture<Void> testConnectionAsync(CloudSyncConfig draftConfig);

    /**
     * 异步向远端后端（GitHub / Gitee）拉取仓库的真实所属者、仓库名与默认分支。
     *
     * @param draftConfig 包含仓库地址与可选 Token 的草稿配置
     * @return 远端仓库元信息 CompletableFuture
     */
    CompletableFuture<RepoMetadata> fetchRepoMetadataAsync(CloudSyncConfig draftConfig);

    /**
     * 同步向远端后端（GitHub / Gitee）拉取仓库的真实所属者、仓库名与默认分支。
     *
     * @param draftConfig 包含仓库地址与可选 Token 的草稿配置
     * @return 远端仓库元信息
     */
    RepoMetadata fetchRepoMetadata(CloudSyncConfig draftConfig);

    /**
     * 执行三路状态检测的智能同步（自动识别无需同步、安全拉取、安全推送或双端冲突）。
     *
     * @param conflictResolver 检测到双端修改冲突时的决策回调（若为 null 则遇到冲突时仅标记状态而不阻塞）
     * @return 同步执行结果
     */
    SyncResult syncSmart(Function<SyncConflictInfo, ConflictResolution> conflictResolver);

    /**
     * 执行三路状态检测的智能同步，支持控制是否允许在远端为空或仅本地改动时静默自动上传提交。
     *
     * @param conflictResolver  检测到双端修改冲突时的决策回调
     * @param allowSilentUpload false 时仅执行拉取与冲突弹窗决策，绝不静默向远端生成自动 commit
     * @return 同步执行结果
     */
    default SyncResult syncSmart(Function<SyncConflictInfo, ConflictResolution> conflictResolver, boolean allowSilentUpload) {
        return syncSmart(conflictResolver);
    }

    /**
     * 异步执行三路状态检测的智能同步。
     *
     * @param conflictResolver 冲突决策回调
     * @return 异步同步结果
     */
    CompletableFuture<SyncResult> syncSmartAsync(Function<SyncConflictInfo, ConflictResolution> conflictResolver);

    /**
     * 异步执行三路状态检测的智能同步，支持控制是否允许静默自动上传提交。
     *
     * @param conflictResolver  冲突决策回调
     * @param allowSilentUpload false 时仅执行拉取与冲突弹窗决策，绝不静默向远端生成自动 commit
     * @return 异步同步结果
     */
    default CompletableFuture<SyncResult> syncSmartAsync(
            Function<SyncConflictInfo, ConflictResolution> conflictResolver, boolean allowSilentUpload) {
        return syncSmartAsync(conflictResolver);
    }

    /**
     * 立即将本机当前配置打包加密并推送到云端。
     *
     * @param forceOverwriteRemote 若远端存在未同步的改动，是否强制覆盖远端
     * @return 同步执行结果
     */
    SyncResult pushNow(boolean forceOverwriteRemote);

    /**
     * 立即将本机当前配置打包加密并使用自定义提交信息推送到云端（支持 IDEA 风格 Git Commit）。
     *
     * @param forceOverwriteRemote 是否强制覆盖远端
     * @param customCommitMessage  自定义提交信息
     * @return 同步执行结果
     */
    SyncResult pushNow(boolean forceOverwriteRemote, String customCommitMessage);

    /**
     * 异步将本机当前配置打包加密并推送到云端。
     *
     * @param forceOverwriteRemote 是否强制覆盖远端
     * @return 异步同步结果
     */
    CompletableFuture<SyncResult> pushNowAsync(boolean forceOverwriteRemote);

    /**
     * 异步将本机当前配置打包加密并使用自定义提交信息推送到云端。
     *
     * @param forceOverwriteRemote 是否强制覆盖远端
     * @param customCommitMessage  自定义提交信息
     * @return 异步同步结果
     */
    CompletableFuture<SyncResult> pushNowAsync(boolean forceOverwriteRemote, String customCommitMessage);

    /**
     * 仅将当前加密保险箱提交到本地 Git 仓库（不执行远程 push）。
     *
     * @param customCommitMessage 自定义提交信息
     * @return 同步执行结果
     */
    SyncResult commitLocally(String customCommitMessage);

    /**
     * 异步仅将当前加密保险箱提交到本地 Git 仓库。
     *
     * @param customCommitMessage 自定义提交信息
     * @return 异步同步结果
     */
    CompletableFuture<SyncResult> commitLocallyAsync(String customCommitMessage);

    /**
     * 立即从云端下载加密保险箱、验证主密码并应用到本机。
     *
     * @param strategy 导入应用策略（OVERWRITE 或 MERGE）
     * @return 同步执行结果
     */
    SyncResult pullNow(ImportStrategy strategy);

    /**
     * 异步从云端下载加密保险箱并应用到本机。
     *
     * @param strategy 导入应用策略
     * @return 异步同步结果
     */
    CompletableFuture<SyncResult> pullNowAsync(ImportStrategy strategy);

    /**
     * 在应用启动阶段静默检查远端更新：
     * 若本机未修改且远端存在新版本则自动安全拉取；若存在双端冲突则仅更新状态提醒。
     *
     * @return 同步检查/拉取结果
     */
    SyncResult checkOrPullOnStartup();

    /**
     * 获取本机自动生成的同步前备份 ZIP 列表（按时间倒序）。
     *
     * @return 本地备份文件列表
     */
    List<File> listLocalBackups();

    /**
     * 从指定的本地备份 ZIP 恢复全量配置。
     *
     * @param backupZip 备份 ZIP 文件
     * @return 导入恢复结果
     */
    ImportResult restoreFromLocalBackup(File backupZip);
}
