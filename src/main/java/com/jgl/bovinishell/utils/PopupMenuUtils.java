package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.AppIcons;

import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import java.awt.Cursor;
import java.awt.event.ActionListener;

/**
 * 弹出菜单工具类 (PopupMenuUtils)
 * <p>
 * 提供弹出菜单生命周期管理、通用防连击/Toggle交互逻辑以及菜单项工厂化快速构造的封装。
 */
public class PopupMenuUtils {
    private static final String CLIENT_PROPERTY_CLOSED_TIME = "popupClosedTime";
    private static final long REOPEN_BLOCK_TIME_MS = 200;

    /**
     * 创建标准弹出菜单项 (包含文本、图标、点击回调与光标样式)。
     *
     * @param text   菜单项显示文本
     * @param icon   菜单项图标 (可为 null)
     * @param action 点击监听器 (可为 null)
     * @return 构造完成的 JMenuItem 实例
     */
    public static JMenuItem createMenuItem(String text, Icon icon, ActionListener action) {
        JMenuItem item = new JMenuItem(text);
        if (icon != null) {
            item.setIcon(icon);
        }
        if (action != null) {
            item.addActionListener(action);
        }
        item.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return item;
    }

    /**
     * 创建基于全局强类型枚举图标的标准弹出菜单项。
     *
     * @param text     菜单项显示文本
     * @param iconEnum 图标枚举对象
     * @param action   点击监听器
     * @return 构造完成的 JMenuItem 实例
     */
    public static JMenuItem createMenuItem(String text, AppIcons iconEnum, ActionListener action) {
        Icon icon = iconEnum != null ? iconEnum.get(AppIcons.SIZE_SMALL) : null;
        return createMenuItem(text, icon, action);
    }

    /**
     * 为弹出菜单安装生命周期监听器。
     * 当菜单关闭时，在触发组件上打上时间戳标记，以便配合 {@link #shouldBlockPopupReopen(JComponent)}
     * 使用，完美实现“点击关闭”的 Toggle 交互效果。
     *
     * @param popupMenu 要监听的弹出菜单
     * @param invoker   触发该菜单的组件（通常是下拉按钮）
     */
    public static void installToggleListener(JPopupMenu popupMenu, JComponent invoker) {
        popupMenu.addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
                invoker.putClientProperty(CLIENT_PROPERTY_CLOSED_TIME, System.currentTimeMillis());
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent e) {
            }
        });
    }

    /**
     * 判断按钮是否应该拦截此次点击事件。
     * 通过检查上次弹窗关闭的时间，防止刚因为点击其他区域（或按钮自身）被隐藏的菜单再次立即弹出。
     *
     * @param invoker 触发弹窗的组件
     * @return true 表示应该拦截（不展示弹框），false 表示可以正常展示弹框
     */
    public static boolean shouldBlockPopupReopen(JComponent invoker) {
        Long closedTime = (Long) invoker.getClientProperty(CLIENT_PROPERTY_CLOSED_TIME);
        return closedTime != null && System.currentTimeMillis() - closedTime < REOPEN_BLOCK_TIME_MS;
    }
}
