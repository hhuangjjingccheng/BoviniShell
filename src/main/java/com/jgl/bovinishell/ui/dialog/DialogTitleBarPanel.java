package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;

/**
 * 现代化统一对话框标题栏容器 (DialogTitleBarPanel)
 * <p>
 * 核心规范与架构设计：
 * 1. 统一 34px 基准高度，保证呼吸感与紧凑度的黄金平衡；
 * 2. macOS 下左侧安全避让间距统一为 82px（13px 按钮起点 + 54px 红绿灯宽度 + 15px 视觉呼吸间距），
 *    Windows/Linux 下统一为标准 16px 边距；
 * 3. 严格几何对称：上下内边距为 0，底边包含 1px 细分割线，内部组件通过 CENTER 对齐锁定在 y = 16.5~17px 中心线，
 *    与底层 macOS 原生红绿灯中心实现数学级垂直对齐；
 * 4. 内置鼠标拖拽窗口移动 (Window Dragging) 引擎，免除各弹窗重复实现；
 * 5. 灵活支持左侧图标、主标题、角标/计数器以及右侧工具栏槽位（如搜索框、快捷按钮）。
 */
public class DialogTitleBarPanel extends JPanel {

    public static final int DEFAULT_HEIGHT = 34;
    public static final int MAC_LEFT_SPACING = 82;
    public static final int NON_MAC_LEFT_SPACING = 16;
    public static final int RIGHT_SPACING = 16;

    private final Window hostWindow;
    private final JPanel westBox;
    private final JLabel titleIconLabel;
    private final JLabel titleLabel;
    private final JLabel badgeLabel;
    private JComponent trailingComponent;

    /**
     * 构造标准对话框标题栏。
     *
     * @param hostWindow 宿主窗口（用于窗口拖拽）
     * @param titleText  标题文本
     */
    public DialogTitleBarPanel(Window hostWindow, String titleText) {
        this(hostWindow, titleText, null);
    }

    /**
     * 构造带图标的标准对话框标题栏。
     *
     * @param hostWindow 宿主窗口
     * @param titleText  标题文本
     * @param icon       前置图标（可为 null）
     */
    public DialogTitleBarPanel(Window hostWindow, String titleText, Icon icon) {
        super(new BorderLayout());
        this.hostWindow = hostWindow;

        setOpaque(false);
        setPreferredSize(new Dimension(-1, DEFAULT_HEIGHT));
        setMinimumSize(new Dimension(-1, DEFAULT_HEIGHT));

        int leftPad = MacWindowUtils.isMac() ? MAC_LEFT_SPACING : NON_MAC_LEFT_SPACING;
        // 顶部与底部留白设为 0，外层底部分割线为 1px，形成标准的 CompoundBorder
        setBorder(new CompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(0, leftPad, 0, RIGHT_SPACING)
        ));

        // 左侧内容容器：垂直居中对齐
        westBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        westBox.setOpaque(false);
        westBox.setAlignmentY(Component.CENTER_ALIGNMENT);

        // 1. 图标 Label
        titleIconLabel = new JLabel();
        titleIconLabel.setVerticalAlignment(SwingConstants.CENTER);
        if (icon != null) {
            titleIconLabel.setIcon(icon);
            westBox.add(titleIconLabel);
        }

        // 2. 标题 Label
        titleLabel = new JLabel(titleText != null ? titleText : "");
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 13.5f));
        titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        titleLabel.setHorizontalAlignment(SwingConstants.LEFT);
        titleLabel.setVerticalAlignment(SwingConstants.CENTER);
        westBox.add(titleLabel);

        // 3. 辅助徽标 Label（如 (0)）
        badgeLabel = new JLabel();
        badgeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        badgeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        badgeLabel.setVerticalAlignment(SwingConstants.CENTER);
        badgeLabel.setVisible(false);
        westBox.add(badgeLabel);

        // 包装在居中容器内以确保在 33px 空间内数学级垂直对称
        JPanel centerWrapper = new JPanel(new GridBagLayout());
        centerWrapper.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.weightx = 1.0;
        centerWrapper.add(westBox, gbc);

        add(centerWrapper, BorderLayout.WEST);

        // 注册通用窗口拖拽手势
        initWindowDragging();
    }

    private void initWindowDragging() {
        if (hostWindow == null) {
            return;
        }
        Point[] dragPoint = new Point[1];
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                // 如果点击到东侧可交互输入控件（如搜索框），不触发拖动
                if (trailingComponent != null && trailingComponent.getBounds().contains(e.getPoint())) {
                    return;
                }
                dragPoint[0] = e.getPoint();
            }
        });
        addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseDragged(MouseEvent e) {
                if (dragPoint[0] != null) {
                    Point loc = hostWindow.getLocation();
                    hostWindow.setLocation(loc.x + e.getX() - dragPoint[0].x, loc.y + e.getY() - dragPoint[0].y);
                }
            }
        });
    }

    /**
     * 设置左侧前置图标。
     */
    public void setLeadingIcon(Icon icon) {
        if (icon != null) {
            titleIconLabel.setIcon(icon);
            if (titleIconLabel.getParent() == null) {
                westBox.add(titleIconLabel, 0);
            }
            titleIconLabel.setVisible(true);
        } else {
            titleIconLabel.setVisible(false);
        }
        revalidate();
        repaint();
    }

    /**
     * 设置主标题文本。
     */
    public void setTitleText(String text) {
        titleLabel.setText(text != null ? text : "");
    }

    /**
     * 设置辅助徽标文本（如 "(3)"）。
     */
    public void setBadgeText(String text) {
        if (text != null && !text.isEmpty()) {
            badgeLabel.setText(text);
            badgeLabel.setVisible(true);
        } else {
            badgeLabel.setVisible(false);
        }
        revalidate();
        repaint();
    }

    /**
     * 在顶栏右侧设置自定义工具组件（如搜索框、动作按钮组）。
     */
    public void setTrailingComponent(JComponent component) {
        if (this.trailingComponent != null) {
            remove(this.trailingComponent);
        }
        this.trailingComponent = component;
        if (component != null) {
            // 右侧也包装在 GridBagLayout 居中对齐
            JPanel eastWrapper = new JPanel(new GridBagLayout());
            eastWrapper.setOpaque(false);
            GridBagConstraints gbc = new GridBagConstraints();
            gbc.gridx = 0;
            gbc.gridy = 0;
            gbc.anchor = GridBagConstraints.EAST;
            eastWrapper.add(component, gbc);
            add(eastWrapper, BorderLayout.EAST);
        }
        revalidate();
        repaint();
    }

    public JLabel getTitleLabel() {
        return titleLabel;
    }

    public JLabel getTitleIconLabel() {
        return titleIconLabel;
    }

    public JLabel getBadgeLabel() {
        return badgeLabel;
    }

    public JPanel getWestBox() {
        return westBox;
    }

    public JComponent getTrailingComponent() {
        return trailingComponent;
    }
}
