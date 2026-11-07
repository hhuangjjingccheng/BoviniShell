package com.jgl.bovinishell.mcp.protocol;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

/**
 * JSON-RPC 2.0 协议消息构建与解析工具类。
 * <p>
 * 遵循 MCP 标准规范，基于项目内置的 Gson 库完成零额外依赖的请求解析与响应组装。
 */
public final class JsonRpcMessage {
    /**
     * JSON-RPC 协议固定版本标识
     */
    public static final String JSONRPC_VERSION = "2.0";

    /**
     * 标准错误码：JSON 解析失败
     */
    public static final int ERR_PARSE_ERROR = -32700;
    /**
     * 标准错误码：无效的 JSON-RPC 请求结构
     */
    public static final int ERR_INVALID_REQUEST = -32600;
    /**
     * 标准错误码：未找到目标方法
     */
    public static final int ERR_METHOD_NOT_FOUND = -32601;
    /**
     * 标准错误码：方法参数不合法
     */
    public static final int ERR_INVALID_PARAMS = -32602;
    /**
     * 标准错误码：服务器内部执行异常
     */
    public static final int ERR_INTERNAL_ERROR = -32603;
    /**
     * MCP 扩展错误码：被安全护栏拒绝或未获人工批准
     */
    public static final int ERR_SECURITY_REJECTED = -32001;

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private JsonRpcMessage() {
    }

    /**
     * 获取共享的 Gson 序列化器实例。
     *
     * @return Gson 实例
     */
    public static Gson gson() {
        return GSON;
    }

    /**
     * 构建标准 JSON-RPC 2.0 成功响应对象。
     *
     * @param id     请求 ID 元素
     * @param result 结果 JSON 元素
     * @return 封装后的 JsonObject 响应
     */
    public static JsonObject createResult(JsonElement id, JsonElement result) {
        JsonObject resp = new JsonObject();
        resp.addProperty("jsonrpc", JSONRPC_VERSION);
        resp.add("id", id != null ? id : JsonNull.INSTANCE);
        resp.add("result", result != null ? result : new JsonObject());
        return resp;
    }

    /**
     * 构建标准 JSON-RPC 2.0 错误响应对象。
     *
     * @param id      请求 ID 元素
     * @param code    错误码
     * @param message 错误描述信息
     * @return 封装后的 JsonObject 错误响应
     */
    public static JsonObject createError(JsonElement id, int code, String message) {
        JsonObject resp = new JsonObject();
        resp.addProperty("jsonrpc", JSONRPC_VERSION);
        resp.add("id", id != null ? id : JsonNull.INSTANCE);
        JsonObject err = new JsonObject();
        err.addProperty("code", code);
        err.addProperty("message", message != null ? message : "Unknown error");
        resp.add("error", err);
        return resp;
    }
}
