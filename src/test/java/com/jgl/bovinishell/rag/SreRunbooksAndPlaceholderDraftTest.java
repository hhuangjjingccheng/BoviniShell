package com.jgl.bovinishell.rag;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.rag.ingest.DefaultRunbookSeeder;
import com.jgl.bovinishell.rag.ingest.MarkdownRunbookChunker;
import com.jgl.bovinishell.rag.model.KnowledgeChunk;
import com.jgl.bovinishell.rag.model.RagSearchHit;
import com.jgl.bovinishell.rag.model.RagSourceType;
import com.jgl.bovinishell.ui.CommandEditorPanel;
import com.jgl.bovinishell.ui.rag.CommandPlaceholderResolver;
import com.jgl.bovinishell.ui.rag.CommandPlaceholderResolver.PlaceholderSpec;
import com.jgl.bovinishell.ui.rag.KnowledgeBaseSidePanel;
import com.jgl.bovinishell.ui.rag.NewRunbookDialog;
import com.jgl.bovinishell.utils.I18nUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("8 套内置高级 SRE 排查脚本、多行草稿载入命令编辑器与占位符填参测试")
class SreRunbooksAndPlaceholderDraftTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("验证 DefaultRunbookSeeder 释放全部 8 套 SRE 手册、平滑升级旧版未改模板且绝不覆盖用户自定义内容")
    void testDefaultRunbookSeederEightSreRunbooksAndSafeUpgrade() throws Exception {
        Path runbooksDir = tempDir.resolve("runbooks");
        Files.createDirectories(runbooksDir);

        // 1. 预置 1 份用户魔改过的 JVM 手册（绝不能被覆盖）与 1 份原始未修改的旧版 v1 TCP 手册（应平滑升级）
        Path customizedJvm = runbooksDir.resolve("sre-jvm-oom-and-cpu-runbook.md");
        String customContent = "# My Custom JVM Notes\nKeep my bespoke script!\n```bash\necho custom-jvm\n```\n";
        Files.writeString(customizedJvm, customContent, StandardCharsets.UTF_8);

        Path untouchedLegacyTcp = runbooksDir.resolve("sre-linux-tcp-and-fd-runbook.md");
        String legacyTcp = "# Linux 网络连接堆积\n```bash\nss -s && sysctl net.ipv4.ip_local_port_range net.ipv4.tcp_tw_reuse net.core.somaxconn\n```\n";
        Files.writeString(untouchedLegacyTcp, legacyTcp, StandardCharsets.UTF_8);

        DefaultRunbookSeeder.seedIfEmpty(runbooksDir);

        // 全部 8 套内置手册文件均应存在
        assertEquals(8, DefaultRunbookSeeder.getBuiltInRunbooks().size());
        for (String fileName : DefaultRunbookSeeder.getBuiltInRunbooks().keySet()) {
            assertTrue(Files.isRegularFile(runbooksDir.resolve(fileName)), "应释放内置 SRE 手册: " + fileName);
        }

        // 用户魔改内容 100% 保留
        assertEquals(customContent, Files.readString(customizedJvm, StandardCharsets.UTF_8),
                "用户自定义修改过的手册绝不能被覆盖");

        // 未改动的旧版 v1 手册平滑升级为新版多行 SRE 手册
        String upgradedTcp = Files.readString(untouchedLegacyTcp, StandardCharsets.UTF_8);
        assertTrue(upgradedTcp.contains("=== [1] TCP 状态机汇总 ==="), "未修改的旧版 v1 模板应自动升级为新版 SRE 手册");
    }

    @Test
    @DisplayName("验证 MarkdownRunbookChunker 完整提取多行排查脚本（不再截断为单行）且保持单行命令兼容")
    void testChunkerExtractsFullMultilineScripts() {
        String singleLineMd = """
                # Redis 排查
                ## 1. 查看连接数
                ```bash
                # 检查 maxclients
                $ redis-cli info clients && redis-cli config get maxclients
                ```
                """;
        List<KnowledgeChunk> singleChunks = MarkdownRunbookChunker.chunkMarkdown(
                "doc-single", RagSourceType.RUNBOOK, "Redis", singleLineMd, "", 0L);
        assertEquals(1, singleChunks.size());
        assertEquals("redis-cli info clients && redis-cli config get maxclients", singleChunks.get(0).suggestedCommand());
        assertFalse(MarkdownRunbookChunker.isMultilineCommand(singleChunks.get(0).suggestedCommand()));

        String multiLineMd = DefaultRunbookSeeder.getBuiltInRunbooks().get("sre-01-system-30s-triage-runbook.md");
        List<KnowledgeChunk> multiChunks = MarkdownRunbookChunker.chunkMarkdown(
                "doc-triage", RagSourceType.RUNBOOK, "Triage", multiLineMd, "", 0L);
        assertFalse(multiChunks.isEmpty());
        String extracted = multiChunks.get(0).suggestedCommand();
        assertTrue(MarkdownRunbookChunker.isMultilineCommand(extracted), "多行排查脚本必须完整保留多行内容");
        assertTrue(extracted.contains("hostname; uptime; uname -r"));
        assertTrue(extracted.contains("dmesg -T 2>/dev/null"));
        assertTrue(extracted.split("\n").length >= 10, "完整 30 秒体检脚本应保留全部诊断行");
    }

    @Test
    @DisplayName("验证 CommandPlaceholderResolver 精准提取占位符、智能默认值、替换逻辑并免疫 Shell 重定向与 XML 标签")
    void testPlaceholderExtractionDefaultsAndSafety() {
        String script = """
                TARGET_DIR="<TARGET_DIR>"
                kubectl describe pod <POD_NAME> -n <NAMESPACE>
                kubectl logs --previous <POD_NAME> -n <NAMESPACE> | grep -i error < /dev/null 2>&1
                echo "xml=<DATABASE>ok</DATABASE>" <<< "test"
                diff <(ls /tmp) <(ls /var)
                PID=${PID:-$(pgrep java | head -n 1)}
                curl -I https://{{DOMAIN}}:<PORT>/health
                """;

        List<PlaceholderSpec> specs = CommandPlaceholderResolver.extractPlaceholders(script);
        List<String> tokens = specs.stream().map(PlaceholderSpec::rawToken).toList();

        assertEquals(List.of("<TARGET_DIR>", "<POD_NAME>", "<NAMESPACE>", "{{DOMAIN}}", "<PORT>"), tokens,
                "应按出现顺序去重提取合法占位符，且不得误判重定向、进程替换、Bash 变量或成对 XML 标签");

        assertEquals("/", specs.get(0).defaultValue());
        assertEquals("", specs.get(1).defaultValue());
        assertEquals("default", specs.get(2).defaultValue());
        assertEquals("localhost", specs.get(3).defaultValue());
        assertEquals("443", specs.get(4).defaultValue());

        String resolved = CommandPlaceholderResolver.applyValues(script, Map.of(
                "<TARGET_DIR>", "/var/log",
                "<POD_NAME>", "order-api-7d9f",
                "<NAMESPACE>", "prod",
                "{{DOMAIN}}", "api.example.com",
                "<PORT>", "" // 留空应保留原样以便手工修改
        ));
        assertTrue(resolved.contains("TARGET_DIR=\"/var/log\""));
        assertTrue(resolved.contains("kubectl describe pod order-api-7d9f -n prod"));
        assertTrue(resolved.contains("kubectl logs --previous order-api-7d9f -n prod"));
        assertTrue(resolved.contains("https://api.example.com:<PORT>/health"), "留空参数应保留原占位符");
        assertTrue(resolved.contains("<DATABASE>ok</DATABASE>"), "XML 标签不得被破坏");
    }

    @Test
    @DisplayName("验证多行卡片显示『载入命令编辑器』、单行卡片显示『填入终端草稿』及 CommandEditorPanel.loadDraftScript")
    void testKnowledgeBaseMultilineButtonAndCommandEditorDraftLoad() throws Exception {
        Path srcFile = tempDir.resolve("sre-triage.md");
        Files.writeString(srcFile, "# Triage\n", StandardCharsets.UTF_8);

        KnowledgeChunk multiChunk = new KnowledgeChunk(
                "c-multi", "doc-multi", RagSourceType.RUNBOOK,
                "Linux 服务器 30 秒全景急救体检 SOP",
                "Linux 服务器 30 秒全景急救体检 SOP > 1. 全景初筛",
                "快速定性 CPU / 内存 / 磁盘 / OOM",
                "hostname; uptime\nfree -h\ndf -hT",
                srcFile.toAbsolutePath().toString(), 1, 10, List.of("linux"), 0L
        );
        KnowledgeChunk singleChunk = new KnowledgeChunk(
                "c-single", "doc-single", RagSourceType.RUNBOOK,
                "交换机端口检查",
                "交换机端口检查 > 1. 光衰检查",
                "检查物理端口状态",
                "display interface brief | include DOWN",
                srcFile.toAbsolutePath().toString(), 1, 5, List.of("switch"), 0L
        );

        SwingUtilities.invokeAndWait(() -> {
            KnowledgeBaseSidePanel sidePanel = new KnowledgeBaseSidePanel();
            sidePanel.renderHits(List.of(
                    new RagSearchHit(multiChunk, 0.9, 5.0, 0.9, multiChunk.content()),
                    new RagSearchHit(singleChunk, 0.8, 4.0, 0.8, singleChunk.content())
            ));

            List<String> buttonTexts = collectButtons(sidePanel).stream()
                    .map(JButton::getText)
                    .filter(t -> t != null && !t.isBlank())
                    .toList();
            assertTrue(buttonTexts.contains(I18nUtils.getString(I18nKeys.RAG_BTN_LOAD_EDITOR)),
                    "多行排查脚本卡片应显示『载入命令编辑器』按钮，实际按钮=" + buttonTexts);
            assertTrue(buttonTexts.contains(I18nUtils.getString(I18nKeys.RAG_BTN_DRAFT_CMD)),
                    "单行命令卡片应保持显示『填入终端草稿』按钮，实际按钮=" + buttonTexts);

            // 验证 CommandEditorPanel.loadDraftScript 正确载入多行脚本且清除旧选中态
            CommandEditorPanel editorPanel = new CommandEditorPanel();
            editorPanel.loadDraftScript("JVM 采样", "echo step1\njstack 1234 | head -n 20");
            assertNull(editorPanel.getSelectedCommand(), "载入知识库草稿时应清空已保存脚本选中态，防止误覆盖");
            assertEquals("echo step1\njstack 1234 | head -n 20", editorPanel.getCommandTextArea().getText());
            assertTrue(editorPanel.getEditorTitleLabel().getText().contains("JVM 采样"));
        });
    }

    @Test
    @DisplayName("验证新增运维知识手册 (createRunbook) 自动避让同名文件、即时入库检索与标签解析")
    void testCreateNewRunbookUniqueNamingAndTagParsing() throws Exception {
        assertEquals(List.of("linux", "nginx", "prod"),
                NewRunbookDialog.parseTags("linux, nginx，prod; linux  "));
        assertTrue(NewRunbookDialog.parseTags("   ").isEmpty());
        assertTrue(NewRunbookDialog.defaultMarkdownTemplate().contains("```bash"));

        Path wsDir = tempDir.resolve("new-runbook-ws");
        try (HybridRagQueryEngine engine = new HybridRagQueryEngine(wsDir)) {
            Path first = engine.createRunbook(
                    "Kafka Consumer Lag 积压排查",
                    "## 1. 查看消费组积压\n```bash\nkafka-consumer-groups.sh --bootstrap-server <BROKER> --describe --group <GROUP>\n```",
                    List.of("kafka", "mq")
            );
            Path second = engine.createRunbook(
                    "Kafka Consumer Lag 积压排查",
                    "",
                    List.of("kafka")
            );

            assertTrue(Files.isRegularFile(first));
            assertTrue(Files.isRegularFile(second));
            assertNotEquals(first, second, "同名新增知识手册必须自动追加后缀避让，绝不能静默覆盖已有文档");
            assertTrue(second.getFileName().toString().endsWith("-2.md"));
            assertTrue(Files.readString(first, StandardCharsets.UTF_8).contains("kafka-consumer-groups.sh"),
                    "第一篇手册内容应完整保留");
            assertTrue(Files.readString(second, StandardCharsets.UTF_8).contains("## 1."),
                    "空白正文新增时应自动写入标准 Markdown 排查骨架");

            List<RagSearchHit> hits = engine.search("Kafka Consumer Lag 消费组积压", 5);
            assertFalse(hits.isEmpty(), "新增的知识手册应立即可被本地 RAG 检索命中");
            assertTrue(hits.stream().anyMatch(h -> h.chunk().title().contains("Kafka Consumer Lag")));
        }
    }

    private static List<JButton> collectButtons(Container container) {
        List<JButton> out = new ArrayList<>();
        for (Component c : container.getComponents()) {
            if (c instanceof JButton b) {
                out.add(b);
            } else if (c instanceof Container sub) {
                out.addAll(collectButtons(sub));
            }
        }
        return out;
    }
}
