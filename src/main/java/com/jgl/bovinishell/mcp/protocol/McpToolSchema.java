package com.jgl.bovinishell.mcp.protocol;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MCP 工具定义与调用结果封装模型。
 * <p>
 * 提供链式 JSON Schema 构建器，便于各运维工具声明强类型的输入参数约束。
 */
public record McpToolSchema(
        String name,
        String description,
        JsonObject inputSchema
) {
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
     * MCP 工具调用的执行结果封装。
     *
     * @param text    返回的文本内容
     * @param isError 是否为错误结果
     */
    public record McpToolCallResult(String text, boolean isError) {
        /**
         * 创建成功调用结果。
         *
         * @param text 输出文本或序列化后的 JSON 字符串
         * @return McpToolCallResult 实例
         */
        public static McpToolCallResult success(String text) {
            return new McpToolCallResult(text != null ? text : "", false);
        }

        /**
         * 创建失败调用结果。
         *
         * @param errorMsg 错误原因文本
         * @return McpToolCallResult 实例
         */
        public static McpToolCallResult error(String errorMsg) {
            return new McpToolCallResult(errorMsg != null ? errorMsg : "Tool execution failed", true);
        }

        /**
         * 转换为符合 MCP `tools/call` 响应规范的 JsonObject。
         *
         * @return 包含 content 数组的 JsonObject
         */
        public JsonObject toJson() {
            JsonObject result = new JsonObject();
            JsonArray content = new JsonArray();
            JsonObject item = new JsonObject();
            item.addProperty("type", "text");
            item.addProperty("text", text != null ? text : "");
            content.add(item);
            result.add("content", content);
            result.addProperty("isError", isError);
            return result;
        }
    }
}
