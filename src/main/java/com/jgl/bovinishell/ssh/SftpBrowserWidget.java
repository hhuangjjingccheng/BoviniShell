package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.progress.ProgressManager;
import com.jgl.bovinishell.core.progress.ProgressTask;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Swing 版本的 SFTP 文件浏览器组件。
 * <p>
 * 支持查看文件全量属性（名称、大小、类型、修改时间、权限、用户/用户组），并提供 IDEA 规范的悬浮横纵滚动条。
 */
public class SftpBrowserWidget extends JPanel {
    private static final Logger log = LoggerFactory.getLogger(SftpBrowserWidget.class);
    private static final String[] COLUMN_NAMES = {"名称", "大小", "类型", "修改时间", "权限", "用户/用户组"};

    private final SshService sshService;
    private final SftpService sftpService;
    private final List<SftpFileItem> currentFileList = new ArrayList<>();
    private String currentPath = ".";

    // UI 组件
    private JTextField pathField;
    private JButton backBtn;
    private JTable fileTable;
    private DefaultTableModel tableModel;
    private JPopupMenu contextMenu;

    public SftpBrowserWidget(SshService sshService) {
        this.sshService = sshService;
        this.sftpService = new SftpServiceImpl(sshService);
        setLayout(new BorderLayout());
        setBackground(ThemeUtils.getCardBackgroundColor());
        setOpaque(true);
        initComponents();
        initLayout();
        initEventHandlers();
        loadDirectory(currentPath);
    }

    private void initComponents() {
        // 1. 路径导航栏
        pathField = new JTextField(currentPath);
        pathField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        pathField.setEditable(false);
        pathField.setBackground(ThemeUtils.isDark() ? new Color(0x1E, 0x1F, 0x22) : new Color(0xF2, 0xF3, 0xF5));
        pathField.setPreferredSize(new Dimension(-1, 26));
        pathField.putClientProperty("JTextField.Search.placeholderText", "远程路径...");

        backBtn = new JButton();
        backBtn.setIcon(AppIcons.ARROW_UP.get(AppIcons.SIZE_SMALL));
        backBtn.setToolTipText("返回上级目录");
        backBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        backBtn.setFocusable(false);
        backBtn.setPreferredSize(new Dimension(24, 24));
        backBtn.setMinimumSize(new Dimension(24, 24));
        backBtn.setMaximumSize(new Dimension(24, 24));
        backBtn.setMargin(new Insets(2, 2, 2, 2));
        backBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        // 2. 文件列表表格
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
        fileTable.setBackground(ThemeUtils.getCardBackgroundColor());
        fileTable.setOpaque(true);
        fileTable.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        fileTable.setRowHeight(28);
        fileTable.setShowGrid(false);
        fileTable.setIntercellSpacing(new Dimension(0, 0));
        fileTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        fileTable.setBorder(new EmptyBorder(0, 0, 0, 0));

        // 表头定制：卡片灰背景 + 细分割线
        JTableHeader tableHeader = fileTable.getTableHeader();
        tableHeader.setReorderingAllowed(false);
        tableHeader.setResizingAllowed(true);
        tableHeader.setPreferredSize(new Dimension(-1, 24));
        tableHeader.setBackground(ThemeUtils.getCardBackgroundColor());
        tableHeader.setOpaque(true);
        tableHeader.setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setOpaque(true);
                setBackground(ThemeUtils.getCardBackgroundColor());
                setFont(table.getFont().deriveFont(Font.BOLD, 11f));
                setForeground(UIManager.getColor("Label.disabledForeground"));
                setHorizontalAlignment(column == 0 ? SwingConstants.LEFT : SwingConstants.CENTER);
                setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(1, 0, 1, column < table.getColumnCount() - 1 ? 1 : 0, ThemeUtils.getHeaderSeparatorColor()),
                        new EmptyBorder(0, 6, 0, 6)
                ));
                return this;
            }
        });

        // 设置列宽
        fileTable.getColumnModel().getColumn(0).setPreferredWidth(200); // 名称
        fileTable.getColumnModel().getColumn(1).setPreferredWidth(75);  // 大小
        fileTable.getColumnModel().getColumn(2).setPreferredWidth(60);  // 类型
        fileTable.getColumnModel().getColumn(3).setPreferredWidth(135); // 修改时间
        fileTable.getColumnModel().getColumn(4).setPreferredWidth(85);  // 权限
        fileTable.getColumnModel().getColumn(5).setPreferredWidth(95);  // 用户/用户组

        // 列 0：名称（带矢量文件/文件夹图标）
        fileTable.getColumnModel().getColumn(0).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setOpaque(true);
                if (isSelected) {
                    setBackground(UIManager.getColor("Tree.selectionBackground"));
                    setForeground(UIManager.getColor("Tree.selectionForeground"));
                } else {
                    setBackground(ThemeUtils.getCardBackgroundColor());
                    setForeground(UIManager.getColor("Label.foreground"));
                }
                setBorder(new EmptyBorder(0, 6, 0, 4));
                setFont(table.getFont().deriveFont(12f));
                int modelRow = table.convertRowIndexToModel(row);
                if (modelRow >= 0 && modelRow < currentFileList.size()) {
                    SftpFileItem item = currentFileList.get(modelRow);
                    if (item.isDirectory()) {
                        setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
                    } else {
                        setIcon(AppIcons.FILE.get(AppIcons.SIZE_SMALL));
                    }
                    setToolTipText(item.getFilename() + " (" + formatSize(item.getSize()) + ", " + formatTime(item.getModifyTimeMillis()) + ")");
                }
                return this;
            }
        });

        // 列 1：大小（居中对齐）
        fileTable.getColumnModel().getColumn(1).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setOpaque(true);
                if (isSelected) {
                    setBackground(UIManager.getColor("Tree.selectionBackground"));
                    setForeground(UIManager.getColor("Tree.selectionForeground"));
                } else {
                    setBackground(ThemeUtils.getCardBackgroundColor());
                    setForeground(UIManager.getColor("Label.disabledForeground"));
                }
                setHorizontalAlignment(SwingConstants.CENTER);
                setBorder(new EmptyBorder(0, 4, 0, 4));
                setFont(table.getFont().deriveFont(11f));
                return this;
            }
        });

        // 列 2：类型（居中对齐）
        fileTable.getColumnModel().getColumn(2).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setOpaque(true);
                if (isSelected) {
                    setBackground(UIManager.getColor("Tree.selectionBackground"));
                    setForeground(UIManager.getColor("Tree.selectionForeground"));
                } else {
                    setBackground(ThemeUtils.getCardBackgroundColor());
                    setForeground(UIManager.getColor("Label.disabledForeground"));
                }
                setHorizontalAlignment(SwingConstants.CENTER);
                setBorder(new EmptyBorder(0, 4, 0, 4));
                setFont(table.getFont().deriveFont(11.5f));
                return this;
            }
        });

        // 列 3：修改时间（居中对齐）
        fileTable.getColumnModel().getColumn(3).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setOpaque(true);
                if (isSelected) {
                    setBackground(UIManager.getColor("Tree.selectionBackground"));
                    setForeground(UIManager.getColor("Tree.selectionForeground"));
                } else {
                    setBackground(ThemeUtils.getCardBackgroundColor());
                    setForeground(UIManager.getColor("Label.disabledForeground"));
                }
                setHorizontalAlignment(SwingConstants.CENTER);
                setBorder(new EmptyBorder(0, 4, 0, 4));
                setFont(table.getFont().deriveFont(11.5f));
                return this;
            }
        });

        // 列 4：权限（居中对齐，等宽字感）
        fileTable.getColumnModel().getColumn(4).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setOpaque(true);
                if (isSelected) {
                    setBackground(UIManager.getColor("Tree.selectionBackground"));
                    setForeground(UIManager.getColor("Tree.selectionForeground"));
                } else {
                    setBackground(ThemeUtils.getCardBackgroundColor());
                    setForeground(UIManager.getColor("Label.disabledForeground"));
                }
                setHorizontalAlignment(SwingConstants.CENTER);
                setBorder(new EmptyBorder(0, 4, 0, 4));
                setFont(table.getFont().deriveFont(11.5f));
                return this;
            }
        });

        // 列 5：用户/用户组（居中对齐）
        fileTable.getColumnModel().getColumn(5).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setOpaque(true);
                if (isSelected) {
                    setBackground(UIManager.getColor("Tree.selectionBackground"));
                    setForeground(UIManager.getColor("Tree.selectionForeground"));
                } else {
                    setBackground(ThemeUtils.getCardBackgroundColor());
                    setForeground(UIManager.getColor("Label.disabledForeground"));
                }
                setHorizontalAlignment(SwingConstants.CENTER);
                setBorder(new EmptyBorder(0, 4, 0, 6));
                setFont(table.getFont().deriveFont(11.5f));
                return this;
            }
        });

        // 右键菜单
        contextMenu = new JPopupMenu();
        JMenuItem downloadItem = new JMenuItem("下载");
        downloadItem.setIcon(AppIcons.DOWNLOAD.get(AppIcons.SIZE_SMALL));
        JMenuItem uploadItem = new JMenuItem("上传文件");
        uploadItem.setIcon(AppIcons.UPLOAD.get(AppIcons.SIZE_SMALL));
        JMenuItem uploadFolderItem = new JMenuItem("上传文件夹");
        uploadFolderItem.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
        JMenuItem newFolderItem = new JMenuItem("新建文件夹");
        newFolderItem.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
        JMenuItem newFileItem = new JMenuItem("新建文件");
        newFileItem.setIcon(AppIcons.FILE.get(AppIcons.SIZE_SMALL));
        JMenuItem renameItem = new JMenuItem("重命名");
        renameItem.setIcon(AppIcons.EDIT.get(AppIcons.SIZE_SMALL));
        JMenuItem deleteItem = new JMenuItem("删除");
        deleteItem.setIcon(AppIcons.MINUS.get(AppIcons.SIZE_SMALL));
        JMenuItem permissionItem = new JMenuItem("权限");
        permissionItem.setIcon(AppIcons.KEY.get(AppIcons.SIZE_SMALL));
        JMenuItem refreshItem = new JMenuItem("刷新");
        refreshItem.setIcon(AppIcons.REFRESH.get(AppIcons.SIZE_SMALL));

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
        // 顶部路径导航栏
        JPanel topBar = new JPanel(new BorderLayout(6, 0));
        topBar.setBackground(ThemeUtils.getCardBackgroundColor());
        topBar.setOpaque(true);
        topBar.setBorder(BorderFactory.createEmptyBorder(6, 8, 4, 8));
        topBar.add(backBtn, BorderLayout.WEST);
        topBar.add(pathField, BorderLayout.CENTER);

        // 中心全属性文件列表 (透出统一卡片灰背景，应用 IDEA 悬浮滚动条)
        JScrollPane scrollPane = new JScrollPane(fileTable);
        scrollPane.setBorder(BorderFactory.createEmptyBorder(0, 4, 8, 4));
        scrollPane.setBackground(ThemeUtils.getCardBackgroundColor());
        scrollPane.getViewport().setBackground(ThemeUtils.getCardBackgroundColor());
        scrollPane.setOpaque(true);
        scrollPane.getViewport().setOpaque(true);
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);

        add(topBar, BorderLayout.NORTH);
        add(scrollPane, BorderLayout.CENTER);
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
                        if (modelRow >= 0 && modelRow < currentFileList.size()) {
                            SftpFileItem item = currentFileList.get(modelRow);
                            if (item.isDirectory()) {
                                navigateTo(item.getFilename());
                            } else {
                                downloadFile(item.getFilename());
                            }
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
                    currentFileList.clear();
                    currentFileList.addAll(files);
                    tableModel.setRowCount(0);
                    int maxNameWidth = 200;
                    FontMetrics fm = fileTable.getFontMetrics(fileTable.getFont().deriveFont(12f));
                    for (SftpFileItem item : files) {
                        tableModel.addRow(new Object[]{
                                item.getFilename(),
                                item.isDirectory() ? "" : formatSize(item.getSize()),
                                item.isDirectory() ? "目录" : "文件",
                                formatTime(item.getModifyTimeMillis()),
                                formatPermissions(item.getPermissions()),
                                item.getOwner() + ":" + item.getGroup()
                        });
                        int itemWidth = fm.stringWidth(item.getFilename()) + 38;
                        if (itemWidth > maxNameWidth) {
                            maxNameWidth = itemWidth;
                        }
                    }
                    fileTable.getColumnModel().getColumn(0).setPreferredWidth(maxNameWidth);
                    fileTable.getColumnModel().getColumn(1).setPreferredWidth(75);
                    fileTable.getColumnModel().getColumn(2).setPreferredWidth(60);
                    fileTable.getColumnModel().getColumn(3).setPreferredWidth(135);
                    fileTable.getColumnModel().getColumn(4).setPreferredWidth(85);
                    fileTable.getColumnModel().getColumn(5).setPreferredWidth(95);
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
            if (modelRow >= 0 && modelRow < currentFileList.size()) {
                items.add(currentFileList.get(modelRow));
            }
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
        File downloadDir = new File(desktopDir, "BoviniDownload");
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
        if (modelRow < 0 || modelRow >= currentFileList.size()) return;
        String oldName = currentFileList.get(modelRow).getFilename();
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
            if (modelRow >= 0 && modelRow < currentFileList.size()) {
                names.add(currentFileList.get(modelRow).getFilename());
            }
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
        if (modelRow < 0 || modelRow >= currentFileList.size()) return;
        SftpFileItem item = currentFileList.get(modelRow);
        String name = item.getFilename();
        String currentPerm = Integer.toOctalString(item.getPermissions());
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
        if (size <= 0) return "";
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format("%.1f KB", size / 1024.0);
        if (size < 1024 * 1024 * 1024) return String.format("%.1f MB", size / (1024.0 * 1024));
        return String.format("%.1f GB", size / (1024.0 * 1024 * 1024));
    }

    private String formatTime(long timestampMillis) {
        if (timestampMillis <= 0) return "";
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        return sdf.format(new Date(timestampMillis));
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
}
