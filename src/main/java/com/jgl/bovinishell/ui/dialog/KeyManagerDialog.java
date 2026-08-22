package com.jgl.bovinishell.ui.dialog;

import com.google.gson.reflect.TypeToken;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.config.LocalDataManager;
import com.jgl.bovinishell.exception.BaseException;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.ListSelectionEvent;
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
 * SSH 密钥管理对话框 (KeyManagerDialog)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class KeyManagerDialog extends JDialog {
    private static final String KEYS_FILE = "keys.json";
    private static final String KEYS_TEMPLATE = "/json/default_keys.json";
    private static final Color BG_CARD = new Color(0x2b, 0x2d, 0x30);
    private static final Color BG_EDITOR = new Color(0x1e, 0x1f, 0x22);
    private static final Color BORDER_CLR = new Color(0x39, 0x3b, 0x40);
    private static final Color FG_BODY = new Color(0xDF, 0xE1, 0xE5);
    private static final Color FG_MUTED = new Color(0xA9, 0xB7, 0xC6);
    private static final Color ACCENT = new Color(0x35, 0x74, 0xF0);

    private JTable keyTable;
    private DefaultTableModel tableModel;
    private JTextArea publicKeyArea;
    private JTextField searchField;
    private JButton importBtn;
    private JButton generateBtn;
    private JButton copyPubBtn;
    private JButton removeBtn;
    private JButton closeBtn;
    private List<KeyConfig> keyList = new ArrayList<>();

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public KeyManagerDialog() {
        this(null);
    }

    public KeyManagerDialog(Window owner) {
        super(owner, "SSH 密钥管理", ModalityType.APPLICATION_MODAL);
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
        setSize(580, 480);
        setLocationRelativeTo(getOwner());
        getContentPane().setLayout(new BorderLayout());
        getContentPane().setBackground(BG_CARD);

        // 1. 顶部搜索栏
        JPanel topPanel = new JPanel(new BorderLayout(8, 0));
        topPanel.setOpaque(false);
        topPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_CLR),
                new EmptyBorder(12, 16, 10, 16)));

        JLabel lbl = new JLabel("已导入的密钥:");
        lbl.setForeground(FG_BODY);
        lbl.setFont(lbl.getFont().deriveFont(Font.BOLD, 13f));
        topPanel.add(lbl, BorderLayout.WEST);

        searchField = new JTextField(14);
        searchField.putClientProperty("JTextField.placeholderText", "搜索名称...");
        searchField.setBackground(BG_EDITOR);
        searchField.setForeground(FG_BODY);
        searchField.setCaretColor(FG_BODY);
        searchField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_CLR),
                new EmptyBorder(3, 8, 3, 8)));

        JPanel searchWrapper = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        searchWrapper.setOpaque(false);
        searchWrapper.add(searchField);
        topPanel.add(searchWrapper, BorderLayout.EAST);
        getContentPane().add(topPanel, BorderLayout.NORTH);

        // 2. 中间表格与公钥区域
        tableModel = new DefaultTableModel(new String[]{"", "密钥名称", "文件路径"}, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return c == 0;
            }

            @Override
            public Class<?> getColumnClass(int c) {
                return c == 0 ? Boolean.class : String.class;
            }
        };

        keyTable = new JTable(tableModel);
        keyTable.setBackground(BG_CARD);
        keyTable.setForeground(FG_BODY);
        keyTable.setSelectionBackground(ACCENT);
        keyTable.setSelectionForeground(Color.WHITE);
        keyTable.setRowHeight(28);
        keyTable.setShowGrid(false);
        keyTable.setIntercellSpacing(new Dimension(0, 0));
        keyTable.getTableHeader().setBackground(new Color(0x36, 0x38, 0x3c));
        keyTable.getTableHeader().setForeground(FG_BODY);
        keyTable.getTableHeader().setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_CLR));
        keyTable.getColumnModel().getColumn(0).setPreferredWidth(36);
        keyTable.getColumnModel().getColumn(0).setMaxWidth(36);
        keyTable.getColumnModel().getColumn(1).setPreferredWidth(160);

        JScrollPane tableScroll = new JScrollPane(keyTable);
        ScrollBarUtils.applyIdeaScrollBar(tableScroll);
        tableScroll.setBackground(BG_CARD);
        tableScroll.getViewport().setBackground(BG_CARD);
        tableScroll.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_CLR));

        // 公钥展示区
        JPanel pubPanel = new JPanel(new BorderLayout());
        pubPanel.setOpaque(false);
        JLabel pubLbl = new JLabel("公钥 (*.pub):");
        pubLbl.setForeground(FG_MUTED);
        pubLbl.setFont(pubLbl.getFont().deriveFont(12f));
        pubLbl.setBorder(new EmptyBorder(8, 0, 4, 0));
        pubPanel.add(pubLbl, BorderLayout.NORTH);

        publicKeyArea = new JTextArea(4, 0);
        FallbackTextAreaUI.apply(publicKeyArea);
        publicKeyArea.setBackground(BG_EDITOR);
        publicKeyArea.setForeground(FG_MUTED);
        publicKeyArea.setCaretColor(FG_BODY);
        publicKeyArea.setEditable(false);
        publicKeyArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        publicKeyArea.setLineWrap(true);
        publicKeyArea.setWrapStyleWord(true);
        publicKeyArea.setText("选择一个密钥查看公钥...");
        publicKeyArea.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_CLR),
                new EmptyBorder(6, 8, 6, 8)));

        JScrollPane pubScroll = new JScrollPane(publicKeyArea);
        ScrollBarUtils.applyIdeaScrollBar(pubScroll);
        pubScroll.getViewport().setBackground(BG_EDITOR);
        pubPanel.add(pubScroll, BorderLayout.CENTER);

        JPanel centerPanel = new JPanel(new BorderLayout());
        centerPanel.setOpaque(false);
        centerPanel.setBorder(new EmptyBorder(0, 16, 8, 16));
        centerPanel.add(tableScroll, BorderLayout.CENTER);
        centerPanel.add(pubPanel, BorderLayout.SOUTH);
        getContentPane().add(centerPanel, BorderLayout.CENTER);

        // 3. 底部按钮栏
        JPanel leftBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 10));
        leftBtns.setOpaque(false);

        importBtn = new JButton("导入密钥");
        importBtn.setIcon(AppIcons.UPLOAD.get(AppIcons.SIZE_SMALL));
        importBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        importBtn.setFocusable(false);

        generateBtn = new JButton("生成新密钥");
        generateBtn.setIcon(AppIcons.KEY.get(AppIcons.SIZE_SMALL));
        generateBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        generateBtn.setFocusable(false);

        copyPubBtn = new JButton("复制公钥");
        copyPubBtn.setIcon(AppIcons.FILE.get(AppIcons.SIZE_SMALL));
        copyPubBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        copyPubBtn.setFocusable(false);

        removeBtn = new JButton("移除密钥");
        removeBtn.setIcon(AppIcons.MINUS.get(AppIcons.SIZE_SMALL));
        removeBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        removeBtn.setFocusable(false);

        leftBtns.add(importBtn);
        leftBtns.add(generateBtn);
        leftBtns.add(copyPubBtn);
        leftBtns.add(removeBtn);

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        rightBtns.setOpaque(false);

        closeBtn = new JButton("关闭");
        closeBtn.setIcon(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL));
        closeBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        closeBtn.setFocusable(false);
        rightBtns.add(closeBtn);

        JPanel southPanel = new JPanel(new BorderLayout());
        southPanel.setOpaque(false);
        southPanel.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER_CLR));
        southPanel.add(leftBtns, BorderLayout.WEST);
        southPanel.add(rightBtns, BorderLayout.EAST);
        getContentPane().add(southPanel, BorderLayout.SOUTH);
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

    public static void showDialog(Window owner) {
        new KeyManagerDialog(owner).setVisible(true);
    }

    private void updateBtnState(int selectedRow) {
        boolean hasSel = selectedRow >= 0;
        copyPubBtn.setEnabled(hasSel);
        removeBtn.setEnabled(hasSel);
    }

    private void onSelectionChanged(ListSelectionEvent e) {
        if (e.getValueIsAdjusting()) return;
        int row = keyTable.getSelectedRow();
        updateBtnState(row);
        if (row >= 0 && row < keyList.size()) {
            KeyConfig k = keyList.get(row);
            showPublicKeyFor(k);
        } else {
            publicKeyArea.setText("选择一个密钥查看公钥...");
        }
    }

    private void showPublicKeyFor(KeyConfig k) {
        if (k == null || k.getPath() == null) {
            publicKeyArea.setText("(无效路径)");
            return;
        }
        File pub = new File(k.getPath() + ".pub");
        if (!pub.exists()) {
            publicKeyArea.setText("(未找到 .pub 文件: " + pub.getName() + ")");
            return;
        }
        try {
            publicKeyArea.setText(Files.readString(pub.toPath()).trim());
        } catch (IOException e) {
            BaseException ex = new ProgramException(ErrorCode.PROGRAM_CONFIG_LOAD_ERROR, "读取公钥失败", e);
            ExceptionDialog.showDialog(this, ex);
            publicKeyArea.setText("(读取失败: " + e.getMessage() + ")");
        }
    }

    private void loadKeys() {
        keyList = LocalDataManager.loadData(
                KEYS_FILE,
                KEYS_TEMPLATE,
                new TypeToken<List<KeyConfig>>() {
                },
                ArrayList::new
        );
        refreshTable(keyList);
    }

    private void refreshTable(List<KeyConfig> list) {
        tableModel.setRowCount(0);
        for (KeyConfig k : list) {
            tableModel.addRow(new Object[]{false, k.getName(), k.getPath()});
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
        fc.setDialogTitle("选择私钥文件");
        File sshDir = new File(System.getProperty("user.home"), ".ssh");
        if (sshDir.exists()) fc.setCurrentDirectory(sshDir);
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File f = fc.getSelectedFile();
            String name = JOptionPane.showInputDialog(this, "为密钥输入一个标识名称:", f.getName());
            if (name != null && !name.trim().isEmpty()) {
                KeyConfig k = new KeyConfig();
                k.setName(name.trim());
                k.setPath(f.getAbsolutePath());
                keyList.add(k);
                LocalDataManager.saveData(KEYS_FILE, keyList);
                refreshTable(keyList);
            }
        }
    }

    private void generateKey() {
        String name = JOptionPane.showInputDialog(this, "输入新密钥名称:", "id_ed25519");
        if (name == null || name.trim().isEmpty()) return;
        File sshDir = new File(System.getProperty("user.home"), ".ssh");
        File privFile = new File(sshDir, name.trim());
        if (privFile.exists()) {
            JOptionPane.showMessageDialog(this, "文件已存在: " + privFile.getAbsolutePath(), "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            Process p = new ProcessBuilder("ssh-keygen", "-t", "ed25519", "-f", privFile.getAbsolutePath(), "-N", "").start();
            if (p.waitFor() == 0) {
                KeyConfig k = new KeyConfig();
                k.setName(name.trim());
                k.setPath(privFile.getAbsolutePath());
                keyList.add(k);
                LocalDataManager.saveData(KEYS_FILE, keyList);
                refreshTable(keyList);
                JOptionPane.showMessageDialog(this, "密钥生成成功！\n" + privFile.getAbsolutePath(), "成功", JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (Exception e) {
            BaseException ex = new ProgramException(ErrorCode.PROGRAM_CONFIG_SAVE_ERROR, "生成密钥失败", e);
            ExceptionDialog.showDialog(this, ex);
        }
    }

    private void copyPublicKey() {
        String text = publicKeyArea.getText();
        if (text != null && !text.startsWith("(") && !text.startsWith("选择")) {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
            JOptionPane.showMessageDialog(this, "公钥已复制到剪贴板！", "提示", JOptionPane.INFORMATION_MESSAGE);
        }
    }

    private void removeSelectedKey() {
        int row = keyTable.getSelectedRow();
        if (row < 0 || row >= keyList.size()) return;
        KeyConfig k = keyList.get(row);
        int opt = JOptionPane.showConfirmDialog(this, "确定要从列表中移除密钥 [" + k.getName() + "] 吗？\n(不会删除磁盘上的物理文件)", "确认移除", JOptionPane.YES_NO_OPTION);
        if (opt == JOptionPane.YES_OPTION) {
            keyList.remove(row);
            LocalDataManager.saveData(KEYS_FILE, keyList);
            refreshTable(keyList);
            publicKeyArea.setText("选择一个密钥查看公钥...");
            updateBtnState(-1);
        }
    }
}
