package com.jgl.bovinishell.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.tools.RagSearchTool;
import com.jgl.bovinishell.playbook.JsonPlaybookRepository;
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.PlaybookExecutionEngine;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.playbook.RunbookPlaybookBridge;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.rag.model.KnowledgeChunk;
import com.jgl.bovinishell.rag.model.RagSearchHit;
import com.jgl.bovinishell.rag.model.RagSourceType;
import com.jgl.bovinishell.ui.rag.KnowledgeBaseSidePanel;
import com.jgl.bovinishell.utils.I18nUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 运维知识库与自动化运维剧本融合工作台 (OpsHub) 全链路三阶段综合测试。
 */
@DisplayName("运维知识库 + 自动化剧本合二为一 (OpsHub) 三阶段全链路验收测试")
class OpsHubUnificationTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("Phase 1: HybridRagQueryEngine 索引 Playbook 且 MCP bovini_rag_search 透出 playbookId")
    void testPhase1UnifiedRagIndexesPlaybookAndExposesPlaybookIdViaMcp() throws Exception {
        Path ws = tempDir.resolve("phase1-ws");
        JsonPlaybookRepository pbRepo = new JsonPlaybookRepository(ws.toString());
        Playbook pb = new Playbook("Nginx 502 快速自愈剧本", "检测上游端口并平滑重载 Nginx");
        pb.getSteps().add(new PlaybookStep("检查配置", "nginx -t", "", "successful"));
        pb.getSteps().add(new PlaybookStep("平滑重载", "systemctl reload nginx", "", ""));
        pbRepo.save(pb);

        try (HybridRagQueryEngine engine = new HybridRagQueryEngine(ws, pbRepo)) {
            int chunks = engine.rebuildIndex();
            assertTrue(chunks > 0);

            List<RagSearchHit> pbOnly = engine.listBySourceTypes(Set.of(RagSourceType.PLAYBOOK), 20);
            assertTrue(pbOnly.stream().anyMatch(h -> pb.getId().equals(h.chunk().sourcePath())),
                    "按 PLAYBOOK 来源浏览应包含新建的 Nginx 502 快速自愈剧本");

            McpSecurityGateway gateway = new McpSecurityGateway(null, null);
            RagSearchTool tool = new RagSearchTool(engine, gateway);
            JsonObject args = new JsonObject();
            args.addProperty("query", "Nginx 502 快速自愈 systemctl reload");
            args.addProperty("topK", 5);
            McpToolCallResult res = tool.execute(args, new McpExecutionContext("ops-hub-test"));
            assertFalse(res.isError());

            JsonObject payload = JsonParser.parseString(res.text()).getAsJsonObject();
            JsonArray hits = payload.getAsJsonArray("hits");
            boolean foundPlaybookId = false;
            for (int i = 0; i < hits.size(); i++) {
                JsonObject item = hits.get(i).getAsJsonObject();
                if ("PLAYBOOK".equals(item.get("sourceType").getAsString())
                        && item.has("playbookId")
                        && pb.getId().equals(item.get("playbookId").getAsString())) {
                    foundPlaybookId = true;
                    break;
                }
            }
            assertTrue(foundPlaybookId, "bovini_rag_search 命中剧本时必须返回 playbookId 供 AI Agent 串联调用 bovini_playbook_run");
        }
    }

    @Test
    @DisplayName("Phase 3 Core: RunbookPlaybookBridge 双向转换 (<var> <-> ${VAR} 与敏感信息脱敏)")
    void testPhase3BidirectionalRunbookPlaybookBridge() {
        String md = """
                # Redis 慢查询与内存排查手册

                ## 1. 检查连接与内存水位
                ```bash
                redis-cli -h <redis-host> -p <port> info memory
                ```

                ## 2. 仅注释块（应被忽略）
                ```bash
                # just a comment
                ```

                ## 3. 查看慢日志 TopN
                ```sh
                redis-cli -h ${REDIS_HOST} slowlog get <top_n>
                ```
                """;

        Playbook converted = RunbookPlaybookBridge.fromRunbookMarkdown("Fallback", md);
        assertEquals("Redis 慢查询与内存排查手册", converted.getName());
        assertEquals(2, converted.getSteps().size(), "应精确提取 2 个可执行 Shell 步骤并跳过纯注释块");
        assertEquals("1. 检查连接与内存水位", converted.getSteps().get(0).getName());
        assertEquals("redis-cli -h ${REDIS_HOST} -p ${PORT} info memory", converted.getSteps().get(0).getCommand());
        assertEquals("redis-cli -h ${REDIS_HOST} slowlog get ${TOP_N}", converted.getSteps().get(1).getCommand());
        assertTrue(converted.getVariables().containsKey("REDIS_HOST"));
        assertTrue(converted.getVariables().containsKey("PORT"));
        assertTrue(converted.getVariables().containsKey("TOP_N"));

        // 反向导出为 Markdown 并验证凭据脱敏
        converted.getSteps().get(0).setPreCheck("command -v redis-cli");
        converted.getSteps().get(0).setExpectedRegex("used_memory_human");
        converted.getSteps().add(new PlaybookStep("带密钥命令", "export OPENAI_API_KEY=sk-proj-1234567890abcdefghijklmnopqrstuvwxyzABCD", "", ""));

        String exportedMd = RunbookPlaybookBridge.toRunbookMarkdown(converted);
        assertTrue(exportedMd.contains("## 1. 1. 检查连接与内存水位") || exportedMd.contains("检查连接与内存水位"));
        assertTrue(exportedMd.contains("Pre-check: `command -v redis-cli`"));
        assertTrue(exportedMd.contains("Expected Regex: `used_memory_human`"));
        assertTrue(exportedMd.contains("${REDIS_HOST}"));
        assertFalse(exportedMd.contains("sk-proj-1234567890"), "导出为知识文档时必须对明文密钥执行脱敏");
        assertTrue(exportedMd.contains("[REDACTED_BY_BOVINISHELL]"));
    }

    @Test
    @DisplayName("Phase 2+3 UI: 右侧栏图标收敛、ToolWindowManager 别名路由与 OpsHub 双向卡片联动")
    void testPhase2And3OpsHubUiUnificationAndCrossTabWorkflow() throws Exception {
        Path ws = tempDir.resolve("ui-hub-ws");
        JsonPlaybookRepository pbRepo = new JsonPlaybookRepository(ws.toString());
        Playbook targetPb = new Playbook("一键磁盘清理剧本", "清理过期日志并检查 df");
        targetPb.getSteps().add(new PlaybookStep("检查空间", "df -h", "", ""));
        pbRepo.save(targetPb);

        Path mdFile = tempDir.resolve("k8s-oom.md");
        Files.writeString(mdFile, """
                # K8s Pod OOMKill 排查
                ## 1. 查看 OOM 事件
                ```bash
                kubectl describe pod <pod-name> -n <namespace>
                ```
                """, StandardCharsets.UTF_8);

        // 1. 验证 FarRightBarPanel 合并后的单入口与向后兼容 getter
        FarRightBarPanel rightBar = new FarRightBarPanel();
        assertNotNull(rightBar.getOpsHubIcon());
        assertSame(rightBar.getOpsHubIcon(), rightBar.getPlaybookIcon());
        assertSame(rightBar.getOpsHubIcon(), rightBar.getKnowledgeBaseIcon());

        AtomicReference<String> toggledId = new AtomicReference<>();
        EventBusManager.Subscription sub = EventBusManager.subscribe(ToggleToolWindowEvent.class, e -> toggledId.set(e.getToolWindowId()));
        try {
            SwingUtilities.invokeAndWait(() -> rightBar.getOpsHubIcon().doClick());
            assertEquals("OpsHub", toggledId.get(), "点击右侧统一图标应派发 ToggleToolWindowEvent(\"OpsHub\")");
        } finally {
            sub.unsubscribe();
        }

        // 2. 验证 OpsHubSidePanel 组合视图、别名路由、剧本卡片跳转与 Runbook -> Playbook 转换
        AtomicReference<OpsHubSidePanel> hubRef = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            PlaybookPanel pbPanel = new PlaybookPanel(null, pbRepo, new PlaybookExecutionEngine());
            KnowledgeBaseSidePanel kbPanel = new KnowledgeBaseSidePanel();
            OpsHubSidePanel hub = new OpsHubSidePanel(null, pbPanel, kbPanel);
            hubRef.set(hub);

            assertFalse(pbPanel.isCardChromeEnabled(), "嵌入 OpsHub 的子面板应关闭独立圆角外框防双层叠底");
            assertFalse(kbPanel.isCardChromeEnabled(), "嵌入 OpsHub 的知识面板应关闭独立圆角外框防双层叠底");
            assertTrue(hub.isKnowledgeTabActive(), "OpsHub 默认应展示知识检索视图");

            // 验证顶部「知识检索」「剧本编排」字号与 McpMonitorPanel「MCP 服务」(12.5f) 严格一致且在 28px 标题净高内垂直居中
            assertEquals(12.5f, hub.getKnowledgeTabBtn().getFont().getSize2D(), 0.01f);
            assertEquals(12.5f, hub.getPlaybookTabBtn().getFont().getSize2D(), 0.01f);
            assertEquals(28, hub.getKnowledgeTabBtn().getPreferredSize().height);
            assertEquals(28, hub.getPlaybookTabBtn().getPreferredSize().height);

            // ToolWindowManager 别名兼容路由校验
            JPanel leftAnchor = new JPanel();
            JPanel rightAnchor = new JPanel();
            JPanel bottomAnchor = new JPanel();
            JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftAnchor, new JPanel());
            JSplitPane horizSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, mainSplit, rightAnchor);
            JSplitPane verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, horizSplit, bottomAnchor);
            ToolWindowManager twm = new ToolWindowManager(mainSplit, horizSplit, verticalSplit, leftAnchor, rightAnchor, bottomAnchor);
            twm.registerToolWindow("OpsHub", "right", hub);
            twm.registerToolWindowAlias("KnowledgeBase", "OpsHub", hub::showKnowledgeTab, hub::isKnowledgeTabActive);
            twm.registerToolWindowAlias("Playbook", "OpsHub", hub::showPlaybookTab, hub::isPlaybookTabActive);

            twm.toggleToolWindow("Playbook");
            assertTrue(rightAnchor.isVisible(), "通过旧 ID 'Playbook' 应展开统一 OpsHub 抽屉");
            assertTrue(hub.isPlaybookTabActive(), "通过旧 ID 'Playbook' 应自动切换至剧本编排 Tab");

            twm.toggleToolWindow("KnowledgeBase");
            assertTrue(rightAnchor.isVisible(), "切至 'KnowledgeBase' 时抽屉应保持展开并切回知识检索 Tab");
            assertTrue(hub.isKnowledgeTabActive());

            twm.toggleToolWindow("KnowledgeBase");
            assertFalse(rightAnchor.isVisible(), "在同一 Tab 再次触发旧 ID 应正常收起抽屉");

            // 渲染混合命中卡片（1 张 Playbook 卡片 + 1 张 Runbook 卡片）
            KnowledgeChunk pbChunk = new KnowledgeChunk(
                    "playbook:" + targetPb.getId() + "#0",
                    "playbook:" + targetPb.getId(),
                    RagSourceType.PLAYBOOK,
                    targetPb.getName(),
                    targetPb.getName() + " (1 steps)",
                    "清理过期日志并检查 df",
                    "df -h",
                    targetPb.getId(),
                    1, 1, List.of("playbook"), System.currentTimeMillis()
            );
            KnowledgeChunk mdChunk = new KnowledgeChunk(
                    "runbook:k8s-oom.md#0",
                    "runbook:k8s-oom.md",
                    RagSourceType.RUNBOOK,
                    "K8s Pod OOMKill 排查",
                    "K8s Pod OOMKill 排查 > 1. 查看 OOM 事件",
                    "查看 Pod OOM 事件",
                    "kubectl describe pod <pod-name> -n <namespace>",
                    mdFile.toAbsolutePath().toString(),
                    1, 5, List.of("k8s"), System.currentTimeMillis()
            );
            kbPanel.renderHits(List.of(
                    new RagSearchHit(pbChunk, 0.9, 5.0, 0.9, pbChunk.content()),
                    new RagSearchHit(mdChunk, 0.8, 4.0, 0.8, mdChunk.content())
            ));

            List<String> texts = collectButtonTexts(kbPanel);
            assertTrue(texts.contains(I18nUtils.getString(I18nKeys.OPS_HUB_BTN_RUN_PLAYBOOK)), "剧本卡片应显示『执行剧本』按钮");
            assertTrue(texts.contains(I18nUtils.getString(I18nKeys.OPS_HUB_BTN_EDIT_PLAYBOOK)), "剧本卡片应显示『编辑』按钮");
            assertTrue(texts.contains(I18nUtils.getString(I18nKeys.OPS_HUB_BTN_CONVERT_TO_PLAYBOOK)), "知识卡片应显示『转为剧本』按钮");

            // 测试从检索卡片跳转编辑指定剧本
            hub.openPlaybook(targetPb.getId(), false);
            assertTrue(hub.isPlaybookTabActive());
            assertNotNull(pbPanel.getCurrentPlaybook());
            assertEquals(targetPb.getId(), pbPanel.getCurrentPlaybook().getId());

            // 触发 Runbook -> Playbook 异步转换
            hub.showKnowledgeTab();
            hub.convertChunkToPlaybook(mdChunk);
        });

        // 等待虚拟线程转换并回投 EDT 完成
        OpsHubSidePanel hub = hubRef.get();
        long deadline = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < deadline) {
            boolean[] done = {false};
            SwingUtilities.invokeAndWait(() -> done[0] = hub.isPlaybookTabActive()
                    && hub.getPlaybookPanel().getCurrentPlaybook() != null
                    && "K8s Pod OOMKill 排查".equals(hub.getPlaybookPanel().getCurrentPlaybook().getName()));
            if (done[0]) {
                break;
            }
            Thread.sleep(30);
        }

        CountDownLatch latch = new CountDownLatch(1);
        SwingUtilities.invokeLater(() -> {
            assertTrue(hub.isPlaybookTabActive(), "知识文档转为剧本后应自动切至剧本编排视图");
            Playbook created = hub.getPlaybookPanel().getCurrentPlaybook();
            assertNotNull(created);
            assertEquals("K8s Pod OOMKill 排查", created.getName());
            assertEquals(1, created.getSteps().size());
            assertEquals("kubectl describe pod ${POD_NAME} -n ${NAMESPACE}", created.getSteps().get(0).getCommand());
            latch.countDown();
        });
        assertTrue(latch.await(5, TimeUnit.SECONDS));
    }

    private static List<String> collectButtonTexts(Container root) {
        List<String> out = new ArrayList<>();
        for (Component c : root.getComponents()) {
            if (c instanceof JButton b && b.getText() != null && !b.getText().isBlank()) {
                out.add(b.getText());
            } else if (c instanceof Container sub) {
                out.addAll(collectButtonTexts(sub));
            }
        }
        return out;
    }
}
