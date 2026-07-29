package com.jgl.fxshell.ui;

import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.ToggleToolWindowEvent;

import javax.swing.*;
import java.awt.*;

/**
 * 底部固定图标条 (BottomBarPanel)
 * 固定 22px 高度，始终可见，包含横向工具窗口切换图标
 */
public class BottomBarPanel extends JPanel {

    private static final Color BORDER_CLR = new Color(0x39, 0x3b, 0x40);

    private final JToggleButton sessionTabBtn;
    private final JToggleButton cmdEditorBtn;

    public BottomBarPanel() {
        setLayout(new BorderLayout());
        setOpaque(true);
        setPreferredSize(new Dimension(0, 22));
        setMinimumSize(new Dimension(0, 22));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER_CLR));

        JPanel leftGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 1, 0));
        leftGroup.setOpaque(false);

        sessionTabBtn = createStripeBtn("\uD83D\uDCC1", "会话分类 (Sessions)");
        sessionTabBtn.addActionListener(e ->
            EventBusManager.post(new ToggleToolWindowEvent("SessionTabs")));
        leftGroup.add(sessionTabBtn);

        cmdEditorBtn = createStripeBtn("\u26A1", "命令编辑器 (Command Editor)");
        cmdEditorBtn.addActionListener(e ->
            EventBusManager.post(new ToggleToolWindowEvent("CommandEditor")));
        leftGroup.add(cmdEditorBtn);

        add(leftGroup, BorderLayout.WEST);

        JPanel rightGroup = new JPanel(new FlowLayout(FlowLayout.RIGHT, 1, 0));
        rightGroup.setOpaque(false);
        add(rightGroup, BorderLayout.EAST);
    }

    public void setSessionTabSelected(boolean selected) { sessionTabBtn.setSelected(selected); }
    public void setCmdEditorSelected(boolean selected)  { cmdEditorBtn.setSelected(selected); }

    private JToggleButton createStripeBtn(String text, String tooltip) {
        JToggleButton btn = new JToggleButton(text);
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.setToolTipText(tooltip);
        btn.setFocusable(false);
        btn.setPreferredSize(new Dimension(28, 22));
        btn.setFont(btn.getFont().deriveFont(11f));
        return btn;
    }
}
