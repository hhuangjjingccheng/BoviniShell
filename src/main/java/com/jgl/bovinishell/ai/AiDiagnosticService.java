package com.jgl.bovinishell.ai;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.mcp.security.McpSecretRedactor;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.rag.model.RagSearchHit;
import com.jgl.bovinishell.rag.model.RagSourceType;
import com.jgl.bovinishell.repository.ConfigRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 终端 AI 智能诊断双擎服务。
 * <p>
 * 采用零额外依赖架构：
 * 1. 离线专家引擎：毫秒级 deterministic 规则库，直接从 {@link TerminalErrorMatch} 提取精准归因与修复命令；
 * 2. 在线大模型引擎：基于 JDK 21 原生 {@link java.net.http.HttpClient} 驱动，
 *    以虚拟线程异步发起符合 OpenAI / DeepSeek / Ollama 协议规范的 /chat/completions 请求，
 *    并结合内置 Gson 解析响应结果。
 */
@Singleton
public class AiDiagnosticService {
    private static final Logger log = LoggerFactory.getLogger(AiDiagnosticService.class);

    private final Gson gson = new Gson();
    private final HttpClient httpClient;
    private final ConfigRepository configRepository;
    private final HybridRagQueryEngine ragQueryEngine;

    @Inject
    public AiDiagnosticService(ConfigRepository configRepository, HybridRagQueryEngine ragQueryEngine) {
        this.configRepository = configRepository;
        this.ragQueryEngine = ragQueryEngine;
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_2)
                .connectTimeout(Duration.ofSeconds(10))
                .executor(AppExecutors.virtualExecutor())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public AiDiagnosticService(ConfigRepository configRepository) {
        this(configRepository, null);
    }

    public AiDiagnosticService() {
        this(null, null);
    }

    private List<RagSearchHit> queryLocalKnowledge(TerminalErrorMatch match) {
        if (match == null) {
            return List.of();
        }
        try {
            HybridRagQueryEngine engine = this.ragQueryEngine;
            if (engine == null && !AppConstants.isUnitTestEnvironment()) {
                engine = AppContext.getService(HybridRagQueryEngine.class);
            }
            if (engine != null) {
                String q = match.getCategory() + " " + match.getTitle() + " " + match.getMatchedSnippet();
                return engine.search(q, 3);
            }
        } catch (Exception e) {
            log.debug("Local RAG lookup skipped during diagnosis: {}", e.getMessage());
        }
        return List.of();
    }

    /**
     * 格式化离线专家诊断建议卡片内容（融合离线规则库与本地私有 Runbook / 历史排障案例召回）。
     */
    public String formatOfflineDiagnosis(TerminalErrorMatch match) {
        if (match == null) {
            return "无有效诊断信息。";
        }
        StringBuilder sb = new StringBuilder("""
                ### 🔍 诊断概览: %s
                
                **🎯 核心根因分析**:
                %s
                
                **🛠️ 推荐快捷修复命令**:
                ```bash
                %s
                ```
                """.formatted(
                match.getTitle(),
                match.getRootCauseZh(),
                match.getSuggestedCommand()
        ));

        List<RagSearchHit> ragHits = queryLocalKnowledge(match);
        if (!ragHits.isEmpty()) {
            sb.append("\n### 📚 本地私有知识库 (Local RAG) 相似命中:\n");
            for (int i = 0; i < ragHits.size(); i++) {
                RagSearchHit hit = ragHits.get(i);
                String prefix = hit.chunk().sourceType() == RagSourceType.PLAYBOOK ? "[自动化剧本] " : "";
                sb.append(i + 1).append(". **").append(prefix).append(hit.chunk().headingPath()).append("**\n   ")
                  .append(hit.snippet()).append('\n');
            }
        }

        sb.append("""
                
                > [!TIP]
                > 提示：可在“全局设置 -> MCP 服务”中配置 OpenAI / DeepSeek API 密钥，点击【深度 AI 分析】获取融合私有 Runbook 的大模型综合会诊。
                """);
        return sb.toString();
    }

    /**
     * 发起在线大语言模型深度诊断分析。
     *
     * @param match 终端错误匹配结果
     * @return 包含大模型深度归因建议的异步 Future
     */
    public CompletableFuture<String> diagnoseWithLlmAsync(TerminalErrorMatch match) {
        McpConfig mcpConfig = null;
        try {
            AppConfig appConfig = configRepository != null ? configRepository.loadConfig() : null;
            if (appConfig == null) {
                ConfigRepository repo = AppContext.getService(ConfigRepository.class);
                if (repo != null) {
                    appConfig = repo.loadConfig();
                }
            }
            if (appConfig != null) {
                mcpConfig = appConfig.getMcp();
            }
        } catch (Exception e) {
            log.trace("读取 MCP 配置异常: {}", e.getMessage());
        }
        return diagnoseWithLlmAsync(match, mcpConfig);
    }

    /**
     * 指定自定义 MCP/AI 配置发起在线深度诊断。
     *
     * @param match     终端错误匹配结果
     * @param mcpConfig 配置对象
     * @return 异步诊断响应
     */
    public CompletableFuture<String> diagnoseWithLlmAsync(TerminalErrorMatch match, McpConfig mcpConfig) {
        if (match == null) {
            return CompletableFuture.completedFuture("未命中任何错误特征。");
        }

        String apiKey = mcpConfig != null ? mcpConfig.getAiApiKey() : "";
        if (apiKey.isBlank()) {
            return CompletableFuture.completedFuture("""
                    未检测到已配置的 AI API Key。
                    
                    请前往【全局设置 -> MCP 服务】配置 OpenAI / DeepSeek / Ollama 的端点与访问密钥，即可开启云端实时大模型深度全栈排障！
                    """);
        }

        String endpoint = mcpConfig.getAiEndpoint();
        String model = mcpConfig.getAiModel();

        JsonObject rootJson = new JsonObject();
        rootJson.addProperty("model", model);
        rootJson.addProperty("temperature", 0.2);

        JsonArray messages = new JsonArray();

        JsonObject sysMsg = new JsonObject();
        sysMsg.addProperty("role", "system");
        sysMsg.addProperty("content", "You are a world-class Linux SRE architect and terminal expert. Analyze terminal errors concisely with Root Cause and Step-by-Step Fix in pure Markdown.");
        messages.add(sysMsg);

        StringBuilder ragContext = new StringBuilder();
        for (RagSearchHit hit : queryLocalKnowledge(match)) {
            ragContext.append("- [").append(hit.chunk().headingPath()).append("]: ")
                      .append(McpSecretRedactor.redact(hit.chunk().content())).append("\n\n");
        }

        JsonObject userMsg = new JsonObject();
        userMsg.addProperty("role", "user");
        userMsg.addProperty("content", "Terminal Error Detection:\nCategory: " + match.getCategory()
                + "\nContext Snippet:\n" + McpSecretRedactor.redact(match.getMatchedSnippet())
                + (ragContext.isEmpty() ? "" : "\n\nGrounded Private Runbook References:\n" + ragContext)
                + "\nPlease diagnose the root cause and provide specific, executable terminal remediation commands.");
        messages.add(userMsg);

        rootJson.add("messages", messages);
        String requestBody = gson.toJson(rootJson);

        HttpRequest request;
        try {
            request = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey)
                    .timeout(Duration.ofSeconds(25))
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
                    .build();
        } catch (Exception e) {
            log.error("构建 AI HTTP 请求异常: {}", e.getMessage(), e);
            return CompletableFuture.completedFuture("请求构建失败: " + e.getMessage());
        }

        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(response -> {
                    if (response.statusCode() != 200) {
                        return "AI 服务请求失败 (HTTP " + response.statusCode() + "): " + response.body();
                    }
                    try {
                        JsonObject respObj = JsonParser.parseString(response.body()).getAsJsonObject();
                        JsonArray choices = respObj.getAsJsonArray("choices");
                        if (choices != null && !choices.isEmpty()) {
                            JsonObject firstChoice = choices.get(0).getAsJsonObject();
                            JsonObject message = firstChoice.getAsJsonObject("message");
                            if (message != null && message.has("content")) {
                                return message.get("content").getAsString();
                            }
                        }
                        return "AI 服务返回格式未知:\n" + response.body();
                    } catch (Exception parseEx) {
                        return "AI 响应解析异常: " + parseEx.getMessage() + "\n原始报文: " + response.body();
                    }
                })
                .exceptionally(ex -> {
                    log.error("AI 诊断异步请求异常: {}", ex.getMessage(), ex);
                    return "大模型连接超时或网络异常: " + ex.getMessage();
                });
    }
}
