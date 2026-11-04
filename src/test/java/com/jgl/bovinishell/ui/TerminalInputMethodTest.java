package com.jgl.bovinishell.ui;

import com.jediterm.terminal.TtyConnector;
import com.jediterm.terminal.ui.TerminalPanel;
import com.jgl.bovinishell.config.SessionConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.JFrame;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.event.InputMethodEvent;
import java.awt.font.TextHitInfo;
import java.awt.im.InputMethodRequests;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.text.AttributedCharacterIterator;
import java.text.AttributedString;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("终端中文输入法 (IME) 候选框定位与空格选词上屏回归测试")
public class TerminalInputMethodTest {

    @Test
    @DisplayName("验证 InputMethodRequests 非空且实现防 NPE 契约，支持拼音预编辑与空格选词上屏")
    public void testInputMethodRequestsAndChineseCommit() throws Exception {
        ByteArrayOutputStream sentBytes = new ByteArrayOutputStream();
        CountDownLatch commitLatch = new CountDownLatch(1);
        TtyConnector mockConnector = new TtyConnector() {
            private volatile boolean open = true;

            @Override
            public void close() {
                open = false;
            }

            @Override
            public String getName() {
                return "mock-ime-tty";
            }

            @Override
            public int read(char[] buf, int offset, int length) {
                while (open) {
                    try {
                        Thread.sleep(50);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
                return -1;
            }

            @Override
            public void write(byte[] bytes) {
                synchronized (sentBytes) {
                    sentBytes.write(bytes, 0, bytes.length);
                }
                commitLatch.countDown();
            }

            @Override
            public boolean isConnected() {
                return open;
            }

            @Override
            public void write(String string) {
                byte[] b = string.getBytes(StandardCharsets.UTF_8);
                write(b);
            }

            @Override
            public int waitFor() {
                return 0;
            }

            @Override
            public boolean ready() {
                return false;
            }
        };

        SessionConfig cfg = new SessionConfig();
        cfg.setName("IME Test Session");
        SwingTerminalPanel panel = new SwingTerminalPanel(cfg, null, mockConnector);
        try {
            TerminalPanel tp = panel.getTerminalPanel();
            assertNotNull(tp, "TerminalPanel 不应为空");

            // 1. 验证 TerminalPanel 启用了输入法支持且返回非空 InputMethodRequests
            InputMethodRequests imr = tp.getInputMethodRequests();
            assertNotNull(imr, "TerminalPanel.getInputMethodRequests() 必须非空，否则 macOS 会将候选框退化至屏幕左下角 (0,0) 并丢弃空格选词");
            assertSame(imr, panel.getInputMethodRequests(), "SwingTerminalPanel 应委托底层 TerminalPanel 的 InputMethodRequests");

            // 2. 验证 macOS CInputMethod$3 防 NPE 契约：getCommittedText 与 getSelectedText 绝不返回 null
            AttributedCharacterIterator committedIt = imr.getCommittedText(0, 0, null);
            assertNotNull(committedIt, "getCommittedText 绝不能返回 null，否则触发 macOS sun.lwawt.macosx.CInputMethod$3 空指针异常");
            assertEquals(0, committedIt.getEndIndex());

            AttributedCharacterIterator selectedIt = imr.getSelectedText(null);
            assertNotNull(selectedIt, "getSelectedText 绝不能返回 null");
            assertEquals(0, selectedIt.getEndIndex());

            // 3. 未显示在屏幕上时调用 getTextLocation 不应抛出 IllegalComponentStateException
            Rectangle hiddenRect = imr.getTextLocation(TextHitInfo.leading(0));
            assertNotNull(hiddenRect);

            // 若在非 Headless 环境下挂载到窗口，验证候选框坐标定位于终端视口内而非屏幕左下角 (0, 0)
            if (!GraphicsEnvironment.isHeadless()) {
                JFrame frame = new JFrame();
                try {
                    frame.setUndecorated(true);
                    frame.setBounds(200, 150, 800, 600);
                    frame.setContentPane(panel);
                    frame.setVisible(true);

                    Rectangle screenRect = imr.getTextLocation(TextHitInfo.leading(0));
                    assertNotNull(screenRect);
                    assertTrue(screenRect.x >= 200, "候选框 X 坐标应跟随终端窗口光标位置，不应落入左下角 0: actual=" + screenRect.x);
                    assertTrue(screenRect.y >= 150, "候选框 Y 坐标应跟随终端窗口光标位置，不应落入左下角 0: actual=" + screenRect.y);
                } finally {
                    frame.dispose();
                }
            }

            // 4. 模拟输入法拼音预编辑过程（如键入 "ces"，committedCharacterCount = 0）
            Method processImeMethod = tp.getClass().getDeclaredMethod("processInputMethodEvent", InputMethodEvent.class);
            processImeMethod.setAccessible(true);

            Field uncommittedField = TerminalPanel.class.getDeclaredField("myInputMethodUncommittedChars");
            uncommittedField.setAccessible(true);

            AttributedString composingText = new AttributedString("ces");
            InputMethodEvent composeEvent = new InputMethodEvent(
                    tp,
                    InputMethodEvent.INPUT_METHOD_TEXT_CHANGED,
                    composingText.getIterator(),
                    0,
                    TextHitInfo.afterOffset(2),
                    TextHitInfo.afterOffset(2)
            );
            processImeMethod.invoke(tp, composeEvent);

            assertEquals("ces", uncommittedField.get(tp), "未上屏拼音应保存在 myInputMethodUncommittedChars 用于光标处内联预览");
            synchronized (sentBytes) {
                assertEquals(0, sentBytes.size(), "拼音预编辑阶段不应向 TTY 提前发送原始英文字符");
            }

            // 5. 模拟按下空格键选词上屏（如提交 "测试"，committedCharacterCount = 2）
            AttributedString committedText = new AttributedString("测试");
            InputMethodEvent commitEvent = new InputMethodEvent(
                    tp,
                    InputMethodEvent.INPUT_METHOD_TEXT_CHANGED,
                    committedText.getIterator(),
                    2,
                    TextHitInfo.afterOffset(1),
                    TextHitInfo.afterOffset(1)
            );
            processImeMethod.invoke(tp, commitEvent);

            assertNull(uncommittedField.get(tp), "选词上屏后应立即清空未上屏缓存");
            assertTrue(commitLatch.await(2, TimeUnit.SECONDS), "应异步将选词上屏结果发送到 TtyConnector");
            synchronized (sentBytes) {
                assertEquals("测试", sentBytes.toString(StandardCharsets.UTF_8), "空格选词上屏后应将目标中文字符准确写入 TTY");
            }

            // 6. 验证同行中英文混排时 getFontToDisplay(char[], start, end, style) 不会将英文字符误判为中文字体导致错位
            Method getFontToDisplayMethod = tp.getClass().getDeclaredMethod(
                    "getFontToDisplay", char[].class, int.class, int.class, com.jediterm.terminal.TextStyle.class);
            getFontToDisplayMethod.setAccessible(true);

            String lineStr = "root@hhuangjjingccheng-Aspire-A715-51G:~# 测试";
            char[] lineChars = lineStr.toCharArray();
            int chineseIndex = lineStr.indexOf('测');
            java.awt.Font expectedAsciiFont = (java.awt.Font) getFontToDisplayMethod.invoke(
                    tp, lineChars, 0, 1, com.jediterm.terminal.TextStyle.EMPTY);

            for (int i = 0; i < chineseIndex; i++) {
                java.awt.Font charFont = (java.awt.Font) getFontToDisplayMethod.invoke(
                        tp, lineChars, i, i + 1, com.jediterm.terminal.TextStyle.EMPTY);
                assertEquals(expectedAsciiFont.getName(), charFont.getName(),
                        "索引 " + i + " ('" + lineChars[i] + "') 必须保持终端等宽字体，不应被同行末尾中文字符污染为比例字体");
            }
        } finally {
            panel.close();
        }
    }
}
