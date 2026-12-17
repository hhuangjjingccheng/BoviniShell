package com.jgl.bovinishell.mcp.protocol;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * MCP 资源 (Resource) 定义与读取内容模型。
 *
 * @param uri         资源唯一标识 URI（如 bovini://sessions/active）
 * @param name        资源显示名称
 * @param description 资源用途描述
 * @param mimeType    内容 MIME 类型（如 application/json 或 text/plain）
 */
public record McpResourceSchema(
        String uri,
        String name,
        String description,
        String mimeType
) {
    /**
     * 序列化为符合 MCP `resources/list` 规范的 JsonObject。
     *
     * @return 资源元数据 JsonObject
     */
    public JsonObject toJson() {
        JsonObject obj = new JsonObject();
        obj.addProperty("uri", uri);
        obj.addProperty("name", name);
        obj.addProperty("description", description);
        obj.addProperty("mimeType", mimeType != null ? mimeType : "text/plain");
        return obj;
    }

    /**
     * MCP 参数化资源模板定义（供 {@code resources/templates/list} 暴露 RFC 6570 URI 模板）。
     *
     * @param uriTemplate 参数化 URI 模板（如 {@code bovini://sessions/{tabId}/screen}）
     * @param name        模板名称
     * @param description 模板用途说明
     * @param mimeType    返回 MIME 类型
     */
    public record McpResourceTemplateSchema(
            String uriTemplate,
            String name,
            String description,
            String mimeType
    ) {
        public JsonObject toJson() {
            JsonObject obj = new JsonObject();
            obj.addProperty("uriTemplate", uriTemplate);
            obj.addProperty("name", name);
            obj.addProperty("description", description);
            obj.addProperty("mimeType", mimeType != null ? mimeType : "text/plain");
            return obj;
        }
    }

    /**
     * 资源读取返回内容封装。
     *
     * @param uri      资源 URI
     * @param mimeType 内容类型
     * @param text     文本内容
     */
    public record McpResourceContent(String uri, String mimeType, String text) {
        /**
         * 转换为符合 MCP `resources/read` 规范的 JsonObject。
         *
         * @return 包含 contents 数组的 JsonObject
         */
        public JsonObject toReadResultJson() {
            JsonObject root = new JsonObject();
            JsonArray contents = new JsonArray();
            JsonObject item = new JsonObject();
            item.addProperty("uri", uri);
            item.addProperty("mimeType", mimeType != null ? mimeType : "text/plain");
            item.addProperty("text", text != null ? text : "");
            contents.add(item);
            root.add("contents", contents);
            return root;
        }
    }
}
