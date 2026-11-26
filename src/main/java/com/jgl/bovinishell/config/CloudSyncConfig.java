package com.jgl.bovinishell.config;

import com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.utils.PasswordCrypto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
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
    private static final Logger log = LoggerFactory.getLogger(CloudSyncConfig.class);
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

    // 本机 Git 运行环境与原生 Git 仓库配置（参考 IDEA Git 集成架构）
    private String gitExecutablePath = "";
    private String gitAuthorName = "";
    private String gitAuthorEmail = "";
    private String gitRemoteUrl = "";
    private String gitLocalRepoDir = AppConstants.DEFAULT_GIT_LOCAL_REPO_DIR;
    private String gitCommitMessageTemplate = AppConstants.DEFAULT_GIT_COMMIT_MESSAGE_TEMPLATE;
    private boolean gitShowCommitDialog = true;
    private transient String pendingCommitMessage = "";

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
        c.gitExecutablePath = this.gitExecutablePath;
        c.gitAuthorName = this.gitAuthorName;
        c.gitAuthorEmail = this.gitAuthorEmail;
        c.gitRemoteUrl = this.gitRemoteUrl;
        c.gitLocalRepoDir = this.gitLocalRepoDir;
        c.gitCommitMessageTemplate = this.gitCommitMessageTemplate;
        c.gitShowCommitDialog = this.gitShowCommitDialog;
        c.pendingCommitMessage = this.pendingCommitMessage;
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
        } catch (Exception e) {
            log.trace("探测本地主机名异常，降级使用系统用户名: {}", e.getMessage());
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
     * 判断当前存储后端的关键连接凭据是否已填写完整（不依赖 enabled 开关状态）。
     *
     * @return true 若当前选择的存储后端必填连接凭据均已配置完成
     */
    public boolean hasValidBackendCredentials() {
        CloudSyncProviderType type = getProviderTypeEnum();
        if (type == null) {
            return false;
        }
        if (!type.isGitRepositoryMode() && getMasterPasswordPlain().isBlank()) {
            return false;
        }
        return switch (type) {
            case GITHUB_GIST, GITEE_GIST -> !getAccessTokenPlain().isBlank();
            case GITHUB_REPO, GITEE_REPO, GITLAB_REPO -> (!getAccessTokenPlain().isBlank() || !getEncryptedAccessToken().isBlank())
                    && (!getRawGitRemoteUrl().isBlank() || (!getRepoOwner().isBlank() && !getRepoName().isBlank()));
            case GIT_NATIVE -> !getRawGitRemoteUrl().isBlank();
            case WEBDAV -> !getWebDavUrl().isBlank() && !getWebDavUsername().isBlank();
            case LOCAL_FOLDER -> !getLocalSyncFolderPath().isBlank();
        };
    }

    /**
     * 判断当前云端同步是否已配置完成（允许打开左侧 Git Commit 与底部 Git Log 面板）。
     * <p>
     * 只要当前存储后端的关键连接参数（如 Token、远程仓库地址/所属者与仓库名、或主密码等）已配置完整，
     * 即判定为已配置状态，不再因用户未手动勾选顶部「启用」复选框而拦截已配置好的 Git 提交与版本历史面板。
     *
     * @return true 若各存储后端关键连接凭据均已配置
     */
    public boolean isConfigured() {
        return hasValidBackendCredentials();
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
        return PasswordCrypto.encryptMachineLocal(plain);
    }

    private static String decryptSafely(String stored) {
        if (stored == null || stored.isBlank()) {
            return "";
        }
        if (PasswordCrypto.isEncrypted(stored)) {
            return PasswordCrypto.tryDecrypt(stored).orElse("");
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

    /**
     * 仅用于内存临时快照比对：将含随机 GCM IV 的密文字段归一化为确定性比较值，避免未改动时误报脏状态。
     */
    public void normalizeSecretsForComparison() {
        this.encryptedAccessToken = "NORM:" + getAccessTokenPlain();
        this.encryptedMasterPassword = "NORM:" + getMasterPasswordPlain();
        this.encryptedWebDavPassword = "NORM:" + getWebDavPasswordPlain();
    }

    public String getGistId() {
        return gistId != null ? gistId.trim() : "";
    }

    public void setGistId(String gistId) {
        this.gistId = gistId != null ? gistId.trim() : "";
    }

    /**
     * 智能解析 Git 仓库所属者与仓库名。
     * 支持完整 URL（如 https://github.com/owner/repo.git、git@github.com:owner/repo.git）与简写（owner/repo）。
     *
     * @param raw 原始输入字符串
     * @return 长度为 2 的数组 [owner, repo]
     */
    public static String[] parseOwnerAndRepo(String raw) {
        if (raw == null || raw.isBlank()) {
            return new String[]{"", ""};
        }
        String s = raw.trim();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        if (s.endsWith(".git")) {
            s = s.substring(0, s.length() - 4);
        }
        if (s.contains("@") && s.contains(":")) {
            int colonIdx = s.indexOf(':');
            s = s.substring(colonIdx + 1);
        } else if (s.contains("://")) {
            int protoIdx = s.indexOf("://");
            s = s.substring(protoIdx + 3);
            int slashIdx = s.indexOf('/');
            if (slashIdx >= 0) {
                s = s.substring(slashIdx + 1);
            }
        }
        while (s.startsWith("/")) {
            s = s.substring(1);
        }
        // 剥离 GitLab / GitHub / Gitee Web URL 中的分支或文件后缀路径（如 /-/tree/main、/tree/dev、/blob/main/...）
        int dashIdx = s.indexOf("/-/");
        if (dashIdx >= 0) {
            s = s.substring(0, dashIdx);
        }
        int treeIdx = s.indexOf("/tree/");
        if (treeIdx >= 0) {
            s = s.substring(0, treeIdx);
        }
        int blobIdx = s.indexOf("/blob/");
        if (blobIdx >= 0) {
            s = s.substring(0, blobIdx);
        }
        if (s.endsWith(".git")) {
            s = s.substring(0, s.length() - 4);
        }
        String[] parts = s.split("/");
        if (parts.length == 2) {
            return new String[]{parts[0].trim(), parts[1].trim()};
        } else if (parts.length > 2) {
            // 兼容 GitLab 多级子组路径（如 group/subgroup/repo -> owner=group/subgroup, repo=repo）
            StringBuilder ownerBuilder = new StringBuilder();
            for (int i = 0; i < parts.length - 1; i++) {
                if (i > 0) {
                    ownerBuilder.append('/');
                }
                ownerBuilder.append(parts[i].trim());
            }
            return new String[]{ownerBuilder.toString(), parts[parts.length - 1].trim()};
        } else if (parts.length == 1 && !parts[0].isBlank()) {
            return new String[]{"", parts[0].trim()};
        }
        return new String[]{"", ""};
    }

    /**
     * 从 Git 仓库 Web URL 中尝试解析分支名称（例如: https://github.com/owner/repo/tree/dev）。
     *
     * @param raw 原始 Web URL
     * @return 分支名称，若未包含分支路径则返回空字符串
     */
    public static String parseBranchFromUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String s = raw.trim();
        int treeIdx = s.indexOf("/tree/");
        if (treeIdx >= 0) {
            String sub = s.substring(treeIdx + 6);
            int qIdx = sub.indexOf('?');
            if (qIdx >= 0) {
                sub = sub.substring(0, qIdx);
            }
            int hashIdx = sub.indexOf('#');
            if (hashIdx >= 0) {
                sub = sub.substring(0, hashIdx);
            }
            while (sub.endsWith("/")) {
                sub = sub.substring(0, sub.length() - 1);
            }
            return sub.trim();
        }
        return "";
    }

    public String getRepoOwner() {
        String owner = repoOwner != null ? repoOwner.trim() : "";
        String repo = repoName != null ? repoName.trim() : "";
        if (!owner.isBlank()) {
            // 仅当 owner 本身是完整 URL（HTTPS / SSH）时才拆分，保留 GitLab 多级子组路径（如 infra/ops）不被截断
            if (owner.contains("://") || owner.contains("@")) {
                String[] parts = parseOwnerAndRepo(owner);
                if (!parts[0].isBlank()) {
                    return parts[0];
                }
            }
            return owner;
        }
        if (!repo.isBlank()) {
            String[] parts = parseOwnerAndRepo(repo);
            if (!parts[0].isBlank()) {
                return parts[0];
            }
        }
        if (gitRemoteUrl != null && !gitRemoteUrl.isBlank()) {
            String[] parts = parseOwnerAndRepo(gitRemoteUrl);
            if (!parts[0].isBlank()) {
                return parts[0];
            }
        }
        return "";
    }

    public void setRepoOwner(String repoOwner) {
        String clean = repoOwner != null ? repoOwner.trim() : "";
        if (clean.contains("://") || clean.contains("@")) {
            String[] parts = parseOwnerAndRepo(clean);
            if (!parts[0].isBlank()) {
                this.repoOwner = parts[0];
                if (!parts[1].isBlank() && (this.repoName == null || this.repoName.isBlank())) {
                    this.repoName = parts[1];
                }
                return;
            }
        }
        this.repoOwner = clean;
    }

    public String getRepoName() {
        String repo = repoName != null ? repoName.trim() : "";
        String[] parts = parseOwnerAndRepo(repo);
        if (!parts[1].isBlank()) {
            return parts[1];
        }
        if (gitRemoteUrl != null && !gitRemoteUrl.isBlank()) {
            String[] urlParts = parseOwnerAndRepo(gitRemoteUrl);
            if (!urlParts[1].isBlank()) {
                return urlParts[1];
            }
        }
        return repo;
    }

    public void setRepoName(String repoName) {
        String clean = repoName != null ? repoName.trim() : "";
        String[] parts = parseOwnerAndRepo(clean);
        if (!parts[0].isBlank() && (this.repoOwner == null || this.repoOwner.isBlank())) {
            this.repoOwner = parts[0];
        }
        if (!parts[1].isBlank()) {
            this.repoName = parts[1];
        } else {
            this.repoName = clean;
        }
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

    // ==================== 本机 Git 运行环境与提交配置 ====================

    /**
     * 解析本次提交的有效 Commit Message。
     * 若设置了单次临时消息（如来自 IDEA 风格 Commit 对话框），则消费并重置；
     * 否则根据模板替换 {rev}、{deviceName} 与 {date} 变量。
     *
     * @param rev 目标版本号
     * @return 格式化后的 Commit Message 字符串
     */
    public String resolveCommitMessage(long rev) {
        if (pendingCommitMessage != null && !pendingCommitMessage.isBlank()) {
            String msg = pendingCommitMessage.trim();
            pendingCommitMessage = "";
            return msg;
        }
        String template = (gitCommitMessageTemplate != null && !gitCommitMessageTemplate.isBlank())
                ? gitCommitMessageTemplate
                : AppConstants.DEFAULT_GIT_COMMIT_MESSAGE_TEMPLATE;
        String nowStr = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        return template
                .replace("{rev}", String.valueOf(rev))
                .replace("{deviceName}", getDeviceName())
                .replace("{date}", nowStr);
    }

    public String getGitExecutablePath() {
        return gitExecutablePath != null ? gitExecutablePath.trim() : "";
    }

    public void setGitExecutablePath(String gitExecutablePath) {
        this.gitExecutablePath = gitExecutablePath != null ? gitExecutablePath.trim() : "";
    }

    public String getGitAuthorName() {
        return gitAuthorName != null ? gitAuthorName.trim() : "";
    }

    public void setGitAuthorName(String gitAuthorName) {
        this.gitAuthorName = gitAuthorName != null ? gitAuthorName.trim() : "";
    }

    public String getGitAuthorEmail() {
        return gitAuthorEmail != null ? gitAuthorEmail.trim() : "";
    }

    public void setGitAuthorEmail(String gitAuthorEmail) {
        this.gitAuthorEmail = gitAuthorEmail != null ? gitAuthorEmail.trim() : "";
    }

    public String getGitRemoteUrl() {
        if (gitRemoteUrl != null && !gitRemoteUrl.isBlank()) {
            return gitRemoteUrl.trim();
        }
        return getEffectiveGitRemoteUrl();
    }

    /**
     * 获取用户在配置中显式填写的原始 Git Remote URL。
     */
    public String getRawGitRemoteUrl() {
        return gitRemoteUrl != null ? gitRemoteUrl.trim() : "";
    }

    /**
     * 智能解析并推导当前配置下实际生效的 Git 远端仓库 URL（兼容通用 Git 与 GitHub/Gitee/GitLab 仓库）。
     */
    public String getEffectiveGitRemoteUrl() {
        if (gitRemoteUrl != null && !gitRemoteUrl.isBlank()) {
            return gitRemoteUrl.trim();
        }
        if (repoOwner != null && !repoOwner.isBlank() && repoName != null && !repoName.isBlank()) {
            String p = providerType != null ? providerType.toLowerCase(Locale.ROOT) : "";
            String host = p.contains("gitee") ? "gitee.com"
                    : (p.contains("gitlab") ? "gitlab.com" : "github.com");
            return "https://" + host + "/" + repoOwner.trim() + "/" + repoName.trim() + ".git";
        }
        return "";
    }

    public void setGitRemoteUrl(String gitRemoteUrl) {
        this.gitRemoteUrl = gitRemoteUrl != null ? gitRemoteUrl.trim() : "";
        if (!this.gitRemoteUrl.isBlank()) {
            String[] parts = parseOwnerAndRepo(this.gitRemoteUrl);
            if (!parts[0].isBlank() && (this.repoOwner == null || this.repoOwner.isBlank())) {
                this.repoOwner = parts[0];
            }
            if (!parts[1].isBlank() && (this.repoName == null || this.repoName.isBlank())) {
                this.repoName = parts[1];
            }
            String branch = parseBranchFromUrl(this.gitRemoteUrl);
            if (!branch.isBlank() && (this.repoBranch == null || this.repoBranch.isBlank()
                    || this.repoBranch.equals(AppConstants.DEFAULT_CLOUD_SYNC_BRANCH))) {
                this.repoBranch = branch;
            }
        }
    }

    public String getGitLocalRepoDir() {
        if (gitLocalRepoDir == null || gitLocalRepoDir.isBlank() || isObsoleteGitVaultPath(gitLocalRepoDir)) {
            return AppConstants.DEFAULT_GIT_LOCAL_REPO_DIR;
        }
        return gitLocalRepoDir.trim();
    }

    public void setGitLocalRepoDir(String gitLocalRepoDir) {
        if (gitLocalRepoDir == null || gitLocalRepoDir.isBlank() || isObsoleteGitVaultPath(gitLocalRepoDir)) {
            this.gitLocalRepoDir = AppConstants.DEFAULT_GIT_LOCAL_REPO_DIR;
            return;
        }
        this.gitLocalRepoDir = gitLocalRepoDir.trim();
    }

    /**
     * 判断指定路径是否属于旧版生成的冗余 git-vault 子目录。
     */
    public static boolean isObsoleteGitVaultPath(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        String normalized = path.replace('\\', '/').trim();
        String defaultNorm = (AppConstants.APP_DATA_DIR + "/git-vault").replace('\\', '/');
        return normalized.equals(defaultNorm)
                || normalized.endsWith("/BoviniShell/git-vault")
                || normalized.endsWith("/.bovinishell/git-vault")
                || normalized.equals("git-vault");
    }

    public String getGitCommitMessageTemplate() {
        if (gitCommitMessageTemplate == null || gitCommitMessageTemplate.isBlank()) {
            return AppConstants.DEFAULT_GIT_COMMIT_MESSAGE_TEMPLATE;
        }
        return gitCommitMessageTemplate.trim();
    }

    public void setGitCommitMessageTemplate(String gitCommitMessageTemplate) {
        this.gitCommitMessageTemplate = (gitCommitMessageTemplate != null && !gitCommitMessageTemplate.isBlank())
                ? gitCommitMessageTemplate.trim()
                : AppConstants.DEFAULT_GIT_COMMIT_MESSAGE_TEMPLATE;
    }

    public boolean isGitShowCommitDialog() {
        return gitShowCommitDialog;
    }

    public void setGitShowCommitDialog(boolean gitShowCommitDialog) {
        this.gitShowCommitDialog = gitShowCommitDialog;
    }

    public String getPendingCommitMessage() {
        return pendingCommitMessage != null ? pendingCommitMessage : "";
    }

    public void setPendingCommitMessage(String pendingCommitMessage) {
        this.pendingCommitMessage = pendingCommitMessage != null ? pendingCommitMessage.trim() : "";
    }
}
