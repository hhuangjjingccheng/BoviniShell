package com.jgl.bovinishell.ui.transfer;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.transfer.TransferTask;
import com.jgl.bovinishell.ui.dialog.DialogTitleBarPanel;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.utils.FileUtils;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.PopupMenuUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 文件夹传输内容详情对话框 (FolderTransferDetailDialog)
 * <p>
 * 专门用于查看上传或下载的文件夹内包含的具体子文件夹与文件清单、层级路径、文件大小与传输结果。
 * 遵循 IntelliJ IDEA New UI 现代对话框质感规范。
 */
public class FolderTransferDetailDialog extends JDialog {
    private static final int DIALOG_WIDTH = 680;
    private static final int DIALOG_HEIGHT = 460;

    private final TransferTask task;
    private JTextField searchField;
    private JTable contentTable;
    private DefaultTableModel tableModel;
    private TableRowSorter<DefaultTableModel> sorter;
    private JLabel summaryCountLabel;

    public static void showDialog(Window owner, TransferTask task) {
        FolderTransferDetailDialog dialog = new FolderTransferDetailDialog(owner, task);
        dialog.setVisible(true);
    }

    public FolderTransferDetailDialog(Window owner, TransferTask task) {
        super(WindowUtils.resolveDialogOwner(owner), "文件夹传输详情 - " + task.getFileName(), ModalityType.MODELESS);
        this.task = task;
        task.ensureSubItemsDiscovered();
        initComponents();
        loadData();
    }

    private void initComponents() {
        setSize(DIALOG_WIDTH, DIALOG_HEIGHT);
        setMinimumSize(new Dimension(520, 360));
        setLocationRelativeTo(getOwner());
        getContentPane().setLayout(new BorderLayout());

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);

        // 统一顶层窗口样式：macOS 原生全窗口内容与透明标题栏集成，红绿灯 34px 严格垂直居中
        MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        JPanel northWrapper = new JPanel(new BorderLayout());
        northWrapper.setOpaque(false);

        // 顶部统一标题栏 (DialogTitleBarPanel)
        DialogTitleBarPanel titleBarPanel = new DialogTitleBarPanel(this, task.getFileName(),
                AppIcons.FOLDER.get(AppIcons.SIZE_SMALL, ThemeUtils.getInfoColor()));
        summaryCountLabel = titleBarPanel.getBadgeLabel();
        summaryCountLabel.setText(I18nUtils.getString(I18nKeys.TRANSFER_UI_LOADING));
        summaryCountLabel.setVisible(true);
        northWrapper.add(titleBarPanel, BorderLayout.NORTH);

        // 次级信息与搜索过滤栏 (移除了原 32px 避让 padding)
        JPanel topPanel = new JPanel(new BorderLayout(8, 6));
        topPanel.setOpaque(false);
        topPanel.setBorder(new EmptyBorder(8, 16, 10, 16));

        JLabel pathHintLabel = new JLabel((task.getType() == TransferTask.Type.UPLOAD
                ? I18nUtils.getString(I18nKeys.TRANSFER_UI_SOURCE_PATH)
                : I18nUtils.getString(I18nKeys.TRANSFER_UI_SAVE_PATH))
                + task.getLocalPath() + "  →  " + task.getRemotePath());
        pathHintLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        pathHintLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        topPanel.add(pathHintLabel, BorderLayout.NORTH);

        // 搜索过滤栏
        JPanel searchBar = new JPanel(new BorderLayout());
        searchBar.setOpaque(false);
        searchField = new JTextField();
        searchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "搜索子文件夹或文件名称...");
        searchField.putClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON, true);
        searchField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 3,6,3,6;");
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) { filter(); }
            @Override
            public void removeUpdate(DocumentEvent e) { filter(); }
            @Override
            public void changedUpdate(DocumentEvent e) { filter(); }
        });
        searchBar.add(searchField, BorderLayout.CENTER);
        topPanel.add(searchBar, BorderLayout.SOUTH);

        northWrapper.add(topPanel, BorderLayout.CENTER);
        getContentPane().add(northWrapper, BorderLayout.NORTH);

        // 2. 中间表格
        String[] columnNames = {"文件/目录名称", "相对路径", "类型", "大小", "状态"};
        tableModel = new DefaultTableModel(columnNames, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        contentTable = new JTable(tableModel);
        contentTable.setOpaque(false);
        contentTable.setRowHeight(28);
        contentTable.setShowHorizontalLines(true);
        contentTable.setShowVerticalLines(false);
        contentTable.setGridColor(ThemeUtils.getHeaderSeparatorColor());
        contentTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        contentTable.getTableHeader().setReorderingAllowed(false);
        contentTable.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));

        sorter = new TableRowSorter<>(tableModel);
        contentTable.setRowSorter(sorter);

        contentTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                    showTableContextMenu(e);
                } else if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2) {
                    openSelectedSubItem();
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                    showTableContextMenu(e);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    showTableContextMenu(e);
                }
            }
        });

        // 自定义单元格渲染器（壁纸开启时未选中行保持透明，透出底层壁纸）
        DefaultTableCellRenderer defaultColRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setBorder(new EmptyBorder(0, 8, 0, 8));
                setOpaque(isSelected);
                return this;
            }
        };
        contentTable.getColumnModel().getColumn(1).setCellRenderer(defaultColRenderer);
        contentTable.getColumnModel().getColumn(2).setCellRenderer(defaultColRenderer);

        contentTable.getColumnModel().getColumn(0).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setBorder(new EmptyBorder(0, 8, 0, 8));
                setOpaque(isSelected);
                int modelRow = table.convertRowIndexToModel(row);
                String type = (String) tableModel.getValueAt(modelRow, 2);
                if ("目录".equals(type)) {
                    setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_TINY, ThemeUtils.getInfoColor()));
                } else {
                    setIcon(AppIcons.FILE.get(AppIcons.SIZE_TINY, UIManager.getColor("Label.disabledForeground")));
                }
                return this;
            }
        });

        DefaultTableCellRenderer rightRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setHorizontalAlignment(SwingConstants.RIGHT);
                setBorder(new EmptyBorder(0, 4, 0, 8));
                setOpaque(isSelected);
                return this;
            }
        };
        contentTable.getColumnModel().getColumn(3).setCellRenderer(rightRenderer);

        contentTable.getColumnModel().getColumn(4).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setBorder(new EmptyBorder(0, 6, 0, 8));
                setOpaque(isSelected);
                String text = value != null ? value.toString() : "";
                if (text.contains("已完成")) {
                    setForeground(ThemeUtils.getSuccessColor());
                } else if (text.contains("失败")) {
                    setForeground(ThemeUtils.getDangerColor());
                } else if (text.contains("传输中")) {
                    setForeground(ThemeUtils.getInfoColor());
                } else {
                    setForeground(UIManager.getColor("Label.disabledForeground"));
                }
                return this;
            }
        });

        // 调整列宽
        contentTable.getColumnModel().getColumn(0).setPreferredWidth(180);
        contentTable.getColumnModel().getColumn(1).setPreferredWidth(220);
        contentTable.getColumnModel().getColumn(2).setPreferredWidth(60);
        contentTable.getColumnModel().getColumn(3).setPreferredWidth(80);
        contentTable.getColumnModel().getColumn(4).setPreferredWidth(90);

        JScrollPane scrollPane = new JScrollPane(contentTable);
        scrollPane.setBorder(BorderFactory.createMatteBorder(1, 0, 1, 0, ThemeUtils.getHeaderSeparatorColor()));
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);
        getContentPane().add(scrollPane, BorderLayout.CENTER);

        // 3. 底部操作栏
        JPanel bottomPanel = new JPanel(new BorderLayout(8, 0));
        bottomPanel.setOpaque(false);
        bottomPanel.setBorder(new EmptyBorder(10, 16, 12, 16));

        JButton openLocalBtn = new JButton(I18nUtils.getString(I18nKeys.TRANSFER_UI_BTN_OPEN_IN_OS));
        openLocalBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        openLocalBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6;");
        openLocalBtn.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_TINY));
        openLocalBtn.setFocusable(false);
        openLocalBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        openLocalBtn.addActionListener(e -> openLocalFolder());
        bottomPanel.add(openLocalBtn, BorderLayout.WEST);

        JButton closeBtn = new JButton(I18nUtils.getString(I18nKeys.ABOUT_CLOSE));
        closeBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6;");
        closeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        closeBtn.addActionListener(e -> dispose());
        bottomPanel.add(closeBtn, BorderLayout.EAST);

        getContentPane().add(bottomPanel, BorderLayout.SOUTH);

        // ESC 关闭
        getRootPane().registerKeyboardAction(
                e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );
        DialogWallpaperSupport.install(this);
    }

    private void loadData() {
        tableModel.setRowCount(0);
        List<TransferTask.TransferSubItem> items = task.getSubItems();
        int dirCount = 0;
        int fileCount = 0;
        int completedCount = 0;

        for (TransferTask.TransferSubItem item : items) {
            String statusStr;
            if (item.isCompleted() || task.getStatus() == TransferTask.Status.COMPLETED) {
                statusStr = "✓ 已完成";
                completedCount++;
            } else if (item.isFailed()) {
                statusStr = "✕ 失败";
            } else if (task.getStatus() == TransferTask.Status.RUNNING) {
                statusStr = "⏳ 传输中";
            } else {
                statusStr = "等待中";
            }

            if (item.isDirectory()) {
                dirCount++;
            } else {
                fileCount++;
            }

            tableModel.addRow(new Object[]{
                    item.getName(),
                    item.getRelativePath(),
                    item.isDirectory() ? "目录" : "文件",
                    item.getFormattedSize(),
                    statusStr
            });
        }

        summaryCountLabel.setText(I18nUtils.getString(I18nKeys.TRANSFER_UI_SUMMARY_COUNTS, fileCount, dirCount, completedCount));
    }

    private void filter() {
        String query = searchField.getText().trim();
        if (query.isEmpty()) {
            sorter.setRowFilter(null);
        } else {
            sorter.setRowFilter(RowFilter.regexFilter("(?i)" + Pattern.quote(query)));
        }
    }

    private void openLocalFolder() {
        String path = task.getLocalPath();
        if (path == null || path.isEmpty()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.TRANSFER_UI_TOAST_PATH_MISSING));
            return;
        }
        File f = new File(path);
        if (!f.exists()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.TRANSFER_UI_TOAST_DIR_NOT_CREATED, f.getName()));
            return;
        }
        FileUtils.openFileOrDirectory(this, f);
    }

    private void openSelectedSubItem() {
        int row = contentTable.getSelectedRow();
        if (row < 0) return;
        int modelRow = contentTable.convertRowIndexToModel(row);
        List<TransferTask.TransferSubItem> items = task.getSubItems();
        if (modelRow >= 0 && modelRow < items.size()) {
            TransferTask.TransferSubItem item = items.get(modelRow);
            File base = new File(task.getLocalPath());
            File target = new File(base, item.getRelativePath());
            FileUtils.openFileOrDirectory(this, target);
        }
    }

    private void showTableContextMenu(MouseEvent e) {
        int row = contentTable.rowAtPoint(e.getPoint());
        if (row >= 0 && row < contentTable.getRowCount()) {
            if (!contentTable.isRowSelected(row)) {
                contentTable.setRowSelectionInterval(row, row);
            }
            int modelRow = contentTable.convertRowIndexToModel(row);
            List<TransferTask.TransferSubItem> items = task.getSubItems();
            if (modelRow >= 0 && modelRow < items.size()) {
                TransferTask.TransferSubItem item = items.get(modelRow);
                File base = new File(task.getLocalPath());
                File target = new File(base, item.getRelativePath());

                JPopupMenu menu = new JPopupMenu();
                String openText = item.isDirectory() ? "打开文件夹" : "打开文件";
                menu.add(PopupMenuUtils.createMenuItem(openText, AppIcons.FILE, evt -> FileUtils.openFileOrDirectory(this, target)));
                String revealText = MacWindowUtils.isMac() ? "在访达中显示" : "在资源管理器中显示";
                menu.add(PopupMenuUtils.createMenuItem(revealText, AppIcons.FOLDER, evt -> FileUtils.revealInFileManager(this, target)));
                menu.addSeparator();
                menu.add(PopupMenuUtils.createMenuItem("复制本地路径", AppIcons.CASE, evt -> {
                    StringSelection sel = new StringSelection(target.getAbsolutePath());
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, sel);
                    ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.TRANSFER_UI_TOAST_PATH_COPIED));
                }));
                menu.show(contentTable, e.getX(), e.getY());
            }
        }
    }
}
