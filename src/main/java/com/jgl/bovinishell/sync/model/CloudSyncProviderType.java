package com.jgl.bovinishell.sync.model;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

/**
 * 无服务器云端同步存储后端类型枚举。
 */
public enum CloudSyncProviderType {
    /**
     * GitHub 私有代码片段 (Secret Gist)
     */
    GITHUB_GIST(I18nKeys.CLOUD_SYNC_PROVIDER_GITHUB_GIST),
    /**
     * Gitee 私有代码片段 (Gitee Gist)
     */
    GITEE_GIST(I18nKeys.CLOUD_SYNC_PROVIDER_GITEE_GIST),
    /**
     * GitHub 私有 Git 仓库 (Contents REST API)
     */
    GITHUB_REPO(I18nKeys.CLOUD_SYNC_PROVIDER_GITHUB_REPO),
    /**
     * Gitee 私有 Git 仓库 (Contents REST API)
     */
    GITEE_REPO(I18nKeys.CLOUD_SYNC_PROVIDER_GITEE_REPO),
    /**
     * GitLab 私有 Git 仓库 (Repository Files REST API v4，支持 gitlab.com 与自建实例)
     */
    GITLAB_REPO(I18nKeys.CLOUD_SYNC_PROVIDER_GITLAB_REPO),
    /**
     * 通用 Git 仓库 (本机 Git 引擎 / 支持 SSH / 任意远端)
     */
    GIT_NATIVE(I18nKeys.CLOUD_SYNC_PROVIDER_GIT_NATIVE),
    /**
     * 标准 WebDAV 存储（坚果云 / Nextcloud / 群晖 / Alist）
     */
    WEBDAV(I18nKeys.CLOUD_SYNC_PROVIDER_WEBDAV),
    /**
     * 本地挂载云盘目录（iCloud Drive / OneDrive / Dropbox）
     */
    LOCAL_FOLDER(I18nKeys.CLOUD_SYNC_PROVIDER_LOCAL_FOLDER);

    private final String labelKey;

    CloudSyncProviderType(String labelKey) {
        this.labelKey = labelKey;
    }

    /**
     * 获取当前后端类型的国际化键名。
     *
     * @return 国际化键名
     */
    public String getLabelKey() {
        return labelKey;
    }

    /**
     * 获取当前语言环境下的展示名称。
     *
     * @return 本地化展示名称
     */
    public String getDisplayName() {
        return I18nUtils.getString(labelKey);
    }

    /**
     * 判断当前存储后端是否为 Git 仓库模式（GitHub 私有 Git 仓库、Gitee 私有 Git 仓库或通用本机 Git 仓库）。
     * <p>
     * 在 Git 仓库模式下，各模块数据已采用内置字段级凭据加密（{@code PasswordCrypto}）保护，
     * 无需用户手动填写额外的「同步主密码」。
     *
     * @return 若为 Git 仓库模式返回 true
     */
    public boolean isGitRepositoryMode() {
        return this == GITHUB_REPO || this == GITEE_REPO || this == GITLAB_REPO || this == GIT_NATIVE;
    }

    /**
     * 根据标识字符串安全解析后端类型枚举，无法匹配时默认返回 GIT_NATIVE。
     *
     * @param code 类型标识字符串
     * @return 对应的 CloudSyncProviderType 枚举值
     */
    public static CloudSyncProviderType fromCode(String code) {
        if (code == null || code.isBlank()) {
            return GIT_NATIVE;
        }
        String normalized = code.trim().toUpperCase();
        for (CloudSyncProviderType type : values()) {
            if (type.name().equals(normalized)) {
                return type;
            }
        }
        return GIT_NATIVE;
    }

    @Override
    public String toString() {
        return getDisplayName();
    }
}
