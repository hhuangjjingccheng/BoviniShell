package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.config.SessionManager;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.EditSessionEvent;
import com.jgl.bovinishell.core.event.FolderSwitchedEvent;
import com.jgl.bovinishell.core.event.OpenNewSessionDialogEvent;
import com.jgl.bovinishell.core.event.OpenSessionEvent;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;

import javax.swing.*;
import javax.swing.tree.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

/**
 * 左侧会话资源管理器 (ExplorerPanel)
 * 展示项目/分类树及包含的 SSH 会话列表 (如 默认 -> 47.98.179.188, 43.112.68.39)
 * 支持双击发起 SSH 终端连接，右键菜单支持新建、编辑、删除与连接
 */
public class ExplorerPanel extends RoundedCardPanel {
    private final MainWindow mainWindow;
    private final JTree sessionTree;
    private final DefaultTreeModel treeModel;
    private final DefaultMutableTreeNode rootNode;
    private JLabel titleLabel;
    private String currentFolder = AppConstants.DEFAULT_FOLDER;

    public ExplorerPanel(MainWindow mainWindow) {
        this.mainWindow = mainWindow;
        setLayout(new BorderLayout());

        // 顶栏：标题 + "+" 新建按钮
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Component.borderColor")),
            BorderFactory.createEmptyBorder(6, 8, 6, 8)
        ));

        titleLabel = new JLabel("会话 (Sessions)");
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 13f));
        headerPanel.add(titleLabel, BorderLayout.WEST);

        JButton addBtn = new JButton("+");
        addBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        addBtn.setToolTipText("新建会话");
        addBtn.setFocusable(false);
        addBtn.setPreferredSize(new Dimension(28, 28));
        addBtn.addActionListener(e -> EventBusManager.post(new OpenNewSessionDialogEvent()));
        headerPanel.add(addBtn, BorderLayout.EAST);

        add(headerPanel, BorderLayout.NORTH);

        // 树形控件初始化
        rootNode = new DefaultMutableTreeNode("Root");
        treeModel = new DefaultTreeModel(rootNode);
        sessionTree = new JTree(treeModel);
        sessionTree.setRootVisible(false);
        sessionTree.setShowsRootHandles(false); // 隐藏根节点的展开折叠句柄，因为现在是平铺列表
        sessionTree.setRowHeight(28); // 增加行高
        sessionTree.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        sessionTree.setCellRenderer(new SessionTreeCellRenderer());
        sessionTree.setOpaque(false);

        // 双击与右键监听
        sessionTree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                TreePath path = sessionTree.getPathForLocation(e.getX(), e.getY());
                if (path == null) return;

                DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
                Object userObj = node.getUserObject();

                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    if (userObj instanceof SessionConfig session) {
                        EventBusManager.post(new OpenSessionEvent(session));
                    }
                } else if (SwingUtilities.isRightMouseButton(e)) {
                    sessionTree.setSelectionPath(path);
                    if (userObj instanceof SessionConfig session) {
                        showSessionContextMenu(sessionTree, session, e.getX(), e.getY());
                    }
                }
            }
        });

        JScrollPane scrollPane = new JScrollPane(sessionTree);
        scrollPane.setBorder(null);
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        add(scrollPane, BorderLayout.CENTER);

        // 订阅文件夹切换事件
        EventBusManager.subscribe(FolderSwitchedEvent.class, event -> {
            SwingUtilities.invokeLater(() -> {
                this.currentFolder = event.getFolderName();
                refreshTree();
            });
        });

        refreshTree();
    }

    public void refreshTree() {
        rootNode.removeAllChildren();
        
        // 更新标题栏为当前项目名
        String displayFolder = currentFolder;
        if (AppConstants.DEFAULT_FOLDER.equals(currentFolder)) {
            displayFolder = com.jgl.bovinishell.utils.I18nUtils.getString("index.folder.default");
            if (displayFolder == null || displayFolder.isEmpty() || displayFolder.equals("!index.folder.default!")) {
                displayFolder = "默认";
            }
        }
        titleLabel.setText(displayFolder);

        List<SessionConfig> sessions = SessionManager.loadSessions();

        for (SessionConfig session : sessions) {
            String sFolder = session.getFolderName() != null ? session.getFolderName() : AppConstants.DEFAULT_FOLDER;
            if (sFolder.equals(currentFolder)) {
                // 直接将 Session 节点挂在根节点下，实现平铺展示
                rootNode.add(new DefaultMutableTreeNode(session));
            }
        }

        treeModel.reload();

        // 展开全部节点
        for (int i = 0; i < sessionTree.getRowCount(); i++) {
            sessionTree.expandRow(i);
        }
    }

    private static String getSessionDisplayName(SessionConfig session) {
        if (session == null) return "";
        return session.getName() != null && !session.getName().isEmpty() ? session.getName() : session.getHost();
    }

    private void showSessionContextMenu(Component invoker, SessionConfig session, int x, int y) {
        JPopupMenu menu = new JPopupMenu();

        JMenuItem connectItem = new JMenuItem("⚡ 连接会话");
        connectItem.setFont(connectItem.getFont().deriveFont(Font.BOLD));
        connectItem.addActionListener(e -> EventBusManager.post(new OpenSessionEvent(session)));
        menu.add(connectItem);

        JMenuItem editItem = new JMenuItem("✏ 编辑会话");
        editItem.addActionListener(e -> EventBusManager.post(new EditSessionEvent(session)));
        menu.add(editItem);

        JMenuItem duplicateItem = new JMenuItem("📋 复制会话");
        duplicateItem.addActionListener(e -> {
            SessionConfig dup = new SessionConfig();
            dup.setName(session.getName() + "_Copy");
            dup.setHost(session.getHost());
            dup.setPort(session.getPort());
            dup.setUsername(session.getUsername());
            dup.setPassword(session.getPassword());
            dup.setPrivateKeyPath(session.getPrivateKeyPath());
            dup.setFolderName(session.getFolderName());
            
            List<SessionConfig> list = SessionManager.loadSessions();
            list.add(dup);
            SessionManager.saveSessions(list);
            refreshTree();
        });
        menu.add(duplicateItem);

        menu.addSeparator();

        JMenuItem deleteItem = new JMenuItem("🗑 删除会话");
        deleteItem.addActionListener(e -> {
            int confirm = JOptionPane.showConfirmDialog(mainWindow, 
                "确定要删除会话 [" + getSessionDisplayName(session) + "] 吗？", "删除确认", JOptionPane.YES_NO_OPTION);
            if (confirm == JOptionPane.YES_OPTION) {
                List<SessionConfig> list = SessionManager.loadSessions();
                list.removeIf(s -> s.getId().equals(session.getId()));
                SessionManager.saveSessions(list);
                refreshTree();
            }
        });
        menu.add(deleteItem);

        menu.show(invoker, x, y);
    }

    private void showFolderTreeContextMenu(Component invoker, String folderName, int x, int y) {
        JPopupMenu menu = new JPopupMenu();

        JMenuItem openAllItem = new JMenuItem("⚡ 打开所有 (Open All)");
        openAllItem.setFont(openAllItem.getFont().deriveFont(Font.BOLD));
        openAllItem.addActionListener(e -> {
            List<SessionConfig> sessions = SessionManager.loadSessions().stream()
                .filter(s -> {
                    String sFolder = s.getFolderName() != null ? s.getFolderName() : AppConstants.DEFAULT_FOLDER;
                    return sFolder.equals(folderName);
                })
                .toList();
                
            if (sessions.isEmpty()) return;
            
            // 使用 JDK 21 虚拟线程发起批量连接，防止阻塞 UI
            Thread.ofVirtual().start(() -> {
                for (SessionConfig session : sessions) {
                    SwingUtilities.invokeLater(() -> {
                        EventBusManager.post(new OpenSessionEvent(session));
                    });
                    try {
                        // 考虑内存溢出问题：批量打开时增加 200ms 延迟，
                        // 避免瞬间发起成百上千个并发 SSH 握手导致内存尖刺 (OOM) 和 UI 卡死
                        Thread.sleep(200);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            });
        });
        menu.add(openAllItem);
        
        menu.addSeparator();

        JMenuItem newSessionItem = new JMenuItem("+ 在此新建会话");
        newSessionItem.addActionListener(e -> EventBusManager.post(new OpenNewSessionDialogEvent()));
        menu.add(newSessionItem);

        menu.show(invoker, x, y);
    }

    private static class SessionTreeCellRenderer extends DefaultTreeCellRenderer {
        @Override
        public Component getTreeCellRendererComponent(JTree tree, Object value, boolean sel,
                                                      boolean expanded, boolean leaf, int row, boolean hasFocus) {
            super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus);

            if (value instanceof DefaultMutableTreeNode node) {
                Object obj = node.getUserObject();
                if (obj instanceof SessionConfig session) {
                    setText(getSessionDisplayName(session));
                    setIcon(UIManager.getIcon("FileView.fileIcon"));
                } else if (obj instanceof String str) {
                    setText("∨ " + str);
                    setIcon(UIManager.getIcon("FileView.directoryIcon"));
                }
            }
            return this;
        }
    }
}
