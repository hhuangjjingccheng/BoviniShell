package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jediterm.core.util.TermSize;
import com.jediterm.terminal.Questioner;
import com.jediterm.terminal.TtyConnector;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.util.TerminalInlineCompletionProvider;
import com.jgl.bovinishell.util.TerminalInlineCompletionProvider.CandidateSource;
import com.jgl.bovinishell.util.TerminalInlineCompletionProvider.CompletionCandidate;
import com.jgl.bovinishell.util.TerminalInputLineTracker;
import com.jgl.bovinishell.util.TerminalKeywordHighlighter;
import com.jgl.bovinishell.util.TerminalKeywordHighlighter.HighlightCategory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 终端光标跟随内联自动补全（WindTerm 同款）与输出关键字语法高亮单元测试。
 *
 * @author BoviniShell
 */
class TerminalAutocompleteAndHighlightTest {

    @BeforeAll
    static void setUpLaf() {
        try {
            FlatMacDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    @AfterEach
    void resetOverrides() {
        TerminalInlineCompletionProvider.setCustomHistoryOverrideForTesting(null);
        TerminalInlineCompletionProvider.setCustomSavedCommandsOverrideForTesting(null);
    }

    @Test
    @DisplayName("验证命令行输入追踪器：支持正常键入、退格、Ctrl+W 删词、回车重置及控制序列安全失效")
    void testInputLineTrackerSemantics() {
        TerminalInputLineTracker tracker = new TerminalInputLineTracker();
        assertTrue(tracker.isTracking());
        assertEquals("", tracker.getCurrentInput());

        tracker.feed("docker ps -ax");
        assertEquals("docker ps -ax", tracker.getCurrentInput());

        // DEL (0x7F) 退格删除末尾字符
        tracker.feed("\u007f");
        assertEquals("docker ps -a", tracker.getCurrentInput());

        // Ctrl+W (0x17) 删除末尾单词 "-a"
        tracker.feed("\u0017");
        assertEquals("docker ps ", tracker.getCurrentInput());

        // 方向键等 ESC 序列使当前行追踪失效，避免错误猜测远程 Shell 行内容
        tracker.feed("\u001b[A");
        assertFalse(tracker.isTracking());
        assertEquals("", tracker.getCurrentInput());

        // 回车后自动恢复新一行追踪
        tracker.feed("\r");
        assertTrue(tracker.isTracking());
        tracker.feed("kubectl get pods");
        assertEquals("kubectl get pods", tracker.getCurrentInput());
    }

    @Test
    @DisplayName("验证内联补全候选排序优先级（历史记录 > 快捷指令 > 内置词典）与补全写入字节计算")
    void testInlineCompletionProviderRankingAndPayload() {
        TerminalInlineCompletionProvider.setCustomHistoryOverrideForTesting(List.of(
                "docker logs -f order-service",
                "docker restart nginx-gateway"
        ));
        TerminalInlineCompletionProvider.setCustomSavedCommandsOverrideForTesting(List.of(
                new CommandItem("清理悬空镜像", "docker image prune -f", true)
        ));

        List<CompletionCandidate> results = TerminalInlineCompletionProvider.suggest("docker ", 8);
        assertFalse(results.isEmpty(), "键入 'docker ' 应返回匹配的补全候选项");

        // 最新历史命令应排在第一位（逆序优先最近执行的命令）
        assertEquals("docker restart nginx-gateway", results.get(0).getCommand());
        assertEquals(CandidateSource.HISTORY, results.get(0).getSource());
        assertEquals("docker logs -f order-service", results.get(1).getCommand());
        assertEquals(CandidateSource.HISTORY, results.get(1).getSource());

        // 随后应为用户快捷指令
        assertTrue(results.stream().anyMatch(c ->
                "docker image prune -f".equals(c.getCommand()) && c.getSource() == CandidateSource.SAVED_COMMAND));

        // 精确前缀命中仅发送剩余后缀
        String suffixPayload = TerminalInlineCompletionProvider.computeCompletionWriteString("docker ", results.get(0));
        assertEquals("restart nginx-gateway", suffixPayload);

        // 大小写不一致或子串命中时，自动通过 DEL (0x7F) 擦除已输入前缀后补全完整命令
        String replacePayload = TerminalInlineCompletionProvider.computeCompletionWriteString("DOCKER ", results.get(0));
        assertEquals("\u007f".repeat(7) + "docker restart nginx-gateway", replacePayload);
    }

    @Test
    @DisplayName("验证终端输出关键字语法高亮：覆盖时间戳、ERROR/WARN/INFO、Exception、IPv4 与 URL")
    void testKeywordHighlighterCategoriesAndCache() {
        String logLine = "2026-11-08 13:45:12.389 [main] ERROR NullPointerException at 192.168.1.108:8080 -> https://api.bovini.dev/v1/ping";
        Color[] darkColors = TerminalKeywordHighlighter.highlightText(logLine, true);
        assertNotNull(darkColors, "包含时间戳、ERROR、Exception、IP 与 URL 的日志行必须生成高亮映射");
        assertEquals(logLine.length(), darkColors.length);

        // 验证时间戳着色
        int tsIdx = logLine.indexOf("2026-11-08");
        assertEquals(HighlightCategory.TIMESTAMP.getColor(true), darkColors[tsIdx]);

        // 验证 ERROR 与 NullPointerException 着色
        int errIdx = logLine.indexOf("ERROR");
        int exIdx = logLine.indexOf("NullPointerException");
        assertEquals(HighlightCategory.ERROR.getColor(true), darkColors[errIdx]);
        assertEquals(HighlightCategory.ERROR.getColor(true), darkColors[exIdx]);

        // 验证 IPv4:Port 着色
        int ipIdx = logLine.indexOf("192.168.1.108:8080");
        assertEquals(HighlightCategory.IPV4.getColor(true), darkColors[ipIdx]);

        // 验证 URL 着色
        int urlIdx = logLine.indexOf("https://api.bovini.dev/v1/ping");
        assertEquals(HighlightCategory.URL.getColor(true), darkColors[urlIdx]);

        // 普通无关键字文本应返回 null，零冗余着色
        assertNull(TerminalKeywordHighlighter.highlightText("drwxr-xr-x  5 root staff  160 Nov 8 readme.txt", true));

        // 默认终端前景色判定校验
        assertTrue(TerminalKeywordHighlighter.isDefaultTerminalForeground(new Color(223, 225, 229), true));
        assertFalse(TerminalKeywordHighlighter.isDefaultTerminalForeground(new Color(80, 200, 120), true));
        assertTrue(TerminalKeywordHighlighter.isDefaultTerminalForeground(new Color(30, 30, 30), false));
    }

    @Test
    @DisplayName("端到端验证 SwingTerminalPanel 光标跟随半透明补全浮窗渲染、上下选择、Tab 补全与备用屏幕静默")
    void testSwingTerminalPanelInlineAutocompleteEndToEndAndRendering() throws Exception {
        TerminalInlineCompletionProvider.setCustomHistoryOverrideForTesting(List.of(
                "systemctl restart nginx",
                "systemctl status docker"
        ));

        SessionConfig cfg = new SessionConfig();
        cfg.setName("Prod-Web");
        cfg.setHost("10.0.0.12");

        RecordingTtyConnector connector = new RecordingTtyConnector();
        SwingTerminalPanel panel = new SwingTerminalPanel(cfg, null, connector);
        panel.setInlineAutocompleteEnabled(true);
        panel.setKeywordHighlightEnabled(true);
        panel.setSize(640, 360);
        if (panel.getTerminalPanel() != null) {
            panel.getTerminalPanel().setSize(640, 360);
        }

        try {
            SwingUtilities.invokeAndWait(() -> panel.simulateUserInputForAutocomplete("sys"));
            assertTrue(panel.isInlineAutocompleteVisible(), "键入 'sys' 后内联补全浮窗应自动显示");
            assertFalse(panel.getInlineCandidates().isEmpty());
            assertEquals("systemctl status docker", panel.getInlineCandidates().get(0).getCommand());

            // 离屏渲染验证半透明水晶玻璃补全浮窗绘制无任何异常
            SwingUtilities.invokeAndWait(() -> {
                BufferedImage offscreen = new BufferedImage(640, 360, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = offscreen.createGraphics();
                try {
                    panel.getTerminalPanel().paint(g2);
                } finally {
                    g2.dispose();
                }
            });

            // 按下 Down 键切换到第 2 项 ("systemctl restart nginx")，再按 Tab 键采纳补全
            SwingUtilities.invokeAndWait(() -> {
                KeyEvent downKey = new KeyEvent(
                        panel.getTerminalPanel(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                        0, KeyEvent.VK_DOWN, KeyEvent.CHAR_UNDEFINED);
                panel.getTerminalPanel().processKeyEvent(downKey);
                assertTrue(downKey.isConsumed(), "浮窗可见时 Down 键应被浮窗消费用于移动选中项");
                assertEquals(1, panel.getSelectedCandidateIndex());

                KeyEvent tabKey = new KeyEvent(
                        panel.getTerminalPanel(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                        0, KeyEvent.VK_TAB, '\t');
                panel.getTerminalPanel().processKeyEvent(tabKey);
                assertTrue(tabKey.isConsumed(), "浮窗可见时 Tab 键应被消费并触发自动补全");
            });

            // 等待异步 TerminalStarter 写入底层连接器
            long deadline = System.currentTimeMillis() + 1500;
            while (connector.getRecordedText().isEmpty() && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
            assertEquals("temctl restart nginx", connector.getRecordedText(), "应仅将剩余后缀精确写入 TTY");
            assertEquals("systemctl restart nginx", panel.getTrackedCurrentInput(), "补全后本地行追踪器应同步为完整命令");
            assertFalse(panel.isInlineAutocompleteVisible(), "采纳补全后浮窗应自动收起");

            // 验证进入 vim/htop 等全屏备用缓冲区时自动抑制内联补全浮窗
            SwingUtilities.invokeAndWait(() -> {
                panel.getTerminalWidget().getTerminalTextBuffer().useAlternateBuffer(true);
                panel.simulateUserInputForAutocomplete("doc");
            });
            assertFalse(panel.isInlineAutocompleteVisible(), "全屏备用屏幕缓冲区下必须静默内联补全浮窗");
        } finally {
            panel.close();
        }
    }

    /**
     * 用于验证终端补全字节输出的测试连接器。
     */
    private static class RecordingTtyConnector implements TtyConnector {
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        private volatile boolean connected = true;

        @Override
        public boolean init(Questioner q) {
            return true;
        }

        @Override
        public void close() {
            connected = false;
        }

        @Override
        public String getName() {
            return "AutocompleteTestTty";
        }

        @Override
        public int read(char[] buf, int offset, int length) throws IOException {
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return -1;
            }
            return 0;
        }

        @Override
        public synchronized void write(byte[] bytes) throws IOException {
            buffer.write(bytes);
        }

        @Override
        public synchronized void write(String string) throws IOException {
            buffer.write(string.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public boolean isConnected() {
            return connected;
        }

        @Override
        public void resize(TermSize termSize) {
        }

        @Override
        public int waitFor() {
            return 0;
        }

        @Override
        public boolean ready() {
            return false;
        }

        synchronized String getRecordedText() {
            return buffer.toString(StandardCharsets.UTF_8);
        }
    }
}
