package com.jgl.bovinishell.updater;

/**
 * GitHub Release 版本发布信息实体。
 */
public final class ReleaseInfo {
    private final String tagName;
    private final String version;
    private final String name;
    private final String body;
    private final String htmlUrl;
    private final String publishedAt;
    private final String assetName;
    private final String downloadUrl;
    private final String assetApiUrl;
    private final long assetSize;
    private final String sha256;

    public ReleaseInfo(
            String tagName,
            String version,
            String name,
            String body,
            String htmlUrl,
            String publishedAt,
            String assetName,
            String downloadUrl,
            long assetSize,
            String sha256) {
        this(tagName, version, name, body, htmlUrl, publishedAt, assetName, downloadUrl, "", assetSize, sha256);
    }

    public ReleaseInfo(
            String tagName,
            String version,
            String name,
            String body,
            String htmlUrl,
            String publishedAt,
            String assetName,
            String downloadUrl,
            String assetApiUrl,
            long assetSize,
            String sha256) {
        this.tagName = tagName != null ? tagName : "";
        this.version = version != null ? version : "";
        this.name = name != null ? name : "";
        this.body = body != null ? body : "";
        this.htmlUrl = htmlUrl != null ? htmlUrl : "";
        this.publishedAt = publishedAt != null ? publishedAt : "";
        this.assetName = assetName != null ? assetName : "";
        this.downloadUrl = downloadUrl != null ? downloadUrl : "";
        this.assetApiUrl = assetApiUrl != null ? assetApiUrl : "";
        this.assetSize = Math.max(0L, assetSize);
        this.sha256 = sha256 != null ? sha256.trim().toLowerCase() : "";
    }

    public String getTagName() {
        return tagName;
    }

    public String getVersion() {
        return version;
    }

    public String getName() {
        return name;
    }

    public String getBody() {
        return body;
    }

    public String getHtmlUrl() {
        return htmlUrl;
    }

    public String getPublishedAt() {
        return publishedAt;
    }

    public String getAssetName() {
        return assetName;
    }

    public String getDownloadUrl() {
        return downloadUrl;
    }

    public String getAssetApiUrl() {
        return assetApiUrl;
    }

    public long getAssetSize() {
        return assetSize;
    }

    public String getSha256() {
        return sha256;
    }

    public boolean hasJarAsset() {
        return !downloadUrl.isBlank() && assetName.toLowerCase().endsWith(".jar");
    }

    public boolean hasDownloadAsset() {
        return !downloadUrl.isBlank();
    }
}
