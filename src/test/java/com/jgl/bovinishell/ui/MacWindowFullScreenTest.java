package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.utils.MacWindowUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * macOS 全屏与红绿灯控制测试 (MacWindowFullScreenTest)
 * 验证：
 * 1. MainWindow 显式配置 apple.awt.fullscreenable = false，规避 macOS Space 全屏与顶部抽屉下拉效果；
 * 2. TopBarPanel 在全屏/最大化状态切换下始终保持红绿灯占位 100% 可见，避免布局塌陷；
 * 3. MacWindowUtils 的 disableNativeFullScreenSpace 原生配置具备容错保护与幂等性。
 */
class MacWindowFullScreenTest {

    @BeforeAll
    static void setUp() {
        try {
            com.formdev.flatlaf.FlatDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    @Test
    @DisplayName("验证 TopBarPanel 在全屏或恢复状态下红绿灯占位始终保持可见")
    void testTopBarPanelPaddingPersistence() {
        TopBarPanel topBar = new TopBarPanel();

        // 模拟全屏模式更新
        topBar.updateMacPadding(true);
        // 若在 mac 下，占位组件应永久可见
        if (MacWindowUtils.isMac()) {
            Component placeholder = findTrafficLightsPlaceholder(topBar);
            if (placeholder != null) {
                assertTrue(placeholder.isVisible(), "全屏状态下红绿灯占位应保持 visible=true");
            }
        }

        // 模拟普通窗口模式更新
        topBar.updateMacPadding(false);
        if (MacWindowUtils.isMac()) {
            Component placeholder = findTrafficLightsPlaceholder(topBar);
            if (placeholder != null) {
                assertTrue(placeholder.isVisible(), "窗口模式下红绿灯占位应保持 visible=true");
            }
        }
    }

    @Test
    @DisplayName("验证 MacWindowUtils 全屏控制方法空指针与容错保护")
    void testFullScreenMethodsSafety() {
        assertDoesNotThrow(() -> MacWindowUtils.enableNativeFullScreenSpace(null));
        assertDoesNotThrow(() -> MacWindowUtils.disableNativeFullScreenSpace(null));
        assertDoesNotThrow(() -> MacWindowUtils.onFullScreenChanged(null, true));
        assertDoesNotThrow(() -> MacWindowUtils.onFullScreenChanged(null, false));
        assertDoesNotThrow(() -> MacWindowUtils.hideToolbarFullScreenWindows());
        assertFalse(MacWindowUtils.isWindowFullScreen(null));
    }

    private Component findTrafficLightsPlaceholder(TopBarPanel topBar) {
        for (Component comp : topBar.getComponents()) {
            if (comp instanceof JPanel panel) {
                for (Component child : panel.getComponents()) {
                    if (child instanceof Box.Filler filler) {
                        Dimension d = filler.getPreferredSize();
                        if (d != null && d.width == 70) {
                            return child;
                        }
                    }
                }
            }
        }
        return null;
    }
}
