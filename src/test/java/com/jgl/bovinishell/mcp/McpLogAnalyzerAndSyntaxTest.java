package com.jgl.bovinishell.mcp;

import com.jgl.bovinishell.mcp.logging.McpLogAnalyzer;
import com.jgl.bovinishell.mcp.logging.McpLogAnalyzer.LogFilterMode;
import com.jgl.bovinishell.mcp.logging.McpLogAnalyzer.LogSummary;
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.ui.editor.SftpFileEditorPanel;
import com.jgl.bovinishell.ui.syntax.LogSyntaxTheme;
import com.jgl.bovinishell.ui.syntax.LogToken;
import com.jgl.bovinishell.ui.syntax.LogTokenType;
import com.jgl.bovinishell.ui.syntax.McpLogLexer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("MCP 运维日志分析过滤、语义高亮分词与编辑器巡检视图测试")
class McpLogAnalyzerAndSyntaxTest {

    @TempDir
    Path tempDir;

    private static final String SAMPLE_MIXED_LOG =
            McpOperationFileLogger.BLOCK_SEPARATOR + "\n"
            + "[2026-12-04 09:22:35.012] [INFO]  [SERVER_RPC] [OK] [2ms] method=tools/list target=-\n"
            + "  meta    : client=Codex@127.0.0.1:56810 | rpcId=1 | traceId=20261204-092235-11111111\n"
            + "  ◂ TOOLS (2): bovini_ssh_exec, bovini_sftp_read\n"
            + McpOperationFileLogger.BLOCK_SEPARATOR + "\n"
            + "[2026-12-04 09:22:36.478] [INFO]  [SERVER_RPC] [OK] [26ms] method=tools/call target=bovini_ssh_exec host=192.168.20.230\n"
            + "  meta    : client=Codex@127.0.0.1:56810 | rpcId=2 | step=#1 | decision=ALLOWED | traceId=20261204-092236-22222222 | turnId=turn-20261204-092236-aaaa0001\n"
            + "  ▸ COMMAND:\n"
            + "    resolvectl status\n"
            + "  ◂ OUTPUT (2 lines, 42 B):\n"
            + "    Global\n"
            + "    Protocols: -LLMNR -mDNS\n"
            + "[2026-12-04 09:33:48.042] [WARN]  [HTTP_AUTH] [UNAUTHORIZED] [0ms] method=GET target=/mcp/.well-known/openid-configuration | client=127.0.0.1:56805 | reason=oauth_discovery_probe\n"
            + McpOperationFileLogger.BLOCK_SEPARATOR + "\n"
            + "[2026-12-04 09:34:10.120] [ERROR] [SERVER_RPC] [TOOL_ERROR] [4150ms] [SLOW] method=tools/call target=bovini_ssh_exec host=192.168.20.230\n"
            + "  meta    : client=Codex@127.0.0.1:56810 | rpcId=3 | step=#2 | decision=ERROR | traceId=20261204-093410-33333333 | turnId=turn-20261204-092236-aaaa0001\n"
            + "  ▸ COMMAND:\n"
            + "    nginx -t\n"
            + "  ✖ TOOL ERROR (1 line, 28 B):\n"
            + "    nginx: configuration failed\n";

    @Test
    @DisplayName("验证 McpLogAnalyzer 统计概览、多模式过滤与上下条异常定位")
    void testAnalyzerSummaryFilterAndErrorNavigation() {
        LogSummary summary = McpLogAnalyzer.summarize(SAMPLE_MIXED_LOG);
        assertEquals(4, summary.totalEntries());
        assertEquals(2, summary.toolCallEntries());
        assertEquals(2, summary.errorOrWarnEntries(), "UNAUTHORIZED 与 TOOL_ERROR 均应计入异常/告警");
        assertEquals(1, summary.authEntries());
        assertEquals(1, summary.slowEntries());
        assertTrue(summary.formatBadgeText().contains("共 4 条"));
        assertTrue(summary.formatBadgeText().contains("工具 2"));
        assertTrue(summary.formatBadgeText().contains("慢调用 1"));

        String toolsOnly = McpLogAnalyzer.filterContent(SAMPLE_MIXED_LOG, LogFilterMode.TOOLS_ONLY);
        assertTrue(toolsOnly.contains("resolvectl status"));
        assertTrue(toolsOnly.contains("nginx -t"));
        assertFalse(toolsOnly.contains("oauth_discovery_probe"), "仅工具调用视图应隐藏鉴权探测");
        assertFalse(toolsOnly.contains("method=tools/list"), "仅工具调用视图应隐藏 tools/list");

        String errorsOnly = McpLogAnalyzer.filterContent(SAMPLE_MIXED_LOG, LogFilterMode.ERRORS_AND_WARNINGS);
        assertTrue(errorsOnly.contains("[UNAUTHORIZED]"));
        assertTrue(errorsOnly.contains("[TOOL_ERROR]"));
        assertFalse(errorsOnly.contains("resolvectl status"), "仅异常/拦截视图不应包含正常 OK 调用");

        String hideNoise = McpLogAnalyzer.filterContent(SAMPLE_MIXED_LOG, LogFilterMode.HIDE_NOISE);
        assertTrue(hideNoise.contains("resolvectl status"));
        assertTrue(hideNoise.contains("nginx -t"));
        assertFalse(hideNoise.contains("oauth_discovery_probe"));
        assertFalse(hideNoise.contains("method=tools/list"));

        // 测试上一条/下一条异常跳转及回绕
        int firstErr = McpLogAnalyzer.findNextErrorOrWarnLine(SAMPLE_MIXED_LOG, 0, true);
        assertTrue(firstErr > 0);
        int secondErr = McpLogAnalyzer.findNextErrorOrWarnLine(SAMPLE_MIXED_LOG, firstErr, true);
        assertTrue(secondErr > firstErr);
        int wrapped = McpLogAnalyzer.findNextErrorOrWarnLine(SAMPLE_MIXED_LOG, secondErr, true);
        assertEquals(firstErr, wrapped, "到达末条异常后继续向下应回绕至首条异常");
        int back = McpLogAnalyzer.findNextErrorOrWarnLine(SAMPLE_MIXED_LOG, secondErr, false);
        assertEquals(firstErr, back);
    }

    @Test
    @DisplayName("验证 McpLogAnalyzer 兼容历史 === 格式日志")
    void testAnalyzerLegacyLogCompatibility() {
        String legacy = McpOperationFileLogger.LEGACY_ENTRY_SEPARATOR + "\n"
                + "[2026-12-04 09:22:36.478] [SERVER_RPC] [OK] [26ms] client=http-client method=tools/call target=bovini_ssh_exec rpcId=1\n"
                + "INPUT:\n{\"cmd\":\"uptime\"}\nOUTPUT:\n{\"out\":\"up 3 days\"}\n"
                + McpOperationFileLogger.LEGACY_ENTRY_SEPARATOR + "\n"
                + "[2026-12-04 09:33:48.042] [HTTP_AUTH] [UNAUTHORIZED] [0ms] client=/127.0.0.1:56801 method=GET target=/mcp?token=*** rpcId=-\n"
                + "INPUT:\nuri=/mcp?token=***\nOUTPUT:\n{\"error\":\"Unauthorized\"}\n";

        LogSummary summary = McpLogAnalyzer.summarize(legacy);
        assertEquals(2, summary.totalEntries());
        assertEquals(1, summary.toolCallEntries());
        assertEquals(1, summary.errorOrWarnEntries());
        assertEquals(1, summary.authEntries());

        String filtered = McpLogAnalyzer.filterContent(legacy, LogFilterMode.HIDE_NOISE);
        assertTrue(filtered.contains("bovini_ssh_exec"));
        assertFalse(filtered.contains("[HTTP_AUTH]"));
    }

    @Test
    @DisplayName("验证 McpLogLexer 词法切分严格有序无重叠且覆盖全部核心运维语义标签")
    void testMcpLogLexerAndTheme() {
        List<LogToken> tokens = McpLogLexer.tokenize(SAMPLE_MIXED_LOG);
        assertFalse(tokens.isEmpty());

        int prevEnd = -1;
        for (LogToken token : tokens) {
            assertTrue(token.getStartOffset() >= prevEnd, "Token 偏移必须严格递增且互不重叠");
            assertTrue(token.getEndOffset() > token.getStartOffset());
            prevEnd = token.getEndOffset();
        }

        assertTrue(tokens.stream().anyMatch(t -> t.getType() == LogTokenType.SEPARATOR));
        assertTrue(tokens.stream().anyMatch(t -> t.getType() == LogTokenType.TIMESTAMP));
        assertTrue(tokens.stream().anyMatch(t -> t.getType() == LogTokenType.LEVEL_INFO));
        assertTrue(tokens.stream().anyMatch(t -> t.getType() == LogTokenType.LEVEL_WARN));
        assertTrue(tokens.stream().anyMatch(t -> t.getType() == LogTokenType.LEVEL_ERROR));
        assertTrue(tokens.stream().anyMatch(t -> t.getType() == LogTokenType.CATEGORY));
        assertTrue(tokens.stream().anyMatch(t -> t.getType() == LogTokenType.DURATION));
        assertTrue(tokens.stream().anyMatch(t -> t.getType() == LogTokenType.SECTION_LABEL));
        assertTrue(tokens.stream().anyMatch(t -> t.getType() == LogTokenType.META_KEY));
        assertTrue(tokens.stream().anyMatch(t -> t.getType() == LogTokenType.TARGET_VALUE));

        for (LogTokenType type : LogTokenType.values()) {
            assertNotNull(LogSyntaxTheme.getColor(type, true), "Dark 主题缺少配色: " + type);
            assertNotNull(LogSyntaxTheme.getColor(type, false), "Light 主题缺少配色: " + type);
        }
    }

    @Test
    @DisplayName("验证 SftpFileEditorPanel 打开 .log 文件自动启用 SRE 日志高亮、巡检条、过滤只读保护与审计跳转自动复位")
    void testEditorPanelLogViewerCapabilities() throws Exception {
        Path logFile = tempDir.resolve("mcp-2026-12-04.log");
        Files.writeString(logFile, SAMPLE_MIXED_LOG, StandardCharsets.UTF_8);

        SftpFileEditorPanel logEditor = new SftpFileEditorPanel(logFile.toFile(), null);
        try {
            assertTrue(logEditor.isLogInspectorBarVisible(), ".log 文件应显示 SRE 巡检工具条");
            assertTrue(logEditor.getTextArea().getLineWrap(), ".log 文件应默认开启自动换行");
            assertEquals(Boolean.TRUE, logEditor.getTextArea().getClientProperty(FallbackTextAreaUI.PROPERTY_SYNTAX_LOG),
                    ".log 文件应自动启用专用日志语义高亮而非 Shell 高亮");

            // 切换到过滤视图：隐藏噪声并锁定只读、不标脏
            logEditor.setLogFilterMode(LogFilterMode.TOOLS_ONLY);
            assertEquals(LogFilterMode.TOOLS_ONLY, logEditor.getLogFilterMode());
            assertFalse(logEditor.getTextArea().isEditable(), "过滤视图应锁定只读，防止误覆写原日志");
            assertFalse(logEditor.isDirty(), "切换过滤视图不应产生未保存脏状态");
            assertFalse(logEditor.getTextArea().getText().contains("oauth_discovery_probe"));
            assertTrue(logEditor.getTextArea().getText().contains("resolvectl status"));

            // 触发异常跳转
            assertTrue(logEditor.jumpToNextError(true));
            assertNotNull(logEditor.getTextArea().getSelectedText());
            assertTrue(logEditor.getTextArea().getSelectedText().contains("nginx -t"));

            // 双击审计卡片跳转到多步区间时，应自动恢复 ALL 全量视图并从顶层头行开始高亮选中
            boolean jumped = logEditor.navigateToRange(1, 1,
                    "traceId=20261204-092236-22222222",
                    "traceId=20261204-093410-33333333",
                    2);
            assertTrue(jumped);
            assertEquals(LogFilterMode.ALL, logEditor.getLogFilterMode(), "跳转审计区间时应自动恢复全量日志视图");
            String sel = logEditor.getTextArea().getSelectedText();
            assertNotNull(sel);
            assertTrue(sel.startsWith("[2026-12-04 09:22:36.478]"), "高亮选区应从首步顶层头行开始:\n" + sel);
            assertTrue(sel.contains("resolvectl status") && sel.contains("nginx: configuration failed"));
        } finally {
            logEditor.dispose();
        }

        // 确认普通脚本文件不受影响，依然使用 Shell 高亮且不展示日志巡检条
        Path shellFile = tempDir.resolve("deploy.sh");
        Files.writeString(shellFile, "#!/bin/bash\necho hello\n", StandardCharsets.UTF_8);
        SftpFileEditorPanel shellEditor = new SftpFileEditorPanel(shellFile.toFile(), null);
        try {
            assertFalse(shellEditor.isLogInspectorBarVisible(), "普通脚本文件不应显示日志巡检条");
            assertEquals(Boolean.TRUE, shellEditor.getTextArea().getClientProperty(FallbackTextAreaUI.PROPERTY_SYNTAX_SHELL));
        } finally {
            shellEditor.dispose();
        }
    }

    @Test
    @DisplayName("验证 SshService 远端 UTF-8 / GB18030 自适应解码与 POSIX UTF-8 Locale 兜底探针")
    void testSshRemoteCharsetDecodingAndUtf8LocalePrologue() throws Exception {
        String sampleChinese = "用法:\n./DMInstall.bin [选项]\n环境变量:\nDM_JAVA_HOME 指定的路径和 .tar.gz。";

        // 1. 合法 UTF-8 字节流无损解码
        byte[] utf8Bytes = sampleChinese.getBytes(StandardCharsets.UTF_8);
        assertEquals(sampleChinese, SshService.decodeRemoteOutput(utf8Bytes));

        // 2. GBK / GB18030 字节流自动识别并无损还原中文（杜绝 U+FFFD 乱码）
        byte[] gbBytes = sampleChinese.getBytes(Charset.forName("GB18030"));
        String decodedGb = SshService.decodeRemoteOutput(gbBytes);
        assertEquals(sampleChinese, decodedGb);
        assertFalse(decodedGb.contains("\uFFFD"), "GB18030 输出不应产生替代字符乱码");

        // 3. prepareUtf8ExecCommand 对普通命令注入 POSIX Locale 探针，对 shebang 脚本保持原样
        String wrapped = SshService.prepareUtf8ExecCommand("echo RC=$?");
        assertTrue(wrapped.contains("zh_CN.UTF-8") && wrapped.endsWith("\necho RC=$?"));
        assertEquals("#!/bin/bash\necho ok", SshService.prepareUtf8ExecCommand("#!/bin/bash\necho ok"));

        // 4. 在真实 /bin/sh (LANG=C) 下验证探针零报错、零变量污染、退出码为 0 且自动切到 UTF-8
        if (Files.isExecutable(Path.of("/bin/sh"))) {
            ProcessBuilder pb = new ProcessBuilder("/bin/sh", "-c",
                    SshService.prepareUtf8ExecCommand("printf 'EXIT=%s LANG=%s VAR=%s' \"$?\" \"${LANG:-}\" \"${_bovini_loc:-unset}\""));
            pb.environment().put("LANG", "C");
            pb.environment().remove("LC_ALL");
            pb.environment().remove("LC_CTYPE");
            pb.redirectErrorStream(true);
            Process proc = pb.start();
            String shOut = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int code = proc.waitFor();
            assertEquals(0, code, "POSIX UTF-8 探针在 /bin/sh 下必须零错误执行: " + shOut);
            assertTrue(shOut.contains("EXIT=0"), "前置探针退出码必须恒为 0: " + shOut);
            assertTrue(shOut.contains("VAR=unset"), "临时变量 _bovini_loc 必须清理干净: " + shOut);
        }
    }
}
