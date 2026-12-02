package com.jgl.bovinishell.rag.embedding;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.RagConfig;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.mcp.security.McpSecretRedactor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

/**
 * 兼容本地 Ollama 与标准 OpenAI {@code /v1/embeddings} 协议的异步自适应向量化驱动 (HttpApiEmbeddingProvider)。
 * <p>
 * 当配置为 {@code OFFLINE_HASH} 或远端/本地 Embedding 服务未启动时，无缝零报错降级至 {@link OfflineFeatureHashEmbeddingProvider}。
 */
public class HttpApiEmbeddingProvider implements EmbeddingProvider {
    private static final Logger log = LoggerFactory.getLogger(HttpApiEmbeddingProvider.class);

    private final Supplier<RagConfig> configSupplier;
    private final OfflineFeatureHashEmbeddingProvider offlineFallback;
    private final HttpClient httpClient;
    private final Gson gson = new Gson();

    public HttpApiEmbeddingProvider(Supplier<RagConfig> configSupplier) {
        this.configSupplier = configSupplier != null ? configSupplier : RagConfig::new;
        this.offlineFallback = new OfflineFeatureHashEmbeddingProvider(AppConstants.DEFAULT_RAG_VECTOR_DIM);
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(3))
                .executor(AppExecutors.virtualExecutor())
                .build();
    }

    @Override
    public int dimensions() {
        return AppConstants.DEFAULT_RAG_VECTOR_DIM;
    }

    @Override
    public float[] embed(String text) {
        RagConfig cfg = configSupplier.get();
        if (cfg == null || "OFFLINE_HASH".equalsIgnoreCase(cfg.getEmbeddingMode())) {
            return offlineFallback.embed(text);
        }
        // 在单元测试环境中默认采用确定性离线投影，避免意外探测本机 11434 端口阻塞测试速度；仅当显式设置为 HTTP_API 时发起请求
        if ("AUTO".equalsIgnoreCase(cfg.getEmbeddingMode()) && AppConstants.isUnitTestEnvironment()) {
            return offlineFallback.embed(text);
        }
        String endpoint = cfg.getEmbeddingEndpoint();
        if (endpoint.isBlank()) {
            return offlineFallback.embed(text);
        }

        try {
            String safeInput = McpSecretRedactor.redact(text != null ? text : "");
            JsonObject payload = new JsonObject();
            payload.addProperty("model", cfg.getEmbeddingModel());
            payload.addProperty("input", safeInput);

            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(6))
                    .header("Content-Type", "application/json");
            if (!cfg.getEmbeddingApiKey().isBlank()) {
                reqBuilder.header("Authorization", "Bearer " + cfg.getEmbeddingApiKey());
            }

            HttpResponse<String> resp = httpClient.send(
                    reqBuilder.POST(HttpRequest.BodyPublishers.ofString(gson.toJson(payload), StandardCharsets.UTF_8)).build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                float[] parsed = parseEmbeddingResponse(resp.body(), dimensions());
                if (parsed != null) {
                    return parsed;
                }
            }
        } catch (Exception ex) {
            log.debug("Embedding HTTP endpoint [{}] unavailable ({}), falling back to offline projection.",
                    endpoint, ex.getMessage());
        }
        return offlineFallback.embed(text);
    }

    static float[] parseEmbeddingResponse(String jsonBody, int targetDim) {
        if (jsonBody == null || jsonBody.isBlank()) {
            return null;
        }
        JsonObject root = JsonParser.parseString(jsonBody).getAsJsonObject();
        JsonArray embArray = null;
        if (root.has("data") && root.get("data").isJsonArray()) {
            JsonArray data = root.getAsJsonArray("data");
            if (!data.isEmpty() && data.get(0).isJsonObject()) {
                JsonObject first = data.get(0).getAsJsonObject();
                if (first.has("embedding") && first.get("embedding").isJsonArray()) {
                    embArray = first.getAsJsonArray("embedding");
                }
            }
        } else if (root.has("embedding") && root.get("embedding").isJsonArray()) {
            embArray = root.getAsJsonArray("embedding");
        }
        if (embArray == null || embArray.isEmpty()) {
            return null;
        }
        float[] folded = new float[targetDim];
        for (int i = 0; i < embArray.size(); i++) {
            JsonElement el = embArray.get(i);
            if (el != null && el.isJsonPrimitive()) {
                folded[i % targetDim] += el.getAsFloat();
            }
        }
        OfflineFeatureHashEmbeddingProvider.l2NormalizeInPlace(folded);
        return folded;
    }
}
