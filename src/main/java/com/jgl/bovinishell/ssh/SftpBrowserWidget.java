package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.OpenRemoteFileEvent;
import com.jgl.bovinishell.ui.ShortcutManager;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.ui.components.FileBrowserTableSupport;
import com.jgl.bovinishell.ui.components.FileNameFuzzySearchSupport;
import com.jgl.bovinishell.ui.dialog.FilePermissionDialog;
import com.jgl.bovinishell.ui.dialog.SftpBatchDeleteDialog;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.PopupMenuUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.function.Supplier;

/**
 * Swing 版本的 SFTP 文件浏览器组件。
 * <p>
 * 支持查看文件全量属性（名称、大小、类型、修改时间、权限、用户/用户组），并提供 IDEA 规范的悬浮横纵滚动条。
 */
public class SftpBrowserWidget extends JPanel implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(SftpBrowserWidget.class);
    private static final String[] COLUMN_NAMES = {
            I18nUtils.getString(I18nKeys.SFTP_TABLE_NAME),
            I18nUtils.getString(I18nKeys.SFTP_TABLE_SIZE),
            I18nUtils.getString(I18nKeys.SFTP_TABLE_TYPE),
            I18nUtils.getString(I18nKeys.SFTP_TABLE_MODIFIED),
            I18nUtils.getString(I18nKeys.SFTP_TABLE_PERMISSIONS),
            I18nUtils.getString(I18nKeys.SFTP_TABLE_GROUP)
    };

    private final SshService sshService;
    private final SftpService sftpService;
    private SessionConfig sessionConfig;
    private final List<SftpFileItem> allFileList = new ArrayList<>();
    private final List<SftpFileItem> currentFileList = new ArrayList<>();
    private final AtomicLong loadGeneration = new AtomicLong(0);
    private final AtomicBoolean deleteInProgress = new AtomicBoolean(false);
    private String currentPath = ".";

    // UI 组件
    private JTextField pathField;
    private JButton backBtn;
    private JTable fileTable;
    private DefaultTableModel tableModel;
    private JScrollPane scrollPane;
    private FileNameFuzzySearchSupport.InlineHeaderSearchController nameSearchController;

    public SftpBrowserWidget(SshService sshService) {
        this(sshService, null);
    }

    public SftpBrowserWidget(SshService sshService, SessionConfig sessionConfig) {
        this(sshService, sessionConfig, new SftpServiceImpl(sshService));
    }

    public SftpBrowserWidget(SshService sshService, SessionConfig sessionConfig, SftpService sftpService) {
        this.sshService = sshService;
        this.sessionConfig = sessionConfig;
        this.sftpService = sftpService != null ? sftpService : new SftpServiceImpl(sshService);
        setLayout(new BorderLayout());
        setBackground(ThemeUtils.getCardBackgroundColor());
        setOpaque(false);
        initComponents();
        initLayout();
        initEventHandlers();
        if (sshService != null && sshService.isConnected()) {
            loadDirectory(currentPath);
        }
    }

    public SessionConfig getSessionConfig() {
        return sessionConfig;
    }

    public void setSessionConfig(SessionConfig sessionConfig) {
        this.sessionConfig = sessionConfig;
    }

    private void initComponents() {
        // 1. 路径导航栏
        pathField = new JTextField(currentPath);
        pathField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        pathField.setEditable(false);
        pathField.setOpaque(false);
        pathField.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicMatteBorder(0, 1, 0, 0, ThemeUtils::getHeaderSeparatorColor),
                BorderFactory.createEmptyBorder(0, 6, 0, 6)
        ));
        pathField.putClientProperty("JTextField.Search.placeholderText", I18nUtils.getString(I18nKeys.SFTP_PATH_HINT));

        backBtn = FileBrowserTableSupport.createToolbarIconButton(
                AppIcons.ARROW_UP, I18nUtils.getString(I18nKeys.SFTP_BACK));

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
        fileTable = FileBrowserTableSupport.createFileBrowserTable(tableModel);

        // 设置列宽（底部宽屏通栏布局自适应配比：名称占据最大弹性空间，其他列保持整洁紧凑）
        fileTable.getColumnModel().getColumn(0).setPreferredWidth(320); // 名称
        fileTable.getColumnModel().getColumn(0).setMinWidth(150);
        fileTable.getColumnModel().getColumn(1).setPreferredWidth(90);  // 大小
        fileTable.getColumnModel().getColumn(1).setMinWidth(70);
        fileTable.getColumnModel().getColumn(2).setPreferredWidth(75);  // 类型
        fileTable.getColumnModel().getColumn(2).setMinWidth(60);
        fileTable.getColumnModel().getColumn(3).setPreferredWidth(140); // 修改时间
        fileTable.getColumnModel().getColumn(3).setMinWidth(130);
        fileTable.getColumnModel().getColumn(4).setPreferredWidth(90);  // 权限
        fileTable.getColumnModel().getColumn(4).setMinWidth(80);
        fileTable.getColumnModel().getColumn(5).setPreferredWidth(110); // 用户/用户组
        fileTable.getColumnModel().getColumn(5).setMinWidth(90);

        // 列 0：名称（带矢量文件/文件夹图标）
        fileTable.getColumnModel().getColumn(0).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                if (isSelected) {
                    setOpaque(true);
                    setBackground(UIManager.getColor("Tree.selectionBackground"));
                    setForeground(UIManager.getColor("Tree.selectionForeground"));
                } else {
                    setOpaque(false);
                    setForeground(UIManager.getColor("Label.foreground"));
                }
                setBorder(new EmptyBorder(0, 6, 0, 4));
                setFont(table.getFont().deriveFont(12f));
                int modelRow = table.convertRowIndexToModel(row);
                if (modelRow >= 0 && modelRow < currentFileList.size()) {
                    SftpFileItem item = currentFileList.get(modelRow);
                    String activeQuery = nameSearchController != null ? nameSearchController.getActiveQuery() : "";
                    setText(FileNameFuzzySearchSupport.formatHighlightedText(item.getFilename(), activeQuery, isSelected));
                    if (item.isDirectory()) {
                        setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
                        String timeStr = formatTime(item.getModifyTimeMillis());
                        setToolTipText(timeStr.isEmpty() ? item.getFilename() : item.getFilename() + " (" + timeStr + ")");
                    } else {
                        setIcon(AppIcons.FILE.get(AppIcons.SIZE_SMALL));
                        String sizeStr = formatSize(item.getSize());
                        String timeStr = formatTime(item.getModifyTimeMillis());
                        String info = sizeStr.isEmpty() ? timeStr : (timeStr.isEmpty() ? sizeStr : sizeStr + ", " + timeStr);
                        setToolTipText(info.isEmpty() ? item.getFilename() : item.getFilename() + " (" + info + ")");
                    }
                }
                return this;
            }
        });

        fileTable.getColumnModel().getColumn(1).setCellRenderer(
                FileBrowserTableSupport.createSizeCellRenderer(12));
        DefaultTableCellRenderer centeredRenderer =
                FileBrowserTableSupport.createCenteredMetaCellRenderer();
        fileTable.getColumnModel().getColumn(2).setCellRenderer(centeredRenderer);
        fileTable.getColumnModel().getColumn(3).setCellRenderer(centeredRenderer);
        fileTable.getColumnModel().getColumn(4).setCellRenderer(centeredRenderer);
        fileTable.getColumnModel().getColumn(5).setCellRenderer(centeredRenderer);
    }

    public void refresh() {
        loadDirectory(currentPath);
    }

    @Override
    public void refreshTheme() {
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        if (scrollPane != null) {
            scrollPane.setBackground(cardBg);
            scrollPane.getViewport().setBackground(cardBg);
        }
        if (fileTable != null) {
            fileTable.repaint();
            if (fileTable.getTableHeader() != null) {
                fileTable.getTableHeader().repaint();
            }
        }
        repaint();
    }

    public void upload() {
        uploadFiles();
    }

    public void download() {
        downloadSelected();
    }

    private void initLayout() {
        // 顶部路径导航栏 (通栏条带设计：左侧返回按钮与右侧路径输入栏无缝衔接，由同色分割线竖向隔开)
        JPanel topBar = new JPanel(new BorderLayout(0, 0));
        topBar.setBackground(ThemeUtils.getCardBackgroundColor());
        topBar.setOpaque(false);
        topBar.setPreferredSize(new Dimension(-1, 26));
        topBar.setBorder(ThemeUtils.createDynamicMatteBorder(0, 0, 1, 0, ThemeUtils::getHeaderSeparatorColor));

        JPanel leftNav = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        leftNav.setOpaque(false);
        JLabel tagLabel = new JLabel(I18nUtils.getString(I18nKeys.SFTP_REMOTE_TITLE), AppIcons.SFTP.get(AppIcons.SIZE_SMALL), SwingConstants.LEFT);
        tagLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11f));
        tagLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        tagLabel.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
        leftNav.add(tagLabel);
        leftNav.add(backBtn);

        topBar.add(leftNav, BorderLayout.WEST);
        topBar.add(pathField, BorderLayout.CENTER);

        // 中心全属性文件列表 (透出统一卡片灰背景，应用 IDEA 悬浮滚动条)
        scrollPane = new JScrollPane(fileTable) {
            @Override
            public void setColumnHeaderView(Component view) {
                super.setColumnHeaderView(view);
                if (getColumnHeader() != null) {
                    getColumnHeader().setOpaque(false);
                    getColumnHeader().setBackground(new Color(0, 0, 0, 0));
                }
            }
        };
        scrollPane.setBackground(ThemeUtils.getCardBackgroundColor());
        scrollPane.getViewport().setBackground(ThemeUtils.getCardBackgroundColor());
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        scrollPane.setColumnHeaderView(fileTable.getTableHeader());
        if (scrollPane.getColumnHeader() != null) {
            scrollPane.getColumnHeader().setOpaque(false);
            scrollPane.getColumnHeader().setBackground(new Color(0, 0, 0, 0));
        }
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);
        // 确保底部具有 8px 呼吸间距，防止拉到最底时表格数据和滚动条挤占卡片底部圆角
        scrollPane.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));

        // 表头右上角角落面板：将“用户/用户组”列的上下边框线向右延伸贴边，垂直滚动条起始于下边框正下方
        JPanel headerCorner = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                    // 顶部分割线由 topBar 底部边框整宽连贯绘制；角块仅需对齐绘制底部分割线
                    g2.fillRect(0, getHeight() - 1, getWidth(), 1);
                } finally {
                    g2.dispose();
                }
            }
        };
        headerCorner.setOpaque(false);
        scrollPane.setCorner(JScrollPane.UPPER_RIGHT_CORNER, headerCorner);

        // 空白视口区域右键监听
        scrollPane.getViewport().addMouseListener(new MouseAdapter() {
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

        add(topBar, BorderLayout.NORTH);
        add(scrollPane, BorderLayout.CENTER);
    }

    private void initEventHandlers() {
        // 双击「名称」表头原位模糊搜索（支持 Cmd/Ctrl+F 快捷唤醒、Esc 清空）
        nameSearchController = new FileNameFuzzySearchSupport.InlineHeaderSearchController(
                this, fileTable, this::applyNameFilter);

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
                            } else if (isConfigFile(item.getFilename())) {
                                openRemoteFileForEdit(item);
                            } else {
                                downloadFile(item);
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

        // 配置拖拽传输处理器 (DnD：支持外部拖入上传、向外拖出下载、内部拖拽移动)
        SftpTransferHandler transferHandler = new SftpTransferHandler(this, fileTable);
        if (!GraphicsEnvironment.isHeadless()) {
            fileTable.setDragEnabled(true);
            fileTable.setDropMode(DropMode.ON);
        }
        fileTable.setTransferHandler(transferHandler);
        scrollPane.setTransferHandler(transferHandler);
        scrollPane.getViewport().setTransferHandler(transferHandler);

        // 键盘快捷键支持：Delete / Backspace / ⌘+Backspace 触发批量删除；F5 / ⌘R / Ctrl+R 触发刷新
        InputMap tableInputMap = fileTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        tableInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "deleteSelected");
        tableInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0), "deleteSelected");
        tableInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, InputEvent.META_DOWN_MASK), "deleteSelected");
        tableInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "refreshDirectory");
        tableInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, ShortcutManager.getMenuShortcutMask()), "refreshDirectory");
        tableInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.META_DOWN_MASK), "refreshDirectory");
        tableInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.CTRL_DOWN_MASK), "refreshDirectory");

        Action refreshAction = new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                refresh();
            }
        };
        fileTable.getActionMap().put("deleteSelected", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                deleteSelected();
            }
        });
        fileTable.getActionMap().put("refreshDirectory", refreshAction);

        InputMap panelInputMap = getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        panelInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "refreshDirectory");
        panelInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, ShortcutManager.getMenuShortcutMask()), "refreshDirectory");
        panelInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.META_DOWN_MASK), "refreshDirectory");
        panelInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.CTRL_DOWN_MASK), "refreshDirectory");
        getActionMap().put("refreshDirectory", refreshAction);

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
        Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), fileTable);
        int row = fileTable.rowAtPoint(p);
        if (row >= 0 && row < fileTable.getRowCount()) {
            if (!fileTable.isRowSelected(row)) {
                fileTable.setRowSelectionInterval(row, row);
            }
            int modelRow = fileTable.convertRowIndexToModel(row);
            if (modelRow >= 0 && modelRow < currentFileList.size()) {
                SftpFileItem item = currentFileList.get(modelRow);
                if (item.isDirectory()) {
                    showFolderContextMenu(e, item);
                } else {
                    showFileContextMenu(e, item);
                }
                return;
            }
        }
        fileTable.getSelectionModel().clearSelection();
        showBlankAreaContextMenu(e);
    }

    /**
     * 1. 文件夹右键弹出菜单
     */
    private void showFolderContextMenu(MouseEvent e, SftpFileItem item) {
        JPopupMenu menu = buildFolderContextMenu(item);
        menu.show(e.getComponent(), e.getX(), e.getY());
    }

    /**
     * 构建文件夹右键弹出菜单（含当前目录的新建文件夹/新建文件入口，避免无空白区域时无法在当前目录新建）
     */
    public JPopupMenu buildFolderContextMenu(SftpFileItem item) {
        JPopupMenu menu = new JPopupMenu();
        String folderName = item.getFilename();
        String targetDirPath = resolveRemotePath(currentPath, folderName);
        boolean isSpecialDot = folderName.equals(".") || folderName.equals("..");

        // 打开
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_OPEN), AppIcons.FOLDER, evt -> navigateTo(folderName)));

        if (!isSpecialDot) {
            // 下载
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_DOWNLOAD), AppIcons.DOWNLOAD, evt -> downloadSelected()));
            menu.addSeparator();

            // 上传到此目录
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_UPLOAD_FILE_TO_DIR), AppIcons.UPLOAD, evt -> uploadFilesTo(targetDirPath)));
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_UPLOAD_FOLDER_TO_DIR), AppIcons.FOLDER, evt -> uploadFolderTo(targetDirPath)));
            menu.addSeparator();

            // 在此新建（目标为选中的子目录）
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FOLDER_HERE), AppIcons.FOLDER, evt -> createFolderIn(targetDirPath)));
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FILE_HERE), AppIcons.FILE, evt -> createFileIn(targetDirPath)));
        }

        menu.addSeparator();

        // 复制路径与名称
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_COPY_PATH), AppIcons.CASE, evt -> copyToClipboard(targetDirPath, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_COPIED))));

        if (!isSpecialDot) {
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_COPY_NAME), AppIcons.EDIT, evt -> copyToClipboard(folderName, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_COPIED))));
            menu.addSeparator();

            // 重命名与删除
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_RENAME), AppIcons.EDIT, evt -> renameSelected()));
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_DELETE), AppIcons.MINUS, evt -> deleteSelected()));
            menu.addSeparator();

            // 权限
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_PERMISSIONS), AppIcons.KEY, evt -> changePermissions()));
        }

        menu.addSeparator();

        // 在当前目录新建文件夹 / 新建文件（无空白区域可右键时仍可操作）
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FOLDER), AppIcons.FOLDER, evt -> createFolder()));
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FILE), AppIcons.FILE, evt -> createFile()));
        menu.addSeparator();

        // 刷新
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_REFRESH), AppIcons.REFRESH, evt -> refresh()));

        return menu;
    }

    /**
     * 2. 普通文件右键弹出菜单
     */
    private void showFileContextMenu(MouseEvent e, SftpFileItem item) {
        JPopupMenu menu = buildFileContextMenu(item);
        menu.show(e.getComponent(), e.getX(), e.getY());
    }

    /**
     * 构建普通文件右键弹出菜单（含当前目录的新建文件夹/新建文件入口，避免无空白区域时无法在当前目录新建）
     */
    public JPopupMenu buildFileContextMenu(SftpFileItem item) {
        JPopupMenu menu = new JPopupMenu();
        String fileName = item.getFilename();
        String targetFilePath = resolveRemotePath(currentPath, fileName);

        // 编辑文件
        menu.add(PopupMenuUtils.createMenuItem("编辑文件", AppIcons.EDIT, evt -> openRemoteFileForEdit(item)));
        menu.addSeparator();

        // 下载
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_DOWNLOAD), AppIcons.DOWNLOAD, evt -> downloadSelected()));
        menu.addSeparator();

        // 复制路径与名称
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_COPY_PATH), AppIcons.CASE, evt -> copyToClipboard(targetFilePath, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_COPIED))));
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_COPY_NAME), AppIcons.EDIT, evt -> copyToClipboard(fileName, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_COPIED))));
        menu.addSeparator();

        // 重命名与删除
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_RENAME), AppIcons.EDIT, evt -> renameSelected()));
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_DELETE), AppIcons.MINUS, evt -> deleteSelected()));
        menu.addSeparator();

        // 权限
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_PERMISSIONS), AppIcons.KEY, evt -> changePermissions()));
        menu.addSeparator();

        // 在当前目录新建文件夹 / 新建文件（无空白区域可右键时仍可操作）
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FOLDER), AppIcons.FOLDER, evt -> createFolder()));
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FILE), AppIcons.FILE, evt -> createFile()));
        menu.addSeparator();

        // 刷新
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_REFRESH), AppIcons.REFRESH, evt -> refresh()));

        return menu;
    }

    /**
     * 判断是否为配置文件或文本脚本类型文件（双击支持在线编辑）
     */
    public static boolean isConfigFile(String fileName) {
        if (fileName == null || fileName.isEmpty()) {
            return false;
        }
        String lower = fileName.toLowerCase();
        // 常见配置文件与代码/脚本文件扩展名
        if (lower.endsWith(".conf") || lower.endsWith(".cfg") || lower.endsWith(".cnf")
                || lower.endsWith(".ini") || lower.endsWith(".properties")
                || lower.endsWith(".yaml") || lower.endsWith(".yml")
                || lower.endsWith(".json") || lower.endsWith(".xml")
                || lower.endsWith(".toml") || lower.endsWith(".env")
                || lower.endsWith(".config") || lower.endsWith(".sh")
                || lower.endsWith(".bash") || lower.endsWith(".zsh")
                || lower.endsWith(".sql") || lower.endsWith(".txt")
                || lower.endsWith(".log") || lower.endsWith(".md")
                || lower.endsWith(".service") || lower.endsWith(".rc")
                || lower.endsWith(".repo") || lower.endsWith(".desktop")
                || lower.endsWith(".py") || lower.endsWith(".lua")
                || lower.endsWith(".php") || lower.endsWith(".js")
                || lower.endsWith(".ts") || lower.endsWith(".html")
                || lower.endsWith(".css") || lower.endsWith(".java")
                || lower.endsWith(".go") || lower.endsWith(".c")
                || lower.endsWith(".h") || lower.endsWith(".cpp")
                || lower.endsWith(".gradle") || lower.endsWith(".lock")) {
            return true;
        }
        // 常见无后缀或固定命名的配置文件
        if (lower.equals("dockerfile") || lower.equals("makefile") || lower.equals("hosts")
                || lower.equals("environment") || lower.equals("resolv.conf")
                || lower.equals("profile") || lower.equals("crontab")
                || lower.equals("redis.conf") || lower.equals("nginx.conf")
                || lower.equals("my.cnf") || lower.equals(".env")
                || lower.equals(".gitignore") || lower.equals(".bashrc")
                || lower.equals(".zshrc") || lower.equals(".profile")) {
            return true;
        }
        return false;
    }

    /**
     * 打开远程文件进行在线编辑
     */
    public void openRemoteFileForEdit(SftpFileItem item) {
        if (item == null || sshService == null || !sshService.isConnected()) {
            return;
        }
        String fullPath = resolveRemotePath(currentPath, item.getFilename());
        EventBusManager.post(new OpenRemoteFileEvent(sshService, sessionConfig, fullPath, item.getFilename(), item.getSize()));
    }

    /**
     * 3. 空白区域右键弹出菜单
     */
    private void showBlankAreaContextMenu(MouseEvent e) {
        JPopupMenu menu = new JPopupMenu();

        // 上传文件 / 上传文件夹
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_UPLOAD_FILE), AppIcons.UPLOAD, evt -> uploadFiles()));
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_UPLOAD_FOLDER), AppIcons.FOLDER, evt -> uploadFolder()));
        menu.addSeparator();

        // 新建文件夹 / 新建文件
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FOLDER), AppIcons.FOLDER, evt -> createFolder()));
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FILE), AppIcons.FILE, evt -> createFile()));
        menu.addSeparator();

        // 复制当前路径
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_COPY_CURRENT_PATH), AppIcons.CASE, evt -> copyToClipboard(currentPath, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_COPIED))));
        menu.addSeparator();

        // 刷新
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_REFRESH), AppIcons.REFRESH, evt -> refresh()));

        menu.show(e.getComponent(), e.getX(), e.getY());
    }

    /**
     * 加载远程目录内容（全链路非阻塞 CompletableFuture 异步流水线 + 代次防抖，彻底杜绝线程池饥饿死锁）
     */
    public void loadDirectory(String path) {
        if (sshService == null || !sshService.isConnected()) {
            log.warn("Cannot load directory '{}': SSH session is not active", path);
            SwingUtilities.invokeLater(() -> {
                allFileList.clear();
                currentFileList.clear();
                tableModel.setRowCount(0);
            });
            return;
        }

        final long generation = loadGeneration.incrementAndGet();
        String requestedPath = normalizeRemotePath(path);
        sftpService.canonicalPath(requestedPath)
                .thenApply(SftpBrowserWidget::normalizeRemotePath)
                .thenCompose(resolvedPath -> sftpService.listDir(resolvedPath)
                        .thenAccept(files -> {
                            if (generation != loadGeneration.get()) {
                                return;
                            }
                            // 排序与过滤规则：
                            // 1. 过滤无意义的当前目录 "."；若在根目录下同时过滤 ".."
                            // 2. 文件夹优先排在普通文件前面
                            // 3. 同类型按名称首字母 (A-B-C) 不区分大小写升序排列
                            List<SftpFileItem> sortedFiles = new ArrayList<>();
                            for (SftpFileItem item : files) {
                                String name = item.getFilename();
                                if (".".equals(name)) {
                                    continue;
                                }
                                if ("..".equals(name) && ("/".equals(resolvedPath) || resolvedPath.matches("^/[A-Za-z]:/$"))) {
                                    continue;
                                }
                                sortedFiles.add(item);
                            }

                            sortedFiles.sort((a, b) -> {
                                // ".." 永远置顶排在最前
                                if ("..".equals(a.getFilename())) return -1;
                                if ("..".equals(b.getFilename())) return 1;

                                // 文件夹优先于普通文件
                                if (a.isDirectory() != b.isDirectory()) {
                                    return a.isDirectory() ? -1 : 1;
                                }

                                // 按名称不区分大小写字典序排序
                                int cmp = a.getFilename().compareToIgnoreCase(b.getFilename());
                                if (cmp != 0) {
                                    return cmp;
                                }
                                return a.getFilename().compareTo(b.getFilename());
                            });

                            SwingUtilities.invokeLater(() -> {
                                if (generation != loadGeneration.get()) {
                                    return;
                                }
                                boolean directoryChanged = currentPath != null && !currentPath.equals(resolvedPath);
                                currentPath = resolvedPath;
                                pathField.setText(currentPath);
                                if (directoryChanged && nameSearchController != null) {
                                    nameSearchController.clearSilentlyOnDirectoryChange();
                                }
                                allFileList.clear();
                                allFileList.addAll(sortedFiles);
                                applyNameFilter(nameSearchController != null ? nameSearchController.getActiveQuery() : "");

                                int maxNameWidth = 200;
                                FontMetrics fm = fileTable.getFontMetrics(fileTable.getFont().deriveFont(12f));
                                for (SftpFileItem item : sortedFiles) {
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
                                if (nameSearchController != null) {
                                    nameSearchController.syncOverlayBounds();
                                }
                            });
                        }))
                .exceptionally(e -> {
                    if (generation != loadGeneration.get()) {
                        return null;
                    }
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    log.warn("Failed to load remote directory '{}': {}", path, cause.getMessage());
                    SwingUtilities.invokeLater(() -> ToastUtils.showToast(SftpBrowserWidget.this,
                            I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED, cause.getMessage())));
                    return null;
                });
    }

    /**
     * 按当前模糊搜索关键词过滤并重排远程文件列表，同时同步表头命中统计。
     */
    private void applyNameFilter(String query) {
        List<SftpFileItem> filtered = FileNameFuzzySearchSupport.filterAndRank(
                allFileList,
                SftpFileItem::getFilename,
                SftpFileItem::isDirectory,
                item -> "..".equals(item.getFilename()),
                query
        );
        currentFileList.clear();
        currentFileList.addAll(filtered);

        tableModel.setRowCount(0);
        for (SftpFileItem item : filtered) {
            tableModel.addRow(new Object[]{
                    item.getFilename(),
                    item.isDirectory() ? "" : formatSize(item.getSize()),
                    item.isDirectory() ? I18nUtils.getString(I18nKeys.SFTP_TYPE_DIR) : I18nUtils.getString(I18nKeys.SFTP_TYPE_FILE),
                    formatTime(item.getModifyTimeMillis()),
                    formatPermissions(item.getPermissions()),
                    item.getOwner() + ":" + item.getGroup()
            });
        }

        if (nameSearchController != null) {
            int total = (int) allFileList.stream().filter(it -> !"..".equals(it.getFilename())).count();
            int matched = (int) filtered.stream().filter(it -> !"..".equals(it.getFilename())).count();
            nameSearchController.updateMatchStats(matched, total);
        }
    }

    public FileNameFuzzySearchSupport.InlineHeaderSearchController getNameSearchController() {
        return nameSearchController;
    }

    public SftpFileItem getFileItem(int modelRow) {
        if (modelRow >= 0 && modelRow < currentFileList.size()) {
            return currentFileList.get(modelRow);
        }
        return null;
    }

    /**
     * 规范化远程路径，同时兼容 POSIX ({@code /home/user}) 与 Windows OpenSSH SFTP 路径 ({@code /C:/Users/MacUser}、{@code C:\Users})。
     */
    public static String normalizeRemotePath(String path) {
        if (path == null || path.isBlank()) {
            return ".";
        }
        String normalized = path.trim().replace('\\', '/');
        if (normalized.length() >= 2 && Character.isLetter(normalized.charAt(0)) && normalized.charAt(1) == ':') {
            normalized = "/" + normalized;
        }
        while (normalized.contains("//")) {
            normalized = normalized.replace("//", "/");
        }
        if (normalized.matches("^/[A-Za-z]:$")) {
            return normalized + "/";
        }
        if (normalized.length() > 1 && normalized.endsWith("/") && !normalized.matches("^/[A-Za-z]:/$")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    /**
     * 计算远程路径的上级目录（正确处理 POSIX 根目录 {@code /} 与 Windows OpenSSH 盘符根目录 {@code /C:/}）。
     */
    public static String resolveParentPath(String path) {
        String norm = normalizeRemotePath(path);
        if (".".equals(norm) || "/".equals(norm)) {
            return norm;
        }
        if (norm.matches("^/[A-Za-z]:/$")) {
            return norm;
        }
        int lastSlash = norm.lastIndexOf('/');
        if (lastSlash <= 0) {
            return "/";
        }
        String parent = norm.substring(0, lastSlash);
        return parent.matches("^/[A-Za-z]:$") ? parent + "/" : parent;
    }

    public static String resolveRemotePath(String parent, String name) {
        if (parent == null || parent.isEmpty() || ".".equals(parent)) {
            return name;
        }
        String normParent = normalizeRemotePath(parent);
        return normParent.endsWith("/") ? normParent + name : normParent + "/" + name;
    }

    private void navigateTo(String name) {
        String newPath = resolveRemotePath(currentPath, name);
        loadDirectory(newPath);
    }

    private void goBack() {
        String parentPath = resolveParentPath(currentPath);
        if (!parentPath.equals(normalizeRemotePath(currentPath))) {
            loadDirectory(parentPath);
        }
    }

    public static File getDefaultDownloadDir() {
        String userHome = System.getProperty("user.home", ".");
        File desktopDir = new File(userHome, "Desktop");
        if (!desktopDir.exists() && !desktopDir.mkdirs()) {
            desktopDir = new File(userHome);
        }
        if (!desktopDir.isDirectory()) {
            desktopDir = new File(userHome);
        }
        File downloadDir = new File(desktopDir, AppConstants.DEFAULT_DOWNLOAD_DIR_NAME);
        if (!downloadDir.exists() && !downloadDir.mkdirs()) {
            log.warn("无法创建默认桌面下载目录: {}", downloadDir.getAbsolutePath());
        }
        return downloadDir;
    }

    private Supplier<File> localDirectorySupplier;
    private Runnable onDownloadCompletedCallback;

    public void setLocalDirectorySupplier(Supplier<File> supplier) {
        this.localDirectorySupplier = supplier;
    }

    public void setOnDownloadCompletedCallback(Runnable callback) {
        this.onDownloadCompletedCallback = callback;
    }

    /**
     * 释放 SFTP 浏览器资源与回调强引用，防止内存泄漏
     */
    public void dispose() {
        this.sessionConfig = null;
        this.localDirectorySupplier = null;
        this.onDownloadCompletedCallback = null;
        this.currentFileList.clear();
        if (fileTable != null) {
            fileTable.setTransferHandler(null);
        }
        removeAll();
    }

    public List<SftpFileItem> getSelectedItems() {
        int[] selectedRows = fileTable.getSelectedRows();
        if (selectedRows == null || selectedRows.length == 0) {
            return Collections.emptyList();
        }
        List<SftpFileItem> items = new ArrayList<>();
        for (int row : selectedRows) {
            int modelRow = fileTable.convertRowIndexToModel(row);
            if (modelRow >= 0 && modelRow < currentFileList.size()) {
                SftpFileItem item = currentFileList.get(modelRow);
                if (!".".equals(item.getFilename()) && !"..".equals(item.getFilename())) {
                    items.add(item);
                }
            }
        }
        return items;
    }

    private void downloadSelected() {
        List<SftpFileItem> items = getSelectedItems();
        if (items.isEmpty()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_DELETE_NO_VALID_ITEMS));
            return;
        }
        downloadFilesTo(items, getDefaultDownloadDir());
    }

    private void downloadFile(SftpFileItem item) {
        if (item == null || ".".equals(item.getFilename()) || "..".equals(item.getFilename())) return;
        downloadFilesTo(List.of(item), getDefaultDownloadDir());
    }

    public void downloadFiles(List<SftpFileItem> items) {
        downloadFilesTo(items, getDefaultDownloadDir());
    }

    public CompletableFuture<Void> downloadFilesTo(List<SftpFileItem> items, File targetDir) {
        if (items == null || items.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        File downloadDir;
        if (targetDir != null && ((targetDir.exists() && targetDir.isDirectory()) || targetDir.mkdirs())) {
            downloadDir = targetDir;
        } else {
            downloadDir = getDefaultDownloadDir();
        }
        ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_DOWNLOADING));
        return sftpService.downloadFiles(items, currentPath, downloadDir).thenRun(() -> {
            if (onDownloadCompletedCallback != null) {
                SwingUtilities.invokeLater(onDownloadCompletedCallback);
            }
        });
    }

    public void showUploadMenu(JComponent invoker) {
        if (invoker != null && PopupMenuUtils.shouldBlockPopupReopen(invoker)) {
            return;
        }
        JPopupMenu menu = new JPopupMenu();
        menu.add(PopupMenuUtils.createMenuItem(
                I18nUtils.getString(I18nKeys.SFTP_MENU_UPLOAD_FILE),
                AppIcons.UPLOAD,
                e -> uploadFiles()
        ));
        menu.add(PopupMenuUtils.createMenuItem(
                I18nUtils.getString(I18nKeys.SFTP_MENU_UPLOAD_FOLDER),
                AppIcons.FOLDER,
                e -> uploadFolder()
        ));
        if (invoker != null && invoker.isShowing()) {
            PopupMenuUtils.installToggleListener(menu, invoker);
            menu.show(invoker, 0, invoker.getHeight() + 2);
        } else {
            uploadFiles();
        }
    }

    public void uploadFiles() {
        uploadFilesTo(currentPath);
    }

    public void uploadFolder() {
        uploadFolderTo(currentPath);
    }

    public void uploadFilesTo(String targetDirPath) {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle(I18nUtils.getString(I18nKeys.SFTP_MENU_UPLOAD_FILE));
        fc.setMultiSelectionEnabled(true);
        fc.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File[] files = fc.getSelectedFiles();
            if (files == null || files.length == 0) {
                File f = fc.getSelectedFile();
                if (f != null) {
                    files = new File[]{f};
                }
            }
            if (files != null && files.length > 0) {
                uploadFiles(List.of(files), targetDirPath);
            }
        }
    }

    public void uploadFolderTo(String targetDirPath) {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle(I18nUtils.getString(I18nKeys.SFTP_MENU_UPLOAD_FOLDER));
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setMultiSelectionEnabled(true);
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File[] dirs = fc.getSelectedFiles();
            if (dirs == null || dirs.length == 0) {
                File dir = fc.getSelectedFile();
                if (dir != null) {
                    dirs = new File[]{dir};
                }
            }
            if (dirs != null && dirs.length > 0) {
                uploadFiles(List.of(dirs), targetDirPath);
            }
        }
    }

    public void uploadFiles(List<File> files) {
        uploadFiles(files, currentPath);
    }

    public void uploadFiles(List<File> files, String targetDirPath) {
        sftpService.uploadFiles(files, targetDirPath).thenRun(() -> {
            // 上传完成后，静默刷新当前视图，展示新上传的文件
            SwingUtilities.invokeLater(() -> {
                if (currentPath.equals(targetDirPath)) {
                    refresh();
                }
            });
        });
        ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_UPLOADING));
    }

    public CompletableFuture<Void> moveRemoteItem(String oldPath, String newPath) {
        String itemName = new File(oldPath).getName();
        return sftpService.rename(oldPath, newPath).thenRun(() -> {
            SwingUtilities.invokeLater(() -> {
                loadDirectory(currentPath);
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                SftpNotificationUtils.notifyMoveSuccess(itemName, newPath);
            });
        }).exceptionally(ex -> {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            log.error("Failed to move remote item: {} -> {}", oldPath, newPath, cause);
            SwingUtilities.invokeLater(() -> {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED, cause.getMessage()));
                SftpNotificationUtils.notifyMoveFailed(itemName, cause.getMessage());
            });
            return null;
        });
    }

    private void createFolder() {
        createFolderIn(currentPath);
    }

    private void createFolderIn(String targetDirPath) {
        String name = JOptionPane.showInputDialog(this, I18nUtils.getString(I18nKeys.SFTP_PROMPT_FOLDER_NAME), I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FOLDER), JOptionPane.PLAIN_MESSAGE);
        if (name != null && !name.trim().isEmpty()) {
            String folderName = name.trim();
            String targetPath = resolveRemotePath(targetDirPath, folderName);
            sftpService.mkdir(targetPath).thenRun(() -> SwingUtilities.invokeLater(() -> {
                loadDirectory(currentPath);
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                SftpNotificationUtils.notifyCreateFolderSuccess(folderName, targetDirPath);
            })).exceptionally(e -> {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                log.error("Failed to create folder: {}", folderName, cause);
                SwingUtilities.invokeLater(() -> {
                    ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED, cause.getMessage()));
                    SftpNotificationUtils.notifyCreateFolderFailed(folderName, cause.getMessage());
                });
                return null;
            });
        }
    }

    private void createFile() {
        createFileIn(currentPath);
    }

    private void createFileIn(String targetDirPath) {
        String name = JOptionPane.showInputDialog(this, I18nUtils.getString(I18nKeys.SFTP_PROMPT_FILE_NAME), I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FILE), JOptionPane.PLAIN_MESSAGE);
        if (name != null && !name.trim().isEmpty()) {
            String fileName = name.trim();
            String targetPath = resolveRemotePath(targetDirPath, fileName);
            sftpService.writeTextFile(targetPath, "").thenRun(() -> SwingUtilities.invokeLater(() -> {
                loadDirectory(currentPath);
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                SftpNotificationUtils.notifyCreateFileSuccess(fileName, targetDirPath);
            })).exceptionally(e -> {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                log.error("Failed to create file: {}", fileName, cause);
                SwingUtilities.invokeLater(() -> {
                    ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED, cause.getMessage()));
                    SftpNotificationUtils.notifyCreateFileFailed(fileName, cause.getMessage());
                });
                return null;
            });
        }
    }

    private void copyToClipboard(String text, String tip) {
        if (text != null && !text.isEmpty()) {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
            ToastUtils.showToast(this, tip);
        }
    }

    private void renameSelected() {
        int row = fileTable.getSelectedRow();
        if (row < 0) return;
        int modelRow = fileTable.convertRowIndexToModel(row);
        if (modelRow < 0 || modelRow >= currentFileList.size()) return;
        String oldName = currentFileList.get(modelRow).getFilename();
        String newName = JOptionPane.showInputDialog(this, I18nUtils.getString(I18nKeys.SFTP_PROMPT_NEW_NAME), oldName);
        if (newName != null && !newName.trim().isEmpty() && !newName.equals(oldName)) {
            String trimmedNewName = newName.trim();
            String oldPath = resolveRemotePath(currentPath, oldName);
            String newPath = resolveRemotePath(currentPath, trimmedNewName);
            sftpService.rename(oldPath, newPath).thenRun(() -> SwingUtilities.invokeLater(() -> {
                loadDirectory(currentPath);
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                SftpNotificationUtils.notifyRenameSuccess(oldName, trimmedNewName);
            })).exceptionally(e -> {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                log.error("Failed to rename: {} -> {}", oldName, trimmedNewName, cause);
                SwingUtilities.invokeLater(() -> {
                    ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED, cause.getMessage()));
                    SftpNotificationUtils.notifyRenameFailed(oldName, trimmedNewName, cause.getMessage());
                });
                return null;
            });
        }
    }

    private void deleteSelected() {
        if (deleteInProgress.get()) {
            ToastUtils.showToast(this, "正在执行批量删除，请稍候...");
            return;
        }
        int[] selectedRows = fileTable.getSelectedRows();
        if (selectedRows.length == 0) return;

        final String deleteOriginPath = currentPath;
        List<SftpFileItem> validItems = new ArrayList<>();
        List<String> targetPaths = new ArrayList<>();
        Set<String> seenPaths = new LinkedHashSet<>();

        for (int row : selectedRows) {
            int modelRow = fileTable.convertRowIndexToModel(row);
            if (modelRow >= 0 && modelRow < currentFileList.size()) {
                SftpFileItem item = currentFileList.get(modelRow);
                String name = item.getFilename();
                // 严格过滤导航条目 "." 与 ".."，防止误删除父级目录
                if (name == null || ".".equals(name) || "..".equals(name)) {
                    continue;
                }
                String fullPath = resolveRemotePath(deleteOriginPath, name);
                if (seenPaths.add(fullPath)) {
                    validItems.add(item);
                    targetPaths.add(fullPath);
                }
            }
        }

        if (validItems.isEmpty()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_DELETE_NO_VALID_ITEMS));
            return;
        }

        // 唤起现代高质感批量删除确认弹窗
        boolean confirmed = SftpBatchDeleteDialog.showConfirm(
                SwingUtilities.getWindowAncestor(this),
                validItems
        );
        if (!confirmed) return;

        if (!deleteInProgress.compareAndSet(false, true)) {
            ToastUtils.showToast(this, "正在执行批量删除，请稍候...");
            return;
        }
        fileTable.getSelectionModel().clearSelection();

        // 异步执行批量删除（自动复用单一 SFTP 通道，内置句柄安全回收、断点重连、容错与系统保护路径拦截）
        sftpService.deleteBatch(targetPaths).whenComplete((result, ex) -> {
            deleteInProgress.set(false);
            SwingUtilities.invokeLater(() -> {
                if (ex != null || result == null) {
                    Throwable cause = ex != null && ex.getCause() != null ? ex.getCause() : ex;
                    String errMsg = cause != null && cause.getMessage() != null ? cause.getMessage() : "Unknown error";
                    log.error("Failed to delete files: {}", targetPaths, cause);
                    if (deleteOriginPath.equals(currentPath)) {
                        loadDirectory(currentPath);
                    }
                    ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED, errMsg));
                    List<String> names = validItems.stream().map(SftpFileItem::getFilename).collect(Collectors.toList());
                    SftpNotificationUtils.notifyDeleteFailed(names, errMsg);
                    return;
                }

                // 只要有成功或发生部分目录变动且仍在原目录，立即刷新以保持视图与远端严格一致
                if (deleteOriginPath.equals(currentPath)
                        && (result.getSuccessCount() > 0 || result.getFailureCount() > 0)) {
                    loadDirectory(currentPath);
                }

                // 综合反馈通知与 Toast
                if (result.isAllSuccess()) {
                    ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                } else if (result.isPartialSuccess()) {
                    ToastUtils.showToast(this, I18nUtils.getString(
                            I18nKeys.SFTP_DELETE_PARTIAL_SUCCESS,
                            result.getSuccessCount(),
                            result.getFailureCount() + result.getProtectedCount()
                    ));
                } else if (result.getFailedPaths().isEmpty() && result.getProtectedCount() > 0) {
                    ToastUtils.showToast(this, I18nUtils.getString(
                            I18nKeys.SFTP_MSG_OP_FAILED,
                            "系统保护路径禁止删除 (" + String.join(", ", result.getProtectedPaths()) + ")"
                    ));
                } else {
                    String firstError = result.getFailedPaths().values().stream().findFirst().orElse("Unknown error");
                    ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED, firstError));
                }

                SftpNotificationUtils.notifyDeleteBatch(result);
            });
        });
    }

    /**
     * 提取当前表格选中的全部有效远程文件/目录条目（自动过滤 "." 与 ".." 导航项并保持视觉选中顺序去重）。
     */
    public List<SftpFileItem> getSelectedValidItems() {
        int[] selectedRows = fileTable.getSelectedRows();
        if (selectedRows.length == 0) {
            return List.of();
        }
        List<SftpFileItem> validItems = new ArrayList<>();
        Set<String> seenPaths = new LinkedHashSet<>();
        for (int row : selectedRows) {
            int modelRow = fileTable.convertRowIndexToModel(row);
            if (modelRow >= 0 && modelRow < currentFileList.size()) {
                SftpFileItem item = currentFileList.get(modelRow);
                String name = item.getFilename();
                if (name == null || ".".equals(name) || "..".equals(name)) {
                    continue;
                }
                String fullPath = resolveRemotePath(currentPath, name);
                if (seenPaths.add(fullPath)) {
                    validItems.add(item);
                }
            }
        }
        return validItems;
    }

    private void changePermissions() {
        int[] selectedRows = fileTable.getSelectedRows();
        if (selectedRows.length == 0) {
            return;
        }
        List<SftpFileItem> validItems = getSelectedValidItems();
        if (validItems.isEmpty()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_DELETE_NO_VALID_ITEMS));
            return;
        }

        FilePermissionDialog dialog = FilePermissionDialog.forSftpItems(
                SwingUtilities.getWindowAncestor(this),
                validItems
        );
        dialog.setVisible(true);
        FilePermissionDialog.PermissionResult result = dialog.getResult();
        if (result == null) {
            return;
        }

        final String chmodOriginPath = currentPath;
        List<String> targetPaths = new ArrayList<>(validItems.size());
        List<String> itemNames = new ArrayList<>(validItems.size());
        for (SftpFileItem item : validItems) {
            itemNames.add(item.getFilename());
            targetPaths.add(resolveRemotePath(chmodOriginPath, item.getFilename()));
        }
        String octalPerm = String.format("%03o", result.getPermissions() & 0777);

        sftpService.chmodBatch(targetPaths, result.getPermissions(), result.isRecursive(), result.getTargetFlag())
                .whenComplete((batchResult, ex) -> SwingUtilities.invokeLater(() -> {
                    if (ex != null || batchResult == null) {
                        Throwable cause = ex != null && ex.getCause() != null ? ex.getCause() : ex;
                        String errMsg = cause != null && cause.getMessage() != null ? cause.getMessage() : "Unknown error";
                        log.error("Failed to batch chmod {}: {}", targetPaths, errMsg, cause);
                        if (chmodOriginPath.equals(currentPath)) {
                            loadDirectory(currentPath);
                        }
                        ToastUtils.showError(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED, errMsg));
                        if (itemNames.size() == 1) {
                            SftpNotificationUtils.notifyChmodFailed(itemNames.get(0), errMsg);
                        } else {
                            SftpNotificationUtils.notifyChmodBatch(
                                    new BatchChmodResult(List.of(), Collections.singletonMap(itemNames.get(0), errMsg)),
                                    itemNames,
                                    octalPerm
                            );
                        }
                        return;
                    }

                    if (chmodOriginPath.equals(currentPath) && batchResult.successCount() > 0) {
                        loadDirectory(currentPath);
                    }

                    if (batchResult.isAllSuccess()) {
                        if (validItems.size() == 1) {
                            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                        } else {
                            ToastUtils.showSuccess(this, I18nUtils.getString(
                                    I18nKeys.FILE_PERM_BATCH_SUCCESS,
                                    batchResult.successCount(),
                                    octalPerm
                            ));
                        }
                    } else if (batchResult.isPartialSuccess()) {
                        ToastUtils.showWarning(this, I18nUtils.getString(
                                I18nKeys.FILE_PERM_BATCH_PARTIAL,
                                batchResult.successCount(),
                                batchResult.failureCount()
                        ));
                    } else {
                        String firstError = batchResult.failedPaths().values().stream().findFirst().orElse("Unknown error");
                        ToastUtils.showError(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED, firstError));
                    }
                    SftpNotificationUtils.notifyChmodBatch(batchResult, itemNames, octalPerm);
                }));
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

    public JTable getFileTable() {
        return fileTable;
    }

    public String getCurrentPath() {
        return currentPath;
    }
}
