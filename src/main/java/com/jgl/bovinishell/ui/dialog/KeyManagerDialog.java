package com.jgl.bovinishell.ui.dialog;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

import com.formdev.flatlaf.FlatClientProperties;
import com.google.gson.reflect.TypeToken;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.repository.KeyRepository;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.exception.BaseException;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.ListSelectionEvent;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.beans.Beans;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * 现代化 SSH 密钥管理对话框 (KeyManagerDialog)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 * 支持密钥的列表检索、公钥预览、导入现有私钥、一键生成 ed25519 密钥对、复制公钥以及安全移除。
 *
 * @deprecated 弹窗交互模式已被弃用。SSH 密钥管理已全面重构为内嵌至主窗口右侧工作区 (AreaType.SYSTEM_INFO) 的 {@link com.jgl.bovinishell.ui.KeyManagerPanel}，
 *             与系统信息和通知共享侧边栏停靠空间并原生支持区域壁纸渲染。保留此类仅供向后兼容。
 */
@Deprecated
public class KeyManagerDialog extends JDialog {

    private static final String KEYS_FILE = "keys.json";
    private static final String KEYS_TEMPLATE = "/json/keys.json";
    private static final int DIALOG_WIDTH = 660;
    private static final int DIALOG_HEIGHT = 500;
    private static final int TABLE_ROW_HEIGHT = 32;
    private static final int PUB_SCROLL_HEIGHT = 90;
    private static final String PLACEHOLDER_NO_SELECTION = "Please select a key from the list to view its public key...";
    private static final String PLACEHOLDER_EMPTY_LIST = "No keys imported. Click 'Import Private Key' or 'Generate New Key' below.";

    private DialogTitleBarPanel titleBarPanel;
    private JLabel titleIconLabel;
    private JLabel titleLabel;
    private JLabel countBadgeLabel;
    private JTextField searchField;
    private JTable keyTable;
    private DefaultTableModel tableModel;
    private JScrollPane tableScrollPane;
    private JTextArea publicKeyArea;
    private JScrollPane pubScrollPane;
    private JButton importBtn;
    private JButton generateBtn;
    private JButton copyPubBtn;
    private JButton removeBtn;
    private JButton closeBtn;

    private List<KeyConfig> keyList = new ArrayList<>();
    private List<KeyConfig> currentDisplayList = new ArrayList<>();

    private final KeyRepository keyRepository;

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public KeyManagerDialog() {
        this(null);
    }

    public KeyManagerDialog(Window owner) {
        this(owner, AppContext.getService(KeyRepository.class));
    }

    public KeyManagerDialog(Window owner, KeyRepository keyRepository) {
        super(WindowUtils.resolveDialogOwner(owner), I18nUtils.getString(I18nKeys.KEYMANAGER_TITLE), ModalityType.APPLICATION_MODAL);
        this.keyRepository = keyRepository != null ? keyRepository : AppContext.getService(KeyRepository.class);
        initComponents();
        if (!Beans.isDesignTime()) {
            initData();
            initEvents();
        }
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        setSize(DIALOG_WIDTH, DIALOG_HEIGHT);
        setMinimumSize(new Dimension(580, 420));
        setLocationRelativeTo(getOwner());
        WindowUtils.installEscapeCloseOperation(this);
        getContentPane().setLayout(new BorderLayout());

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);

        // 统一顶层窗口样式：macOS 原生全窗口内容与透明标题栏集成，红绿灯 34px 严格垂直居中
        MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        // 顶部标题栏区域（采用统一 DialogTitleBarPanel 规范，保持顶栏纯净无多余角标）
        titleBarPanel = new DialogTitleBarPanel(this, I18nUtils.getString(I18nKeys.KEYMANAGER_TITLE), AppIcons.KEY.get(AppIcons.SIZE_SMALL));
        titleLabel = titleBarPanel.getTitleLabel();
        titleIconLabel = titleBarPanel.getTitleIconLabel();

        searchField = new JTextField(16);
        searchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, I18nUtils.getString(I18nKeys.KEYMANAGER_SEARCH));
        searchField.putClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON, true);
        searchField.putClientProperty(FlatClientProperties.STYLE, "arc: " + ThemeUtils.getCardArc() + "; margin: 2,8,2,8;");
        searchField.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        searchField.setPreferredSize(new Dimension(185, 26));

        titleBarPanel.setTrailingComponent(searchField);
        getContentPane().add(titleBarPanel, BorderLayout.NORTH);

        JPanel mainPanel = new JPanel(new BorderLayout(0, 10));
        mainPanel.setOpaque(false);
        mainPanel.setBorder(new EmptyBorder(14, 20, 10, 20));

        // 2. 中间内容容器：密钥表格 + 公钥预览卡片
        JPanel centerPanel = new JPanel(new BorderLayout(0, 10));
        centerPanel.setOpaque(false);

        tableModel = new DefaultTableModel(new String[]{
                I18nUtils.getString(I18nKeys.KEYMANAGER_COL_NAME),
                I18nUtils.getString(I18nKeys.KEYMANAGER_COL_PATH)
        }, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        keyTable = new JTable(tableModel) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int[] selRows = getSelectedRows();
                    int w = getWidth() - 4;
                    if (w > 0 && selRows != null) {
                        g2.setColor(ThemeUtils.getSelectionBackground());
                        for (int r : selRows) {
                            if (r >= 0 && r < getRowCount()) {
                                Rectangle sr = getCellRect(r, 0, true);
                                g2.fillRoundRect(2, sr.y + 1, w, sr.height - 2, 6, 6);
                            }
                        }
                    }
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        keyTable.setRowHeight(TABLE_ROW_HEIGHT);
        keyTable.setShowGrid(false);
        keyTable.setShowHorizontalLines(true);
        keyTable.setShowVerticalLines(false);
        keyTable.setIntercellSpacing(new Dimension(0, 1));
        Color sepColor = UIManager.getColor("TableHeader.separatorColor") != null
                ? UIManager.getColor("TableHeader.separatorColor")
                : ThemeUtils.getHeaderSeparatorColor();
        keyTable.setGridColor(sepColor);
        keyTable.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        keyTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        keyTable.getColumnModel().getColumn(0).setPreferredWidth(170);
        keyTable.getColumnModel().getColumn(1).setPreferredWidth(390);

        // 表头渲染：纯净透明且带有列间垂直分割线与水平底线（参考可视化运维 Playbook 风格）
        JTableHeader tableHeader = keyTable.getTableHeader();
        tableHeader.setOpaque(false);
        tableHeader.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        tableHeader.setReorderingAllowed(false);
        tableHeader.setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int col) {
                JLabel l = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
                l.setOpaque(false);
                l.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
                l.setForeground(UIManager.getColor("Label.disabledForeground"));
                boolean isLast = col >= table.getColumnCount() - 1;
                Color colSepColor = UIManager.getColor("TableHeader.separatorColor") != null
                        ? UIManager.getColor("TableHeader.separatorColor")
                        : ThemeUtils.getHeaderSeparatorColor();
                l.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, isLast ? 0 : 1, colSepColor),
                        new EmptyBorder(4, 8, 4, 8)
                ));
                return l;
            }
        });

        // 密钥名称列图标渲染器
        keyTable.getColumnModel().getColumn(0).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                label.setIcon(AppIcons.KEY.get(AppIcons.SIZE_SMALL));
                label.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
                label.setBorder(new EmptyBorder(0, 8, 0, 8));
                label.setOpaque(false);
                if (isSelected) {
                    label.setForeground(ThemeUtils.getSelectionForeground());
                } else {
                    label.setForeground(UIManager.getColor("Label.foreground"));
                }
                return label;
            }
        });

        // 私钥文件路径列渲染器
        keyTable.getColumnModel().getColumn(1).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                label.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
                label.setBorder(new EmptyBorder(0, 8, 0, 8));
                String fullPath = value != null ? value.toString() : "";
                label.setToolTipText(fullPath);
                label.setOpaque(false);
                if (isSelected) {
                    label.setForeground(ThemeUtils.getSelectionForeground());
                } else {
                    label.setForeground(UIManager.getColor("Label.disabledForeground"));
                }
                return label;
            }
        });

        keyTable.setOpaque(false);
        keyTable.setFillsViewportHeight(true);
        tableScrollPane = new JScrollPane(keyTable) {
            @Override
            public void setColumnHeaderView(Component view) {
                super.setColumnHeaderView(view);
                if (getColumnHeader() != null) {
                    getColumnHeader().setOpaque(false);
                }
            }

            @Override
            protected void paintComponent(Graphics g) {
                if (AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper()) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        g2.setColor(ThemeUtils.isDark() ? new Color(18, 20, 24, 140) : new Color(255, 255, 255, 140));
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                    } finally {
                        g2.dispose();
                    }
                }
                super.paintComponent(g);
            }
        };
        tableScrollPane.setOpaque(false);
        tableScrollPane.getViewport().setOpaque(false);
        tableScrollPane.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        tableScrollPane.setColumnHeaderView(keyTable.getTableHeader());
        if (tableScrollPane.getColumnHeader() != null) {
            tableScrollPane.getColumnHeader().setOpaque(false);
        }
        tableScrollPane.setBorder(BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true));
        ScrollBarUtils.applyIdeaScrollBar(tableScrollPane);
        centerPanel.add(tableScrollPane, BorderLayout.CENTER);

        // 下方公钥内容预览区
        JPanel pubPanel = new JPanel(new BorderLayout(0, 6));
        pubPanel.setOpaque(false);
        pubPanel.add(new TitledSeparator(I18nUtils.getString(I18nKeys.KEYMANAGER_LIST_PUBLIC_KEY)), BorderLayout.NORTH);

        publicKeyArea = new JTextArea();
        FallbackTextAreaUI.apply(publicKeyArea);
        setPlaceholderText(I18nUtils.getString(I18nKeys.KEYMANAGER_EMPTY_HINT));
        publicKeyArea.setEditable(false);
        publicKeyArea.setLineWrap(true);
        publicKeyArea.setWrapStyleWord(true);
        publicKeyArea.setOpaque(false);
        publicKeyArea.setMargin(new Insets(8, 10, 8, 10));

        pubScrollPane = new JScrollPane(publicKeyArea) {
            @Override
            protected void paintComponent(Graphics g) {
                if (AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper()) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        g2.setColor(ThemeUtils.isDark() ? new Color(18, 20, 24, 140) : new Color(255, 255, 255, 140));
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                    } finally {
                        g2.dispose();
                    }
                }
                super.paintComponent(g);
            }
        };
        pubScrollPane.setOpaque(false);
        pubScrollPane.getViewport().setOpaque(false);
        pubScrollPane.setPreferredSize(new Dimension(DIALOG_WIDTH - 60, PUB_SCROLL_HEIGHT));
        pubScrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        pubScrollPane.setBorder(BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true));
        ScrollBarUtils.applyIdeaScrollBar(pubScrollPane);
        pubPanel.add(pubScrollPane, BorderLayout.CENTER);

        centerPanel.add(pubPanel, BorderLayout.SOUTH);
        mainPanel.add(centerPanel, BorderLayout.CENTER);

        // 3. 底部操作按钮栏 (对齐 Settings 按钮规范与全宽分割线)
        JPanel bottomBar = new JPanel(new BorderLayout());
        bottomBar.setOpaque(false);
        bottomBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(10, 20, 10, 20)
        ));

        JPanel leftActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftActions.setOpaque(false);

        importBtn = new JButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_IMPORT), AppIcons.UPLOAD.get(AppIcons.SIZE_SMALL));
        importBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        importBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        importBtn.setFocusable(false);
        importBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        generateBtn = new JButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_GENERATE), AppIcons.KEY.get(AppIcons.SIZE_SMALL));
        generateBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        generateBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        generateBtn.setFocusable(false);
        generateBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        copyPubBtn = new JButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_COPY_PUB), AppIcons.FILE.get(AppIcons.SIZE_SMALL));
        copyPubBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        copyPubBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        copyPubBtn.setFocusable(false);
        copyPubBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        removeBtn = new JButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_REMOVE), AppIcons.MINUS.get(AppIcons.SIZE_SMALL));
        removeBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        removeBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        removeBtn.setFocusable(false);
        removeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        leftActions.add(importBtn);
        leftActions.add(generateBtn);
        leftActions.add(copyPubBtn);
        leftActions.add(removeBtn);

        JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 14, 0));
        rightActions.setOpaque(false);

        countBadgeLabel = new JLabel();
        countBadgeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        countBadgeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        rightActions.add(countBadgeLabel);

        closeBtn = new JButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_CLOSE));
        closeBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        closeBtn.setFocusable(false);
        closeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        rightActions.add(closeBtn);

        bottomBar.add(leftActions, BorderLayout.WEST);
        bottomBar.add(rightActions, BorderLayout.EAST);

        getContentPane().add(mainPanel, BorderLayout.CENTER);
        getContentPane().add(bottomBar, BorderLayout.SOUTH);
        DialogWallpaperSupport.install(this);
    }

    /**
     * 运行时数据加载
     */
    private void initData() {
        updateBtnState(-1);
        loadKeys();
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                filterTable();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                filterTable();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                filterTable();
            }
        });

        keyTable.getSelectionModel().addListSelectionListener(this::onSelectionChanged);

        // 双击列表项弹出可视化编辑弹窗；点击空白处取消选中
        keyTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int row = keyTable.rowAtPoint(e.getPoint());
                if (row < 0) {
                    keyTable.clearSelection();
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int row = keyTable.rowAtPoint(e.getPoint());
                if (row < 0) {
                    keyTable.clearSelection();
                    return;
                }
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    int col = keyTable.columnAtPoint(e.getPoint());
                    if (row < currentDisplayList.size()) {
                        openKeyEditDialog(row, col);
                    }
                }
            }
        });

        // 点击滚动容器空白处取消选中
        tableScrollPane.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                keyTable.clearSelection();
            }
        });
        tableScrollPane.getViewport().addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int row = keyTable.rowAtPoint(e.getPoint());
                if (row < 0) {
                    keyTable.clearSelection();
                }
            }
        });

        // 支持键盘 Esc 键取消选中
        keyTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "clearTableSelection");
        keyTable.getActionMap().put("clearTableSelection", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                keyTable.clearSelection();
            }
        });

        // 支持键盘 Enter 键快速打开选中密钥编辑弹窗
        keyTable.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "editSelectedKey");
        keyTable.getActionMap().put("editSelectedKey", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                int row = keyTable.getSelectedRow();
                if (row >= 0 && row < currentDisplayList.size()) {
                    int col = keyTable.getSelectedColumn();
                    openKeyEditDialog(row, col >= 0 ? col : 0);
                }
            }
        });

        importBtn.addActionListener(e -> importKey());
        generateBtn.addActionListener(e -> generateKey());
        copyPubBtn.addActionListener(e -> copyPublicKey());
        removeBtn.addActionListener(e -> removeSelectedKey());
        closeBtn.addActionListener(e -> dispose());
    }

    private void openKeyEditDialog(int row, int col) {
        if (row < 0 || row >= currentDisplayList.size()) {
            return;
        }
        KeyConfig key = currentDisplayList.get(row);
        boolean modified = KeyEditDialog.showDialog(
                this,
                key,
                row + 1,
                currentDisplayList.size(),
                col
        );
        if (modified) {
            if (keyRepository != null) {
                keyRepository.saveAll(keyList);
            }
            refreshTable(keyList);
            selectKeyByPath(key.getPath());
            showPublicKeyFor(key);
        }
    }

    private void selectKeyByPath(String path) {
        if (path == null) return;
        for (int i = 0; i < currentDisplayList.size(); i++) {
            if (path.equals(currentDisplayList.get(i).getPath())) {
                keyTable.setRowSelectionInterval(i, i);
                Rectangle rect = keyTable.getCellRect(i, 0, true);
                keyTable.scrollRectToVisible(rect);
                break;
            }
        }
    }

    /**
     * 显示对话框静态便捷方法
     */
    public static void showDialog(Window owner) {
        new KeyManagerDialog(owner).setVisible(true);
    }

    private void updateBtnState(int selectedRow) {
        boolean hasSel = selectedRow >= 0;
        copyPubBtn.setEnabled(hasSel);
        removeBtn.setEnabled(hasSel);
    }

    private void setPlaceholderText(String text) {
        if (publicKeyArea != null) {
            publicKeyArea.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
            publicKeyArea.setForeground(UIManager.getColor("Label.disabledForeground"));
            publicKeyArea.setText(text);
        }
    }

    private void setPublicKeyText(String text) {
        if (publicKeyArea != null) {
            publicKeyArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
            publicKeyArea.setForeground(UIManager.getColor("TextField.foreground"));
            publicKeyArea.setText(text);
            publicKeyArea.setCaretPosition(0);
        }
    }

    private void onSelectionChanged(ListSelectionEvent e) {
        if (e.getValueIsAdjusting()) return;
        int row = keyTable.getSelectedRow();
        updateBtnState(row);
        if (row >= 0 && row < currentDisplayList.size()) {
            KeyConfig k = currentDisplayList.get(row);
            showPublicKeyFor(k);
        } else {
            setPlaceholderText(I18nUtils.getString(I18nKeys.KEYMANAGER_EMPTY_HINT));
        }
    }

    private void showPublicKeyFor(KeyConfig k) {
        if (k == null || k.getPath() == null) {
            setPlaceholderText("(Invalid path)");
            return;
        }
        File pub = new File(k.getPath() + ".pub");
        if (!pub.exists()) {
            setPlaceholderText("(Not found: " + pub.getName() + ")\n" + k.getPath());
            return;
        }
        try {
            setPublicKeyText(Files.readString(pub.toPath()).trim());
        } catch (IOException e) {
            BaseException ex = new ProgramException(ErrorCode.PROGRAM_CONFIG_LOAD_ERROR, "Failed to read public key", e);
            ExceptionDialog.showDialog(this, ex);
            setPlaceholderText("(Error reading pub key: " + e.getMessage() + ")");
        }
    }

    private void loadKeys() {
        keyList = new ArrayList<>(keyRepository.findAll());
        refreshTable(keyList);
    }

    private void refreshTable(List<KeyConfig> list) {
        this.currentDisplayList = list;
        tableModel.setRowCount(0);
        for (KeyConfig k : list) {
            tableModel.addRow(new Object[]{k.getName(), k.getPath()});
        }
        int total = (keyList != null) ? keyList.size() : list.size();
        countBadgeLabel.setText(I18nUtils.getString(I18nKeys.KEYMANAGER_COUNT, total));
        keyTable.clearSelection();
        setPlaceholderText(I18nUtils.getString(I18nKeys.KEYMANAGER_EMPTY_HINT));
        updateBtnState(-1);
    }

    private void filterTable() {
        String q = searchField.getText().trim().toLowerCase();
        if (q.isEmpty()) {
            refreshTable(keyList);
            return;
        }
        List<KeyConfig> filtered = new ArrayList<>();
        for (KeyConfig k : keyList) {
            if ((k.getName() != null && k.getName().toLowerCase().contains(q))
                    || (k.getPath() != null && k.getPath().toLowerCase().contains(q))) {
                filtered.add(k);
            }
        }
        refreshTable(filtered);
    }

    private void importKey() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle(I18nUtils.getString(I18nKeys.KEYMANAGER_CHOOSER_TITLE));
        File sshDir = new File(System.getProperty("user.home"), ".ssh");
        if (sshDir.exists()) fc.setCurrentDirectory(sshDir);
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File f = fc.getSelectedFile();
            String name = JOptionPane.showInputDialog(this, I18nUtils.getString(I18nKeys.KEYMANAGER_PROMPT_ALIAS), f.getName());
            if (name != null && !name.trim().isEmpty()) {
                KeyConfig k = new KeyConfig();
                k.setName(name.trim());
                k.setPath(f.getAbsolutePath());
                keyList.add(k);
                keyRepository.saveAll(keyList);
                refreshTable(keyList);
            }
        }
    }

    private void generateKey() {
        String name = JOptionPane.showInputDialog(this, I18nUtils.getString(I18nKeys.KEYMANAGER_PROMPT_NEW_KEY_NAME), "id_ed25519");
        if (name == null || name.trim().isEmpty()) return;
        File sshDir = new File(System.getProperty("user.home"), ".ssh");
        File privFile = new File(sshDir, name.trim());
        if (privFile.exists()) {
            JOptionPane.showMessageDialog(this, "Key already exists: " + privFile.getAbsolutePath(), I18nUtils.getString(I18nKeys.COMMON_INFO), JOptionPane.WARNING_MESSAGE);
            return;
        }
        AppExecutors.virtualExecutor().execute(() -> {
            try {
                Process p = new ProcessBuilder("ssh-keygen", "-t", "ed25519", "-f", privFile.getAbsolutePath(), "-N", "").start();
                int exitCode = p.waitFor();
                if (exitCode == 0) {
                    KeyConfig k = new KeyConfig();
                    k.setName(name.trim());
                    k.setPath(privFile.getAbsolutePath());
                    SwingUtilities.invokeLater(() -> {
                        keyList.add(k);
                        keyRepository.saveAll(keyList);
                        refreshTable(keyList);
                        JOptionPane.showMessageDialog(KeyManagerDialog.this,
                                I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_GENERATE_SUCCESS) + "\n" + privFile.getAbsolutePath(),
                                I18nUtils.getString(I18nKeys.COMMON_INFO), JOptionPane.INFORMATION_MESSAGE);
                    });
                } else {
                    SwingUtilities.invokeLater(() -> {
                        JOptionPane.showMessageDialog(KeyManagerDialog.this,
                                "ssh-keygen exit code: " + exitCode, "Error", JOptionPane.ERROR_MESSAGE);
                    });
                }
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> {
                    BaseException ex = new ProgramException(ErrorCode.PROGRAM_CONFIG_SAVE_ERROR, "Generate key failed", e);
                    ExceptionDialog.showDialog(KeyManagerDialog.this, ex);
                });
            }
        });
    }

    private void copyPublicKey() {
        String text = publicKeyArea.getText();
        if (text != null && !text.startsWith("(") && !text.startsWith("Please") && !text.isBlank()) {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
            JOptionPane.showMessageDialog(this, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_COPIED), I18nUtils.getString(I18nKeys.COMMON_INFO), JOptionPane.INFORMATION_MESSAGE);
        }
    }

    private void removeSelectedKey() {
        int row = keyTable.getSelectedRow();
        if (row < 0 || row >= currentDisplayList.size()) return;
        KeyConfig k = currentDisplayList.get(row);
        int opt = JOptionPane.showConfirmDialog(this, I18nUtils.getString(I18nKeys.KEYMANAGER_CONFIRM_REMOVE, k.getName()), I18nUtils.getString(I18nKeys.COMMON_CONFIRM_DELETE), JOptionPane.YES_NO_OPTION);
        if (opt == JOptionPane.YES_OPTION) {
            keyList.remove(k);
            keyRepository.saveAll(keyList);
            filterTable();
        }
    }

    // ==================== UI Component Getters (供测试与外部访问) ====================

    public JPanel getTitleBarPanel() {
        return titleBarPanel;
    }

    public JLabel getTitleIconLabel() {
        return titleIconLabel;
    }

    public JLabel getTitleLabel() {
        return titleLabel;
    }

    public JLabel getCountBadgeLabel() {
        return countBadgeLabel;
    }

    public JTextField getSearchField() {
        return searchField;
    }

    public JTable getKeyTable() {
        return keyTable;
    }

    public JTextArea getPublicKeyArea() {
        return publicKeyArea;
    }

    public JButton getImportBtn() {
        return importBtn;
    }

    public JButton getGenerateBtn() {
        return generateBtn;
    }

    public JButton getCopyPubBtn() {
        return copyPubBtn;
    }

    public JButton getRemoveBtn() {
        return removeBtn;
    }

    public JButton getCloseBtn() {
        return closeBtn;
    }
}

