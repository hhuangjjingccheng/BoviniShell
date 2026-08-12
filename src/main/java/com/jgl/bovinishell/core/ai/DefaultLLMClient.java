package com.jgl.bovinishell.core.ai;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.jgl.bovinishell.config.ActiveAiConfig;
import com.jgl.bovinishell.config.AiConfig;
import com.jgl.bovinishell.config.AiConfigManager;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jgl.bovinishell.utils.AiProxyUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * 默认的 AI 大模型客户端实现。
 * 负责构建 HTTP 请求、处理代理设置并与各种大模型（如 Gemini、Ollama、OpenAI）进行通信。
 */
public class DefaultLLMClient implements LLMClient {
    private static final Logger log = LoggerFactory.getLogger(DefaultLLMClient.class);
    private HttpClient httpClient;
    private boolean lastProxyState = false;
    private String lastProxyHost = "";
    private int lastProxyPort = 0;
    private final Gson gson;

    /**
     * 构造函数，初始化 JSON 解析器。
     */
    public DefaultLLMClient() {
        this.gson = new Gson();
    }

    private HttpClient getHttpClient() {
        AppConfig config = AppConfigManager.loadConfig();
        boolean currentProxyState = config.getAi_config().getProxy().isEnabled();
        String currentProxyHost = config.getAi_config().getProxy().getHost();
        int currentProxyPort = config.getAi_config().getProxy().getPort();

        if (httpClient == null || currentProxyState != lastProxyState 
            || (currentProxyHost != null && !currentProxyHost.equals(lastProxyHost)) 
            || currentProxyPort != lastProxyPort) {
            
            HttpClient.Builder builder = HttpClient.newBuilder()
                    .version(HttpClient.Version.HTTP_1_1)
                    .connectTimeout(Duration.ofSeconds(10));
                    
            AiProxyUtils.applyProxy(builder, config.getAi_config().getProxy());
            
            this.httpClient = builder.build();
            this.lastProxyState = currentProxyState;
            this.lastProxyHost = currentProxyHost;
            this.lastProxyPort = currentProxyPort;
        }
        return httpClient;
    }
    
    private AiConfig getActiveAiConfig() {
        AppConfig config = AppConfigManager.loadConfig();
        ActiveAiConfig activeAiConfig = config.getAi_config();
        
        String activeProvider = (activeAiConfig != null && activeAiConfig.getProviderName() != null) ? activeAiConfig.getProviderName() : "Gemini";
        String activeAlias = (activeAiConfig != null && activeAiConfig.getName() != null) ? activeAiConfig.getName() : "默认";
        
        Map<String, List<AiConfig>> configs = AiConfigManager.loadConfigs();
        List<AiConfig> providerConfigs = configs.get(activeProvider);
        
        AiConfig aiConfig = null;
        if (providerConfigs != null) {
            aiConfig = providerConfigs.stream().filter(c -> activeAlias.equals(c.getName())).findFirst().orElse(null);
        }
        
        if (aiConfig == null) {
            aiConfig = new AiConfig();
            aiConfig.setName(activeAlias);
            if ("Gemini".equals(activeProvider)) {
                aiConfig.setApiBaseUrl("https://generativelanguage.googleapis.com/v1beta/models");
                aiConfig.setModelName("gemini-flash-latest");
            } else if ("Ollama (Local)".equals(activeProvider)) {
                aiConfig.setApiBaseUrl("http://localhost:11434/v1/chat/completions");
                aiConfig.setModelName("llama3");
            } else {
                aiConfig.setApiBaseUrl("https://api.openai.com/v1/chat/completions");
                aiConfig.setModelName("gpt-4o-mini");
            }
        }
        return aiConfig;
    }
    
    private boolean isGeminiProvider() {
        AppConfig config = AppConfigManager.loadConfig();
        ActiveAiConfig activeAiConfig = config.getAi_config();
        String activeProvider = (activeAiConfig != null && activeAiConfig.getProviderName() != null) ? activeAiConfig.getProviderName() : "Gemini";
        return "Gemini".equalsIgnoreCase(activeProvider);
    }

    private HttpRequest.Builder buildBaseRequest(boolean isGemini, boolean stream, AiConfig aiConfig) {
        String baseUrl = aiConfig.getApiBaseUrl();
        String apiKey = aiConfig.getApiKey();
        String modelName = aiConfig.getModelName();
        if (modelName == null || modelName.isEmpty()) {
            modelName = isGemini ? "gemini-flash-latest" : "gpt-4o-mini";
        }
        
        // 处理 baseUrl 结尾的斜杠
        if (baseUrl != null && baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        
        if (isGemini) {
             String defaultUrl = "https://generativelanguage.googleapis.com/v1beta/models";
             String base = (baseUrl != null && !baseUrl.isEmpty()) ? baseUrl : defaultUrl;
             String suffix = stream ? "streamGenerateContent?alt=sse" : "generateContent";
             String url;
             if (base.contains(":generateContent") || base.contains(":streamGenerateContent")) {
                 url = base;
             } else {
                 url = base + "/" + modelName + ":" + suffix;
             }
             return HttpRequest.newBuilder()
                     .uri(URI.create(url))
                     .header("Content-Type", "application/json")
                     .header("x-goog-api-key", (apiKey != null ? apiKey : ""))
                     .timeout(Duration.ofSeconds(15));
        } else {
            String url;
            if (baseUrl != null && !baseUrl.isEmpty()) {
                url = baseUrl;
            } else {
                url = "https://api.openai.com/v1/chat/completions";
            }
            return HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + (apiKey != null ? apiKey : ""))
                    .timeout(Duration.ofSeconds(15));
        }
    }

    private String buildPayload(String prompt, boolean stream, boolean isGemini, AiConfig aiConfig) {
        String modelName = aiConfig.getModelName();
        
        if (isGemini) {
             JsonObject payload = new JsonObject();
             
             JsonObject systemInstruction = new JsonObject();
             JsonObject sysRole = new JsonObject();
             sysRole.addProperty("role", "system");
             JsonArray sysParts = new JsonArray();
             JsonObject sysPart = new JsonObject();
             sysPart.addProperty("text", "You are an AI assistant integrated into a Linux SSH terminal (BoviniShell). Generate accurate bash commands when requested, and provide helpful explanations for terminal usage. Do not include markdown formatting if the user only asks for a command, unless explaining it.");
             sysParts.add(sysPart);
             systemInstruction.add("parts", sysParts);
             payload.add("systemInstruction", systemInstruction);

             JsonArray contents = new JsonArray();
             JsonObject userMessage = new JsonObject();
             userMessage.addProperty("role", "user");
             JsonArray parts = new JsonArray();
             JsonObject part = new JsonObject();
             part.addProperty("text", prompt);
             parts.add(part);
             userMessage.add("parts", parts);
             contents.add(userMessage);

             payload.add("contents", contents);
             return gson.toJson(payload);
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("model", modelName != null && !modelName.isEmpty() ? modelName : "gpt-4o-mini");
        payload.addProperty("stream", stream);

        JsonArray messages = new JsonArray();
        JsonObject systemMessage = new JsonObject();
        systemMessage.addProperty("role", "system");
        systemMessage.addProperty("content", "You are an AI assistant integrated into a Linux SSH terminal (BoviniShell). Generate accurate bash commands when requested, and provide helpful explanations for terminal usage. Do not include markdown formatting if the user only asks for a command, unless explaining it.");
        messages.add(systemMessage);

        JsonObject userMessage = new JsonObject();
        userMessage.addProperty("role", "user");
        userMessage.addProperty("content", prompt);
        messages.add(userMessage);

        payload.add("messages", messages);
        
        return gson.toJson(payload);
    }

    /**
     * 发送流式请求与大模型进行交互。
     *
     * @param prompt 用户提示词
     * @param onNext 接收每个生成的数据块回调
     * @param onError 错误回调
     * @param onComplete 完成回调
     */
    @Override
    public void streamChat(String prompt, Consumer<String> onNext, Consumer<Throwable> onError, Runnable onComplete) {
        boolean isGemini = isGeminiProvider();
        AiConfig aiConfig = getActiveAiConfig();
        // 构建请求的 JSON 载荷
        String jsonPayload = buildPayload(prompt, true, isGemini, aiConfig);
        
        HttpRequest request = buildBaseRequest(isGemini, true, aiConfig)
                .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                .build();

        getHttpClient().sendAsync(request, HttpResponse.BodyHandlers.ofLines())
                .thenAccept(response -> {
                    if (response.statusCode() != 200) {
                        String bodyStr = response.body().reduce((a,b)->a+b).orElse("");
                        onError.accept(new RuntimeException("API error: " + response.statusCode() + " " + bodyStr));
                        return;
                    }
                    
                    Stream<String> lines = response.body();
                    lines.forEach(line -> {
                        if (line.startsWith("data: ")) {
                            String data = line.substring(6).trim();
                            if ("[DONE]".equals(data)) {
                                return;
                            }
                            try {
                                JsonObject obj = gson.fromJson(data, JsonObject.class);
                                if (isGemini) {
                                    JsonArray candidates = obj.getAsJsonArray("candidates");
                                    if (candidates != null && candidates.size() > 0) {
                                        JsonObject content = candidates.get(0).getAsJsonObject().getAsJsonObject("content");
                                        if (content != null && content.has("parts")) {
                                            JsonArray parts = content.getAsJsonArray("parts");
                                            if (parts != null && parts.size() > 0) {
                                                JsonObject part = parts.get(0).getAsJsonObject();
                                                if (part.has("text")) {
                                                    onNext.accept(part.get("text").getAsString());
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    JsonArray choices = obj.getAsJsonArray("choices");
                                    if (choices != null && choices.size() > 0) {
                                        JsonObject delta = choices.get(0).getAsJsonObject().getAsJsonObject("delta");
                                        if (delta != null && delta.has("content")) {
                                            onNext.accept(delta.get("content").getAsString());
                                        }
                                    }
                                }
                            } catch (Exception e) {
                                log.warn("Failed to parse SSE data line: {}", line, e);
                            }
                        }
                    });
                    onComplete.run();
                })
                .exceptionally(ex -> {
                    onError.accept(ex);
                    return null;
                });
    }

    /**
     * 发送非流式请求与大模型进行交互。
     *
     * @param prompt 用户提示词
     * @return 包含完整回复内容的异步结果
     */
    @Override
    public CompletableFuture<String> chat(String prompt) {
        boolean isGemini = isGeminiProvider();
        AiConfig aiConfig = getActiveAiConfig();
        // 构建请求的 JSON 载荷
        String jsonPayload = buildPayload(prompt, false, isGemini, aiConfig);
        
        HttpRequest request = buildBaseRequest(isGemini, false, aiConfig)
                .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                .build();

        return getHttpClient().sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    if (response.statusCode() != 200) {
                        throw new RuntimeException("API error: " + response.statusCode() + " " + response.body());
                    }
                    try {
                        JsonObject obj = gson.fromJson(response.body(), JsonObject.class);
                        if (isGemini) {
                            JsonArray candidates = obj.getAsJsonArray("candidates");
                            if (candidates != null && candidates.size() > 0) {
                                JsonObject content = candidates.get(0).getAsJsonObject().getAsJsonObject("content");
                                if (content != null && content.has("parts")) {
                                    JsonArray parts = content.getAsJsonArray("parts");
                                    if (parts != null && parts.size() > 0) {
                                        JsonObject part = parts.get(0).getAsJsonObject();
                                        if (part.has("text")) {
                                            return part.get("text").getAsString();
                                        }
                                    }
                                }
                            }
                            return "";
                        } else {
                            JsonArray choices = obj.getAsJsonArray("choices");
                            if (choices != null && choices.size() > 0) {
                                JsonObject message = choices.get(0).getAsJsonObject().getAsJsonObject("message");
                                if (message != null && message.has("content")) {
                                    return message.get("content").getAsString();
                                }
                            }
                            return "";
                        }
                    } catch (Exception e) {
                        throw new RuntimeException("Failed to parse response body", e);
                    }
                });
    }
}
