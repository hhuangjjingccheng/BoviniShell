package com.jgl.bovinishell.sync.provider;

import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.sync.model.SyncVaultEnvelope;

import java.util.Optional;
import java.util.Set;

/**
 * 无服务器云端存储后端传输策略接口 (Strategy SPI)。
 * <p>
 * 各具体实现仅负责密文信封 {@code bovinishell-vault.json} 的连通性校验、读取与原子上传，
 * 不接触任何明文业务数据或同步主密码。
 */
public interface CloudSyncProvider {

    /**
     * 远端读取结果记录。
     *
     * @param envelope           反序列化后的外层加密信封元数据与密文载荷
     * @param rawJson            远端原始 JSON 文本
     * @param versionToken       远端乐观锁令牌（如 Git Blob SHA 或 HTTP ETag）
     * @param resolvedLocationId 自动发现或解析出的远端资源标识（如自动匹配的 Gist ID）
     */
    record RemoteVaultRecord(
            SyncVaultEnvelope envelope,
            String rawJson,
            String versionToken,
            String resolvedLocationId
    ) {
    }

    /**
     * 远端上传结果记录。
     *
     * @param versionToken       上传成功后新的乐观锁版本令牌
     * @param resolvedLocationId 上传后确定的远端资源标识（如首次自动创建的 Gist ID）
     */
    record RemoteUploadResult(
            String versionToken,
            String resolvedLocationId
    ) {
    }

    /**
     * 返回当前 Provider 支持的存储后端类型集合。
     *
     * @return CloudSyncProviderType 集合
     */
    Set<CloudSyncProviderType> getSupportedTypes();

    /**
     * 测试存储后端网络连通性与凭据读写权限。
     * 若校验不通过则直接抛出 {@link com.jgl.bovinishell.exception.ServerException}。
     *
     * @param config 待验证的云同步配置
     */
    void testConnection(CloudSyncConfig config);

    /**
     * 从远端拉取当前的加密保险箱信封。
     *
     * @param config 云同步配置
     * @return 若远端已存在加密保险箱则返回其记录，若尚未初始化（如 404）则返回 empty
     */
    Optional<RemoteVaultRecord> fetchRemoteVault(CloudSyncConfig config);

    /**
     * 将序列化后的加密信封 JSON 上传保存至远端存储。
     *
     * @param config               云同步配置
     * @param envelopeJson         序列化后的加密信封 JSON 字符串
     * @param expectedVersionToken 期望的远端前置乐观锁令牌（可为空）
     * @return 上传结果元数据
     */
    RemoteUploadResult uploadRemoteVault(CloudSyncConfig config, String envelopeJson, String expectedVersionToken);
}
