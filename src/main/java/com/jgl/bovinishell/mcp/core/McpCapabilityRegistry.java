package com.jgl.bovinishell.mcp.core;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.mcp.protocol.McpPromptSchema;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema;
import com.jgl.bovinishell.mcp.protocol.McpResourceSchema.McpResourceTemplateSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

/**
 * MCP 核心能力注册表。
 * <p>
 * 汇总管理所有通过 Guice Multibinder 注入或动态注册的 {@link McpToolHandler}、
 * {@link McpResourceProvider} 与 {@link McpPromptProvider}，供内外双端统一检索与调用。
 */
@Singleton
public class McpCapabilityRegistry {
    private static final Logger log = LoggerFactory.getLogger(McpCapabilityRegistry.class);

    /**
     * 不可变工具目录快照：确保同一时刻 {@code tools/list} 暴露清单与 {@code tools/call} 白名单完全一致。
     *
     * @param schemas         按名称排序的已启用工具 Schema 列表
     * @param allowedHandlers 允许被调用的已启用工具处理器映射
     */
    public record ToolCatalogSnapshot(
            List<McpToolSchema> schemas,
            Map<String, McpToolHandler> allowedHandlers
    ) {
    }

    private final Map<String, McpToolHandler> toolMap = new ConcurrentHashMap<>();
    private final List<McpResourceProvider> resourceProviders = new CopyOnWriteArrayList<>();
    private final Map<String, McpPromptProvider> promptMap = new ConcurrentHashMap<>();
    private final AtomicReference<ToolCatalogSnapshot> lastCatalogSnapshot = new AtomicReference<>();

    /**
     * 通过 Guice 注入集合初始化 MCP 能力注册表。
     *
     * @param tools     注入的工具集合
     * @param resources 注入的资源提供者集合
     * @param prompts   注入的提示词模板集合
     */
    @Inject
    public McpCapabilityRegistry(
            Set<McpToolHandler> tools,
            Set<McpResourceProvider> resources,
            Set<McpPromptProvider> prompts
    ) {
        if (tools != null) {
            for (McpToolHandler tool : tools) {
                registerTool(tool);
            }
        }
        if (resources != null) {
            for (McpResourceProvider provider : resources) {
                registerResourceProvider(provider);
            }
        }
        if (prompts != null) {
            for (McpPromptProvider prompt : prompts) {
                registerPromptProvider(prompt);
            }
        }
        log.info("Initialized McpCapabilityRegistry with {} tools, {} resource providers, {} prompts",
                toolMap.size(), resourceProviders.size(), promptMap.size());
    }

    /**
     * 构造空注册表（供无容器快速测试使用）。
     */
    public McpCapabilityRegistry() {
    }

    /**
     * 注册单个 MCP 工具处理器。
     *
     * @param handler 工具处理器实例
     */
    public void registerTool(McpToolHandler handler) {
        if (handler != null && handler.getSchema() != null && handler.getSchema().name() != null) {
            toolMap.put(handler.getSchema().name(), handler);
        }
    }

    /**
     * 注册 MCP 资源提供者。
     *
     * @param provider 资源提供者实例
     */
    public void registerResourceProvider(McpResourceProvider provider) {
        if (provider != null && !resourceProviders.contains(provider)) {
            resourceProviders.add(provider);
        }
    }

    /**
     * 注册 MCP 提示词模板提供者。
     *
     * @param provider 提示词提供者实例
     */
    public void registerPromptProvider(McpPromptProvider provider) {
        if (provider != null && provider.getSchema() != null && provider.getSchema().name() != null) {
            promptMap.put(provider.getSchema().name(), provider);
        }
    }

    /**
     * 生成当前所有已启用工具的不可变目录快照并原子更新缓存。
     *
     * @return 不可变工具目录快照
     */
    public ToolCatalogSnapshot snapshotEnabledTools() {
        List<McpToolHandler> enabled = new ArrayList<>();
        for (McpToolHandler handler : toolMap.values()) {
            if (handler.isEnabled() && handler.getSchema() != null && handler.getSchema().name() != null) {
                enabled.add(handler);
            }
        }
        enabled.sort(Comparator.comparing(h -> h.getSchema().name()));
        List<McpToolSchema> schemas = new ArrayList<>(enabled.size());
        Map<String, McpToolHandler> allowed = new LinkedHashMap<>(enabled.size());
        for (McpToolHandler handler : enabled) {
            McpToolSchema schema = handler.getSchema();
            if (schema.annotations() == null) {
                schema = schema.withAnnotations(McpToolSchema.McpToolAnnotations.fromToolKind(handler.getToolKind()));
            }
            schemas.add(schema);
            allowed.put(schema.name(), handler);
        }
        ToolCatalogSnapshot snapshot = new ToolCatalogSnapshot(
                Collections.unmodifiableList(schemas),
                Collections.unmodifiableMap(allowed)
        );
        lastCatalogSnapshot.set(snapshot);
        return snapshot;
    }

    /**
     * 获取按名称排序的所有已启用工具定义。
     *
     * @return 工具 Schema 列表
     */
    public List<McpToolSchema> listTools() {
        return snapshotEnabledTools().schemas();
    }

    /**
     * 根据工具名称获取对应的处理器（仅返回已注册且 {@link McpToolHandler#isEnabled()} 为 true 的工具）。
     *
     * @param toolName 工具名称
     * @return 匹配的已启用 McpToolHandler，未找到或已禁用时返回 null
     */
    public McpToolHandler getTool(String toolName) {
        if (toolName == null) {
            return null;
        }
        McpToolHandler handler = toolMap.get(toolName);
        if (handler == null || !handler.isEnabled()) {
            return null;
        }
        return handler;
    }

    /**
     * 汇总获取所有已注册的资源定义列表。
     *
     * @return 资源 Schema 列表
     */
    public List<McpResourceSchema> listResources() {
        List<McpResourceSchema> list = new ArrayList<>();
        for (McpResourceProvider provider : resourceProviders) {
            List<McpResourceSchema> items = provider.listResources();
            if (items != null) {
                list.addAll(items);
            }
        }
        return list;
    }

    /**
     * 汇总获取所有已注册的参数化资源模板列表。
     *
     * @return 资源模板 Schema 列表
     */
    public List<McpResourceTemplateSchema> listResourceTemplates() {
        List<McpResourceTemplateSchema> list = new ArrayList<>();
        for (McpResourceProvider provider : resourceProviders) {
            List<McpResourceTemplateSchema> items = provider.listResourceTemplates();
            if (items != null) {
                list.addAll(items);
            }
        }
        return list;
    }

    /**
     * 查找支持指定 URI 的资源提供者。
     *
     * @param uri 目标资源 URI
     * @return 匹配的 McpResourceProvider，未找到时返回 null
     */
    public McpResourceProvider findResourceProvider(String uri) {
        if (uri == null) {
            return null;
        }
        for (McpResourceProvider provider : resourceProviders) {
            if (provider.supports(uri)) {
                return provider;
            }
        }
        return null;
    }

    /**
     * 获取按名称排序的所有提示词模板定义。
     *
     * @return 提示词 Schema 列表
     */
    public List<McpPromptSchema> listPrompts() {
        List<McpPromptSchema> list = new ArrayList<>();
        for (McpPromptProvider provider : promptMap.values()) {
            list.add(provider.getSchema());
        }
        list.sort(Comparator.comparing(McpPromptSchema::name));
        return list;
    }

    /**
     * 根据名称获取提示词模板提供者。
     *
     * @param name 提示词名称
     * @return 匹配的 McpPromptProvider，未找到时返回 null
     */
    public McpPromptProvider getPromptProvider(String name) {
        if (name == null) {
            return null;
        }
        return promptMap.get(name);
    }
}
