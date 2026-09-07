package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.*;

import static org.junit.jupiter.api.Assertions.*;

public class ThemeColorSwapTest {

    @BeforeAll
    static void setUp() {
        try {
            FlatMacDarkLaf.setup();
            ThemeUtils.initLookAndFeel();
        } catch (Exception ignored) {
        }
    }

    @Test
    @DisplayName("验证深色模式下卡片背景已更新为深黑 #1E1E1E，主体背景已更新为质感灰 #2B2D30")
    void testThemeColorSwapTokens() {
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        Color mainBg = ThemeUtils.getMainBackgroundColor();

        assertNotNull(cardBg, "卡片背景色不能为空");
        assertNotNull(mainBg, "主体背景色不能为空");

        assertEquals(new Color(0x1E, 0x1E, 0x1E), cardBg, "深色模式下所有卡片背景色应为深黑 #1E1E1E");
        assertEquals(new Color(0x2B, 0x2D, 0x30), mainBg, "深色模式下主工作台主体背景色应为质感灰 #2B2D30");
    }

    @Test
    @DisplayName("验证主窗口及其外层侧边栏组件底色与主体背景色一致")
    void testMainWindowAndChromeColors() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        MainWindow window = new MainWindow();
        try {
            assertEquals(ThemeUtils.getMainBackgroundColor(), window.getContentPane().getBackground(),
                    "MainWindow contentPane 底色应与主体背景色 #2B2D30 一致");

            FarLeftBarPanel farLeft = new FarLeftBarPanel(window);
            assertEquals(ThemeUtils.getMainBackgroundColor(), farLeft.getBackground(),
                    "最左侧导航栏背景色应与主体背景色 #2B2D30 一致");

            FarRightBarPanel farRight = new FarRightBarPanel(window);
            assertEquals(ThemeUtils.getMainBackgroundColor(), farRight.getBackground(),
                    "最右侧工具栏背景色应与主体背景色 #2B2D30 一致");

            StatusBarPanel statusBar = new StatusBarPanel(window);
            assertEquals(ThemeUtils.getMainBackgroundColor(), statusBar.getBackground(),
                    "底部状态栏背景色应与主体背景色 #2B2D30 一致");
        } finally {
            window.dispose();
        }
    }
}
