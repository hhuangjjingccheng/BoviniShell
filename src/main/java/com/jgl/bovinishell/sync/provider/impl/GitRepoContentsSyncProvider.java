package com.jgl.bovinishell.sync.provider.impl;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.sync.model.RepoMetadata;
import com.jgl.bovinishell.sync.model.SyncVaultEnvelope;
import com.jgl.bovinishell.sync.provider.CloudSyncProvider;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * 基于 GitHub / Gitee / GitLab 私有 Git 仓库 REST API 的无服务器云同步实现。
 * <p>
 * 无需用户本机安装 {@code git} 命令行或引入重量级 {@code JGit} 依赖，
 * 直接通过 HTTPS REST API 与乐观锁（GitHub/Gitee 文件 {@code sha}、GitLab {@code last_commit_id}）
 * 完成原子版本提交与历史留痕；GitLab 模式同时兼容 gitlab.com 与自建私有实例。
 */
@Singleton
public class GitRepoContentsSyncProvider implements CloudSyncProvider {
    private static final Logger log = LoggerFactory.getLogger(GitRepoContentsSyncProvider.class);
    private static final String GITHUB_API_BASE = "https://api.github.com";
    private static final String GITEE_API_BASE = "https://gitee.com/api/v5";
    private static final String GITLAB_API_BASE = "https://gitlab.com/api/v4";

    private final HttpClient httpClient;
    private final Gson gson = new Gson();

    /**
     * 构造默认私有 Git 仓库云同步提供者。
     */
    public GitRepoContentsSyncProvider() {
        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(AppConstants.CLOUD_SYNC_HTTP_TIMEOUT_SECONDS))
                .executor(AppExecutors.virtualExecutor())
                .build();
    }

    @Override
    public Set<CloudSyncProviderType> getSupportedTypes() {
        return EnumSet.of(
                CloudSyncProviderType.GITHUB_REPO,
                CloudSyncProviderType.GITEE_REPO,
                CloudSyncProviderType.GITLAB_REPO
        );
    }

    @Override
    public void testConnection(CloudSyncConfig config) {
        validateRepoConfig(config);
        String token = config.getAccessTokenPlain().trim();
        CloudSyncProviderType providerType = config.getProviderTypeEnum();
        String repoUrl = buildProjectMetaUrl(config, providerType);

        HttpRequest req = baseRequest(repoUrl, token, providerType).GET().build();
        HttpResponse<String> resp = sendRequest(req);
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            handleHttpError("私有仓库访问校验", resp, providerType);
        }
    }

    /**
     * 根据配置中的远程仓库信息与访问令牌，向 GitHub / Gitee / GitLab API 拉取仓库的真实所属者、仓库名称及默认分支。
     *
     * @param config 云同步配置（需包含有效的 repoOwner/repoName 或 gitRemoteUrl，以及可选的 PAT 访问令牌）
     * @return 远端仓库元信息
     */
    public RepoMetadata fetchRepoMetadata(CloudSyncConfig config) {
        if (config == null) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR, "云同步配置不能为空");
        }
        String owner = config.getRepoOwner();
        String repo = config.getRepoName();
        if (owner.isBlank() || repo.isBlank()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_REPO_INCOMPLETE));
        }

        String token = config.getAccessTokenPlain().trim();
        CloudSyncProviderType providerType = config.getProviderTypeEnum();
        String repoUrl = buildProjectMetaUrl(config, providerType);

        HttpRequest req = baseRequest(repoUrl, token, providerType).GET().build();
        HttpResponse<String> resp = sendRequest(req);
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            handleHttpError("拉取仓库元信息", resp, providerType);
        }

        JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
        String resolvedOwner = owner;
        String resolvedRepo = repo;
        String htmlUrl = "";
        boolean isPrivate = false;

        if (providerType == CloudSyncProviderType.GITLAB_REPO) {
            if (obj.has("namespace") && obj.get("namespace").isJsonObject()) {
                JsonObject nsObj = obj.getAsJsonObject("namespace");
                if (nsObj.has("full_path") && !nsObj.get("full_path").isJsonNull()
                        && !nsObj.get("full_path").getAsString().isBlank()) {
                    resolvedOwner = nsObj.get("full_path").getAsString().trim();
                } else if (nsObj.has("path") && !nsObj.get("path").isJsonNull()
                        && !nsObj.get("path").getAsString().isBlank()) {
                    resolvedOwner = nsObj.get("path").getAsString().trim();
                }
            }
            if (obj.has("path") && !obj.get("path").isJsonNull() && !obj.get("path").getAsString().isBlank()) {
                resolvedRepo = obj.get("path").getAsString().trim();
            } else if (obj.has("name") && !obj.get("name").isJsonNull() && !obj.get("name").getAsString().isBlank()) {
                resolvedRepo = obj.get("name").getAsString().trim();
            }
            htmlUrl = obj.has("web_url") && !obj.get("web_url").isJsonNull() ? obj.get("web_url").getAsString() : "";
            String visibility = obj.has("visibility") && !obj.get("visibility").isJsonNull()
                    ? obj.get("visibility").getAsString() : "private";
            isPrivate = !"public".equalsIgnoreCase(visibility);
        } else {
            if (obj.has("owner") && obj.get("owner").isJsonObject()) {
                JsonObject ownerObj = obj.getAsJsonObject("owner");
                if (ownerObj.has("login") && !ownerObj.get("login").getAsString().isBlank()) {
                    resolvedOwner = ownerObj.get("login").getAsString().trim();
                }
            }
            if (obj.has("name") && !obj.get("name").getAsString().isBlank()) {
                resolvedRepo = obj.get("name").getAsString().trim();
            }
            htmlUrl = obj.has("html_url") && !obj.get("html_url").isJsonNull() ? obj.get("html_url").getAsString() : "";
            isPrivate = obj.has("private") && !obj.get("private").isJsonNull() && obj.get("private").getAsBoolean();
        }

        String defaultBranch = AppConstants.DEFAULT_CLOUD_SYNC_BRANCH;
        if (obj.has("default_branch") && !obj.get("default_branch").isJsonNull()
                && !obj.get("default_branch").getAsString().isBlank()) {
            defaultBranch = obj.get("default_branch").getAsString().trim();
        }
        String description = obj.has("description") && !obj.get("description").isJsonNull()
                ? obj.get("description").getAsString() : "";

        return new RepoMetadata(resolvedOwner, resolvedRepo, defaultBranch, htmlUrl, isPrivate, description);
    }

    @Override
    public Optional<RemoteVaultRecord> fetchRemoteVault(CloudSyncConfig config) {
        validateRepoConfig(config);
        String token = config.getAccessTokenPlain().trim();
        CloudSyncProviderType providerType = config.getProviderTypeEnum();
        String url = buildContentsUrl(config, providerType) + "?ref=" + encodeSegment(config.getRepoBranch());

        HttpRequest req = baseRequest(url, token, providerType).GET().build();
        HttpResponse<String> resp = sendRequest(req);
        if (resp.statusCode() == 404) {
            return Optional.empty();
        }
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            handleHttpError("拉取仓库同步文件", resp, providerType);
        }

        JsonElement parsed = JsonParser.parseString(resp.body());
        if (parsed.isJsonArray() && parsed.getAsJsonArray().isEmpty()) {
            // Gitee Contents API 对不存在的文件可能返回 HTTP 200 与空数组 []
            return Optional.empty();
        }
        if (!parsed.isJsonObject()) {
            return Optional.empty();
        }

        JsonObject obj = parsed.getAsJsonObject();
        if (!obj.has("content") || obj.get("content").isJsonNull()) {
            return Optional.empty();
        }
        String encodedContent = obj.get("content").getAsString();
        if (encodedContent.isBlank()) {
            return Optional.empty();
        }

        byte[] decodedBytes = Base64.getMimeDecoder().decode(encodedContent);
        String rawVaultJson = new String(decodedBytes, StandardCharsets.UTF_8);
        SyncVaultEnvelope envelope = gson.fromJson(rawVaultJson, SyncVaultEnvelope.class);
        if (envelope == null || envelope.getPayload() == null) {
            return Optional.empty();
        }

        String versionToken = "";
        if (providerType == CloudSyncProviderType.GITLAB_REPO) {
            if (obj.has("last_commit_id") && !obj.get("last_commit_id").isJsonNull()) {
                versionToken = obj.get("last_commit_id").getAsString();
            } else if (obj.has("blob_id") && !obj.get("blob_id").isJsonNull()) {
                versionToken = obj.get("blob_id").getAsString();
            }
        } else if (obj.has("sha") && !obj.get("sha").isJsonNull()) {
            versionToken = obj.get("sha").getAsString();
        }
        return Optional.of(new RemoteVaultRecord(envelope, rawVaultJson, versionToken, config.getRepoFilePath()));
    }

    @Override
    public RemoteUploadResult uploadRemoteVault(CloudSyncConfig config, String envelopeJson, String expectedVersionToken) {
        validateRepoConfig(config);
        String token = config.getAccessTokenPlain().trim();
        CloudSyncProviderType providerType = config.getProviderTypeEnum();
        boolean isGitee = providerType == CloudSyncProviderType.GITEE_REPO;
        boolean isGitLab = providerType == CloudSyncProviderType.GITLAB_REPO;

        String effectiveSha = expectedVersionToken != null ? expectedVersionToken.trim() : "";
        if (effectiveSha.isEmpty()) {
            // 若调用方未提供前置版本令牌，主动探测一次以判断是新建文件还是更新已有文件
            Optional<RemoteVaultRecord> existing = fetchRemoteVault(config);
            if (existing.isPresent()) {
                effectiveSha = existing.get().versionToken();
            }
        }

        SyncVaultEnvelope parsedEnv = gson.fromJson(envelopeJson, SyncVaultEnvelope.class);
        long rev = parsedEnv != null ? parsedEnv.getRevision() : 1L;
        String commitMessage = config.resolveCommitMessage(rev);
        String base64Content = Base64.getEncoder().encodeToString(envelopeJson.getBytes(StandardCharsets.UTF_8));

        JsonObject body = new JsonObject();
        if (isGitLab) {
            body.addProperty("branch", config.getRepoBranch());
            body.addProperty("commit_message", commitMessage);
            body.addProperty("content", base64Content);
            body.addProperty("encoding", "base64");
            if (!effectiveSha.isEmpty()) {
                body.addProperty("last_commit_id", effectiveSha);
            }
            if (!config.getGitAuthorName().isBlank()) {
                body.addProperty("author_name", config.getGitAuthorName());
            }
            if (!config.getGitAuthorEmail().isBlank()) {
                body.addProperty("author_email", config.getGitAuthorEmail());
            }
        } else {
            body.addProperty("message", commitMessage);
            body.addProperty("content", base64Content);
            body.addProperty("branch", config.getRepoBranch());
            if (!effectiveSha.isEmpty()) {
                body.addProperty("sha", effectiveSha);
            }
            if (!config.getGitAuthorName().isBlank() && !config.getGitAuthorEmail().isBlank()) {
                JsonObject committer = new JsonObject();
                committer.addProperty("name", config.getGitAuthorName());
                committer.addProperty("email", config.getGitAuthorEmail());
                body.add("committer", committer);
            }
        }
        String requestJson = gson.toJson(body);

        // GitHub Contents API 新建与更新统一使用 PUT；Gitee / GitLab 新建使用 POST，更新使用 PUT
        String httpMethod = ((isGitee || isGitLab) && effectiveSha.isEmpty()) ? "POST" : "PUT";
        HttpRequest req = baseRequest(buildContentsUrl(config, providerType), token, providerType)
                .header("Content-Type", "application/json; charset=utf-8")
                .method(httpMethod, HttpRequest.BodyPublishers.ofString(requestJson, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> resp = sendRequest(req);
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            handleHttpError("提交加密保险箱至 Git 仓库", resp, providerType);
        }

        String newSha = "";
        try {
            JsonObject respObj = JsonParser.parseString(resp.body()).getAsJsonObject();
            if (isGitLab) {
                if (respObj.has("last_commit_id") && !respObj.get("last_commit_id").isJsonNull()) {
                    newSha = respObj.get("last_commit_id").getAsString();
                } else if (respObj.has("commit_id") && !respObj.get("commit_id").isJsonNull()) {
                    newSha = respObj.get("commit_id").getAsString();
                } else if (respObj.has("blob_id") && !respObj.get("blob_id").isJsonNull()) {
                    newSha = respObj.get("blob_id").getAsString();
                } else {
                    newSha = resp.headers().firstValue("X-Gitlab-Last-Commit-Id")
                            .or(() -> resp.headers().firstValue("X-Gitlab-Blob-Id"))
                            .orElse("gitlab-rev-" + rev);
                }
            } else if (respObj.has("content") && respObj.get("content").isJsonObject()) {
                JsonObject contentObj = respObj.getAsJsonObject("content");
                if (contentObj.has("sha") && !contentObj.get("sha").isJsonNull()) {
                    newSha = contentObj.get("sha").getAsString();
                }
            }
        } catch (Exception e) {
            log.trace("解析上传响应中的版本令牌异常: {}", e.getMessage());
        }
        return new RemoteUploadResult(newSha, config.getRepoFilePath());
    }

    private static void validateRepoConfig(CloudSyncConfig config) {
        if (config == null || config.getAccessTokenPlain().isBlank()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_TOKEN_EMPTY));
        }
        if (config.getRepoOwner().isBlank() || config.getRepoName().isBlank()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_REPO_INCOMPLETE));
        }
    }

    private static String buildProjectMetaUrl(CloudSyncConfig config, CloudSyncProviderType providerType) {
        if (providerType == CloudSyncProviderType.GITLAB_REPO) {
            return resolveBaseUrl(config) + "/projects/" + encodeGitLabProjectId(config);
        }
        return resolveBaseUrl(config) + "/repos/"
                + encodeSegment(config.getRepoOwner()) + "/" + encodeSegment(config.getRepoName());
    }

    private static String buildContentsUrl(CloudSyncConfig config, CloudSyncProviderType providerType) {
        String rawPath = config.getRepoFilePath();
        while (rawPath.startsWith("/")) {
            rawPath = rawPath.substring(1);
        }
        if (providerType == CloudSyncProviderType.GITLAB_REPO) {
            return resolveBaseUrl(config) + "/projects/"
                    + encodeGitLabProjectId(config)
                    + "/repository/files/"
                    + encodeSegment(rawPath);
        }
        String[] segments = rawPath.split("/");
        StringBuilder encodedPath = new StringBuilder();
        for (int i = 0; i < segments.length; i++) {
            if (i > 0) {
                encodedPath.append('/');
            }
            encodedPath.append(encodeSegment(segments[i]));
        }
        return resolveBaseUrl(config) + "/repos/"
                + encodeSegment(config.getRepoOwner()) + "/"
                + encodeSegment(config.getRepoName()) + "/contents/"
                + encodedPath;
    }

    private static String encodeGitLabProjectId(CloudSyncConfig config) {
        String owner = config.getRepoOwner().trim();
        while (owner.startsWith("/")) {
            owner = owner.substring(1);
        }
        while (owner.endsWith("/")) {
            owner = owner.substring(0, owner.length() - 1);
        }
        String repo = config.getRepoName().trim();
        while (repo.startsWith("/")) {
            repo = repo.substring(1);
        }
        return encodeSegment(owner + "/" + repo);
    }

    public static String resolveBaseUrl(CloudSyncConfig config) {
        if (!config.getCustomApiBaseUrl().isBlank()) {
            String clean = config.getCustomApiBaseUrl().trim();
            while (clean.endsWith("/")) {
                clean = clean.substring(0, clean.length() - 1);
            }
            return clean;
        }
        CloudSyncProviderType type = config.getProviderTypeEnum();
        if (type == CloudSyncProviderType.GITEE_REPO) {
            return GITEE_API_BASE;
        }
        if (type == CloudSyncProviderType.GITLAB_REPO) {
            String derived = deriveGitLabApiBaseFromRemoteUrl(config.getRawGitRemoteUrl());
            return !derived.isEmpty() ? derived : GITLAB_API_BASE;
        }
        return GITHUB_API_BASE;
    }

    /**
     * 支持自建 GitLab 实例：从完整远端仓库地址（HTTPS 或 SSH）自动推导 {@code <origin>/api/v4} 接口基地址。
     */
    private static String deriveGitLabApiBaseFromRemoteUrl(String remoteUrl) {
        if (remoteUrl == null || remoteUrl.isBlank()) {
            return "";
        }
        String trimmed = remoteUrl.trim();
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            try {
                URI uri = URI.create(trimmed);
                if (uri.getScheme() != null && uri.getHost() != null && !uri.getHost().isBlank()) {
                    int port = uri.getPort();
                    String authority = port > 0 ? uri.getHost() + ":" + port : uri.getHost();
                    return uri.getScheme() + "://" + authority + "/api/v4";
                }
            } catch (Exception ignored) {
                return "";
            }
        } else if (trimmed.contains("@") && trimmed.contains(":")) {
            int atIdx = trimmed.indexOf('@');
            int colonIdx = trimmed.indexOf(':', atIdx + 1);
            if (colonIdx > atIdx + 1) {
                String host = trimmed.substring(atIdx + 1, colonIdx).trim();
                if (!host.isBlank()) {
                    return "https://" + host + "/api/v4";
                }
            }
        }
        return "";
    }

    private static HttpRequest.Builder baseRequest(String url, String token, CloudSyncProviderType providerType) {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(AppConstants.CLOUD_SYNC_HTTP_TIMEOUT_SECONDS))
                .header("User-Agent", "BoviniShell/" + AppConstants.APP_VERSION);
        if (providerType == CloudSyncProviderType.GITEE_REPO) {
            if (token != null && !token.isBlank()) {
                builder.header("Authorization", "token " + token);
            }
            builder.header("Accept", "application/json");
        } else if (providerType == CloudSyncProviderType.GITLAB_REPO) {
            if (token != null && !token.isBlank()) {
                builder.header("PRIVATE-TOKEN", token);
            }
            builder.header("Accept", "application/json");
        } else {
            if (token != null && !token.isBlank()) {
                builder.header("Authorization", "Bearer " + token);
            }
            builder.header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28");
        }
        return builder;
    }

    private HttpResponse<String> sendRequest(HttpRequest request) {
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR, "Git 仓库 API 网络请求异常: " + e.getMessage(), e);
        }
    }

    private static String encodeSegment(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static void handleHttpError(String action, HttpResponse<String> resp, CloudSyncProviderType providerType) {
        int code = resp.statusCode();
        String body = resp.body() != null ? resp.body() : "";
        if (code == 401) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    action + "失败 (HTTP 401)：访问令牌 (Token) 无效或已过期，请核对后重试。");
        }
        if (code == 403) {
            if (providerType == CloudSyncProviderType.GITLAB_REPO) {
                throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                        action + "失败 (HTTP 403)：GitLab 访问令牌权限不足，请确认已勾选「api」或「write_repository」权限。\n" + abbreviate(body));
            }
            if (body.contains("Resource not accessible by personal access token")) {
                throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                        action + "失败 (HTTP 403)：GitHub Fine-grained Token 缺少「Contents」读写权限！\n\n"
                                + "【修复步骤】\n"
                                + "1. 登录 GitHub 进入 Settings -> Developer Settings -> Personal access tokens -> Fine-grained tokens；\n"
                                + "2. 点击当前 Token 进入编辑页面；\n"
                                + "3. 展开「Repository permissions」，找到「Contents」权限项；\n"
                                + "4. 将 Access 从「Read-only」修改为「Read and write」并保存；\n"
                                + "5. 或改用 GitHub「Tokens (classic)」，勾选「repo」完整读写权限。");
            }
            if (body.contains("rate limit")) {
                throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                        action + "失败 (HTTP 403)：GitHub API 请求频率达到上限，请稍后重试。");
            }
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    action + "失败 (HTTP 403)：权限不足被拒绝，请确认 Token 拥有该仓库的读写权限。\n" + abbreviate(body));
        }
        if (code == 404) {
            if (providerType == CloudSyncProviderType.GITLAB_REPO) {
                throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                        action + "失败 (HTTP 404)：未找到该 GitLab 仓库或文件，请检查「仓库所属者（含分组路径）」与「仓库名称」是否正确，以及 Token 是否拥有访问权限。");
            }
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    action + "失败 (HTTP 404)：未找到该 Git 仓库或文件，请检查「仓库所属者」与「仓库名称」是否正确，以及 Token 是否已被授权访问该私有仓库。");
        }
        throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                action + "失败 (HTTP " + code + "): " + abbreviate(body));
    }

    private static String abbreviate(String body) {
        if (body == null) {
            return "";
        }
        String trimmed = body.trim();
        return trimmed.length() > 180 ? trimmed.substring(0, 180) + "..." : trimmed;
    }
}
