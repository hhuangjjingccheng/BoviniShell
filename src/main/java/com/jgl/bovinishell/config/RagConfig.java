package com.jgl.bovinishell.config;

/**
 * 本地轻量混合检索运维知识库配置实体 (RagConfig)。
 */
public class RagConfig {
    private boolean enabled = true;
    private boolean autoArchiveIncidents = true;
    private boolean syncRunbooksToCloud = true;
    private String embeddingMode = "AUTO";
    private String embeddingEndpoint = "http://127.0.0.1:11434/v1/embeddings";
    private String embeddingApiKey = "";
    private String embeddingModel = "nomic-embed-text";
    private int topK = AppConstants.DEFAULT_RAG_TOP_K;

    public RagConfig() {
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isAutoArchiveIncidents() {
        return autoArchiveIncidents;
    }

    public void setAutoArchiveIncidents(boolean autoArchiveIncidents) {
        this.autoArchiveIncidents = autoArchiveIncidents;
    }

    public boolean isSyncRunbooksToCloud() {
        return syncRunbooksToCloud;
    }

    public void setSyncRunbooksToCloud(boolean syncRunbooksToCloud) {
        this.syncRunbooksToCloud = syncRunbooksToCloud;
    }

    public String getEmbeddingMode() {
        return (embeddingMode != null && !embeddingMode.isBlank()) ? embeddingMode.strip().toUpperCase() : "AUTO";
    }

    public void setEmbeddingMode(String embeddingMode) {
        this.embeddingMode = (embeddingMode != null && !embeddingMode.isBlank()) ? embeddingMode.strip().toUpperCase() : "AUTO";
    }

    public String getEmbeddingEndpoint() {
        return embeddingEndpoint != null ? embeddingEndpoint.strip() : "";
    }

    public void setEmbeddingEndpoint(String embeddingEndpoint) {
        this.embeddingEndpoint = embeddingEndpoint != null ? embeddingEndpoint.strip() : "";
    }

    public String getEmbeddingApiKey() {
        return embeddingApiKey != null ? embeddingApiKey.strip() : "";
    }

    public void setEmbeddingApiKey(String embeddingApiKey) {
        this.embeddingApiKey = embeddingApiKey != null ? embeddingApiKey.strip() : "";
    }

    public String getEmbeddingModel() {
        return (embeddingModel != null && !embeddingModel.isBlank()) ? embeddingModel.strip() : "nomic-embed-text";
    }

    public void setEmbeddingModel(String embeddingModel) {
        this.embeddingModel = (embeddingModel != null && !embeddingModel.isBlank()) ? embeddingModel.strip() : "nomic-embed-text";
    }

    public int getTopK() {
        return Math.clamp(topK > 0 ? topK : AppConstants.DEFAULT_RAG_TOP_K, 1, 20);
    }

    public void setTopK(int topK) {
        this.topK = Math.clamp(topK, 1, 20);
    }
}
