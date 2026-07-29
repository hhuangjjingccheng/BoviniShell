package com.jgl.fxshell.ui;

import com.jgl.fxshell.config.AppConfig;
import com.jgl.fxshell.config.AppConfigManager;
import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.FolderSwitchedEvent;
import com.jgl.fxshell.utils.I18nUtils;

import javax.swing.*;
import java.awt.*;
import java.util.List;

/**
 * 项目/文件夹 Tab 栏 (FolderTabBarPanel)
 * 位于 TopBar 下方，展示横向滚动的分类标签页 (如 "默认", "12", "新分类")
 */
public class FolderTabBarPanel extends JPanel {
    private final MainWindow mainWindow;
    private final JPanel tabContainer;
    private String currentFolder = AppConstants.DEFAULT_FOLDER;

    public FolderTabBarPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        setLayout(new BorderLayout());
        setOpaque(true);
        setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Separator.foreground")));

        tabContainer = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        tabContainer.setOpaque(false);

        JScrollPane scrollPane = new JScrollPane(tabContainer);
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        scrollPane.setBorder(null);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.setOpaque(false);

        add(scrollPane, BorderLayout.CENTER);

        // 订阅文件夹切换事件
        EventBusManager.subscribe(FolderSwitchedEvent.class, event -> {
            SwingUtilities.invokeLater(() -> updateTabs(event.getFolderName()));
        });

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
            String displayName = AppConstants.DEFAULT_FOLDER.equals(folder) ? 
                I18nUtils.getString("index.folder.default") : folder;

            JToggleButton btn = new JToggleButton(displayName);
            btn.setFocusable(false);
            btn.setSelected(folder.equals(currentFolder));

            if (folder.equals(currentFolder)) {
                btn.setFont(btn.getFont().deriveFont(Font.BOLD));
            }

            btn.addActionListener(e -> {
                if (!folder.equals(currentFolder)) {
                    mainWindow.switchFolder(folder);
                } else {
                    btn.setSelected(true);
                }
            });

            tabContainer.add(btn);
        }

        tabContainer.revalidate();
        tabContainer.repaint();
    }
}
