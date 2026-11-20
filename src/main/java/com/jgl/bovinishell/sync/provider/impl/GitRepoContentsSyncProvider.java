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
 * 基于 GitHub / Gitee 私有 Git 仓库 Contents REST API 的无服务器云同步实现。
 * <p>
 * 无需用户本机安装 {@code git} 命令行或引入重量级 {@code JGit} 依赖，
 * 直接通过 HTTPS REST API 与文件 {@code sha} 乐观锁完成原子版本提交与历史留痕。
 */
@Singleton
public class GitRepoContentsSyncProvider implements CloudSyncProvider {
    private static final Logger log = LoggerFactory.getLogger(GitRepoContentsSyncProvider.class);
    private static final String GITHUB_API_BASE = "https://api.github.com";
    private static final String GITEE_API_BASE = "https://gitee.com/api/v5";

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
        return EnumSet.of(CloudSyncProviderType.GITHUB_REPO, CloudSyncProviderType.GITEE_REPO);
    }

    @Override
    public void testConnection(CloudSyncConfig config) {
        validateRepoConfig(config);
        String token = config.getAccessTokenPlain().trim();
        boolean isGitee = config.getProviderTypeEnum() == CloudSyncProviderType.GITEE_REPO;
        String repoUrl = resolveBaseUrl(config) + "/repos/"
                + encodeSegment(config.getRepoOwner()) + "/" + encodeSegment(config.getRepoName());

        HttpRequest req = baseRequest(repoUrl, token, isGitee).GET().build();
        HttpResponse<String> resp = sendRequest(req);
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            handleHttpError("私有仓库访问校验", resp, isGitee);
        }
    }

    /**
     * 根据配置中的远程仓库信息与访问令牌，向 GitHub 或 Gitee API 拉取仓库的真实所属者、仓库名称及默认分支。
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
        boolean isGitee = config.getProviderTypeEnum() == CloudSyncProviderType.GITEE_REPO;
        String repoUrl = resolveBaseUrl(config) + "/repos/"
                + encodeSegment(owner) + "/" + encodeSegment(repo);

        HttpRequest req = baseRequest(repoUrl, token, isGitee).GET().build();
        HttpResponse<String> resp = sendRequest(req);
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            handleHttpError("拉取仓库元信息", resp, isGitee);
        }

        JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
        String resolvedOwner = owner;
        if (obj.has("owner") && obj.get("owner").isJsonObject()) {
            JsonObject ownerObj = obj.getAsJsonObject("owner");
            if (ownerObj.has("login") && !ownerObj.get("login").getAsString().isBlank()) {
                resolvedOwner = ownerObj.get("login").getAsString().trim();
            }
        }
        String resolvedRepo = repo;
        if (obj.has("name") && !obj.get("name").getAsString().isBlank()) {
            resolvedRepo = obj.get("name").getAsString().trim();
        }
        String defaultBranch = AppConstants.DEFAULT_CLOUD_SYNC_BRANCH;
        if (obj.has("default_branch") && !obj.get("default_branch").getAsString().isBlank()) {
            defaultBranch = obj.get("default_branch").getAsString().trim();
        }
        String htmlUrl = obj.has("html_url") ? obj.get("html_url").getAsString() : "";
        boolean isPrivate = obj.has("private") && obj.get("private").getAsBoolean();
        String description = obj.has("description") && !obj.get("description").isJsonNull()
                ? obj.get("description").getAsString() : "";

        return new RepoMetadata(resolvedOwner, resolvedRepo, defaultBranch, htmlUrl, isPrivate, description);
    }

    @Override
    public Optional<RemoteVaultRecord> fetchRemoteVault(CloudSyncConfig config) {
        validateRepoConfig(config);
        String token = config.getAccessTokenPlain().trim();
        boolean isGitee = config.getProviderTypeEnum() == CloudSyncProviderType.GITEE_REPO;
        String url = buildContentsUrl(config) + "?ref=" + encodeSegment(config.getRepoBranch());

        HttpRequest req = baseRequest(url, token, isGitee).GET().build();
        HttpResponse<String> resp = sendRequest(req);
        if (resp.statusCode() == 404) {
            return Optional.empty();
        }
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            handleHttpError("拉取仓库同步文件", resp, isGitee);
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

        String blobSha = obj.has("sha") && !obj.get("sha").isJsonNull() ? obj.get("sha").getAsString() : "";
        return Optional.of(new RemoteVaultRecord(envelope, rawVaultJson, blobSha, config.getRepoFilePath()));
    }

    @Override
    public RemoteUploadResult uploadRemoteVault(CloudSyncConfig config, String envelopeJson, String expectedVersionToken) {
        validateRepoConfig(config);
        String token = config.getAccessTokenPlain().trim();
        boolean isGitee = config.getProviderTypeEnum() == CloudSyncProviderType.GITEE_REPO;

        String effectiveSha = expectedVersionToken != null ? expectedVersionToken.trim() : "";
        if (effectiveSha.isEmpty()) {
            // 若调用方未提供前置 SHA，主动探测一次以判断是新建文件还是更新已有文件
            Optional<RemoteVaultRecord> existing = fetchRemoteVault(config);
            if (existing.isPresent()) {
                effectiveSha = existing.get().versionToken();
            }
        }

        SyncVaultEnvelope parsedEnv = gson.fromJson(envelopeJson, SyncVaultEnvelope.class);
        long rev = parsedEnv != null ? parsedEnv.getRevision() : 1L;
        String commitMessage = config.resolveCommitMessage(rev);

        JsonObject body = new JsonObject();
        body.addProperty("message", commitMessage);
        body.addProperty("content", Base64.getEncoder().encodeToString(envelopeJson.getBytes(StandardCharsets.UTF_8)));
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
        String requestJson = gson.toJson(body);

        // GitHub Contents API 新建与更新统一使用 PUT；Gitee Contents API 新建使用 POST，带 sha 更新使用 PUT
        String httpMethod = (isGitee && effectiveSha.isEmpty()) ? "POST" : "PUT";
        HttpRequest req = baseRequest(buildContentsUrl(config), token, isGitee)
                .header("Content-Type", "application/json; charset=utf-8")
                .method(httpMethod, HttpRequest.BodyPublishers.ofString(requestJson, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> resp = sendRequest(req);
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            handleHttpError("提交加密保险箱至 Git 仓库", resp, isGitee);
        }

        String newSha = "";
        try {
            JsonObject respObj = JsonParser.parseString(resp.body()).getAsJsonObject();
            if (respObj.has("content") && respObj.get("content").isJsonObject()) {
                JsonObject contentObj = respObj.getAsJsonObject("content");
                if (contentObj.has("sha") && !contentObj.get("sha").isJsonNull()) {
                    newSha = contentObj.get("sha").getAsString();
                }
            }
        } catch (Exception e) {
            log.trace("解析上传响应中的 SHA 异常: {}", e.getMessage());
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

    private static String buildContentsUrl(CloudSyncConfig config) {
        String rawPath = config.getRepoFilePath();
        while (rawPath.startsWith("/")) {
            rawPath = rawPath.substring(1);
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

    private static String resolveBaseUrl(CloudSyncConfig config) {
        if (!config.getCustomApiBaseUrl().isBlank()) {
            String clean = config.getCustomApiBaseUrl().trim();
            while (clean.endsWith("/")) {
                clean = clean.substring(0, clean.length() - 1);
            }
            return clean;
        }
        return config.getProviderTypeEnum() == CloudSyncProviderType.GITEE_REPO
                ? GITEE_API_BASE : GITHUB_API_BASE;
    }

    private static HttpRequest.Builder baseRequest(String url, String token, boolean isGitee) {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(AppConstants.CLOUD_SYNC_HTTP_TIMEOUT_SECONDS))
                .header("User-Agent", "BoviniShell/" + AppConstants.APP_VERSION);
        if (isGitee) {
            if (token != null && !token.isBlank()) {
                builder.header("Authorization", "token " + token);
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

    private static void handleHttpError(String action, HttpResponse<String> resp, boolean isGitee) {
        int code = resp.statusCode();
        String body = resp.body() != null ? resp.body() : "";
        if (code == 401) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    action + "失败 (HTTP 401)：访问令牌 (Token) 无效或已过期，请核对后重试。");
        }
        if (code == 403) {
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
