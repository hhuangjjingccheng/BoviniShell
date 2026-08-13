package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.MountSftpEvent;
import com.jgl.bovinishell.core.progress.ProgressManager;
import com.jgl.bovinishell.core.progress.ProgressTask;
import com.jgl.bovinishell.ui.icon.SwingSvgIconBuilder;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import com.formdev.flatlaf.extras.FlatSVGIcon;


/**
 * Swing 版本的 SFTP 文件浏览器组件。
 * 对应原 JavaFX 的 SftpBrowserWidget。
 */
public class SftpBrowserWidget extends JPanel {
    private static final Logger log = LoggerFactory.getLogger(SftpBrowserWidget.class);

    private final SshService sshService;
    private final SftpService sftpService;
    private String currentPath = ".";
    
    // UI 组件
    private JTextField pathField;
    private JButton backBtn;
    private JTable fileTable;
    private DefaultTableModel tableModel;
    private JPopupMenu contextMenu;
    private JLabel breadcrumbLabel;
    
    // 表格列
    private static final String[] COLUMN_NAMES = {"名称", "大小", "类型", "修改时间", "权限", "所有者"};

    public SftpBrowserWidget(SshService sshService) {
        this.sshService = sshService;
        this.sftpService = new SftpServiceImpl(sshService);
        
        setLayout(new BorderLayout());
        initComponents();
        initLayout();
        initEventHandlers();
        loadDirectory(currentPath);
    }

    private void initComponents() {
        // 路径栏
        pathField = new JTextField(currentPath);
        pathField.setEditable(false);
        
        backBtn = new JButton();
        backBtn.setIcon(new FlatSVGIcon("icon/arrow-up.svg", 16, 16));
        backBtn.setToolTipText("返回上级目录");
        backBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        backBtn.setPreferredSize(new Dimension(30, 25));
        
        // 文件表格
        tableModel = new DefaultTableModel(COLUMN_NAMES, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
            
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return String.class;
            }
        };
        
        fileTable = new JTable(tableModel);
        fileTable.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        fileTable.setRowHeight(24);
        fileTable.getTableHeader().setReorderingAllowed(false);
        fileTable.setAutoCreateRowSorter(true);
        fileTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        
        // 设置列宽
        fileTable.getColumnModel().getColumn(0).setPreferredWidth(200); // 名称
        fileTable.getColumnModel().getColumn(1).setPreferredWidth(80);  // 大小
        fileTable.getColumnModel().getColumn(2).setPreferredWidth(60);  // 类型
        fileTable.getColumnModel().getColumn(3).setPreferredWidth(140); // 时间
        fileTable.getColumnModel().getColumn(4).setPreferredWidth(80);  // 权限
        fileTable.getColumnModel().getColumn(5).setPreferredWidth(80);  // 所有者
        
        // 右键菜单
        contextMenu = new JPopupMenu();
        JMenuItem downloadItem = new JMenuItem("下载");
        JMenuItem uploadItem = new JMenuItem("上传文件");
        JMenuItem uploadFolderItem = new JMenuItem("上传文件夹");
        JMenuItem newFolderItem = new JMenuItem("新建文件夹");
        JMenuItem newFileItem = new JMenuItem("新建文件");
        JMenuItem renameItem = new JMenuItem("重命名");
        JMenuItem deleteItem = new JMenuItem("删除");
        JMenuItem permissionItem = new JMenuItem("权限");
        JMenuItem refreshItem = new JMenuItem("刷新");
        
        contextMenu.add(downloadItem);
        contextMenu.addSeparator();
        contextMenu.add(uploadItem);
        contextMenu.add(uploadFolderItem);
        contextMenu.addSeparator();
        contextMenu.add(newFolderItem);
        contextMenu.add(newFileItem);
        contextMenu.addSeparator();
        contextMenu.add(renameItem);
        contextMenu.add(deleteItem);
        contextMenu.addSeparator();
        contextMenu.add(permissionItem);
        contextMenu.addSeparator();
        contextMenu.add(refreshItem);
        
        // 菜单项动作
        downloadItem.addActionListener(e -> downloadSelected());
        uploadItem.addActionListener(e -> uploadFiles());
        uploadFolderItem.addActionListener(e -> uploadFolder());
        newFolderItem.addActionListener(e -> createFolder());
        newFileItem.addActionListener(e -> createFile());
        renameItem.addActionListener(e -> renameSelected());
        deleteItem.addActionListener(e -> deleteSelected());
        permissionItem.addActionListener(e -> changePermissions());
        refreshItem.addActionListener(e -> refresh());
    }
    
    public void refresh() {
        loadDirectory(currentPath);
    }
    
    public void upload() {
        uploadFiles();
    }
    
    public void download() {
        downloadSelected();
    }

    private void initLayout() {
        // 顶部工具栏
        JPanel topBar = new JPanel(new BorderLayout());
        topBar.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Separator.foreground")),
            BorderFactory.createEmptyBorder(4, 8, 4, 8)
        ));
        
        JPanel pathPanel = new JPanel(new BorderLayout());
        pathPanel.add(backBtn, BorderLayout.WEST);
        pathPanel.add(pathField, BorderLayout.CENTER);
        
        topBar.add(pathPanel, BorderLayout.CENTER);
        
        // 中心表格
        JScrollPane scrollPane = new JScrollPane(fileTable);
        scrollPane.setBorder(null);
        
        add(topBar, BorderLayout.NORTH);
        add(scrollPane, BorderLayout.CENTER);
        
        // 底部面包屑
        breadcrumbLabel = new JLabel(" . " + currentPath);
        breadcrumbLabel.setFont(breadcrumbLabel.getFont().deriveFont(12f));
        breadcrumbLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        breadcrumbLabel.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        add(breadcrumbLabel, BorderLayout.SOUTH);
    }

    private void initEventHandlers() {
        // 双击进入目录或下载文件
        fileTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    int row = fileTable.rowAtPoint(e.getPoint());
                    if (row >= 0) {
                        int modelRow = fileTable.convertRowIndexToModel(row);
                        String name = (String) tableModel.getValueAt(modelRow, 0);
                        String type = (String) tableModel.getValueAt(modelRow, 2);
                        if ("目录".equals(type)) {
                            navigateTo(name);
                        } else {
                            downloadFile(name);
                        }
                    }
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    showContextMenu(e);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    showContextMenu(e);
                }
            }
        });

        // 返回上级目录
        backBtn.addActionListener(e -> goBack());

        // 路径栏回车导航
        pathField.addActionListener(e -> {
            String path = pathField.getText().trim();
            if (!path.isEmpty()) {
                loadDirectory(path);
            }
        });
    }

    private void showContextMenu(MouseEvent e) {
        int row = fileTable.rowAtPoint(e.getPoint());
        if (row >= 0) {
            fileTable.setRowSelectionInterval(row, row);
        } else {
            fileTable.getSelectionModel().clearSelection();
        }
        contextMenu.show(fileTable, e.getX(), e.getY());
    }

    /**
     * 加载远程目录内容
     */
    public void loadDirectory(String path) {
        ProgressTask task = new ProgressTask("加载目录: " + path) {
            @Override
            public void execute() throws Exception {
                String resolvedPath = sftpService.canonicalPath(path).join();
                List<SftpFileItem> files = sftpService.listDir(resolvedPath).join();
                SwingUtilities.invokeLater(() -> {
                    currentPath = resolvedPath;
                    pathField.setText(currentPath);
                    updateBreadcrumb();
                    
                    tableModel.setRowCount(0);
                    for (SftpFileItem item : files) {
                        tableModel.addRow(new Object[]{
                            item.getFilename(),
                            formatSize(item.getSize()),
                            item.isDirectory() ? "目录" : "文件",
                            formatTime(item.getModifyTimeMillis()),
                            formatPermissions(item.getPermissions()),
                            item.getOwner() + ":" + item.getGroup()
                        });
                    }
                    complete();
                });
            }
        };
        ProgressManager.getInstance().registerTask(task);
    }

    private void navigateTo(String name) {
        String newPath = currentPath.endsWith("/") ? currentPath + name : currentPath + "/" + name;
        loadDirectory(newPath);
    }

    private void goBack() {
        if (!currentPath.equals(".") && !currentPath.equals("/")) {
            int lastSlash = currentPath.lastIndexOf('/');
            String parentPath = lastSlash > 0 ? currentPath.substring(0, lastSlash) : "/";
            loadDirectory(parentPath);
        }
    }

    private void downloadSelected() {
        int[] selectedRows = fileTable.getSelectedRows();
        if (selectedRows.length == 0) return;
        
        List<SftpFileItem> items = new ArrayList<>();
        for (int row : selectedRows) {
            int modelRow = fileTable.convertRowIndexToModel(row);
            String name = (String) tableModel.getValueAt(modelRow, 0);
            boolean isDir = "目录".equals(tableModel.getValueAt(modelRow, 2));
            SftpFileItem item = new SftpFileItem();
            item.setFilename(name);
            item.setDirectory(isDir);
            items.add(item);
        }
        
        downloadFiles(items);
    }

    private void downloadFile(String name) {
        SftpFileItem item = new SftpFileItem();
        item.setFilename(name);
        item.setDirectory(false);
        downloadFiles(List.of(item));
    }

    private void downloadFiles(List<SftpFileItem> items) {
        File desktopDir = new File(System.getProperty("user.home"), "Desktop");
        File downloadDir = new File(desktopDir, "FXDownload");
        if (!downloadDir.exists()) downloadDir.mkdirs();
        
        long totalSize = items.stream().mapToLong(SftpFileItem::getSize).sum();
        ProgressTask task = new ProgressTask("下载中...", totalSize) {
            @Override
            public void execute() throws Exception {
                sftpService.downloadFiles(items, currentPath, downloadDir, this);
                complete();
            }
        };
        ProgressManager.getInstance().registerTask(task);
    }

    private void uploadFiles() {
        JFileChooser fc = new JFileChooser();
        fc.setMultiSelectionEnabled(true);
        fc.setFileSelectionMode(JFileChooser.FILES_ONLY);
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File[] files = fc.getSelectedFiles();
            uploadFiles(List.of(files));
        }
    }

    private void uploadFolder() {
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File dir = fc.getSelectedFile();
            uploadFiles(List.of(dir));
        }
    }

    private void uploadFiles(List<File> files) {
        long totalSize = files.stream().mapToLong(File::length).sum();
        ProgressTask task = new ProgressTask("上传中...", totalSize) {
            @Override
            public void execute() throws Exception {
                sftpService.uploadFiles(files, currentPath, this);
                complete();
            }
        };
        ProgressManager.getInstance().registerTask(task);
    }

    private void createFolder() {
        String name = JOptionPane.showInputDialog(this, "文件夹名称:", "新建文件夹", JOptionPane.PLAIN_MESSAGE);
        if (name != null && !name.trim().isEmpty()) {
            CompletableFuture.runAsync(() -> {
                try {
                    sftpService.mkdir(currentPath + "/" + name.trim());
                    SwingUtilities.invokeLater(() -> {
                        loadDirectory(currentPath);
                        log.info(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                    });
                } catch (Exception e) {
                    SwingUtilities.invokeLater(() -> 
                        log.error(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED) + e.getMessage()));
                }
            });
        }
    }

    private void createFile() {
        String name = JOptionPane.showInputDialog(this, "文件名称:", "新建文件", JOptionPane.PLAIN_MESSAGE);
        if (name != null && !name.trim().isEmpty()) {
            CompletableFuture.runAsync(() -> {
                try {
                    sftpService.writeTextFile(currentPath + "/" + name.trim(), "");
                    SwingUtilities.invokeLater(() -> {
                        loadDirectory(currentPath);
                        log.info(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                    });
                } catch (Exception e) {
                    SwingUtilities.invokeLater(() -> 
                        log.error(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED) + e.getMessage()));
                }
            });
        }
    }

    private void renameSelected() {
        int row = fileTable.getSelectedRow();
        if (row < 0) return;
        
        int modelRow = fileTable.convertRowIndexToModel(row);
        String oldName = (String) tableModel.getValueAt(modelRow, 0);
        String newName = JOptionPane.showInputDialog(this, "新名称:", oldName);
        
        if (newName != null && !newName.trim().isEmpty() && !newName.equals(oldName)) {
            CompletableFuture.runAsync(() -> {
                try {
                    sftpService.rename(currentPath + "/" + oldName, currentPath + "/" + newName.trim());
                    SwingUtilities.invokeLater(() -> {
                        loadDirectory(currentPath);
                        log.info(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                    });
                } catch (Exception e) {
                    SwingUtilities.invokeLater(() -> 
                        log.error(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED) + e.getMessage()));
                }
            });
        }
    }

    private void deleteSelected() {
        int[] selectedRows = fileTable.getSelectedRows();
        if (selectedRows.length == 0) return;
        
        int confirm = JOptionPane.showConfirmDialog(this, 
            "确定要删除选中的 " + selectedRows.length + " 个项目吗？", 
            "确认删除", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirm != JOptionPane.YES_OPTION) return;
        
        List<String> names = new ArrayList<>();
        for (int row : selectedRows) {
            int modelRow = fileTable.convertRowIndexToModel(row);
            names.add((String) tableModel.getValueAt(modelRow, 0));
        }
        
        CompletableFuture.runAsync(() -> {
            try {
                for (String name : names) {
                    sftpService.delete(currentPath + "/" + name);
                }
                SwingUtilities.invokeLater(() -> {
                    loadDirectory(currentPath);
                    log.info(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                });
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> 
                    log.error(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED) + e.getMessage()));
            }
        });
    }

    private void changePermissions() {
        int row = fileTable.getSelectedRow();
        if (row < 0) return;
        
        int modelRow = fileTable.convertRowIndexToModel(row);
        String name = (String) tableModel.getValueAt(modelRow, 0);
        String currentPerm = (String) tableModel.getValueAt(modelRow, 4);
        
        String newPerm = JOptionPane.showInputDialog(this, "权限 (八进制):", currentPerm);
        if (newPerm != null && !newPerm.trim().isEmpty()) {
            try {
                int perm = Integer.parseInt(newPerm.trim(), 8);
                CompletableFuture.runAsync(() -> {
                    try {
                        sftpService.chmod(currentPath + "/" + name, perm, false, 0);
                        SwingUtilities.invokeLater(() -> {
                            loadDirectory(currentPath);
                            log.info(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                        });
                    } catch (Exception e) {
                        SwingUtilities.invokeLater(() -> 
                            log.error(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED) + ": {}", e.getMessage()));
                    }
                });
            } catch (NumberFormatException e) {
                JOptionPane.showMessageDialog(this, "无效的权限格式，请使用八进制数（如 755）", "错误", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private String formatSize(long size) {
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format("%.1f KB", size / 1024.0);
        if (size < 1024 * 1024 * 1024) return String.format("%.1f MB", size / (1024.0 * 1024));
        return String.format("%.1f GB", size / (1024.0 * 1024 * 1024));
    }

    private String formatTime(long timestampMillis) {
        if (timestampMillis <= 0) return "";
        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm");
        return sdf.format(new java.util.Date(timestampMillis));
    }

    private String formatPermissions(int permissions) {
        StringBuilder sb = new StringBuilder();
        sb.append((permissions & 0400) != 0 ? 'r' : '-');
        sb.append((permissions & 0200) != 0 ? 'w' : '-');
        sb.append((permissions & 0100) != 0 ? 'x' : '-');
        sb.append((permissions & 0040) != 0 ? 'r' : '-');
        sb.append((permissions & 0020) != 0 ? 'w' : '-');
        sb.append((permissions & 0010) != 0 ? 'x' : '-');
        sb.append((permissions & 0004) != 0 ? 'r' : '-');
        sb.append((permissions & 0002) != 0 ? 'w' : '-');
        sb.append((permissions & 0001) != 0 ? 'x' : '-');
        return sb.toString();
    }

    public SshService getSshService() {
        return sshService;
    }

    public SftpService getSftpService() {
        return sftpService;
    }

    public String getCurrentPath() {
        return currentPath;
    }

    private void updateBreadcrumb() {
        String displayPath = currentPath.replace("/", " > ");
        if (displayPath.startsWith(" > ")) {
            displayPath = displayPath.substring(3);
        }
        if (displayPath.isEmpty() || displayPath.equals(".")) {
            breadcrumbLabel.setText(" . root");
        } else {
            breadcrumbLabel.setText(" . root > " + displayPath);
        }
    }
}