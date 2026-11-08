package com.jgl.bovinishell.sync.provider.impl;

import com.google.gson.Gson;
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

import java.net.URI;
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
 * 基于标准 WebDAV 协议（坚果云 / Nextcloud / 群晖 / Alist）的无服务器云同步存储实现。
 * <p>
 * 完全基于 JDK 21 原生 {@link HttpClient} 自定义动词（{@code PROPFIND} / {@code MKCOL} / {@code GET} / {@code PUT}），
 * 零第三方库依赖。
 */
@Singleton
public class WebDavCloudSyncProvider implements CloudSyncProvider {
    private final HttpClient httpClient;
    private final Gson gson = new Gson();

    /**
     * 构造默认 WebDAV 云同步存储提供者。
     */
    public WebDavCloudSyncProvider() {
        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(AppConstants.CLOUD_SYNC_HTTP_TIMEOUT_SECONDS))
                .executor(AppExecutors.virtualExecutor())
                .build();
    }

    @Override
    public Set<CloudSyncProviderType> getSupportedTypes() {
        return EnumSet.of(CloudSyncProviderType.WEBDAV);
    }

    @Override
    public void testConnection(CloudSyncConfig config) {
        validateWebDavConfig(config);
        String baseUrl = normalizeBaseUrl(config.getWebDavUrl());
        String basicAuth = buildBasicAuthHeader(config);

        HttpRequest propfindReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/"))
                .timeout(Duration.ofSeconds(AppConstants.CLOUD_SYNC_HTTP_TIMEOUT_SECONDS))
                .header("Authorization", basicAuth)
                .header("Depth", "0")
                .header("User-Agent", "BoviniShell/" + AppConstants.APP_VERSION)
                .method("PROPFIND", HttpRequest.BodyPublishers.noBody())
                .build();

        HttpResponse<String> resp = sendRequest(propfindReq);
        int code = resp.statusCode();
        if (code == 401 || code == 403) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    "WebDAV 认证被拒绝 (HTTP " + code + ")，请检查账号与应用专用密码");
        }
        if (code != 200 && code != 204 && code != 207) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    "WebDAV 服务探活失败 (HTTP " + code + ")");
        }
    }

    @Override
    public Optional<RemoteVaultRecord> fetchRemoteVault(CloudSyncConfig config) {
        validateWebDavConfig(config);
        String basicAuth = buildBasicAuthHeader(config);
        String vaultUrl = buildVaultFileUrl(config);

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(vaultUrl))
                .timeout(Duration.ofSeconds(AppConstants.CLOUD_SYNC_HTTP_TIMEOUT_SECONDS))
                .header("Authorization", basicAuth)
                .header("User-Agent", "BoviniShell/" + AppConstants.APP_VERSION)
                .GET()
                .build();

        HttpResponse<String> resp = sendRequest(req);
        if (resp.statusCode() == 404) {
            return Optional.empty();
        }
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    "从 WebDAV 拉取同步文件失败 (HTTP " + resp.statusCode() + ")");
        }

        String rawJson = resp.body();
        if (rawJson == null || rawJson.isBlank()) {
            return Optional.empty();
        }
        SyncVaultEnvelope envelope = gson.fromJson(rawJson, SyncVaultEnvelope.class);
        if (envelope == null || envelope.getPayload() == null) {
            return Optional.empty();
        }
        String etag = resp.headers().firstValue("ETag").orElse("");
        return Optional.of(new RemoteVaultRecord(envelope, rawJson, etag, vaultUrl));
    }

    @Override
    public RemoteUploadResult uploadRemoteVault(CloudSyncConfig config, String envelopeJson, String expectedVersionToken) {
        validateWebDavConfig(config);
        String basicAuth = buildBasicAuthHeader(config);
        ensureRemoteDirectoryExists(config, basicAuth);

        String vaultUrl = buildVaultFileUrl(config);
        HttpRequest putReq = HttpRequest.newBuilder()
                .uri(URI.create(vaultUrl))
                .timeout(Duration.ofSeconds(AppConstants.CLOUD_SYNC_HTTP_TIMEOUT_SECONDS))
                .header("Authorization", basicAuth)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("User-Agent", "BoviniShell/" + AppConstants.APP_VERSION)
                .PUT(HttpRequest.BodyPublishers.ofString(envelopeJson, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> resp = sendRequest(putReq);
        int code = resp.statusCode();
        if (code != 200 && code != 201 && code != 204) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    "上传加密保险箱至 WebDAV 失败 (HTTP " + code + ")");
        }
        String newEtag = resp.headers().firstValue("ETag").orElse("");
        return new RemoteUploadResult(newEtag, vaultUrl);
    }

    private void ensureRemoteDirectoryExists(CloudSyncConfig config, String basicAuth) {
        String baseUrl = normalizeBaseUrl(config.getWebDavUrl());
        String relDir = normalizeRelativeDir(config.getWebDavRemoteDir());
        if (relDir.isEmpty()) {
            return;
        }
        String[] parts = relDir.split("/");
        StringBuilder currentUrl = new StringBuilder(baseUrl);
        for (String part : parts) {
            if (part.isBlank()) {
                continue;
            }
            currentUrl.append('/').append(part);
            HttpRequest mkcolReq = HttpRequest.newBuilder()
                    .uri(URI.create(currentUrl + "/"))
                    .timeout(Duration.ofSeconds(AppConstants.CLOUD_SYNC_HTTP_TIMEOUT_SECONDS))
                    .header("Authorization", basicAuth)
                    .header("User-Agent", "BoviniShell/" + AppConstants.APP_VERSION)
                    .method("MKCOL", HttpRequest.BodyPublishers.noBody())
                    .build();
            HttpResponse<String> resp = sendRequest(mkcolReq);
            int status = resp.statusCode();
            if (status == 401 || status == 403) {
                throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                        "WebDAV 目录创建无权限 (HTTP " + status + ")");
            }
            // 201 表示创建成功，405 / 301 / 200 表示目录已存在
        }
    }

    private static void validateWebDavConfig(CloudSyncConfig config) {
        if (config == null || config.getWebDavUrl().isBlank() || config.getWebDavUsername().isBlank()) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR,
                    I18nUtils.getString(I18nKeys.CLOUD_SYNC_ERR_WEBDAV_INCOMPLETE));
        }
    }

    private static String buildBasicAuthHeader(CloudSyncConfig config) {
        String credentials = config.getWebDavUsername() + ":" + config.getWebDavPasswordPlain();
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    private static String buildVaultFileUrl(CloudSyncConfig config) {
        String baseUrl = normalizeBaseUrl(config.getWebDavUrl());
        String relDir = normalizeRelativeDir(config.getWebDavRemoteDir());
        if (relDir.isEmpty()) {
            return baseUrl + "/" + AppConstants.CLOUD_SYNC_VAULT_FILENAME;
        }
        return baseUrl + "/" + relDir + "/" + AppConstants.CLOUD_SYNC_VAULT_FILENAME;
    }

    private static String normalizeBaseUrl(String rawUrl) {
        String clean = rawUrl.trim();
        while (clean.endsWith("/")) {
            clean = clean.substring(0, clean.length() - 1);
        }
        return clean;
    }

    private static String normalizeRelativeDir(String rawDir) {
        if (rawDir == null) {
            return "";
        }
        String clean = rawDir.trim();
        while (clean.startsWith("/")) {
            clean = clean.substring(1);
        }
        while (clean.endsWith("/")) {
            clean = clean.substring(0, clean.length() - 1);
        }
        return clean;
    }

    private HttpResponse<String> sendRequest(HttpRequest request) {
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new ServerException(ErrorCode.SERVER_CLOUD_SYNC_ERROR, "WebDAV 网络请求异常: " + e.getMessage(), e);
        }
    }
}
