package com.jgl.bovinishell.ui.dialog;

import com.google.gson.reflect.TypeToken;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.config.LocalDataManager;

import javax.swing.*;
import javax.swing.event.ListSelectionEvent;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * SSH 密错管理对话框 - 完全对标截图
 */
public class KeyManagerDialog extends JDialog {
    private static final String KEYS_FILE = "keys.json";
    private static final String KEYS_TEMPLATE = "/json/default_keys.json";

    private static final Color BG_CARD    = new Color(0x2b, 0x2d, 0x30);
    private static final Color BG_EDITOR  = new Color(0x1e, 0x1f, 0x22);
    private static final Color BORDER_CLR = new Color(0x39, 0x3b, 0x40);
    private static final Color FG_BODY    = new Color(0xDF, 0xE1, 0xE5);
    private static final Color FG_MUTED   = new Color(0xA9, 0xB7, 0xC6);
    private static final Color ACCENT     = new Color(0x35, 0x74, 0xF0);

    private final JTable keyTable;
    private final DefaultTableModel tableModel;
    private final JTextArea publicKeyArea;
    private final JTextField searchField;
    private final JButton copyPubBtn;
    private final JButton removeBtn;

    public static void showDialog(Window owner) {
        new KeyManagerDialog(owner).setVisible(true);
    }

    private KeyManagerDialog(Window owner) {
        super(owner, "SSH 密错管理", ModalityType.APPLICATION_MODAL);
        setSize(580, 480);
        setLocationRelativeTo(owner);
        setLayout(new BorderLayout());
        getContentPane().setBackground(BG_CARD);

        // 顶部
        JPanel topPanel = new JPanel(new BorderLayout(8, 0));
        topPanel.setOpaque(false);
        topPanel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_CLR),
            BorderFactory.createEmptyBorder(12, 16, 10, 16)));
        JLabel lbl = new JLabel("已导入的密错:");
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
            BorderFactory.createEmptyBorder(3, 8, 3, 8)));
        searchField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void changedUpdate(javax.swing.event.DocumentEvent e) { filterTable(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e)  { filterTable(); }
            public void insertUpdate(javax.swing.event.DocumentEvent e)  { filterTable(); }
        });
        JPanel sw = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        sw.setOpaque(false); sw.add(searchField);
        topPanel.add(sw, BorderLayout.EAST);
        add(topPanel, BorderLayout.NORTH);

        // 表格
        tableModel = new DefaultTableModel(new String[]{"", "密错名称", "文件路径"}, 0) {
            public boolean isCellEditable(int r, int c) { return c == 0; }
            public Class<?> getColumnClass(int c) { return c == 0 ? Boolean.class : String.class; }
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
        keyTable.getSelectionModel().addListSelectionListener(this::onSelectionChanged);

        JScrollPane tableScroll = new JScrollPane(keyTable);
        tableScroll.setBackground(BG_CARD);
        tableScroll.getViewport().setBackground(BG_CARD);
        tableScroll.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_CLR));

        // 公错展示区
        JPanel pubPanel = new JPanel(new BorderLayout());
        pubPanel.setOpaque(false);
        JLabel pubLbl = new JLabel("公错 (*.pub):");
        pubLbl.setForeground(FG_MUTED);
        pubLbl.setFont(pubLbl.getFont().deriveFont(12f));
        pubLbl.setBorder(BorderFactory.createEmptyBorder(8, 0, 4, 0));
        pubPanel.add(pubLbl, BorderLayout.NORTH);
        publicKeyArea = new JTextArea(4, 0);
        publicKeyArea.setBackground(BG_EDITOR);
        publicKeyArea.setForeground(FG_MUTED);
        publicKeyArea.setCaretColor(FG_BODY);
        publicKeyArea.setEditable(false);
        publicKeyArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        publicKeyArea.setLineWrap(true);
        publicKeyArea.setWrapStyleWord(true);
        publicKeyArea.setText("选择一个密错查看公错...");
        publicKeyArea.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER_CLR),
            BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        JScrollPane pubScroll = new JScrollPane(publicKeyArea);
        pubScroll.setBorder(null);
        pubScroll.getViewport().setBackground(BG_EDITOR);
        pubPanel.add(pubScroll, BorderLayout.CENTER);

        JPanel center = new JPanel(new BorderLayout());
        center.setOpaque(false);
        center.setBorder(BorderFactory.createEmptyBorder(0, 16, 8, 16));
        center.add(tableScroll, BorderLayout.CENTER);
        center.add(pubPanel, BorderLayout.SOUTH);
        add(center, BorderLayout.CENTER);

        // 底部按钮
        JPanel leftBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 10));
        leftBtns.setOpaque(false);
        JButton importBtn   = mkBtn("导入密错");
        JButton generateBtn = mkBtn("生成新密错");
        copyPubBtn = mkBtn("复制公错");
        removeBtn  = mkBtn("移除密错");
        importBtn.addActionListener(e -> importKey());
        generateBtn.addActionListener(e -> generateKey());
        copyPubBtn.addActionListener(e -> copyPublicKey());
        removeBtn.addActionListener(e -> removeSelectedKey());
        leftBtns.add(importBtn); leftBtns.add(generateBtn);
        leftBtns.add(copyPubBtn); leftBtns.add(removeBtn);

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        rightBtns.setOpaque(false);
        JButton closeBtn = mkBtn("关闭");
        closeBtn.addActionListener(e -> dispose());
        rightBtns.add(closeBtn);

        JPanel south = new JPanel(new BorderLayout());
        south.setOpaque(false);
        south.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER_CLR));
        south.add(leftBtns, BorderLayout.WEST);
        south.add(rightBtns, BorderLayout.EAST);
        add(south, BorderLayout.SOUTH);

        updateBtnState(-1);
        loadKeys();
    }

    private JButton mkBtn(String text) {
        JButton b = new JButton(text);
        b.putClientProperty("JButton.buttonType", "toolBarButton");
        b.setFocusable(false);
        return b;
    }

    private void onSelectionChanged(ListSelectionEvent e) {
        if (e.getValueIsAdjusting()) return;
        int row = keyTable.getSelectedRow();
        updateBtnState(row);
        if (row >= 0) showPublicKey((String) tableModel.getValueAt(row, 2));
    }

    private void updateBtnState(int row) {
        boolean has = row >= 0;
        copyPubBtn.setEnabled(has);
        removeBtn.setEnabled(has);
    }

    private void showPublicKey(String keyPath) {
        File pub = new File(keyPath + ".pub");
        if (pub.exists()) {
            try {
                publicKeyArea.setForeground(FG_BODY);
                publicKeyArea.setText(new String(Files.readAllBytes(pub.toPath())));
            } catch (IOException ex) {
                publicKeyArea.setForeground(FG_MUTED);
                publicKeyArea.setText("无法读取公错: " + ex.getMessage());
            }
        } else {
            publicKeyArea.setForeground(FG_MUTED);
            publicKeyArea.setText("未找到公错文件（" + keyPath + ".pub）");
        }
    }

    private void filterTable() {
        String kw = searchField.getText().trim().toLowerCase();
        tableModel.setRowCount(0);
        for (KeyConfig k : loadKeyConfigs()) {
            if (kw.isEmpty() || k.getName().toLowerCase().contains(kw) || k.getPath().toLowerCase().contains(kw))
                tableModel.addRow(new Object[]{Boolean.FALSE, k.getName(), k.getPath()});
        }
    }

    private void loadKeys() {
        tableModel.setRowCount(0);
        for (KeyConfig k : loadKeyConfigs())
            tableModel.addRow(new Object[]{Boolean.FALSE, k.getName(), k.getPath()});
    }

    private List<KeyConfig> loadKeyConfigs() {
        return LocalDataManager.loadData(KEYS_FILE, KEYS_TEMPLATE, new TypeToken<List<KeyConfig>>() {}, ArrayList::new);
    }

    private void saveKeyConfigs(List<KeyConfig> keys) { LocalDataManager.saveData(KEYS_FILE, keys); }

    private void importKey() {
        JFileChooser chooser = new JFileChooser(System.getProperty("user.home") + "/.ssh");
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File f = chooser.getSelectedFile();
            String alias = JOptionPane.showInputDialog(this, "请输入密错别名：", f.getName());
            if (alias != null && !alias.trim().isEmpty()) {
                List<KeyConfig> keys = loadKeyConfigs();
                keys.add(new KeyConfig(alias.trim(), f.getAbsolutePath()));
                saveKeyConfigs(keys); loadKeys();
            }
        }
    }

    private void generateKey() {
        JOptionPane.showMessageDialog(this,
            "\u8bf7\u5728\u7ec8\u7aef\u6267\u884c\uff1a\nssh-keygen -t ed25519 -C \"your_email@example.com\"",
            "\u751f\u6210\u65b0\u5bc6\u9519", JOptionPane.INFORMATION_MESSAGE);
    }

    private void copyPublicKey() {
        int row = keyTable.getSelectedRow();
        if (row < 0) return;
        File pub = new File((String) tableModel.getValueAt(row, 2) + ".pub");
        if (pub.exists()) {
            try {
                String content = new String(Files.readAllBytes(pub.toPath()));
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(content), null);
                JOptionPane.showMessageDialog(this, "公错已复制到剪贴板！", "成功", JOptionPane.INFORMATION_MESSAGE);
            } catch (IOException ex) {
                com.jgl.bovinishell.exception.BaseException bex = new com.jgl.bovinishell.exception.ProgramException(
                    com.jgl.bovinishell.exception.ErrorCode.PROGRAM_FILE_IO_ERROR, "读取失败: " + ex.getMessage(), ex);
                com.jgl.bovinishell.ui.dialog.ExceptionDialog.showDialog(this, bex);
            }
        } else {
            JOptionPane.showMessageDialog(this, "未找到对应公错文件（.pub）", "提示", JOptionPane.WARNING_MESSAGE);
        }
    }

    private void removeSelectedKey() {
        int row = keyTable.getSelectedRow();
        if (row < 0) return;
        String alias = (String) tableModel.getValueAt(row, 1);
        if (JOptionPane.showConfirmDialog(this, "确定要移除密错 [" + alias + "] 吗？", "确认移除",
                JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
            List<KeyConfig> keys = loadKeyConfigs();
            keys.removeIf(k -> alias.equals(k.getName()));
            saveKeyConfigs(keys); loadKeys();
            publicKeyArea.setForeground(FG_MUTED);
            publicKeyArea.setText("选择一个密错查看公错...");
        }
    }
}
