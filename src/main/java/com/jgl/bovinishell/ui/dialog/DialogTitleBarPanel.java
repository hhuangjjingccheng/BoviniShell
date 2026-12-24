package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowsWindowUtils;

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
 * 5. 灵活支持左侧图标、主标题、角标/计数器以及右侧工具栏槽位（如搜索框、快捷按钮）；
 * 6. Windows 下经 {@link WindowsWindowUtils#mergeCustomTitleBar(Window, int)} 与 FlatLaf 窗口控制按钮浮层
 *    融合为单层标题栏（拖拽由 Win32 原生接管，本容器不挂载 MouseListener），并在右侧预留窗口按钮占位。
 */
public class DialogTitleBarPanel extends JPanel implements ThemeRefreshable {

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
    private JComponent trailingWrapper;
    private final boolean mergedTitleBar;
    private JPanel eastContainer;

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
        // 顶部与底部留白设为 0，外层底部分割线为 1px 动态描边，随深浅主题实时响应
        setBorder(new CompoundBorder(
                ThemeUtils.createDynamicMatteBorder(0, 0, 1, 0, ThemeUtils::getHeaderSeparatorColor),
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

        // Windows：将自定义标题栏与 FlatLaf 窗口控制按钮浮层融合为单层标题栏，并在右侧预留窗口按钮占位
        mergedTitleBar = WindowsWindowUtils.mergeCustomTitleBar(hostWindow, DEFAULT_HEIGHT);
        if (mergedTitleBar) {
            eastContainer = new JPanel(new BorderLayout());
            eastContainer.setOpaque(false);
            eastContainer.add(WindowsWindowUtils.createWindowButtonsPlaceholder(), BorderLayout.EAST);
            add(eastContainer, BorderLayout.EAST);
        }

        // 注册通用窗口拖拽手势（Windows 融合标题栏由 Win32 原生接管拖拽，容器挂载 MouseListener 会遮断 WM_NCHITTEST 导致无法拖动）
        if (!mergedTitleBar) {
            initWindowDragging();
        }
    }

    @Override
    public void refreshTheme() {
        if (titleLabel != null) {
            titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        }
        if (badgeLabel != null) {
            badgeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        }
        repaint();
    }

    private void initWindowDragging() {
        if (hostWindow == null) {
            return;
        }
        // macOS 原生透明标题栏（apple.awt.fullWindowContent + transparentTitleBar）已由 AppKit 原生接管 120Hz 硬件拖动，
        // 若再叠加 Swing 手动 setLocation 会与原生拖拽互相拉扯，导致拖动窗口时剧烈闪烁/抖动。
        if (MacWindowUtils.isMac() && isDecoratedWindow(hostWindow)) {
            return;
        }
        Point[] dragStartScreen = new Point[1];
        Point[] windowStartLoc = new Point[1];
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (!SwingUtilities.isLeftMouseButton(e)) {
                    return;
                }
                if (isInsideTrailingComponent(e.getPoint())) {
                    dragStartScreen[0] = null;
                    windowStartLoc[0] = null;
                    return;
                }
                dragStartScreen[0] = e.getLocationOnScreen();
                windowStartLoc[0] = hostWindow.getLocation();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                dragStartScreen[0] = null;
                windowStartLoc[0] = null;
            }
        });
        addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseDragged(MouseEvent e) {
                if (dragStartScreen[0] != null && windowStartLoc[0] != null) {
                    Point cur = e.getLocationOnScreen();
                    hostWindow.setLocation(
                            windowStartLoc[0].x + (cur.x - dragStartScreen[0].x),
                            windowStartLoc[0].y + (cur.y - dragStartScreen[0].y)
                    );
                }
            }
        });
    }

    private boolean isInsideTrailingComponent(Point p) {
        if (trailingComponent == null || !trailingComponent.isShowing()) {
            return false;
        }
        Point converted = SwingUtilities.convertPoint(this, p, trailingComponent);
        return trailingComponent.contains(converted);
    }

    private static boolean isDecoratedWindow(Window window) {
        if (window instanceof Dialog d) {
            return !d.isUndecorated();
        }
        if (window instanceof Frame f) {
            return !f.isUndecorated();
        }
        return false;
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
        if (trailingWrapper != null) {
            Container wrapperParent = trailingWrapper.getParent();
            if (wrapperParent != null) {
                wrapperParent.remove(trailingWrapper);
            }
            trailingWrapper = null;
        }
        this.trailingComponent = component;
        if (component != null) {
            // 右侧也包装在 GridBagLayout 居中对齐
            trailingWrapper = new JPanel(new GridBagLayout());
            trailingWrapper.setOpaque(false);
            GridBagConstraints gbc = new GridBagConstraints();
            gbc.gridx = 0;
            gbc.gridy = 0;
            gbc.anchor = GridBagConstraints.EAST;
            trailingWrapper.add(component, gbc);
            if (eastContainer != null) {
                // Windows 融合标题栏：工具组件位于窗口按钮占位左侧，避免被关闭按钮浮层遮挡
                eastContainer.add(trailingWrapper, BorderLayout.CENTER);
            } else {
                add(trailingWrapper, BorderLayout.EAST);
            }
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
