package com.jgl.bovinishell.mcp.protocol;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.List;

/**
 * MCP 提示词模板 (Prompt) 元数据与渲染结果模型。
 *
 * @param name        模板名称
 * @param description 模板用途说明
 * @param arguments   模板参数列表
 */
public record McpPromptSchema(
        String name,
        String description,
        List<PromptArgument> arguments
) {
    /**
     * 提示词参数定义。
     *
     * @param name        参数名
     * @param description 参数说明
     * @param required    是否必填
     */
    public record PromptArgument(String name, String description, boolean required) {
        /**
         * 转换为 JsonObject。
         *
         * @return 参数描述 JsonObject
         */
        public JsonObject toJson() {
            JsonObject obj = new JsonObject();
            obj.addProperty("name", name);
            obj.addProperty("description", description);
            obj.addProperty("required", required);
            return obj;
        }
    }

    /**
     * 序列化为符合 MCP `prompts/list` 规范的 JsonObject。
     *
     * @return Prompt 定义 JsonObject
     */
    public JsonObject toJson() {
        JsonObject obj = new JsonObject();
        obj.addProperty("name", name);
        obj.addProperty("description", description);
        JsonArray argsArr = new JsonArray();
        if (arguments != null) {
            for (PromptArgument arg : arguments) {
                argsArr.add(arg.toJson());
            }
        }
        obj.add("arguments", argsArr);
        return obj;
    }

    /**
     * 构建符合 MCP `prompts/get` 规范的单条用户提示词消息结果。
     *
     * @param description 提示词描述
     * @param userPrompt  组装后的完整用户提示词文本
     * @return JsonObject 响应结果
     */
    public static JsonObject createPromptResult(String description, String userPrompt) {
        JsonObject root = new JsonObject();
        root.addProperty("description", description != null ? description : "");
        JsonArray messages = new JsonArray();
        JsonObject msg = new JsonObject();
        msg.addProperty("role", "user");
        JsonObject content = new JsonObject();
        content.addProperty("type", "text");
        content.addProperty("text", userPrompt != null ? userPrompt : "");
        msg.add("content", content);
        messages.add(msg);
        root.add("messages", messages);
        return root;
    }
}
