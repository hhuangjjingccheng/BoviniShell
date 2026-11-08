package com.jgl.bovinishell.sync.model;

/**
 * 云端存储的零知识端到端加密信封实体 (bovinishell-vault.json)。
 * <p>
 * 外层仅暴露协议版本号、递增修订号、设备标识及 KDF/GCM 参数，
 * 所有业务数据（会话、密码、私钥载荷、脚本与历史）均经 GZIP 压缩与 AES-256-GCM 认证加密封装于 {@link #payload} 中。
 */
public class SyncVaultEnvelope {
    /**
     * 当前信封结构协议版本号
     */
    public static final int CURRENT_SCHEMA_VERSION = 1;

    private int schemaVersion = CURRENT_SCHEMA_VERSION;
    private String appVersion;
    private long revision;
    private String updatedAt;
    private String deviceName;
    private String plainSha256;
    private String kdf;
    private int kdfIterations;
    private String kdfSalt;
    private String cipher;
    private String iv;
    private String payload;

    /**
     * 构造默认加密信封实例。
     */
    public SyncVaultEnvelope() {
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(int schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public String getAppVersion() {
        return appVersion;
    }

    public void setAppVersion(String appVersion) {
        this.appVersion = appVersion;
    }

    public long getRevision() {
        return revision;
    }

    public void setRevision(long revision) {
        this.revision = revision;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getDeviceName() {
        return deviceName;
    }

    public void setDeviceName(String deviceName) {
        this.deviceName = deviceName;
    }

    public String getPlainSha256() {
        return plainSha256;
    }

    public void setPlainSha256(String plainSha256) {
        this.plainSha256 = plainSha256;
    }

    public String getKdf() {
        return kdf;
    }

    public void setKdf(String kdf) {
        this.kdf = kdf;
    }

    public int getKdfIterations() {
        return kdfIterations;
    }

    public void setKdfIterations(int kdfIterations) {
        this.kdfIterations = kdfIterations;
    }

    public String getKdfSalt() {
        return kdfSalt;
    }

    public void setKdfSalt(String kdfSalt) {
        this.kdfSalt = kdfSalt;
    }

    public String getCipher() {
        return cipher;
    }

    public void setCipher(String cipher) {
        this.cipher = cipher;
    }

    public String getIv() {
        return iv;
    }

    public void setIv(String iv) {
        this.iv = iv;
    }

    public String getPayload() {
        return payload;
    }

    public void setPayload(String payload) {
        this.payload = payload;
    }
}
