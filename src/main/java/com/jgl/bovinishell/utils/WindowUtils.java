package com.jgl.bovinishell.utils;

import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Frame;
import java.awt.Window;

/**
 * 窗口与对话框层次辅助工具类 (WindowUtils)
 * <p>
 * 解决 AWT / Swing 体系中 JDialog 对父窗口类型的严格限制：
 * JDialog 的 owner 必须是 Frame 或 Dialog（或者为 null）。
 * 若将 JWindow（如悬浮气泡、Popup 浮窗）直接作为 owner 传入，
 * AWT 将抛出 java.lang.IllegalArgumentException: Wrong parent window。
 */
public final class WindowUtils {

    private WindowUtils() {
    }

    /**
     * 将任意 Window 对象解析为适合作为 JDialog owner 的合法窗口 (Frame 或 Dialog)。
     * 若传入的 window 是 JWindow 等其他 Window 类型，将沿着 owner 层次链向上回溯，
     * 直至找到所属的 Frame 或 Dialog；若回溯至根仍无则安全返回 null。
     *
     * @param window 待解析的窗口对象
     * @return 合法的 Frame 或 Dialog 实例，或 null
     */
    public static Window resolveDialogOwner(Window window) {
        Window current = window;
        while (current != null && !(current instanceof Frame) && !(current instanceof Dialog)) {
            current = current.getOwner();
        }
        return current;
    }

    /**
     * 从任意 Swing 组件中解析出适合作为 JDialog owner 的合法窗口。
     *
     * @param component 触发弹窗的组件
     * @return 合法的 Frame 或 Dialog 实例，或 null
     */
    public static Window findDialogOwner(Component component) {
        if (component == null) {
            return null;
        }
        Window window = (component instanceof Window)
                ? (Window) component
                : SwingUtilities.getWindowAncestor(component);
        return resolveDialogOwner(window);
    }
}
