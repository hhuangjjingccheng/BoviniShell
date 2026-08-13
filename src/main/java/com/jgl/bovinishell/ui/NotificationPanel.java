package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.model.NotificationItem;

import javax.swing.*;
import java.awt.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import com.jgl.bovinishell.ui.components.RoundedCardPanel;

/**
 * 左侧通知面板 (NotificationPanel)
 * 展示时间轴连接日志、错误提示等系统通知
 */
public class NotificationPanel extends RoundedCardPanel {

    
    
    
    
    
    private static final Color ERR_RED    = new Color(0xFF, 0x5F, 0x57);
    private static final Color INFO_BLUE  = new Color(0x35, 0x74, 0xF0);
    private static final Color WARN_YELL  = new Color(0xF4, 0xBB, 0x45);

    private final JPanel listPanel;
    private final List<NotificationItem> items = new ArrayList<>();
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    public NotificationPanel() {
        setLayout(new BorderLayout());
        // removed setOpaque, setBackground, setBorder

        // 顶部标题条
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Component.borderColor")),
            BorderFactory.createEmptyBorder(6, 10, 6, 10)));
        JLabel title = new JLabel("通知");
        title.setForeground(UIManager.getColor("Label.foreground"));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
        header.add(title, BorderLayout.WEST);

        JPanel headerRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        headerRight.setOpaque(false);
        JLabel timeline = new JLabel("时间轴");
        timeline.setForeground(UIManager.getColor("Label.disabledForeground"));
        timeline.setFont(timeline.getFont().deriveFont(11f));
        headerRight.add(timeline);
        JButton clearBtn = new JButton("清除所有");
        clearBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        clearBtn.setFocusable(false);
        clearBtn.setFont(clearBtn.getFont().deriveFont(Font.BOLD, 11f));
        clearBtn.setForeground(new Color(0x35, 0x74, 0xF0));
        clearBtn.addActionListener(e -> clearAll());
        headerRight.add(clearBtn);
        header.add(headerRight, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        // 通知列表区
        listPanel = new JPanel();
        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));
        listPanel.setOpaque(false);
        listPanel.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));

        JScrollPane scroll = new JScrollPane(listPanel);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        add(scroll, BorderLayout.CENTER);

        // 订阅新通知事件
        EventBusManager.subscribe(NewNotificationEvent.class, event -> {
            if (event.getItem() != null) {
                NotificationItem item = event.getItem();
                if (item.getTime() == null || item.getTime().isEmpty()) {
                    item.setTime(LocalTime.now().format(TIME_FMT));
                }
                SwingUtilities.invokeLater(() -> addNotification(item));
            }
        });

        // 添加示例通知（供演示）
        addDemoNotifications();
    }

    private void addDemoNotifications() {
        addNotification(new NotificationItem("连接已断开",
            "服务器 [43.112.68.39] 已断开连接。", "11:53:11", null, null, NotificationItem.NotificationType.ERROR));
        addNotification(new NotificationItem("日志发送",
            "日志发送成功！感谢您的反馈。", "10:51:28", null, null, NotificationItem.NotificationType.INFO));
    }

    public void addNotification(NotificationItem item) {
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
            BorderFactory.createEmptyBorder(6, 10, 6, 10)));

        // 左侧类型图标圆点
        JLabel iconDot = new JLabel("\u25CF");
        iconDot.setFont(iconDot.getFont().deriveFont(10f));
        iconDot.setForeground(getTypeColor(item.getType()));
        iconDot.setVerticalAlignment(SwingConstants.TOP);
        card.add(iconDot, BorderLayout.WEST);

        // 中间内容区
        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setOpaque(false);

        JLabel titleLbl = new JLabel(item.getTitle() != null ? item.getTitle() : "");
        titleLbl.setForeground(UIManager.getColor("Label.foreground"));
        titleLbl.setFont(titleLbl.getFont().deriveFont(Font.BOLD, 12f));
        content.add(titleLbl);

        if (item.getSubtitle() != null && !item.getSubtitle().isEmpty()) {
            JLabel subLbl = new JLabel("<html><body style=\'width:160px\'>" + item.getSubtitle() + "</body></html>");
            subLbl.setForeground(UIManager.getColor("Label.foreground"));
            subLbl.setFont(subLbl.getFont().deriveFont(11f));
            content.add(subLbl);
        }
        card.add(content, BorderLayout.CENTER);

        // 右侧时间
        JLabel timeLbl = new JLabel(item.getTime() != null ? item.getTime() : "");
        timeLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
        timeLbl.setFont(timeLbl.getFont().deriveFont(10f));
        timeLbl.setVerticalAlignment(SwingConstants.TOP);
        card.add(timeLbl, BorderLayout.EAST);

        return card;
    }

    private Color getTypeColor(NotificationItem.NotificationType type) {
        if (type == null) return INFO_BLUE;
        return switch (type) {
            case ERROR   -> ERR_RED;
            case WARNING -> WARN_YELL;
            default      -> INFO_BLUE;
        };
    }

    private void clearAll() {
        items.clear();
        listPanel.removeAll();
        listPanel.revalidate();
        listPanel.repaint();
    }
}
