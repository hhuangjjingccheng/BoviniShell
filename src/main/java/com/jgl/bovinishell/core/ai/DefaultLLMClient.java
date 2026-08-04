package com.jgl.bovinishell.core.ai;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Stream;

public class DefaultLLMClient implements LLMClient {
    private static final Logger log = LoggerFactory.getLogger(DefaultLLMClient.class);
    private final HttpClient httpClient;
    private final Gson gson;

    public DefaultLLMClient() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        this.gson = new Gson();
    }

    private HttpRequest.Builder buildBaseRequest() {
        AppConfig config = AppConfigManager.loadConfig();
        String baseUrl = config.getApiBaseUrl();
        String apiKey = config.getApiKey();
        
        // Handle trailing slashes in baseUrl
        if (baseUrl != null && baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        
        String url = (baseUrl != null && !baseUrl.isEmpty()) ? baseUrl + "/chat/completions" : "https://api.openai.com/v1/chat/completions";
        
        return HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + (apiKey != null ? apiKey : ""));
    }

    private String buildPayload(String prompt, boolean stream) {
        AppConfig config = AppConfigManager.loadConfig();
        String modelName = config.getModelName();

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

    @Override
    public void streamChat(String prompt, Consumer<String> onNext, Consumer<Throwable> onError, Runnable onComplete) {
        String jsonPayload = buildPayload(prompt, true);
        
        HttpRequest request = buildBaseRequest()
                .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                .build();

        httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofLines())
                .thenAccept(response -> {
                    if (response.statusCode() != 200) {
                        onError.accept(new RuntimeException("API error: " + response.statusCode()));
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
                                JsonArray choices = obj.getAsJsonArray("choices");
                                if (choices != null && choices.size() > 0) {
                                    JsonObject delta = choices.get(0).getAsJsonObject().getAsJsonObject("delta");
                                    if (delta != null && delta.has("content")) {
                                        onNext.accept(delta.get("content").getAsString());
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

    @Override
    public CompletableFuture<String> chat(String prompt) {
        String jsonPayload = buildPayload(prompt, false);
        
        HttpRequest request = buildBaseRequest()
                .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                .build();

        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> {
                    if (response.statusCode() != 200) {
                        throw new RuntimeException("API error: " + response.statusCode() + " " + response.body());
                    }
                    try {
                        JsonObject obj = gson.fromJson(response.body(), JsonObject.class);
                        JsonArray choices = obj.getAsJsonArray("choices");
                        if (choices != null && choices.size() > 0) {
                            JsonObject message = choices.get(0).getAsJsonObject().getAsJsonObject("message");
                            if (message != null && message.has("content")) {
                                return message.get("content").getAsString();
                            }
                        }
                        return "";
                    } catch (Exception e) {
                        throw new RuntimeException("Failed to parse response body", e);
                    }
                });
    }
}
