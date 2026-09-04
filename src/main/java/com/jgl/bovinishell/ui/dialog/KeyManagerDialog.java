package com.jgl.bovinishell.ui.dialog;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

import com.formdev.flatlaf.FlatClientProperties;
import com.google.gson.reflect.TypeToken;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.KeyRepository;
import com.jgl.bovinishell.exception.BaseException;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.ListSelectionEvent;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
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
 */
public class KeyManagerDialog extends JDialog {

    private static final String KEYS_FILE = "keys.json";
    private static final String KEYS_TEMPLATE = "/json/default_keys.json";
    private static final int DIALOG_WIDTH = 660;
    private static final int DIALOG_HEIGHT = 500;
    private static final int TABLE_ROW_HEIGHT = 32;
    private static final int PUB_SCROLL_HEIGHT = 90;
    private static final String PLACEHOLDER_NO_SELECTION = "Please select a key from the list to view its public key...";
    private static final String PLACEHOLDER_EMPTY_LIST = "No keys imported. Click 'Import Private Key' or 'Generate New Key' below.";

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
        super(owner, I18nUtils.getString(I18nKeys.KEYMANAGER_TITLE), ModalityType.APPLICATION_MODAL);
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
        getContentPane().setLayout(new BorderLayout());

        JPanel mainPanel = new JPanel(new BorderLayout(0, 10));
        mainPanel.setBackground(ThemeUtils.getCardBackgroundColor());
        mainPanel.setBorder(new EmptyBorder(16, 18, 14, 18));

        // 1. 顶部 Header 与 搜索过滤栏
        JPanel topPanel = new JPanel(new BorderLayout(12, 0));
        topPanel.setOpaque(false);

        JPanel titleBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        titleBox.setOpaque(false);

        titleIconLabel = new JLabel(AppIcons.KEY.get(18));
        titleLabel = new JLabel(I18nUtils.getString(I18nKeys.KEYMANAGER_TITLE));
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 15f));

        countBadgeLabel = new JLabel("(0)");
        countBadgeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        countBadgeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        titleBox.add(titleIconLabel);
        titleBox.add(titleLabel);
        titleBox.add(countBadgeLabel);
        topPanel.add(titleBox, BorderLayout.WEST);

        searchField = new JTextField(16);
        searchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, I18nUtils.getString(I18nKeys.KEYMANAGER_SEARCH));
        searchField.putClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON, true);
        searchField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 3,6,3,6;");
        searchField.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        topPanel.add(searchField, BorderLayout.EAST);

        mainPanel.add(topPanel, BorderLayout.NORTH);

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

        keyTable = new JTable(tableModel);
        keyTable.setRowHeight(TABLE_ROW_HEIGHT);
        keyTable.setShowGrid(false);
        keyTable.setIntercellSpacing(new Dimension(0, 0));
        keyTable.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        keyTable.getTableHeader().setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        keyTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        keyTable.getColumnModel().getColumn(0).setPreferredWidth(170);
        keyTable.getColumnModel().getColumn(1).setPreferredWidth(390);

        // 密钥名称列图标渲染器
        keyTable.getColumnModel().getColumn(0).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                label.setIcon(AppIcons.KEY.get(AppIcons.SIZE_SMALL));
                label.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
                label.setBorder(new EmptyBorder(0, 8, 0, 8));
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
                return label;
            }
        });

        tableScrollPane = new JScrollPane(keyTable);
        tableScrollPane.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                new EmptyBorder(0, 0, 0, 0)
        ));
        tableScrollPane.setBackground(ThemeUtils.getCardBackgroundColor());
        tableScrollPane.getViewport().setBackground(ThemeUtils.getCardBackgroundColor());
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

        pubScrollPane = new JScrollPane(publicKeyArea);
        pubScrollPane.setPreferredSize(new Dimension(DIALOG_WIDTH - 60, PUB_SCROLL_HEIGHT));
        pubScrollPane.setOpaque(false);
        pubScrollPane.getViewport().setOpaque(false);
        pubScrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        pubScrollPane.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                new EmptyBorder(2, 2, 2, 2)
        ));
        ScrollBarUtils.applyIdeaScrollBar(pubScrollPane);
        pubPanel.add(pubScrollPane, BorderLayout.CENTER);

        centerPanel.add(pubPanel, BorderLayout.SOUTH);
        mainPanel.add(centerPanel, BorderLayout.CENTER);

        // 3. 底部操作按钮栏
        JPanel bottomBar = new JPanel(new BorderLayout());
        bottomBar.setOpaque(false);
        bottomBar.setBorder(new EmptyBorder(6, 0, 0, 0));

        JPanel leftActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftActions.setOpaque(false);

        importBtn = new JButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_IMPORT), AppIcons.UPLOAD.get(AppIcons.SIZE_SMALL));
        importBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        importBtn.setFocusable(false);

        generateBtn = new JButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_GENERATE), AppIcons.KEY.get(AppIcons.SIZE_SMALL));
        generateBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        generateBtn.setFocusable(false);

        copyPubBtn = new JButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_COPY_PUB), AppIcons.FILE.get(AppIcons.SIZE_SMALL));
        copyPubBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        copyPubBtn.setFocusable(false);

        removeBtn = new JButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_REMOVE), AppIcons.MINUS.get(AppIcons.SIZE_SMALL));
        removeBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        removeBtn.setFocusable(false);

        leftActions.add(importBtn);
        leftActions.add(generateBtn);
        leftActions.add(copyPubBtn);
        leftActions.add(removeBtn);

        JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        rightActions.setOpaque(false);

        closeBtn = new JButton(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_CLOSE));
        closeBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        closeBtn.setPreferredSize(new Dimension(80, 30));
        closeBtn.setFocusable(false);
        rightActions.add(closeBtn);

        bottomBar.add(leftActions, BorderLayout.WEST);
        bottomBar.add(rightActions, BorderLayout.EAST);

        mainPanel.add(bottomBar, BorderLayout.SOUTH);
        getContentPane().add(mainPanel, BorderLayout.CENTER);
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
        importBtn.addActionListener(e -> importKey());
        generateBtn.addActionListener(e -> generateKey());
        copyPubBtn.addActionListener(e -> copyPublicKey());
        removeBtn.addActionListener(e -> removeSelectedKey());
        closeBtn.addActionListener(e -> dispose());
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
        countBadgeLabel.setText("(" + keyList.size() + ")");
        if (!list.isEmpty()) {
            keyTable.setRowSelectionInterval(0, 0);
        } else {
            setPlaceholderText(I18nUtils.getString(I18nKeys.KEYMANAGER_EMPTY_HINT));
            updateBtnState(-1);
        }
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
        try {
            Process p = new ProcessBuilder("ssh-keygen", "-t", "ed25519", "-f", privFile.getAbsolutePath(), "-N", "").start();
            if (p.waitFor() == 0) {
                KeyConfig k = new KeyConfig();
                k.setName(name.trim());
                k.setPath(privFile.getAbsolutePath());
                keyList.add(k);
                keyRepository.saveAll(keyList);
                refreshTable(keyList);
                JOptionPane.showMessageDialog(this, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_GENERATE_SUCCESS) + "\n" + privFile.getAbsolutePath(), I18nUtils.getString(I18nKeys.COMMON_INFO), JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (Exception e) {
            BaseException ex = new ProgramException(ErrorCode.PROGRAM_CONFIG_SAVE_ERROR, "Generate key failed", e);
            ExceptionDialog.showDialog(this, ex);
        }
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
}
