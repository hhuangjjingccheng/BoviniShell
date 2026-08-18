package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.beans.Beans;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 左侧通知面板 (NotificationPanel)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class NotificationPanel extends RoundedCardPanel {
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private JLabel titleLabel;
    private JLabel timelineLabel;
    private JButton clearBtn;
    private JPanel listPanel;
    private JScrollPane scroll;
    private final List<NotificationItem> items = new ArrayList<>();

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public NotificationPanel() {
        initComponents();
        initData();
        if (!Beans.isDesignTime()) {
            initEvents();
        }
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        setLayout(new BorderLayout());

        // 1. 顶部标题条
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        header.setBorder(ThemeUtils.createHeaderBorder());

        titleLabel = new JLabel("通知");
        titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 12f));
        header.add(titleLabel, BorderLayout.WEST);

        JPanel headerRight = new JPanel();
        headerRight.setLayout(new BoxLayout(headerRight, BoxLayout.X_AXIS));
        headerRight.setOpaque(false);

        timelineLabel = new JLabel("时间轴");
        timelineLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        timelineLabel.setFont(timelineLabel.getFont().deriveFont(11f));
        timelineLabel.setAlignmentY(Component.CENTER_ALIGNMENT);
        headerRight.add(timelineLabel);
        headerRight.add(Box.createHorizontalStrut(8));

        clearBtn = new JButton("清除所有");
        clearBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        clearBtn.setFocusable(false);
        clearBtn.setFont(clearBtn.getFont().deriveFont(Font.BOLD, 11f));
        clearBtn.setForeground(ThemeUtils.getInfoColor());
        clearBtn.setAlignmentY(Component.CENTER_ALIGNMENT);
        headerRight.add(clearBtn);

        header.add(headerRight, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        // 2. 通知列表区
        listPanel = new JPanel();
        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));
        listPanel.setOpaque(false);
        listPanel.setBorder(new EmptyBorder(4, 0, 4, 0));

        scroll = new JScrollPane(listPanel);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        add(scroll, BorderLayout.CENTER);
    }

    /**
     * 初始数据
     */
    private void initData() {
        addNotification(new NotificationItem("连接已断开",
                "服务器 [43.112.68.39] 已断开连接。", "11:53:11", null, null, NotificationItem.NotificationType.ERROR));
        addNotification(new NotificationItem("日志发送",
                "日志发送成功！感谢您的反馈。", "10:51:28", null, null, NotificationItem.NotificationType.INFO));
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        clearBtn.addActionListener(e -> clearAll());
        EventBusManager.subscribe(NewNotificationEvent.class, event -> {
            SwingUtilities.invokeLater(() -> addNotification(event.getItem()));
        });
    }

    public void addNotification(NotificationItem item) {
        if (item == null) return;
        if (item.getTime() == null || item.getTime().isEmpty()) {
            item.setTime(LocalTime.now().format(TIME_FMT));
        }
        items.add(0, item);
        JPanel card = buildCard(item);
        listPanel.add(card, 0);
        listPanel.revalidate();
        listPanel.repaint();
    }

    private JPanel buildCard(NotificationItem item) {
        JPanel card = new JPanel(new BorderLayout(6, 0));
        card.setOpaque(false);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Component.borderColor")),
                new EmptyBorder(6, 10, 6, 10)));

        JLabel iconDot = new JLabel("\u25CF");
        iconDot.setFont(iconDot.getFont().deriveFont(10f));
        iconDot.setForeground(getTypeColor(item.getType()));
        iconDot.setVerticalAlignment(SwingConstants.TOP);
        card.add(iconDot, BorderLayout.WEST);

        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setOpaque(false);

        JLabel titleLbl = new JLabel(item.getTitle() != null ? item.getTitle() : "");
        titleLbl.setForeground(UIManager.getColor("Label.foreground"));
        titleLbl.setFont(titleLbl.getFont().deriveFont(Font.BOLD, 12f));
        content.add(titleLbl);

        if (item.getSubtitle() != null && !item.getSubtitle().isEmpty()) {
            JLabel subLbl = new JLabel("<html><body style='width:160px'>" + item.getSubtitle() + "</body></html>");
            subLbl.setForeground(UIManager.getColor("Label.foreground"));
            subLbl.setFont(subLbl.getFont().deriveFont(11f));
            content.add(subLbl);
        }
        card.add(content, BorderLayout.CENTER);

        JLabel timeLbl = new JLabel(item.getTime() != null ? item.getTime() : "");
        timeLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
        timeLbl.setFont(timeLbl.getFont().deriveFont(10f));
        timeLbl.setVerticalAlignment(SwingConstants.TOP);
        card.add(timeLbl, BorderLayout.EAST);

        return card;
    }

    private Color getTypeColor(NotificationItem.NotificationType type) {
        if (type == null) return ThemeUtils.getInfoColor();
        return switch (type) {
            case ERROR -> ThemeUtils.getDangerColor();
            case WARNING -> ThemeUtils.getWarningColor();
            default -> ThemeUtils.getInfoColor();
        };
    }

    private void clearAll() {
        items.clear();
        listPanel.removeAll();
        listPanel.revalidate();
        listPanel.repaint();
    }
}
