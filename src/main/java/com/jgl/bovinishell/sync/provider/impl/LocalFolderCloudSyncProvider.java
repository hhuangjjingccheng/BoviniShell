package com.jgl.bovinishell.sync.provider.impl;

import com.google.gson.Gson;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.sync.model.SyncVaultEnvelope;
import com.jgl.bovinishell.sync.provider.CloudSyncProvider;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * 基于本地系统云盘挂载目录（iCloud Drive / OneDrive / Dropbox）的无服务器云同步实现。
 * <p>
 * 采用同目录隐藏临时文件写入 + {@code ATOMIC_MOVE} 原子重命名机制，
 * 彻底防止系统云盘后台同步守护进程读取或上传写入到一半的残缺加密信封。
 */
@Singleton
public class LocalFolderCloudSyncProvider implements CloudSyncProvider {
    private static final Logger log = LoggerFactory.getLogger(LocalFolderCloudSyncProvider.class);
    private final Gson gson = new Gson();

    /**
     * 构造本地云盘文件夹同步提供者。
     */
    public LocalFolderCloudSyncProvider() {
    }

    @Override
    public Set<CloudSyncProviderType> getSupportedTypes() {
        return EnumSet.of(CloudSyncProviderType.LOCAL_FOLDER);
    }

    @Override
    public void testConnection(CloudSyncConfig config) {
        Path folder = resolveSyncDirectory(config);
        try {
            Files.createDirectories(folder);
            if (!Files.isDirectory(folder) || !Files.isWritable(folder)) {
                throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                        "本地云盘同步目录不可写: " + folder);
            }
        } catch (ServerException e) {
            throw e;
        } catch (Exception e) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    "访问本地云盘目录失败: " + e.getMessage(), e);
        }
    }

    @Override
    public Optional<RemoteVaultRecord> fetchRemoteVault(CloudSyncConfig config) {
        Path folder = resolveSyncDirectory(config);
        Path vaultFile = folder.resolve(AppConstants.CLOUD_SYNC_VAULT_FILENAME);
        if (!Files.isRegularFile(vaultFile)) {
            return Optional.empty();
        }
        try {
            String rawJson = Files.readString(vaultFile, StandardCharsets.UTF_8);
            if (rawJson.isBlank()) {
                return Optional.empty();
            }
            SyncVaultEnvelope envelope = gson.fromJson(rawJson, SyncVaultEnvelope.class);
            if (envelope == null || envelope.getPayload() == null) {
                return Optional.empty();
            }
            String mtimeToken = String.valueOf(Files.getLastModifiedTime(vaultFile).toMillis());
            return Optional.of(new RemoteVaultRecord(envelope, rawJson, mtimeToken, vaultFile.toString()));
        } catch (Exception e) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    "读取本地云盘加密保险箱失败: " + e.getMessage(), e);
        }
    }

    @Override
    public RemoteUploadResult uploadRemoteVault(CloudSyncConfig config, String envelopeJson, String expectedVersionToken) {
        Path folder = resolveSyncDirectory(config);
        Path vaultFile = folder.resolve(AppConstants.CLOUD_SYNC_VAULT_FILENAME);
        Path tempFile = folder.resolve("." + AppConstants.CLOUD_SYNC_VAULT_FILENAME + ".tmp");
        try {
            Files.createDirectories(folder);
            Files.writeString(tempFile, envelopeJson, StandardCharsets.UTF_8);
            try {
                Files.move(tempFile, vaultFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tempFile, vaultFile, StandardCopyOption.REPLACE_EXISTING);
            }
            String mtimeToken = String.valueOf(Files.getLastModifiedTime(vaultFile).toMillis());
            return new RemoteUploadResult(mtimeToken, vaultFile.toString());
        } catch (Exception e) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    "写入本地云盘加密保险箱失败: " + e.getMessage(), e);
        } finally {
            try {
                Files.deleteIfExists(tempFile);
            } catch (Exception e) {
                log.trace("清理已移动临时文件异常: {}", e.getMessage());
            }
        }
    }

    private static Path resolveSyncDirectory(CloudSyncConfig config) {
        String raw = config != null ? config.getLocalSyncFolderPath() : "";
        if (raw.isBlank()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_LOCAL_DIR_EMPTY));
        }
        if (raw.startsWith("~/") || raw.startsWith("~\\")) {
            return Path.of(System.getProperty("user.home", ""), raw.substring(2));
        }
        return Path.of(raw);
    }
}
