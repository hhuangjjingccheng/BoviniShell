package com.jgl.fxshell.ui;

import com.jgl.fxshell.config.AppConfig;
import com.jgl.fxshell.config.AppConfigManager;
import com.jgl.fxshell.config.AppConstants;
import com.jgl.fxshell.config.SessionConfig;
import com.jgl.fxshell.config.SessionManager;
import com.jgl.fxshell.core.EventBusManager;
import com.jgl.fxshell.core.event.FolderSwitchedEvent;
import com.jgl.fxshell.core.event.OpenNewSessionDialogEvent;
import com.jgl.fxshell.core.event.ShowExplorerViewEvent;
import com.jgl.fxshell.ui.dialog.KeyManagerDialog;
import com.jgl.fxshell.ui.dialog.SettingsDialog;
import com.jgl.fxshell.utils.I18nUtils;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

/**
 * 顶栏组件 (TopBarPanel)
 * 包含：应用 Logo、项目/文件夹切换下拉菜单、新建会话按钮、搜索框、更多菜单 ("⋮")
 */
public class TopBarPanel extends JPanel {
    private final MainWindow mainWindow;
    private final JButton projectDropdownBtn;
    private final JButton newSessionBtn;
    private final JTextField searchField;
    private final JButton moreBtn;
    private String currentFolder = AppConstants.DEFAULT_FOLDER;

    public TopBarPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        setLayout(new BorderLayout());
        setOpaque(true);
        setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Separator.foreground")),
            BorderFactory.createEmptyBorder(4, 8, 4, 8)
        ));

        // 左侧：Logo + 项目/分类下拉按钮
        JPanel leftBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftBox.setOpaque(false);

        JLabel logoLabel = new JLabel("⚡"); // 图标
        logoLabel.setFont(logoLabel.getFont().deriveFont(Font.BOLD, 16f));
        leftBox.add(logoLabel);

        projectDropdownBtn = new JButton("默认 ∨");
        projectDropdownBtn.setFocusable(false);
        projectDropdownBtn.addActionListener(e -> showProjectPopupMenu(projectDropdownBtn));
        leftBox.add(projectDropdownBtn);

        // 中间：搜索框
        JPanel centerBox = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        centerBox.setOpaque(false);
        searchField = new JTextField(15);
        searchField.putClientProperty("JTextField.placeholderText", "搜索会话...");
        centerBox.add(searchField);

        // 右侧：新建会话按钮 + 更多菜单按钮
        JPanel rightBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightBox.setOpaque(false);

        newSessionBtn = new JButton("+ 新建会话");
        newSessionBtn.setFocusable(false);
        newSessionBtn.addActionListener(e -> EventBusManager.post(new OpenNewSessionDialogEvent()));
        rightBox.add(newSessionBtn);

        moreBtn = new JButton("⋮");
        moreBtn.setToolTipText("更多");
        moreBtn.setFocusable(false);
        moreBtn.addActionListener(e -> showMorePopupMenu(moreBtn));
        rightBox.add(moreBtn);

        add(leftBox, BorderLayout.WEST);
        add(centerBox, BorderLayout.CENTER);
        add(rightBox, BorderLayout.EAST);

        // 订阅文件夹切换事件
        EventBusManager.subscribe(FolderSwitchedEvent.class, event -> {
            SwingUtilities.invokeLater(() -> updateProjectDropdown(event.getFolderName()));
        });
    }

    public void updateProjectDropdown(String folderName) {
        this.currentFolder = folderName;
        String display = AppConstants.DEFAULT_FOLDER.equals(folderName) ? 
            I18nUtils.getString("index.folder.default") : folderName;
        projectDropdownBtn.setText(display + " ∨");
    }

    private void showProjectPopupMenu(Component invoker) {
        JPopupMenu menu = new JPopupMenu();
        AppConfig config = AppConfigManager.loadConfig();
        List<String> folders = config.getFolders();

        for (String folder : folders) {
            String displayName = AppConstants.DEFAULT_FOLDER.equals(folder) ? 
                I18nUtils.getString("index.folder.default") : folder;
            JMenuItem item = new JMenuItem(displayName);
            if (folder.equals(currentFolder)) {
                item.setFont(item.getFont().deriveFont(Font.BOLD));
            }
            item.addActionListener(e -> {
                mainWindow.switchFolder(folder);
                EventBusManager.post(new ShowExplorerViewEvent(ShowExplorerViewEvent.ViewType.SESSIONS));
            });

            // 右键重命名/删除（除默认文件夹外）
            if (!AppConstants.DEFAULT_FOLDER.equals(folder)) {
                item.addMouseListener(new MouseAdapter() {
                    @Override
                    public void mousePressed(MouseEvent e) {
                        if (SwingUtilities.isRightMouseButton(e)) {
                            menu.setVisible(false);
                            showFolderContextMenu(invoker, folder, e.getXOnScreen(), e.getYOnScreen());
                        }
                    }
                });
            }

            menu.add(item);
        }

        menu.addSeparator();
        JMenuItem addFolderItem = new JMenuItem("+ 新建项目分类");
        addFolderItem.addActionListener(e -> {
            String name = JOptionPane.showInputDialog(mainWindow, "请输入新分类名称：", "新建分类", JOptionPane.PLAIN_MESSAGE);
            if (name != null && !name.trim().isEmpty()) {
                String cleanName = name.trim();
                if (!config.getFolders().contains(cleanName)) {
                    config.getFolders().add(cleanName);
                    AppConfigManager.saveConfig(config);
                    mainWindow.switchFolder(cleanName);
                    mainWindow.refreshData();
                } else {
                    JOptionPane.showMessageDialog(mainWindow, "分类已存在！", "提示", JOptionPane.WARNING_MESSAGE);
                }
            }
        });
        menu.add(addFolderItem);

        menu.show(invoker, 0, invoker.getHeight());
    }

    private void showFolderContextMenu(Component invoker, String folder, int x, int y) {
        JPopupMenu popup = new JPopupMenu();
        JMenuItem renameItem = new JMenuItem("重命名");
        renameItem.addActionListener(e -> {
            String newName = JOptionPane.showInputDialog(mainWindow, "请输入新的分类名称：", folder);
            if (newName != null && !newName.trim().isEmpty() && !newName.equals(folder)) {
                AppConfig config = AppConfigManager.loadConfig();
                int idx = config.getFolders().indexOf(folder);
                if (idx >= 0) {
                    config.getFolders().set(idx, newName.trim());
                    AppConfigManager.saveConfig(config);

                    List<SessionConfig> sessions = SessionManager.loadSessions();
                    for (SessionConfig sc : sessions) {
                        if (folder.equals(sc.getFolderName())) {
                            sc.setFolderName(newName.trim());
                        }
                    }
                    SessionManager.saveSessions(sessions);
                    mainWindow.switchFolder(newName.trim());
                    mainWindow.refreshData();
                }
            }
        });

        JMenuItem deleteItem = new JMenuItem("删除");
        deleteItem.addActionListener(e -> {
            int confirm = JOptionPane.showConfirmDialog(mainWindow, 
                "确定要删除分类 [" + folder + "] 吗？(会话将被移至默认分类)", "确认删除", JOptionPane.YES_NO_OPTION);
            if (confirm == JOptionPane.YES_OPTION) {
                AppConfig config = AppConfigManager.loadConfig();
                config.getFolders().remove(folder);
                AppConfigManager.saveConfig(config);

                List<SessionConfig> sessions = SessionManager.loadSessions();
                for (SessionConfig sc : sessions) {
                    if (folder.equals(sc.getFolderName())) {
                        sc.setFolderName(AppConstants.DEFAULT_FOLDER);
                    }
                }
                SessionManager.saveSessions(sessions);
                mainWindow.switchFolder(AppConstants.DEFAULT_FOLDER);
                mainWindow.refreshData();
            }
        });

        popup.add(renameItem);
        popup.add(deleteItem);
        popup.show(invoker, 0, invoker.getHeight());
    }

    private void showMorePopupMenu(Component invoker) {
        JPopupMenu menu = new JPopupMenu();

        JMenuItem keyManagerItem = new JMenuItem("🔑 密钥管理");
        keyManagerItem.addActionListener(e -> KeyManagerDialog.showDialog(mainWindow));
        menu.add(keyManagerItem);

        JMenuItem settingsItem = new JMenuItem("⚙ 设置");
        settingsItem.addActionListener(e -> SettingsDialog.showDialog(mainWindow));
        menu.add(settingsItem);

        menu.addSeparator();
        JMenuItem exitItem = new JMenuItem("🚪 退出");
        exitItem.addActionListener(e -> System.exit(0));
        menu.add(exitItem);

        menu.show(invoker, 0, invoker.getHeight());
    }
}
