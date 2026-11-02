package com.jgl.bovinishell.utils;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JRootPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Frame;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;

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

    public static final String ESCAPE_CLOSE_ACTION_KEY = "windowEscapeClose";

    /**
     * 为 JDialog 统一绑定 Esc 快捷键关闭窗口。
     *
     * @param dialog 目标对话框
     */
    public static void installEscapeCloseOperation(JDialog dialog) {
        installEscapeCloseOperation(dialog, null);
    }

    /**
     * 为 JDialog 统一绑定 Esc 快捷键执行自定义关闭动作（若 closeAction 为 null 则默认调用 dialog.dispose()）。
     *
     * @param dialog      目标对话框
     * @param closeAction 自定义关闭回调
     */
    public static void installEscapeCloseOperation(JDialog dialog, Runnable closeAction) {
        if (dialog == null) {
            return;
        }
        JRootPane rootPane = dialog.getRootPane();
        KeyStroke escapeKey = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
        rootPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(escapeKey, ESCAPE_CLOSE_ACTION_KEY);
        rootPane.getActionMap().put(ESCAPE_CLOSE_ACTION_KEY, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (closeAction != null) {
                    closeAction.run();
                } else {
                    dialog.dispose();
                }
            }
        });
    }
}
