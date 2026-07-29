package com.jgl.fxshell.ui.dialog;

import com.google.gson.reflect.TypeToken;
import com.jgl.fxshell.config.KeyConfig;
import com.jgl.fxshell.config.LocalDataManager;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * SSH 密钥管理对话框 (KeyManagerDialog)
 * 允许用户添加、查看、管理 SSH 私钥文件
 */
public class KeyManagerDialog extends JDialog {
    private static final String KEYS_FILE = "keys.json";
    private static final String KEYS_TEMPLATE = "/json/default_keys.json";

    private final JTable keyTable;
    private final DefaultTableModel tableModel;

    public static void showDialog(Window owner) {
        KeyManagerDialog dialog = new KeyManagerDialog(owner);
        dialog.setVisible(true);
    }

    private KeyManagerDialog(Window owner) {
        super(owner, "SSH 密钥管理器", ModalityType.APPLICATION_MODAL);
        setSize(550, 360);
        setLocationRelativeTo(owner);
        setLayout(new BorderLayout());

        tableModel = new DefaultTableModel(new String[]{"别名", "私钥文件路径"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        keyTable = new JTable(tableModel);
        keyTable.setRowHeight(24);

        JScrollPane scrollPane = new JScrollPane(keyTable);
        add(scrollPane, BorderLayout.CENTER);

        // 按钮栏
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        JButton addBtn = new JButton("添加私钥...");
        addBtn.addActionListener(e -> addKey());

        JButton deleteBtn = new JButton("删除");
        deleteBtn.addActionListener(e -> deleteSelectedKey());

        JButton closeBtn = new JButton("关闭");
        closeBtn.addActionListener(e -> dispose());

        buttonPanel.add(addBtn);
        buttonPanel.add(deleteBtn);
        buttonPanel.add(closeBtn);

        add(buttonPanel, BorderLayout.SOUTH);

        loadKeys();
    }

    private List<KeyConfig> loadKeyConfigs() {
        return LocalDataManager.loadData(KEYS_FILE, KEYS_TEMPLATE, new TypeToken<List<KeyConfig>>() {}, ArrayList::new);
    }

    private void saveKeyConfigs(List<KeyConfig> keys) {
        LocalDataManager.saveData(KEYS_FILE, keys);
    }

    private void loadKeys() {
        tableModel.setRowCount(0);
        List<KeyConfig> keys = loadKeyConfigs();
        for (KeyConfig k : keys) {
            tableModel.addRow(new Object[]{
                k.getName(),
                k.getPath()
            });
        }
    }

    private void addKey() {
        JFileChooser chooser = new JFileChooser(System.getProperty("user.home") + File.separator + ".ssh");
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selectedFile = chooser.getSelectedFile();
            String alias = JOptionPane.showInputDialog(this, "请输入密钥别名：", selectedFile.getName());
            if (alias != null && !alias.trim().isEmpty()) {
                KeyConfig kc = new KeyConfig(alias.trim(), selectedFile.getAbsolutePath());
                List<KeyConfig> keys = loadKeyConfigs();
                keys.add(kc);
                saveKeyConfigs(keys);
                loadKeys();
            }
        }
    }

    private void deleteSelectedKey() {
        int row = keyTable.getSelectedRow();
        if (row >= 0) {
            String alias = (String) tableModel.getValueAt(row, 0);
            int confirm = JOptionPane.showConfirmDialog(this, "确定要删除密钥 [" + alias + "] 吗？", "确认删除", JOptionPane.YES_NO_OPTION);
            if (confirm == JOptionPane.YES_OPTION) {
                List<KeyConfig> keys = loadKeyConfigs();
                keys.removeIf(k -> alias.equals(k.getName()));
                saveKeyConfigs(keys);
                loadKeys();
            }
        } else {
            JOptionPane.showMessageDialog(this, "请选择要删除的密钥！", "提示", JOptionPane.WARNING_MESSAGE);
        }
    }
}
