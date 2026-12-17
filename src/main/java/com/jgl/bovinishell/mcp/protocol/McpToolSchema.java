package com.jgl.bovinishell.mcp.protocol;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.jgl.bovinishell.mcp.core.McpToolKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MCP 工具定义与调用结果封装模型。
 * <p>
 * 提供链式 JSON Schema 构建器、MCP 2025 {@link McpToolAnnotations} 风险提示注解
 * 以及结构化/多模态（文本 + 图片 + {@code structuredContent}）结果封装。
 */
public record McpToolSchema(
        String name,
        String description,
        JsonObject inputSchema,
        McpToolAnnotations annotations
) {
    /**
     * 兼容 3 参数构造器（默认不显式指定 annotations，可由注册表按 {@link McpToolKind} 自动推导）。
     */
    public McpToolSchema(String name, String description, JsonObject inputSchema) {
        this(name, description, inputSchema, null);
    }

    /**
     * 返回附加指定注解后的新工具 Schema 副本。
     */
    public McpToolSchema withAnnotations(McpToolAnnotations newAnnotations) {
        return new McpToolSchema(name, description, inputSchema, newAnnotations);
    }

    /**
     * MCP 2025 工具行为风险提示注解（供 Claude Code / Cursor / Antigravity 等客户端渲染确认提示）。
     *
     * @param readOnlyHint    是否纯只读无副作用
     * @param destructiveHint 是否可能产生破坏性变更
     * @param idempotentHint  重复执行是否幂等
     * @param openWorldHint   是否与外部网络/远端主机交互
     */
    public record McpToolAnnotations(
            boolean readOnlyHint,
            boolean destructiveHint,
            boolean idempotentHint,
            boolean openWorldHint
    ) {
        /**
         * 根据 {@link McpToolKind} 推导默认标准注解。
         */
        public static McpToolAnnotations fromToolKind(McpToolKind kind) {
            if (kind == null) {
                return new McpToolAnnotations(false, true, false, true);
            }
            return switch (kind) {
                case READ -> new McpToolAnnotations(true, false, true, true);
                case EXEC, PTY_INPUT, FILE_OPERATION -> new McpToolAnnotations(false, true, false, true);
                case SESSION_MUTATE -> new McpToolAnnotations(false, false, true, true);
                case LOCAL_WRITE -> new McpToolAnnotations(false, false, true, false);
            };
        }

        public JsonObject toJson() {
            JsonObject obj = new JsonObject();
            obj.addProperty("readOnlyHint", readOnlyHint);
            obj.addProperty("destructiveHint", destructiveHint);
            obj.addProperty("idempotentHint", idempotentHint);
            obj.addProperty("openWorldHint", openWorldHint);
            return obj;
        }
    }

    /**
     * 将当前工具定义序列化为符合 MCP `tools/list` 规范的 JsonObject。
     *
     * @return 工具描述 JsonObject
     */
    public JsonObject toJson() {
        JsonObject obj = new JsonObject();
        obj.addProperty("name", name);
        obj.addProperty("description", description);
        obj.add("inputSchema", inputSchema != null ? inputSchema : SchemaBuilder.object().build());
        if (annotations != null) {
            obj.add("annotations", annotations.toJson());
        }
        return obj;
    }

    /**
     * 轻量级 JSON Schema 链式构建器。
     */
    public static final class SchemaBuilder {
        private final Map<String, JsonObject> properties = new LinkedHashMap<>();
        private final List<String> requiredFields = new ArrayList<>();

        private SchemaBuilder() {
        }

        /**
         * 创建 object 类型的 Schema 构建器。
         *
         * @return SchemaBuilder 实例
         */
        public static SchemaBuilder object() {
            return new SchemaBuilder();
        }

        /**
         * 添加字符串类型参数声明。
         *
         * @param name        参数名
         * @param description 参数说明
         * @param required    是否必填
         * @return 当前构建器
         */
        public SchemaBuilder addString(String name, String description, boolean required) {
            JsonObject prop = new JsonObject();
            prop.addProperty("type", "string");
            prop.addProperty("description", description);
            properties.put(name, prop);
            if (required) {
                requiredFields.add(name);
            }
            return this;
        }

        /**
         * 添加枚举字符串类型参数声明。
         *
         * @param name        参数名
         * @param description 参数说明
         * @param enumValues  可选枚举值列表
         * @param required    是否必填
         * @return 当前构建器
         */
        public SchemaBuilder addEnumString(String name, String description, List<String> enumValues, boolean required) {
            JsonObject prop = new JsonObject();
            prop.addProperty("type", "string");
            prop.addProperty("description", description);
            JsonArray arr = new JsonArray();
            if (enumValues != null) {
                for (String val : enumValues) {
                    arr.add(val);
                }
            }
            prop.add("enum", arr);
            properties.put(name, prop);
            if (required) {
                requiredFields.add(name);
            }
            return this;
        }

        /**
         * 添加整型参数声明。
         *
         * @param name        参数名
         * @param description 参数说明
         * @param required    是否必填
         * @return 当前构建器
         */
        public SchemaBuilder addInteger(String name, String description, boolean required) {
            JsonObject prop = new JsonObject();
            prop.addProperty("type", "integer");
            prop.addProperty("description", description);
            properties.put(name, prop);
            if (required) {
                requiredFields.add(name);
            }
            return this;
        }

        /**
         * 添加布尔类型参数声明。
         *
         * @param name        参数名
         * @param description 参数说明
         * @param required    是否必填
         * @return 当前构建器
         */
        public SchemaBuilder addBoolean(String name, String description, boolean required) {
            JsonObject prop = new JsonObject();
            prop.addProperty("type", "boolean");
            prop.addProperty("description", description);
            properties.put(name, prop);
            if (required) {
                requiredFields.add(name);
            }
            return this;
        }

        /**
         * 构建最终的 JSON Schema 对象。
         *
         * @return JsonObject 格式的 inputSchema
         */
        public JsonObject build() {
            JsonObject schema = new JsonObject();
            schema.addProperty("type", "object");
            JsonObject props = new JsonObject();
            for (Map.Entry<String, JsonObject> entry : properties.entrySet()) {
                props.add(entry.getKey(), entry.getValue());
            }
            schema.add("properties", props);
            if (!requiredFields.isEmpty()) {
                JsonArray req = new JsonArray();
                for (String field : requiredFields) {
                    req.add(field);
                }
                schema.add("required", req);
            }
            return schema;
        }
    }

    /**
     * MCP 多模态图片内容块（例如 VNC/RDP 远程桌面截图）。
     *
     * @param base64Data Base64 编码的图片二进制数据
     * @param mimeType   MIME 类型（如 {@code image/png}）
     */
    public record McpImageContent(String base64Data, String mimeType) {
        public JsonObject toJson() {
            JsonObject item = new JsonObject();
            item.addProperty("type", "image");
            item.addProperty("data", base64Data != null ? base64Data : "");
            item.addProperty("mimeType", (mimeType != null && !mimeType.isBlank()) ? mimeType : "image/png");
            return item;
        }
    }

    /**
     * MCP 工具调用的执行结果封装（兼容纯文本、MCP 2025 {@code structuredContent} 与图片内容块）。
     *
     * @param text              返回的文本内容
     * @param isError           是否为错误结果
     * @param structuredContent 可选的结构化 JSON 结果对象（供支持 MCP 2025 的客户端直接消费）
     * @param images            可选的多模态图片内容列表
     */
    public record McpToolCallResult(
            String text,
            boolean isError,
            JsonObject structuredContent,
            List<McpImageContent> images
    ) {
        public McpToolCallResult {
            images = images != null ? Collections.unmodifiableList(new ArrayList<>(images)) : List.of();
        }

        /**
         * 兼容双参数构造器。
         */
        public McpToolCallResult(String text, boolean isError) {
            this(text, isError, null, List.of());
        }

        /**
         * 创建成功调用结果。
         *
         * @param text 输出文本或序列化后的 JSON 字符串
         * @return McpToolCallResult 实例
         */
        public static McpToolCallResult success(String text) {
            return new McpToolCallResult(text != null ? text : "", false, null, List.of());
        }

        /**
         * 创建带结构化负载的成功调用结果。
         *
         * @param text              人类/模型可读文本摘要
         * @param structuredContent 结构化 JSON 数据对象
         * @return McpToolCallResult 实例
         */
        public static McpToolCallResult success(String text, JsonObject structuredContent) {
            return new McpToolCallResult(text != null ? text : "", false, structuredContent, List.of());
        }

        /**
         * 创建带多模态图片内容块的成功调用结果。
         *
         * @param text   文本说明
         * @param images 图片内容块列表
         * @return McpToolCallResult 实例
         */
        public static McpToolCallResult successWithImages(String text, List<McpImageContent> images) {
            return new McpToolCallResult(text != null ? text : "", false, null, images);
        }

        /**
         * 创建失败调用结果。
         *
         * @param errorMsg 错误原因文本
         * @return McpToolCallResult 实例
         */
        public static McpToolCallResult error(String errorMsg) {
            return new McpToolCallResult(errorMsg != null ? errorMsg : "Tool execution failed", true, null, List.of());
        }

        /**
         * 创建带结构化负载的失败调用结果（如命令退出码非零但仍保留 stdout/stderr 细节）。
         *
         * @param errorMsg          错误原因文本
         * @param structuredContent 结构化诊断 JSON
         * @return McpToolCallResult 实例
         */
        public static McpToolCallResult error(String errorMsg, JsonObject structuredContent) {
            return new McpToolCallResult(errorMsg != null ? errorMsg : "Tool execution failed", true, structuredContent, List.of());
        }

        /**
         * 转换为符合 MCP `tools/call` 响应规范的 JsonObject。
         *
         * @return 包含 content 数组、isError 及可选 structuredContent 的 JsonObject
         */
        public JsonObject toJson() {
            JsonObject result = new JsonObject();
            JsonArray content = new JsonArray();
            JsonObject item = new JsonObject();
            item.addProperty("type", "text");
            item.addProperty("text", text != null ? text : "");
            content.add(item);
            if (images != null) {
                for (McpImageContent img : images) {
                    if (img != null) {
                        content.add(img.toJson());
                    }
                }
            }
            result.add("content", content);
            result.addProperty("isError", isError);
            if (structuredContent != null) {
                result.add("structuredContent", structuredContent);
            }
            return result;
        }
    }
}
