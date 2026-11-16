package com.jgl.bovinishell.sync.provider.impl;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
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
import com.jgl.bovinishell.sync.model.SyncVaultEnvelope;
import com.jgl.bovinishell.sync.provider.CloudSyncProvider;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * 基于 GitHub Gist 与 Gitee 代码片段 REST API 的无服务器云同步存储实现。
 * <p>
 * 支持：
 * <ul>
 *   <li>当未填写 Gist ID 时，自动扫描用户私有代码片段发现已有的 {@code bovinishell-vault.json}；</li>
 *   <li>首次推送若远端不存在，自动创建私有（{@code public: false}）代码片段并返回生成的 ID；</li>
 *   <li>完整处理大体积 Gist 的 {@code truncated} + {@code raw_url} 回源读取。</li>
 * </ul>
 */
@Singleton
public class GistCloudSyncProvider implements CloudSyncProvider {
    private static final Logger log = LoggerFactory.getLogger(GistCloudSyncProvider.class);
    private static final String GITHUB_API_BASE = "https://api.github.com";
    private static final String GITEE_API_BASE = "https://gitee.com/api/v5";
    private static final String VAULT_DESCRIPTION = "BoviniShell Encrypted Cloud Sync Vault (Do Not Edit Manually)";

    private final HttpClient httpClient;
    private final Gson gson = new Gson();

    /**
     * 构造默认 Gist 云同步传输提供者。
     */
    public GistCloudSyncProvider() {
        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(AppConstants.CLOUD_SYNC_HTTP_TIMEOUT_SECONDS))
                .executor(AppExecutors.virtualExecutor())
                .build();
    }

    @Override
    public Set<CloudSyncProviderType> getSupportedTypes() {
        return EnumSet.of(CloudSyncProviderType.GITHUB_GIST, CloudSyncProviderType.GITEE_GIST);
    }

    @Override
    public void testConnection(CloudSyncConfig config) {
        String token = requireToken(config);
        String baseUrl = resolveBaseUrl(config);
        boolean isGitee = config.getProviderTypeEnum() == CloudSyncProviderType.GITEE_GIST;
        String gistId = config.getGistId();

        String targetUrl = gistId.isEmpty() ? baseUrl + "/user" : baseUrl + "/gists/" + gistId;
        HttpRequest req = baseRequest(targetUrl, token, isGitee).GET().build();
        HttpResponse<String> resp = sendRequest(req);
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    "Gist API 连接校验失败 (HTTP " + resp.statusCode() + "): " + abbreviate(resp.body()));
        }
    }

    @Override
    public Optional<RemoteVaultRecord> fetchRemoteVault(CloudSyncConfig config) {
        String token = requireToken(config);
        String baseUrl = resolveBaseUrl(config);
        boolean isGitee = config.getProviderTypeEnum() == CloudSyncProviderType.GITEE_GIST;
        String gistId = config.getGistId();

        if (gistId.isEmpty()) {
            gistId = discoverExistingVaultGistId(baseUrl, token, isGitee).orElse("");
            if (gistId.isEmpty()) {
                return Optional.empty();
            }
        }

        HttpRequest req = baseRequest(baseUrl + "/gists/" + gistId, token, isGitee).GET().build();
        HttpResponse<String> resp = sendRequest(req);
        if (resp.statusCode() == 404) {
            return Optional.empty();
        }
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    "读取 Gist 失败 (HTTP " + resp.statusCode() + "): " + abbreviate(resp.body()));
        }

        JsonObject root = JsonParser.parseString(resp.body()).getAsJsonObject();
        if (!root.has("files") || !root.get("files").isJsonObject()) {
            return Optional.empty();
        }
        JsonObject filesObj = root.getAsJsonObject("files");
        if (!filesObj.has(AppConstants.CLOUD_SYNC_VAULT_FILENAME)) {
            return Optional.empty();
        }
        JsonObject vaultFileObj = filesObj.getAsJsonObject(AppConstants.CLOUD_SYNC_VAULT_FILENAME);
        String rawVaultJson = extractFileContent(vaultFileObj, token, isGitee);
        if (rawVaultJson == null || rawVaultJson.isBlank()) {
            return Optional.empty();
        }

        SyncVaultEnvelope envelope = gson.fromJson(rawVaultJson, SyncVaultEnvelope.class);
        if (envelope == null || envelope.getPayload() == null) {
            return Optional.empty();
        }
        String resolvedId = root.has("id") ? root.get("id").getAsString() : gistId;
        String updatedAtToken = root.has("updated_at") && !root.get("updated_at").isJsonNull()
                ? root.get("updated_at").getAsString() : "";
        return Optional.of(new RemoteVaultRecord(envelope, rawVaultJson, updatedAtToken, resolvedId));
    }

    @Override
    public RemoteUploadResult uploadRemoteVault(CloudSyncConfig config, String envelopeJson, String expectedVersionToken) {
        String token = requireToken(config);
        String baseUrl = resolveBaseUrl(config);
        boolean isGitee = config.getProviderTypeEnum() == CloudSyncProviderType.GITEE_GIST;
        String gistId = config.getGistId();

        if (gistId.isEmpty()) {
            gistId = discoverExistingVaultGistId(baseUrl, token, isGitee).orElse("");
        }

        JsonObject fileContentObj = new JsonObject();
        fileContentObj.addProperty("content", envelopeJson);
        JsonObject filesObj = new JsonObject();
        filesObj.add(AppConstants.CLOUD_SYNC_VAULT_FILENAME, fileContentObj);

        JsonObject bodyObj = new JsonObject();
        bodyObj.addProperty("description", VAULT_DESCRIPTION);
        bodyObj.addProperty("public", false);
        bodyObj.add("files", filesObj);
        String requestJson = gson.toJson(bodyObj);

        HttpRequest req;
        if (gistId.isEmpty()) {
            req = baseRequest(baseUrl + "/gists", token, isGitee)
                    .header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(requestJson, StandardCharsets.UTF_8))
                    .build();
        } else {
            req = baseRequest(baseUrl + "/gists/" + gistId, token, isGitee)
                    .header("Content-Type", "application/json; charset=utf-8")
                    .method("PATCH", HttpRequest.BodyPublishers.ofString(requestJson, StandardCharsets.UTF_8))
                    .build();
        }

        HttpResponse<String> resp = sendRequest(req);
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    "上传加密保险箱至 Gist 失败 (HTTP " + resp.statusCode() + "): " + abbreviate(resp.body()));
        }

        JsonObject respObj = JsonParser.parseString(resp.body()).getAsJsonObject();
        String newGistId = respObj.has("id") && !respObj.get("id").isJsonNull()
                ? respObj.get("id").getAsString() : gistId;
        String updatedAt = respObj.has("updated_at") && !respObj.get("updated_at").isJsonNull()
                ? respObj.get("updated_at").getAsString() : "";
        return new RemoteUploadResult(updatedAt, newGistId);
    }

    private Optional<String> discoverExistingVaultGistId(String baseUrl, String token, boolean isGitee) {
        HttpRequest req = baseRequest(baseUrl + "/gists?per_page=30", token, isGitee).GET().build();
        HttpResponse<String> resp = sendRequest(req);
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            return Optional.empty();
        }
        try {
            JsonElement parsed = JsonParser.parseString(resp.body());
            if (!parsed.isJsonArray()) {
                return Optional.empty();
            }
            JsonArray arr = parsed.getAsJsonArray();
            for (JsonElement el : arr) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject gist = el.getAsJsonObject();
                if (gist.has("files") && gist.get("files").isJsonObject()) {
                    JsonObject files = gist.getAsJsonObject("files");
                    if (files.has(AppConstants.CLOUD_SYNC_VAULT_FILENAME) && gist.has("id")) {
                        return Optional.of(gist.get("id").getAsString());
                    }
                }
            }
        } catch (Exception e) {
            log.trace("自动探测 Gist ID 异常，回退为创建新 Gist: {}", e.getMessage());
        }
        return Optional.empty();
    }

    private String extractFileContent(JsonObject vaultFileObj, String token, boolean isGitee) {
        boolean truncated = vaultFileObj.has("truncated")
                && !vaultFileObj.get("truncated").isJsonNull()
                && vaultFileObj.get("truncated").getAsBoolean();
        if (truncated && vaultFileObj.has("raw_url") && !vaultFileObj.get("raw_url").isJsonNull()) {
            String rawUrl = vaultFileObj.get("raw_url").getAsString();
            HttpRequest rawReq = baseRequest(rawUrl, token, isGitee).GET().build();
            HttpResponse<String> rawResp = sendRequest(rawReq);
            if (rawResp.statusCode() >= 200 && rawResp.statusCode() < 300) {
                return rawResp.body();
            }
        }
        if (vaultFileObj.has("content") && !vaultFileObj.get("content").isJsonNull()) {
            return vaultFileObj.get("content").getAsString();
        }
        return null;
    }

    private static String requireToken(CloudSyncConfig config) {
        String token = config != null ? config.getAccessTokenPlain() : "";
        if (token.isBlank()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_TOKEN_EMPTY));
        }
        return token.trim();
    }

    private static String resolveBaseUrl(CloudSyncConfig config) {
        if (config != null && !config.getCustomApiBaseUrl().isBlank()) {
            return stripTrailingSlash(config.getCustomApiBaseUrl());
        }
        if (config != null && config.getProviderTypeEnum() == CloudSyncProviderType.GITEE_GIST) {
            return GITEE_API_BASE;
        }
        return GITHUB_API_BASE;
    }

    private static HttpRequest.Builder baseRequest(String url, String token, boolean isGitee) {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(AppConstants.CLOUD_SYNC_HTTP_TIMEOUT_SECONDS))
                .header("User-Agent", "BoviniShell/" + AppConstants.APP_VERSION);
        if (isGitee) {
            builder.header("Authorization", "token " + token)
                    .header("Accept", "application/json");
        } else {
            builder.header("Authorization", "Bearer " + token)
                    .header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28");
        }
        return builder;
    }

    private HttpResponse<String> sendRequest(HttpRequest request) {
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR, "Gist 网络请求异常: " + e.getMessage(), e);
        }
    }

    private static String stripTrailingSlash(String url) {
        String clean = url.trim();
        while (clean.endsWith("/")) {
            clean = clean.substring(0, clean.length() - 1);
        }
        return clean;
    }

    private static String abbreviate(String body) {
        if (body == null) {
            return "";
        }
        String trimmed = body.trim();
        return trimmed.length() > 180 ? trimmed.substring(0, 180) + "..." : trimmed;
    }
}
