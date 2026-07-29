package com.jgl.fxshell.ui;

import com.jgl.fxshell.config.AppConfig;
import com.jgl.fxshell.config.AppConfigManager;
import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.config.SessionConfig;
import com.jgl.fxshell.config.SessionManager;
import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.FolderSwitchedEvent;
import com.jgl.fxshell.core.event.OpenSessionEvent;
import com.jgl.fxshell.utils.I18nUtils;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/**
 * 底部左侧：分类 Tab 栏 + 会话卡片区 (FolderTabBarPanel)
 * 结构：顶部横向胶囊 Tab + 下方会话卡片列表（对标截图底部左侧布局）
 */
public class FolderTabBarPanel extends JPanel {
    private final MainWindow mainWindow;
    private final JPanel tabContainer;
    private final JPanel sessionCardArea;
    private String currentFolder = AppConstants.DEFAULT_FOLDER;

    // IDEA Darcula Token
    private static final Color BG_SECTION = new Color(0x27, 0x28, 0x2b);
    private static final Color BG_CARD    = new Color(0x2b, 0x2d, 0x30);
    private static final Color BORDER_CLR = new Color(0x39, 0x3b, 0x40);
    private static final Color FG_BODY    = new Color(0xDF, 0xE1, 0xE5);
    private static final Color FG_MUTED   = new Color(0xA9, 0xB7, 0xC6);
    private static final Color ACCENT     = new Color(0x35, 0x74, 0xF0);
    private static final Color SESSION_ICON_BG = new Color(0x3A, 0x3C, 0x40);

    public FolderTabBarPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        setLayout(new BorderLayout());
        setOpaque(true);
        setPreferredSize(new Dimension(280, 0));
        setBorder(BorderFactory.createMatteBorder(1, 0, 0, 1, BORDER_CLR));

        // 顶部：胶囊 Tab 横向滚动栏
        tabContainer = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 3));
        tabContainer.setOpaque(false);
        JScrollPane tabScroll = new JScrollPane(tabContainer);
        tabScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        tabScroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        tabScroll.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_CLR));
        tabScroll.getViewport().setOpaque(false);
        tabScroll.setOpaque(false);
        tabScroll.setPreferredSize(new Dimension(0, 34));

        // 下方：会话卡片列表
        sessionCardArea = new JPanel();
        sessionCardArea.setLayout(new BoxLayout(sessionCardArea, BoxLayout.X_AXIS));
        sessionCardArea.setOpaque(true);
        sessionCardArea.setBackground(BG_SECTION);
        sessionCardArea.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        JScrollPane cardScroll = new JScrollPane(sessionCardArea);
        cardScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        cardScroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        cardScroll.setBorder(null);
        cardScroll.getViewport().setBackground(BG_SECTION);

        add(tabScroll, BorderLayout.NORTH);
        add(cardScroll, BorderLayout.CENTER);

        EventBusManager.subscribe(FolderSwitchedEvent.class, event ->
            SwingUtilities.invokeLater(() -> updateTabs(event.getFolderName())));

        refreshTabs();
    }

    public void updateTabs(String selectedFolder) {
        this.currentFolder = selectedFolder;
        refreshTabs();
    }

    public void refreshTabs() {
        tabContainer.removeAll();
        AppConfig config = AppConfigManager.loadConfig();
        List<String> folders = config.getFolders();

        for (String folder : folders) {
            String displayName = AppConstants.DEFAULT_FOLDER.equals(folder)
                ? I18nUtils.getString("index.folder.default") : folder;
            // 带文件夹图标的 Tab 胶囊
            JToggleButton btn = new JToggleButton("\uD83D\uDCC1 " + displayName);
            btn.putClientProperty("JButton.buttonType", "roundRect");
            btn.setFocusable(false);
            btn.setSelected(folder.equals(currentFolder));
            if (folder.equals(currentFolder)) btn.setFont(btn.getFont().deriveFont(Font.BOLD));
            btn.addActionListener(e -> {
                if (!folder.equals(currentFolder)) mainWindow.switchFolder(folder);
                else btn.setSelected(true);
            });
            tabContainer.add(btn);
        }
        tabContainer.revalidate();
        tabContainer.repaint();
        refreshSessionCards();
    }

    private void refreshSessionCards() {
        sessionCardArea.removeAll();
        List<SessionConfig> sessions = SessionManager.loadSessions();
        boolean hasAny = false;
        for (SessionConfig s : sessions) {
            String sf = s.getFolderName() != null ? s.getFolderName() : AppConstants.DEFAULT_FOLDER;
            if (!sf.equals(currentFolder)) continue;
            hasAny = true;
            sessionCardArea.add(createSessionCard(s));
            sessionCardArea.add(Box.createHorizontalStrut(6));
        }
        if (!hasAny) {
            JLabel empty = new JLabel("暂无会话");
            empty.setForeground(FG_MUTED);
            empty.setFont(empty.getFont().deriveFont(11f));
            sessionCardArea.add(empty);
        }
        sessionCardArea.add(Box.createHorizontalGlue());
        sessionCardArea.revalidate();
        sessionCardArea.repaint();
    }

    private JPanel createSessionCard(SessionConfig session) {
        JPanel card = new JPanel(new BorderLayout(6, 0));
        card.setOpaque(true);
        card.setBackground(SESSION_ICON_BG);
        card.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER_CLR),
            BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        card.setPreferredSize(new Dimension(88, 36));
        card.setMaximumSize(new Dimension(88, 36));
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        // 终端图标
        JLabel icon = new JLabel("\u2192");
        icon.setForeground(new Color(0xE8, 0xB0, 0x3E)); // 橙黄色终端图标
        icon.setFont(icon.getFont().deriveFont(Font.BOLD, 12f));
        card.add(icon, BorderLayout.WEST);

        // 会话名称
        String name = session.getName() != null && !session.getName().isEmpty()
            ? session.getName() : session.getHost();
        JLabel label = new JLabel(name);
        label.setForeground(FG_BODY);
        label.setFont(label.getFont().deriveFont(11f));
        card.add(label, BorderLayout.CENTER);

        // 双击连接
        card.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) EventBusManager.post(new OpenSessionEvent(session));
            }
            public void mouseEntered(java.awt.event.MouseEvent e) {
                card.setBackground(new Color(0x42, 0x44, 0x4a));
                card.repaint();
            }
            public void mouseExited(java.awt.event.MouseEvent e) {
                card.setBackground(SESSION_ICON_BG);
                card.repaint();
            }
        });
        return card;
    }
}
