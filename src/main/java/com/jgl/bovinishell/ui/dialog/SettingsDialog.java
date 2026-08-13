package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;

import javax.swing.*;
import java.awt.*;

/**
 * 设置对话框 (SettingsDialog)
 * 提供主题外观 (FlatDarkLaf / FlatLightLaf) 与语言切换
 */
public class SettingsDialog extends JDialog {
    private final JComboBox<String> themeComboBox;
    private final JComboBox<String> langComboBox;
    private final Window ownerWindow;

    public static void showDialog(Window owner) {
        SettingsDialog dialog = new SettingsDialog(owner);
        dialog.setVisible(true);
    }

    private SettingsDialog(Window owner) {
        super(owner, "系统设置", ModalityType.APPLICATION_MODAL);
        this.ownerWindow = owner;
        setSize(420, 260);
        setLocationRelativeTo(owner);
        setLayout(new BorderLayout());

        JPanel formPanel = new JPanel(new GridBagLayout());
        formPanel.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 8, 8, 8);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        int row = 0;

        // 外观主题
        gbc.gridx = 0; gbc.gridy = row; gbc.weightx = 0;
        formPanel.add(new JLabel("外观主题:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        themeComboBox = new JComboBox<>(new String[]{"Dark (暗色模式)", "Light (明亮模式)"});
        formPanel.add(themeComboBox, gbc);
        row++;

        // 显示语言
        gbc.gridx = 0; gbc.gridy = row; gbc.weightx = 0;
        formPanel.add(new JLabel("显示语言:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        langComboBox = new JComboBox<>(new String[]{"简体中文", "English"});
        formPanel.add(langComboBox, gbc);
        row++;

        add(formPanel, BorderLayout.CENTER);

        // 加载当前设置
        AppConfig config = AppConfigManager.loadConfig();
        if (AppConstants.THEME_DARK.equalsIgnoreCase(config.getTheme())) {
            themeComboBox.setSelectedIndex(0);
        } else {
            themeComboBox.setSelectedIndex(1);
        }

        if (AppConstants.LANG_EN_US.equalsIgnoreCase(config.getLanguage())) {
            langComboBox.setSelectedIndex(1);
        } else {
            langComboBox.setSelectedIndex(0);
        }

        // 按钮栏
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 10));
        JButton cancelBtn = new JButton("取消");
        cancelBtn.addActionListener(e -> dispose());

        JButton applyBtn = new JButton("保存并应用");
        applyBtn.setFont(applyBtn.getFont().deriveFont(Font.BOLD));
        applyBtn.addActionListener(e -> {
            saveSettings();
            dispose();
        });

        buttonPanel.add(cancelBtn);
        buttonPanel.add(applyBtn);

        add(buttonPanel, BorderLayout.SOUTH);
    }

    private void saveSettings() {
        AppConfig config = AppConfigManager.loadConfig();
        boolean dark = themeComboBox.getSelectedIndex() == 0;
        config.setTheme(dark ? AppConstants.THEME_DARK : AppConstants.THEME_LIGHT);

        boolean en = langComboBox.getSelectedIndex() == 1;
        config.setLanguage(en ? AppConstants.LANG_EN_US : AppConstants.LANG_ZH_CN);

        AppConfigManager.saveConfig(config);

        // 应用 FlatLaf 主题切换
        try {
            if (dark) {
                UIManager.setLookAndFeel(new FlatDarkLaf());
            } else {
                UIManager.setLookAndFeel(new FlatLightLaf());
            }
            if (ownerWindow != null) {
                SwingUtilities.updateComponentTreeUI(ownerWindow);
            }
            SwingUtilities.updateComponentTreeUI(this);
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }
}
