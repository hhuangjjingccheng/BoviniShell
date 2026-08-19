package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.AppConstants;

import javax.swing.*;
import java.awt.*;

/**
 * 全局滚动条样式管理工具类。
 * <p>
 * 参考 IntelliJ IDEA New UI 滚动条视觉与交互规范，统一为整个软件应用极简、优雅的悬浮胶囊滚动条。
 */
public class ScrollBarUtils {

    private ScrollBarUtils() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }

    /**
     * 全局注册注入 FlatLaf 与 Swing UIManager 的 IDEA 规范滚动条设计令牌。
     */
    public static void configureGlobalScrollBarDefaults() {
        int barWidth = AppConstants.DEFAULT_SCROLLBAR_WIDTH;
        int thumbArc = ThemeUtils.getSmallArc();
        boolean isDark = ThemeUtils.isDark();

        UIManager.put("ScrollBar.width", barWidth);
        UIManager.put("ScrollBar.thumbArc", thumbArc);
        UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
        UIManager.put("ScrollBar.track", new Color(0, 0, 0, 0));
        UIManager.put("ScrollBar.trackArc", 0);
        UIManager.put("ScrollBar.showButtons", false);
        UIManager.put("ScrollBar.buttonSize", 0);
        UIManager.put("ScrollBar.minimumThumbSize", new Dimension(barWidth, AppConstants.DEFAULT_SCROLLBAR_MIN_THUMB_SIZE));

        Color thumbNormal = isDark ? new Color(255, 255, 255, 38) : new Color(0, 0, 0, 38);
        Color thumbHover = isDark ? new Color(255, 255, 255, 75) : new Color(0, 0, 0, 75);
        Color thumbPressed = isDark ? new Color(255, 255, 255, 115) : new Color(0, 0, 0, 115);

        UIManager.put("ScrollBar.thumb", thumbNormal);
        UIManager.put("ScrollBar.hoverThumbColor", thumbHover);
        UIManager.put("ScrollBar.pressedThumbColor", thumbPressed);
        UIManager.put("ScrollPane.smoothScrolling", true);
    }

    /**
     * 将指定的 JScrollBar 配置为 IDEA 极简悬浮胶囊样式。
     *
     * @param scrollBar 待应用样式的滚动条实例
     */
    public static void applyIdeaScrollBar(JScrollBar scrollBar) {
        if (scrollBar == null) return;
        scrollBar.setUI(new IdeaScrollBarUI());
        scrollBar.setOpaque(false);
        scrollBar.setUnitIncrement(16);
        if (scrollBar.getOrientation() == JScrollBar.VERTICAL) {
            scrollBar.setPreferredSize(new Dimension(AppConstants.DEFAULT_SCROLLBAR_WIDTH, -1));
        } else {
            scrollBar.setPreferredSize(new Dimension(-1, AppConstants.DEFAULT_SCROLLBAR_WIDTH));
        }
    }

    /**
     * 将指定的 JScrollPane（包含水平和垂直滚动条）配置为 IDEA 极简悬浮胶囊样式。
     *
     * @param scrollPane 待应用样式的滚动面板实例
     */
    public static void applyIdeaScrollBar(JScrollPane scrollPane) {
        if (scrollPane == null) return;
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setOpaque(false);
        if (scrollPane.getViewport() != null) {
            scrollPane.getViewport().setOpaque(false);
        }
        applyIdeaScrollBar(scrollPane.getVerticalScrollBar());
        applyIdeaScrollBar(scrollPane.getHorizontalScrollBar());
    }

    /**
     * 递归遍历组件树，为其中包含的所有 JScrollPane 与 JScrollBar 深度应用 IDEA 滚动条样式。
     *
     * @param component 根组件
     */
    public static void applyIdeaScrollBarRecursively(Component component) {
        if (component == null) return;

        if (component instanceof JScrollPane scrollPane) {
            applyIdeaScrollBar(scrollPane);
        } else if (component instanceof JScrollBar scrollBar) {
            applyIdeaScrollBar(scrollBar);
        }

        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                applyIdeaScrollBarRecursively(child);
            }
        }
    }
}
