package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.ssh.BatchDeleteResult;
import com.jgl.bovinishell.ui.components.FileBrowserTableSupport;
import com.jgl.bovinishell.ui.components.FileNameFuzzySearchSupport;
import com.jgl.bovinishell.utils.FileUtils;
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
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.nio.file.StandardCopyOption;

/**
 * 本机文件浏览器组件 (LocalFileBrowserWidget)。
 * <p>
 * 与远程 SFTP 文件浏览器保持视觉风格与交互规范 100% 对齐，提供全属性文件列表、
 * 路径导航、文件管理（打开、重命名、删除、新建）、拖拽互传与协同操作。
 */
public class LocalFileBrowserWidget extends JPanel implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(LocalFileBrowserWidget.class);

    private static final String[] COLUMN_NAMES = {
            I18nUtils.getString(I18nKeys.SFTP_TABLE_NAME),
            I18nUtils.getString(I18nKeys.SFTP_TABLE_SIZE),
            I18nUtils.getString(I18nKeys.SFTP_TABLE_TYPE),
            I18nUtils.getString(I18nKeys.SFTP_TABLE_MODIFIED),
            I18nUtils.getString(I18nKeys.SFTP_TABLE_PERMISSIONS)
    };

    private volatile File currentDirectory;
    private final AtomicLong loadGeneration = new AtomicLong();
    private final AtomicBoolean deleteInProgress = new AtomicBoolean(false);
    private final List<LocalFileItem> allFileList = new ArrayList<>();
    private final List<LocalFileItem> currentFileList = new ArrayList<>();
    private Consumer<List<File>> uploadToRemoteConsumer;

    // UI 组件
    private JTextField pathField;
    private JButton backBtn;
    private JTable fileTable;
    private DefaultTableModel tableModel;
    private JScrollPane scrollPane;
    private FileNameFuzzySearchSupport.InlineHeaderSearchController nameSearchController;

    public LocalFileBrowserWidget() {
        this(null);
    }

    public LocalFileBrowserWidget(Consumer<List<File>> uploadToRemoteConsumer) {
        this.uploadToRemoteConsumer = uploadToRemoteConsumer;
        String userHome = System.getProperty("user.home");
        this.currentDirectory = (userHome != null && !userHome.isBlank()) ? new File(userHome) : new File(".");

        setLayout(new BorderLayout());
        setBackground(ThemeUtils.getCardBackgroundColor());
        setOpaque(false);

        initComponents();
        initLayout();
        initEventHandlers();
        loadDirectory(this.currentDirectory);
    }

    public void setUploadToRemoteConsumer(Consumer<List<File>> uploadToRemoteConsumer) {
        this.uploadToRemoteConsumer = uploadToRemoteConsumer;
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

    public File getCurrentDirectory() {
        return currentDirectory != null ? currentDirectory : new File(System.getProperty("user.home"));
    }

    private void initComponents() {
        // 1. 顶部路径导航栏
        pathField = new JTextField(currentDirectory.getAbsolutePath());
        pathField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        pathField.setOpaque(false);
        pathField.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicMatteBorder(0, 1, 0, 0, ThemeUtils::getHeaderSeparatorColor),
                BorderFactory.createEmptyBorder(0, 6, 0, 6)
        ));
        pathField.putClientProperty("JTextField.Search.placeholderText", I18nUtils.getString(I18nKeys.SFTP_PATH_HINT));

        backBtn = createToolbarButton(AppIcons.ARROW_UP, I18nUtils.getString(I18nKeys.SFTP_BACK));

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

        // 设置列宽配比
        fileTable.getColumnModel().getColumn(0).setPreferredWidth(260); // 名称
        fileTable.getColumnModel().getColumn(0).setMinWidth(120);
        fileTable.getColumnModel().getColumn(1).setPreferredWidth(80);  // 大小
        fileTable.getColumnModel().getColumn(1).setMinWidth(65);
        fileTable.getColumnModel().getColumn(2).setPreferredWidth(70);  // 类型
        fileTable.getColumnModel().getColumn(2).setMinWidth(55);
        fileTable.getColumnModel().getColumn(3).setPreferredWidth(130); // 修改时间
        fileTable.getColumnModel().getColumn(3).setMinWidth(115);
        fileTable.getColumnModel().getColumn(4).setPreferredWidth(90);  // 权限
        fileTable.getColumnModel().getColumn(4).setMinWidth(75);

        // 列 0：名称（带矢量图标与 Tooltip）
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
                    LocalFileItem item = currentFileList.get(modelRow);
                    String activeQuery = nameSearchController != null ? nameSearchController.getActiveQuery() : "";
                    setText(FileNameFuzzySearchSupport.formatHighlightedText(item.getName(), activeQuery, isSelected));
                    if (item.isUpFolder()) {
                        setIcon(AppIcons.ARROW_UP.get(AppIcons.SIZE_SMALL));
                        setToolTipText(I18nUtils.getString(I18nKeys.SFTP_BACK));
                    } else if (item.isDirectory()) {
                        setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
                        setToolTipText(item.getFile().getAbsolutePath());
                    } else {
                        setIcon(AppIcons.FILE.get(AppIcons.SIZE_SMALL));
                        String sizeStr = formatSize(item.getSize());
                        setToolTipText(item.getName() + " (" + sizeStr + ")");
                    }
                }
                return this;
            }
        });

        fileTable.getColumnModel().getColumn(1).setCellRenderer(
                FileBrowserTableSupport.createSizeCellRenderer(10));
        DefaultTableCellRenderer centeredRenderer =
                FileBrowserTableSupport.createCenteredMetaCellRenderer();
        fileTable.getColumnModel().getColumn(2).setCellRenderer(centeredRenderer);
        fileTable.getColumnModel().getColumn(3).setCellRenderer(centeredRenderer);
        fileTable.getColumnModel().getColumn(4).setCellRenderer(centeredRenderer);
    }

    private JButton createToolbarButton(AppIcons icon, String tooltip) {
        return FileBrowserTableSupport.createToolbarIconButton(icon, tooltip);
    }

    private void initLayout() {
        // 顶部导航条
        JPanel topBar = new JPanel(new BorderLayout(0, 0));
        topBar.setBackground(ThemeUtils.getCardBackgroundColor());
        topBar.setOpaque(false);
        topBar.setPreferredSize(new Dimension(-1, 26));
        topBar.setBorder(ThemeUtils.createDynamicMatteBorder(0, 0, 1, 0, ThemeUtils::getHeaderSeparatorColor));

        JPanel leftNav = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 0));
        leftNav.setOpaque(false);
        JLabel tagLabel = new JLabel(I18nUtils.getString(I18nKeys.SFTP_LOCAL_TITLE), AppIcons.COMPUTER.get(AppIcons.SIZE_SMALL), SwingConstants.LEFT);
        tagLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11f));
        tagLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        tagLabel.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
        leftNav.add(tagLabel);
        leftNav.add(backBtn);

        topBar.add(leftNav, BorderLayout.WEST);
        topBar.add(pathField, BorderLayout.CENTER);

        scrollPane = FileBrowserTableSupport.createTransparentTableScrollPane(fileTable);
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
        scrollPane.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));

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

        add(topBar, BorderLayout.NORTH);
        add(scrollPane, BorderLayout.CENTER);
    }

    private void initEventHandlers() {
        // 双击「名称」表头原位模糊搜索（支持 Cmd/Ctrl+F 快捷唤醒、Esc 清空）
        nameSearchController = new FileNameFuzzySearchSupport.InlineHeaderSearchController(
                this, fileTable, this::applyNameFilter);

        // 表格双击与右键
        fileTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    int row = fileTable.rowAtPoint(e.getPoint());
                    if (row >= 0) {
                        int modelRow = fileTable.convertRowIndexToModel(row);
                        if (modelRow >= 0 && modelRow < currentFileList.size()) {
                            onItemDoubleClicked(currentFileList.get(modelRow));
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

        // 滚动面板视口空白处右键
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

        // 按钮与路径栏
        backBtn.addActionListener(e -> goBack());
        pathField.addActionListener(e -> {
            String path = pathField.getText().trim();
            if (!path.isEmpty()) {
                File dir = new File(path);
                if (dir.exists() && dir.isDirectory()) {
                    loadDirectory(dir);
                } else {
                    ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.LOCAL_BROWSER_UI_INVALID_DIR, path));
                }
            }
        });

        // 键盘快捷键
        InputMap tableInputMap = fileTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        tableInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "deleteSelected");
        tableInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, InputEvent.META_DOWN_MASK), "deleteSelected");
        tableInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0), "goBack");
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
        fileTable.getActionMap().put("goBack", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                goBack();
            }
        });
        fileTable.getActionMap().put("refreshDirectory", refreshAction);

        InputMap panelInputMap = getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        panelInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "refreshDirectory");
        panelInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, ShortcutManager.getMenuShortcutMask()), "refreshDirectory");
        panelInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.META_DOWN_MASK), "refreshDirectory");
        panelInputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.CTRL_DOWN_MASK), "refreshDirectory");
        getActionMap().put("refreshDirectory", refreshAction);

        // 拖拽支持 (Drag Out: 支持以文件列表方式拖出至远程 SFTP 或桌面)
        if (!GraphicsEnvironment.isHeadless()) {
            fileTable.setDragEnabled(true);
        }
        TransferHandler th = new TransferHandler() {
            @Override
            public int getSourceActions(JComponent c) {
                return COPY;
            }

            @Override
            protected Transferable createTransferable(JComponent c) {
                List<File> selected = getSelectedFiles();
                if (selected.isEmpty()) return null;
                return new Transferable() {
                    @Override
                    public DataFlavor[] getTransferDataFlavors() {
                        return new DataFlavor[]{DataFlavor.javaFileListFlavor};
                    }

                    @Override
                    public boolean isDataFlavorSupported(DataFlavor flavor) {
                        return DataFlavor.javaFileListFlavor.equals(flavor);
                    }

                    @Override
                    public Object getTransferData(DataFlavor flavor) {
                        return selected;
                    }
                };
            }

            @Override
            public boolean canImport(TransferSupport support) {
                return support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
            }

            @Override
            public boolean importData(TransferSupport support) {
                if (!canImport(support)) return false;
                try {
                    @SuppressWarnings("unchecked")
                    List<File> files = (List<File>) support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    if (files != null && !files.isEmpty()) {
                        copyFilesToCurrentDir(files);
                        return true;
                    }
                } catch (Exception ex) {
                    log.warn("Failed to drop files into local browser: {}", ex.getMessage());
                }
                return false;
            }
        };
        fileTable.setTransferHandler(th);
        scrollPane.setTransferHandler(th);
    }

    private void copyFilesToCurrentDir(List<File> files) {
        AppExecutors.io().execute(() -> {
            for (File src : files) {
                if (!src.exists()) continue;
                File dest = new File(currentDirectory, src.getName());
                try {
                    copyRecursively(src.toPath(), dest.toPath());
                } catch (Exception ex) {
                    log.warn("Failed to copy file {} to {}: {}", src, dest, ex.getMessage());
                }
            }
            SwingUtilities.invokeLater(this::refresh);
        });
    }

    private void copyRecursively(Path source, Path target) throws IOException {
        if (Files.isDirectory(source)) {
            if (!Files.exists(target)) {
                Files.createDirectories(target);
            }
            try (var stream = Files.newDirectoryStream(source)) {
                for (Path entry : stream) {
                    copyRecursively(entry, target.resolve(entry.getFileName()));
                }
            }
        } else {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public void refresh() {
        if (currentDirectory != null) {
            loadDirectory(currentDirectory);
        }
    }

    public void goBack() {
        if (currentDirectory != null && currentDirectory.getParentFile() != null) {
            loadDirectory(currentDirectory.getParentFile());
        }
    }

    public List<File> getSelectedFiles() {
        int[] rows = fileTable.getSelectedRows();
        if (rows == null || rows.length == 0) return Collections.emptyList();
        List<File> list = new ArrayList<>();
        for (int r : rows) {
            int modelRow = fileTable.convertRowIndexToModel(r);
            if (modelRow >= 0 && modelRow < currentFileList.size()) {
                LocalFileItem item = currentFileList.get(modelRow);
                if (!item.isUpFolder() && item.getFile() != null) {
                    list.add(item.getFile());
                }
            }
        }
        return list;
    }

    public void loadDirectory(File dir) {
        if (dir == null || !dir.exists() || !dir.isDirectory()) {
            return;
        }
        final boolean directoryChanged = this.currentDirectory != null && !this.currentDirectory.equals(dir);
        final long generation = loadGeneration.incrementAndGet();
        this.currentDirectory = dir;
        pathField.setText(dir.getAbsolutePath());
        if (directoryChanged && nameSearchController != null) {
            if (SwingUtilities.isEventDispatchThread()) {
                nameSearchController.clearSilentlyOnDirectoryChange();
            } else {
                SwingUtilities.invokeLater(nameSearchController::clearSilentlyOnDirectoryChange);
            }
        }

        AppExecutors.io().execute(() -> {
            if (generation != loadGeneration.get()) {
                return;
            }
            File[] files = dir.listFiles();
            if (generation != loadGeneration.get()) {
                return;
            }
            List<LocalFileItem> items = new ArrayList<>();

            // 若存在上级目录，加入 ".." 行
            if (dir.getParentFile() != null) {
                LocalFileItem upItem = new LocalFileItem();
                upItem.setName("..");
                upItem.setUpFolder(true);
                upItem.setDirectory(true);
                upItem.setFile(dir.getParentFile());
                upItem.setType(I18nUtils.getString(I18nKeys.SFTP_TYPE_DIR));
                upItem.setPermissions("rwxr-xr-x");
                items.add(upItem);
            }

            if (files != null) {
                List<LocalFileItem> dirItems = new ArrayList<>();
                List<LocalFileItem> fileItems = new ArrayList<>();

                for (File f : files) {
                    if (generation != loadGeneration.get()) {
                        return;
                    }
                    LocalFileItem it = new LocalFileItem();
                    it.setFile(f);
                    it.setName(f.getName());
                    it.setDirectory(f.isDirectory());
                    it.setSize(f.isDirectory() ? 0L : f.length());
                    it.setModifyTime(f.lastModified());
                    it.setType(f.isDirectory() ? I18nUtils.getString(I18nKeys.SFTP_TYPE_DIR) : getFileTypeDesc(f));
                    it.setPermissions(getPermissionString(f));

                    if (f.isDirectory()) {
                        dirItems.add(it);
                    } else {
                        fileItems.add(it);
                    }
                }

                dirItems.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                fileItems.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));

                items.addAll(dirItems);
                items.addAll(fileItems);
            }

            if (generation != loadGeneration.get()) {
                return;
            }

            SwingUtilities.invokeLater(() -> {
                if (generation != loadGeneration.get() || !dir.equals(currentDirectory)) {
                    return;
                }
                allFileList.clear();
                allFileList.addAll(items);
                applyNameFilter(nameSearchController != null ? nameSearchController.getActiveQuery() : "");
            });
        });
    }

    /**
     * 按当前模糊搜索关键词过滤并重排本机文件列表，同时同步表头命中统计。
     */
    private void applyNameFilter(String query) {
        List<LocalFileItem> filtered = FileNameFuzzySearchSupport.filterAndRank(
                allFileList,
                LocalFileItem::getName,
                LocalFileItem::isDirectory,
                LocalFileItem::isUpFolder,
                query
        );
        currentFileList.clear();
        currentFileList.addAll(filtered);

        tableModel.setRowCount(0);
        for (LocalFileItem it : filtered) {
            String sizeText = it.isUpFolder() || it.isDirectory() ? "" : formatSize(it.getSize());
            String timeText = it.isUpFolder() ? "" : formatTime(it.getModifyTime());
            tableModel.addRow(new Object[]{
                    it.getName(),
                    sizeText,
                    it.getType(),
                    timeText,
                    it.getPermissions()
            });
        }

        if (nameSearchController != null) {
            int total = (int) allFileList.stream().filter(it -> !it.isUpFolder()).count();
            int matched = (int) filtered.stream().filter(it -> !it.isUpFolder()).count();
            nameSearchController.updateMatchStats(matched, total);
        }
    }

    public FileNameFuzzySearchSupport.InlineHeaderSearchController getNameSearchController() {
        return nameSearchController;
    }

    private void onItemDoubleClicked(LocalFileItem item) {
        if (item == null) return;
        if (item.isUpFolder()) {
            goBack();
        } else if (item.isDirectory()) {
            loadDirectory(item.getFile());
        } else if (item.getFile() != null && item.getFile().exists()) {
            FileUtils.openFileOrDirectory(this, item.getFile());
        }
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
                LocalFileItem item = currentFileList.get(modelRow);
                showItemContextMenu(e, item);
                return;
            }
        }
        fileTable.getSelectionModel().clearSelection();
        showBlankContextMenu(e);
    }

    private void showItemContextMenu(MouseEvent e, LocalFileItem item) {
        JPopupMenu menu = buildItemContextMenu(item);
        menu.show(e.getComponent(), e.getX(), e.getY());
    }

    /**
     * 构建文件/文件夹项右键弹出菜单（含当前目录的新建文件夹/新建文件入口，避免无空白区域时无法在当前目录新建）
     */
    public JPopupMenu buildItemContextMenu(LocalFileItem item) {
        JPopupMenu menu = new JPopupMenu();
        boolean isUp = item.isUpFolder();

        // 打开
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_OPEN),
                item.isDirectory() ? AppIcons.FOLDER : AppIcons.FILE, evt -> onItemDoubleClicked(item)));

        if (!isUp) {
            // 上传至远程服务器当前目录
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_UPLOAD_TO_REMOTE),
                    AppIcons.UPLOAD, evt -> triggerUploadSelected()));

            menu.addSeparator();

            // 在系统文件管理器中显示
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_REVEAL_IN_EXPLORER),
                    AppIcons.CASE, evt -> revealInExplorer(item.getFile())));

            menu.addSeparator();

            // 复制路径与名称
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_COPY_PATH),
                    AppIcons.CASE, evt -> copyToClipboard(item.getFile().getAbsolutePath())));
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_COPY_NAME),
                    AppIcons.EDIT, evt -> copyToClipboard(item.getName())));

            menu.addSeparator();

            // 重命名与删除
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_RENAME),
                    AppIcons.EDIT, evt -> renameItem(item)));
            menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_DELETE),
                    AppIcons.MINUS, evt -> deleteSelected()));
        }

        // 在当前目录新建文件夹 / 新建文件（无空白区域可右键时仍可操作）
        menu.addSeparator();
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FOLDER),
                AppIcons.FOLDER, evt -> createNewFolder()));
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FILE),
                AppIcons.FILE, evt -> createNewFile()));

        menu.addSeparator();
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_REFRESH),
                AppIcons.REFRESH, evt -> refresh()));

        return menu;
    }

    private void showBlankContextMenu(MouseEvent e) {
        JPopupMenu menu = new JPopupMenu();

        // 新建文件夹与新建文件
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FOLDER),
                AppIcons.FOLDER, evt -> createNewFolder()));
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FILE),
                AppIcons.FILE, evt -> createNewFile()));
        menu.addSeparator();

        // 在系统文件管理器中显示当前目录
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_REVEAL_IN_EXPLORER),
                AppIcons.CASE, evt -> revealInExplorer(currentDirectory)));

        // 复制当前目录路径
        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_COPY_CURRENT_PATH),
                AppIcons.CASE, evt -> copyToClipboard(currentDirectory.getAbsolutePath())));
        menu.addSeparator();

        menu.add(PopupMenuUtils.createMenuItem(I18nUtils.getString(I18nKeys.SFTP_MENU_REFRESH),
                AppIcons.REFRESH, evt -> refresh()));

        menu.show(e.getComponent(), e.getX(), e.getY());
    }

    private void triggerUploadSelected() {
        List<File> files = getSelectedFiles();
        if (files.isEmpty()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.LOCAL_BROWSER_UI_SELECT_UPLOAD));
            return;
        }
        if (uploadToRemoteConsumer != null) {
            uploadToRemoteConsumer.accept(files);
        } else {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.COMMON_NO_ACTIVE_SESSION));
        }
    }

    private void revealInExplorer(File file) {
        FileUtils.revealInFileManager(this, file);
    }

    private void createNewFolder() {
        String name = JOptionPane.showInputDialog(this,
                I18nUtils.getString(I18nKeys.SFTP_PROMPT_FOLDER_NAME),
                I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FOLDER),
                JOptionPane.PLAIN_MESSAGE);
        if (name != null && !name.trim().isEmpty()) {
            File newDir = new File(currentDirectory, name.trim());
            if (newDir.mkdir()) {
                refresh();
            } else {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.LOCAL_BROWSER_UI_MKDIR_FAILED));
            }
        }
    }

    private void createNewFile() {
        String name = JOptionPane.showInputDialog(this,
                I18nUtils.getString(I18nKeys.SFTP_PROMPT_FILE_NAME),
                I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FILE),
                JOptionPane.PLAIN_MESSAGE);
        if (name != null && !name.trim().isEmpty()) {
            File newFile = new File(currentDirectory, name.trim());
            try {
                if (newFile.createNewFile()) {
                    refresh();
                } else {
                    ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.LOCAL_BROWSER_UI_FILE_EXISTS_OR_FAILED));
                }
            } catch (IOException e) {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.LOCAL_BROWSER_UI_CREATE_FAILED, e.getMessage()));
            }
        }
    }

    private void renameItem(LocalFileItem item) {
        if (item == null || item.getFile() == null) return;
        String newName = JOptionPane.showInputDialog(this,
                I18nUtils.getString(I18nKeys.SFTP_PROMPT_NEW_NAME),
                item.getName());
        if (newName != null && !newName.trim().isEmpty() && !newName.trim().equals(item.getName())) {
            File dest = new File(item.getFile().getParentFile(), newName.trim());
            if (item.getFile().renameTo(dest)) {
                refresh();
            } else {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.LOCAL_BROWSER_UI_RENAME_FAILED));
            }
        }
    }

    private void deleteSelected() {
        if (deleteInProgress.get()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.LOCAL_BROWSER_UI_BATCH_DELETING));
            return;
        }
        List<File> files = getSelectedFiles();
        if (files.isEmpty()) return;

        final File originDir = currentDirectory;
        int res = JOptionPane.showConfirmDialog(this,
                I18nUtils.getString(I18nKeys.SFTP_LOCAL_CONFIRM_DELETE, files.size()),
                I18nUtils.getString(I18nKeys.SFTP_DELETE_DIALOG_TITLE),
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (res == JOptionPane.YES_OPTION) {
            if (!deleteInProgress.compareAndSet(false, true)) {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.LOCAL_BROWSER_UI_BATCH_DELETING));
                return;
            }
            fileTable.getSelectionModel().clearSelection();
            AppExecutors.io().execute(() -> {
                BatchDeleteResult result;
                try {
                    result = deleteLocalBatch(files);
                } finally {
                    deleteInProgress.set(false);
                }
                SwingUtilities.invokeLater(() -> {
                    if (originDir != null && originDir.equals(currentDirectory)) {
                        refresh();
                    }
                    if (result.isAllSuccess()) {
                        ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                    } else if (result.isPartialSuccess()) {
                        ToastUtils.showToast(this, I18nUtils.getString(
                                I18nKeys.SFTP_DELETE_PARTIAL_SUCCESS,
                                result.getSuccessCount(),
                                result.getFailureCount() + result.getProtectedCount()
                        ));
                    } else if (result.getFailureCount() > 0) {
                        String firstErr = result.getFailedPaths().values().stream().findFirst().orElse("Unknown error");
                        ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED, firstErr));
                    }
                });
            });
        }
    }

    /**
     * 安全批量删除本地文件、符号链接与非空目录：
     * <ul>
     *   <li>路径规范化去重并裁剪被同批父目录覆盖的子路径；</li>
     *   <li>符号链接优先直接 unlink，绝不追踪进入链接指向的目标目录；</li>
     *   <li>使用 NIO {@link Files#walkFileTree} 后序删除并自动尝试解除只读属性，逐项汇总成败结果。</li>
     * </ul>
     */
    public static BatchDeleteResult deleteLocalBatch(List<File> files) {
        BatchDeleteResult result = new BatchDeleteResult();
        if (files == null || files.isEmpty()) {
            return result;
        }
        // 1. 规范化去重并裁剪冗余后代路径
        LinkedHashSet<Path> uniquePaths = new LinkedHashSet<>();
        for (File f : files) {
            if (f != null) {
                uniquePaths.add(f.toPath().toAbsolutePath().normalize());
            }
        }
        List<Path> sortedByDepth = new ArrayList<>(uniquePaths);
        sortedByDepth.sort(Comparator.comparingInt(Path::getNameCount));
        List<Path> retainedAncestors = new ArrayList<>();
        Set<Path> pruned = new LinkedHashSet<>();
        for (Path candidate : sortedByDepth) {
            boolean covered = false;
            for (Path ancestor : retainedAncestors) {
                if (!candidate.equals(ancestor) && candidate.startsWith(ancestor)) {
                    covered = true;
                    break;
                }
            }
            if (covered) {
                pruned.add(candidate);
            } else {
                retainedAncestors.add(candidate);
            }
        }

        // 2. 逐项安全删除（不追踪符号链接）
        for (Path target : uniquePaths) {
            if (pruned.contains(target)) {
                continue;
            }
            try {
                deleteLocalPathSafely(target);
                result.addSuccess(target.toString());
            } catch (Exception e) {
                String msg = e.getMessage() != null && !e.getMessage().isBlank() ? e.getMessage() : e.toString();
                log.error("Failed to delete local item: {}", target, e);
                result.addFailure(target.toString(), msg);
            }
        }
        return result;
    }

    private static void deleteLocalPathSafely(Path root) throws IOException {
        if (Files.isSymbolicLink(root)) {
            deleteSingleLocalEntry(root);
            return;
        }
        if (!Files.exists(root)) {
            return;
        }
        if (!Files.isDirectory(root)) {
            deleteSingleLocalEntry(root);
            return;
        }
        // walkFileTree 默认不追踪符号链接，且按后序先删子项再删目录
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                File dirFile = dir.toFile();
                if (!dirFile.canWrite() || !dirFile.canRead()) {
                    dirFile.setReadable(true, true);
                    dirFile.setWritable(true, true);
                    dirFile.setExecutable(true, true);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                deleteSingleLocalEntry(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                if (exc != null) {
                    throw exc;
                }
                deleteSingleLocalEntry(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void deleteSingleLocalEntry(Path path) throws IOException {
        try {
            Files.deleteIfExists(path);
        } catch (IOException firstEx) {
            // 只读文件或父目录无写权限时尝试临时放开属主写权限后重试一次
            File f = path.toFile();
            boolean changed = f.setWritable(true, true);
            Path parent = path.getParent();
            if (parent != null) {
                changed |= parent.toFile().setWritable(true, true);
            }
            if (changed) {
                Files.deleteIfExists(path);
            } else {
                throw firstEx;
            }
        }
    }

    private void copyToClipboard(String text) {
        if (text != null && !text.isEmpty()) {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_COPIED));
        }
    }

    private static String formatSize(long size) {
        if (size <= 0) return "0 B";
        final String[] units = new String[]{"B", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(size) / Math.log10(1024));
        if (digitGroups >= units.length) digitGroups = units.length - 1;
        return String.format("%.1f %s", size / Math.pow(1024, digitGroups), units[digitGroups]);
    }

    private static String formatTime(long millis) {
        if (millis <= 0) return "";
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        return sdf.format(new Date(millis));
    }

    private static String getFileTypeDesc(File f) {
        String name = f.getName().toLowerCase();
        int idx = name.lastIndexOf('.');
        if (idx > 0 && idx < name.length() - 1) {
            return name.substring(idx + 1).toUpperCase() + " 文件";
        }
        return I18nUtils.getString(I18nKeys.SFTP_TYPE_FILE);
    }

    private static String getPermissionString(File f) {
        try {
            Path p = f.toPath();
            Set<PosixFilePermission> perms = Files.getPosixFilePermissions(p);
            return PosixFilePermissions.toString(perms);
        } catch (Throwable ignored) {
            StringBuilder sb = new StringBuilder();
            sb.append(f.canRead() ? "r" : "-");
            sb.append(f.canWrite() ? "w" : "-");
            sb.append(f.canExecute() ? "x" : "-");
            return sb.toString();
        }
    }

    public JTable getFileTable() {
        return fileTable;
    }

    /**
     * 本地文件条目内部模型
     */
    public static class LocalFileItem {
        private File file;
        private String name;
        private boolean directory;
        private boolean upFolder;
        private long size;
        private long modifyTime;
        private String type;
        private String permissions;

        public File getFile() { return file; }
        public void setFile(File file) { this.file = file; }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }

        public boolean isDirectory() { return directory; }
        public void setDirectory(boolean directory) { this.directory = directory; }

        public boolean isUpFolder() { return upFolder; }
        public void setUpFolder(boolean upFolder) { this.upFolder = upFolder; }

        public long getSize() { return size; }
        public void setSize(long size) { this.size = size; }

        public long getModifyTime() { return modifyTime; }
        public void setModifyTime(long modifyTime) { this.modifyTime = modifyTime; }

        public String getType() { return type; }
        public void setType(String type) { this.type = type; }

        public String getPermissions() { return permissions; }
        public void setPermissions(String permissions) { this.permissions = permissions; }
    }
}
