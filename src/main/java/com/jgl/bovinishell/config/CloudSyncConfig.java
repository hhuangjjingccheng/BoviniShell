package com.jgl.bovinishell.config;

import com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.utils.PasswordCrypto;

import java.io.File;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * 无服务器端到端加密云同步持久化配置实体类。
 * <p>
 * 支持 GitHub Gist、Gitee 代码片段、GitHub/Gitee 私有 Git 仓库、WebDAV 以及 iCloud Drive / 本地云盘目录。
 * 所有敏感凭据（同步主密码、Personal Access Token、WebDAV 密码）均通过 {@link PasswordCrypto} 加密落盘。
 */
public class CloudSyncConfig {
    private boolean enabled = false;
    private String providerType = AppConstants.DEFAULT_CLOUD_SYNC_PROVIDER;
    private boolean syncOnStartup = true;
    private boolean autoPushOnChange = false;

    // 同步范围开关
    private boolean syncSessions = true;
    private boolean syncProjects = true;
    private boolean syncKeys = true;
    private boolean includePrivateKeyFiles = true;
    private boolean syncCommands = true;
    private boolean syncHistory = false;

    // 加密存储的凭据字段（落盘始终为 ENC(...) 密文）
    private String encryptedMasterPassword = "";
    private String encryptedAccessToken = "";
    private String encryptedWebDavPassword = "";

    // Gist / 私有 Git 仓库配置
    private String gistId = "";
    private String repoOwner = "";
    private String repoName = "";
    private String repoBranch = AppConstants.DEFAULT_CLOUD_SYNC_BRANCH;
    private String repoFilePath = AppConstants.CLOUD_SYNC_VAULT_FILENAME;
    private String customApiBaseUrl = "";

    // WebDAV 配置
    private String webDavUrl = "";
    private String webDavUsername = "";
    private String webDavRemoteDir = AppConstants.DEFAULT_CLOUD_SYNC_WEBDAV_DIR;

    // iCloud Drive / 本地同步目录路径
    private String localSyncFolderPath = "";

    // 设备标识与三路同步基准游标
    private String deviceName = detectDefaultDeviceName();
    private long lastSyncedRevision = 0L;
    private String lastSyncedSha256 = "";
    private String lastSyncedAt = "";

    // 端到端加解密算法套件（AES_256_GCM 国际标准 或 GM_SM4_GCM 国密标准）
    private String cipherSuite = AppConstants.CIPHER_SUITE_AES_256_GCM;

    /**
     * 构造默认云同步配置实例。
     */
    public CloudSyncConfig() {
    }

    /**
     * 创建当前配置对象的深拷贝副本（供连接测试与后台快照传输隔离使用）。
     *
     * @return 深拷贝的 CloudSyncConfig 实例
     */
    public CloudSyncConfig copy() {
        CloudSyncConfig c = new CloudSyncConfig();
        c.enabled = this.enabled;
        c.providerType = this.providerType;
        c.syncOnStartup = this.syncOnStartup;
        c.autoPushOnChange = this.autoPushOnChange;
        c.syncSessions = this.syncSessions;
        c.syncProjects = this.syncProjects;
        c.syncKeys = this.syncKeys;
        c.includePrivateKeyFiles = this.includePrivateKeyFiles;
        c.syncCommands = this.syncCommands;
        c.syncHistory = this.syncHistory;
        c.encryptedMasterPassword = this.encryptedMasterPassword;
        c.encryptedAccessToken = this.encryptedAccessToken;
        c.encryptedWebDavPassword = this.encryptedWebDavPassword;
        c.gistId = this.gistId;
        c.repoOwner = this.repoOwner;
        c.repoName = this.repoName;
        c.repoBranch = this.repoBranch;
        c.repoFilePath = this.repoFilePath;
        c.customApiBaseUrl = this.customApiBaseUrl;
        c.webDavUrl = this.webDavUrl;
        c.webDavUsername = this.webDavUsername;
        c.webDavRemoteDir = this.webDavRemoteDir;
        c.localSyncFolderPath = this.localSyncFolderPath;
        c.deviceName = this.deviceName;
        c.lastSyncedRevision = this.lastSyncedRevision;
        c.lastSyncedSha256 = this.lastSyncedSha256;
        c.lastSyncedAt = this.lastSyncedAt;
        c.cipherSuite = this.cipherSuite;
        return c;
    }

    /**
     * 自动探测当前设备的可读主机标识。
     *
     * @return 设备名称字符串
     */
    public static String detectDefaultDeviceName() {
        try {
            String host = InetAddress.getLocalHost().getHostName();
            if (host != null && !host.isBlank() && !"localhost".equalsIgnoreCase(host.trim())) {
                String clean = host.trim();
                if (clean.endsWith(".local")) {
                    clean = clean.substring(0, clean.length() - 6);
                }
                return clean;
            }
        } catch (Exception ignored) {
            // 降级使用系统用户名与平台名称组合
        }
        String user = System.getProperty("user.name", "user");
        String os = System.getProperty("os.name", "PC");
        return user + "-" + os.replaceAll("\\s+", "");
    }

    /**
     * 自动探测当前操作系统的 iCloud Drive / OneDrive / Dropbox 默认同步目录。
     * <p>
     * 在 macOS 上优先定位原生 iCloud Drive 挂载点 {@code ~/Library/Mobile Documents/com~apple~CloudDocs/BoviniShell}；
     * 在 Windows 上依次探测 {@code iCloudDrive}、{@code OneDrive} 与 {@code Dropbox}。
     *
     * @return 推荐的本地云盘同步目录绝对路径
     */
    public static String detectDefaultCloudFolderPath() {
        String userHome = System.getProperty("user.home", "");
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);

        if (os.contains("mac")) {
            Path icloudRoot = Paths.get(userHome, "Library", "Mobile Documents", "com~apple~CloudDocs");
            if (Files.isDirectory(icloudRoot)) {
                return icloudRoot.resolve("BoviniShell").toString();
            }
            Path cloudStorage = Paths.get(userHome, "Library", "CloudStorage");
            if (Files.isDirectory(cloudStorage)) {
                File[] children = cloudStorage.toFile().listFiles(File::isDirectory);
                if (children != null && children.length > 0) {
                    return new File(children[0], "BoviniShell").getAbsolutePath();
                }
            }
        } else if (os.contains("win")) {
            Path winIcloud = Paths.get(userHome, "iCloudDrive");
            if (Files.isDirectory(winIcloud)) {
                return winIcloud.resolve("BoviniShell").toString();
            }
            String oneDriveEnv = System.getenv("OneDrive");
            if (oneDriveEnv != null && !oneDriveEnv.isBlank() && Files.isDirectory(Paths.get(oneDriveEnv))) {
                return Paths.get(oneDriveEnv, "BoviniShell").toString();
            }
        }

        Path oneDriveHome = Paths.get(userHome, "OneDrive");
        if (Files.isDirectory(oneDriveHome)) {
            return oneDriveHome.resolve("BoviniShell").toString();
        }
        Path dropboxHome = Paths.get(userHome, "Dropbox");
        if (Files.isDirectory(dropboxHome)) {
            return dropboxHome.resolve("BoviniShell").toString();
        }
        return Paths.get(userHome, "BoviniShellSync").toString();
    }

    /**
     * 获取用户勾选需要参与云同步的配置类型集合。
     *
     * @return 选中的 ConfigFileType 枚举集合
     */
    public Set<ConfigFileType> getSelectedConfigTypes() {
        Set<ConfigFileType> types = EnumSet.noneOf(ConfigFileType.class);
        if (syncProjects) {
            types.add(ConfigFileType.PROJECTS);
        }
        if (syncKeys) {
            types.add(ConfigFileType.KEYS);
        }
        if (syncSessions) {
            types.add(ConfigFileType.SESSIONS);
        }
        if (syncCommands) {
            types.add(ConfigFileType.COMMANDS);
        }
        if (syncHistory) {
            types.add(ConfigFileType.HISTORY);
        }
        return types;
    }

    /**
     * 获取解析后的强类型后端枚举。
     *
     * @return CloudSyncProviderType 枚举
     */
    public CloudSyncProviderType getProviderTypeEnum() {
        return CloudSyncProviderType.fromCode(providerType);
    }

    /**
     * 设置强类型后端枚举。
     *
     * @param type 后端枚举
     */
    public void setProviderTypeEnum(CloudSyncProviderType type) {
        this.providerType = type != null ? type.name() : AppConstants.DEFAULT_CLOUD_SYNC_PROVIDER;
    }

    /**
     * 解密并获取明文同步主密码（仅在内存加解密瞬间使用）。
     *
     * @return 明文同步主密码，未设置时返回空字符串
     */
    public String getMasterPasswordPlain() {
        return decryptSafely(encryptedMasterPassword);
    }

    /**
     * 设置同步主密码（自动经 AES-GCM 本地密钥加密存储）。
     *
     * @param plainPassword 明文主密码
     */
    public void setMasterPasswordPlain(String plainPassword) {
        this.encryptedMasterPassword = encryptSafely(plainPassword);
    }

    /**
     * 解密并获取明文 Personal Access Token。
     *
     * @return 明文访问令牌
     */
    public String getAccessTokenPlain() {
        return decryptSafely(encryptedAccessToken);
    }

    /**
     * 设置 Personal Access Token（自动加密落盘）。
     *
     * @param plainToken 明文访问令牌
     */
    public void setAccessTokenPlain(String plainToken) {
        this.encryptedAccessToken = encryptSafely(plainToken != null ? plainToken.trim() : "");
    }

    /**
     * 解密并获取明文 WebDAV 密码。
     *
     * @return 明文 WebDAV 密码
     */
    public String getWebDavPasswordPlain() {
        return decryptSafely(encryptedWebDavPassword);
    }

    /**
     * 设置 WebDAV 密码（自动加密落盘）。
     *
     * @param plainPassword 明文 WebDAV 密码
     */
    public void setWebDavPasswordPlain(String plainPassword) {
        this.encryptedWebDavPassword = encryptSafely(plainPassword);
    }

    private static String encryptSafely(String plain) {
        if (plain == null || plain.isEmpty()) {
            return "";
        }
        if (PasswordCrypto.isEncrypted(plain)) {
            return plain;
        }
        return PasswordCrypto.encrypt(plain);
    }

    private static String decryptSafely(String stored) {
        if (stored == null || stored.isBlank()) {
            return "";
        }
        if (PasswordCrypto.isEncrypted(stored)) {
            try {
                return PasswordCrypto.decrypt(stored);
            } catch (Exception ignored) {
                return "";
            }
        }
        return stored;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getProviderType() {
        return providerType != null && !providerType.isBlank()
                ? providerType.trim().toUpperCase(Locale.ROOT)
                : AppConstants.DEFAULT_CLOUD_SYNC_PROVIDER;
    }

    public void setProviderType(String providerType) {
        this.providerType = (providerType != null && !providerType.isBlank())
                ? providerType.trim().toUpperCase(Locale.ROOT)
                : AppConstants.DEFAULT_CLOUD_SYNC_PROVIDER;
    }

    public boolean isSyncOnStartup() {
        return syncOnStartup;
    }

    public void setSyncOnStartup(boolean syncOnStartup) {
        this.syncOnStartup = syncOnStartup;
    }

    public boolean isAutoPushOnChange() {
        return autoPushOnChange;
    }

    public void setAutoPushOnChange(boolean autoPushOnChange) {
        this.autoPushOnChange = autoPushOnChange;
    }

    public boolean isSyncSessions() {
        return syncSessions;
    }

    public void setSyncSessions(boolean syncSessions) {
        this.syncSessions = syncSessions;
    }

    public boolean isSyncProjects() {
        return syncProjects;
    }

    public void setSyncProjects(boolean syncProjects) {
        this.syncProjects = syncProjects;
    }

    public boolean isSyncKeys() {
        return syncKeys;
    }

    public void setSyncKeys(boolean syncKeys) {
        this.syncKeys = syncKeys;
    }

    public boolean isIncludePrivateKeyFiles() {
        return includePrivateKeyFiles;
    }

    public void setIncludePrivateKeyFiles(boolean includePrivateKeyFiles) {
        this.includePrivateKeyFiles = includePrivateKeyFiles;
    }

    public boolean isSyncCommands() {
        return syncCommands;
    }

    public void setSyncCommands(boolean syncCommands) {
        this.syncCommands = syncCommands;
    }

    public boolean isSyncHistory() {
        return syncHistory;
    }

    public void setSyncHistory(boolean syncHistory) {
        this.syncHistory = syncHistory;
    }

    public String getEncryptedMasterPassword() {
        return encryptedMasterPassword;
    }

    public void setEncryptedMasterPassword(String encryptedMasterPassword) {
        this.encryptedMasterPassword = encryptSafely(encryptedMasterPassword);
    }

    public String getEncryptedAccessToken() {
        return encryptedAccessToken;
    }

    public void setEncryptedAccessToken(String encryptedAccessToken) {
        this.encryptedAccessToken = encryptSafely(encryptedAccessToken);
    }

    public String getEncryptedWebDavPassword() {
        return encryptedWebDavPassword;
    }

    public void setEncryptedWebDavPassword(String encryptedWebDavPassword) {
        this.encryptedWebDavPassword = encryptSafely(encryptedWebDavPassword);
    }

    public String getGistId() {
        return gistId != null ? gistId.trim() : "";
    }

    public void setGistId(String gistId) {
        this.gistId = gistId != null ? gistId.trim() : "";
    }

    public String getRepoOwner() {
        return repoOwner != null ? repoOwner.trim() : "";
    }

    public void setRepoOwner(String repoOwner) {
        this.repoOwner = repoOwner != null ? repoOwner.trim() : "";
    }

    public String getRepoName() {
        return repoName != null ? repoName.trim() : "";
    }

    public void setRepoName(String repoName) {
        this.repoName = repoName != null ? repoName.trim() : "";
    }

    public String getRepoBranch() {
        return (repoBranch != null && !repoBranch.isBlank())
                ? repoBranch.trim()
                : AppConstants.DEFAULT_CLOUD_SYNC_BRANCH;
    }

    public void setRepoBranch(String repoBranch) {
        this.repoBranch = (repoBranch != null && !repoBranch.isBlank())
                ? repoBranch.trim()
                : AppConstants.DEFAULT_CLOUD_SYNC_BRANCH;
    }

    public String getRepoFilePath() {
        return (repoFilePath != null && !repoFilePath.isBlank())
                ? repoFilePath.trim()
                : AppConstants.CLOUD_SYNC_VAULT_FILENAME;
    }

    public void setRepoFilePath(String repoFilePath) {
        this.repoFilePath = (repoFilePath != null && !repoFilePath.isBlank())
                ? repoFilePath.trim()
                : AppConstants.CLOUD_SYNC_VAULT_FILENAME;
    }

    public String getCustomApiBaseUrl() {
        return customApiBaseUrl != null ? customApiBaseUrl.trim() : "";
    }

    public void setCustomApiBaseUrl(String customApiBaseUrl) {
        this.customApiBaseUrl = customApiBaseUrl != null ? customApiBaseUrl.trim() : "";
    }

    public String getWebDavUrl() {
        return webDavUrl != null ? webDavUrl.trim() : "";
    }

    public void setWebDavUrl(String webDavUrl) {
        this.webDavUrl = webDavUrl != null ? webDavUrl.trim() : "";
    }

    public String getWebDavUsername() {
        return webDavUsername != null ? webDavUsername.trim() : "";
    }

    public void setWebDavUsername(String webDavUsername) {
        this.webDavUsername = webDavUsername != null ? webDavUsername.trim() : "";
    }

    public String getWebDavRemoteDir() {
        return (webDavRemoteDir != null && !webDavRemoteDir.isBlank())
                ? webDavRemoteDir.trim()
                : AppConstants.DEFAULT_CLOUD_SYNC_WEBDAV_DIR;
    }

    public void setWebDavRemoteDir(String webDavRemoteDir) {
        this.webDavRemoteDir = (webDavRemoteDir != null && !webDavRemoteDir.isBlank())
                ? webDavRemoteDir.trim()
                : AppConstants.DEFAULT_CLOUD_SYNC_WEBDAV_DIR;
    }

    public String getLocalSyncFolderPath() {
        return localSyncFolderPath != null ? localSyncFolderPath.trim() : "";
    }

    public void setLocalSyncFolderPath(String localSyncFolderPath) {
        this.localSyncFolderPath = localSyncFolderPath != null ? localSyncFolderPath.trim() : "";
    }

    public String getDeviceName() {
        if (deviceName == null || deviceName.isBlank()) {
            deviceName = detectDefaultDeviceName();
        }
        return deviceName.trim();
    }

    public void setDeviceName(String deviceName) {
        this.deviceName = (deviceName != null && !deviceName.isBlank())
                ? deviceName.trim()
                : detectDefaultDeviceName();
    }

    public long getLastSyncedRevision() {
        return Math.max(0L, lastSyncedRevision);
    }

    public void setLastSyncedRevision(long lastSyncedRevision) {
        this.lastSyncedRevision = Math.max(0L, lastSyncedRevision);
    }

    public String getLastSyncedSha256() {
        return lastSyncedSha256 != null ? lastSyncedSha256.trim() : "";
    }

    public void setLastSyncedSha256(String lastSyncedSha256) {
        this.lastSyncedSha256 = lastSyncedSha256 != null ? lastSyncedSha256.trim() : "";
    }

    public String getLastSyncedAt() {
        return lastSyncedAt != null ? lastSyncedAt.trim() : "";
    }

    public void setLastSyncedAt(String lastSyncedAt) {
        this.lastSyncedAt = lastSyncedAt != null ? lastSyncedAt.trim() : "";
    }

    public String getCipherSuite() {
        return (cipherSuite != null && !cipherSuite.isBlank())
                ? cipherSuite.trim()
                : AppConstants.CIPHER_SUITE_AES_256_GCM;
    }

    public void setCipherSuite(String cipherSuite) {
        this.cipherSuite = (cipherSuite != null && !cipherSuite.isBlank())
                ? cipherSuite.trim()
                : AppConstants.CIPHER_SUITE_AES_256_GCM;
    }

    public boolean isNationalSmCipherSuite() {
        return AppConstants.CIPHER_SUITE_GM_SM4_GCM.equalsIgnoreCase(getCipherSuite());
    }
}
