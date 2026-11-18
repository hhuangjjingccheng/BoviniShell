package com.jgl.bovinishell.ui.dialog.settings;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.ssh.BoviniServerKeyVerifier;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;

import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.List;

/**
 * 终端 SSH 网络连接与心跳保活配置面板 (TerminalConnectionSettingsPanel)。
 * <p>
 * 管理默认 SSH 连接端口、超时时间以及心跳发送频率。
 */
public class TerminalConnectionSettingsPanel extends JPanel implements SettingsSection {

    public static final String CARD_KEY = "card_terminal_conn";

    private static final float LABEL_FONT_SIZE = 12.5f;
    private static final int STANDARD_FIELD_WIDTH = 320;
    private static final int COMPACT_FIELD_WIDTH = 120;
    private static final int MEDIUM_FIELD_WIDTH = 180;

    private JTextField defaultPortField;
    private DropdownSelectButton<Integer> timeoutSelectBtn;
    private DropdownSelectButton<Integer> keepAliveSelectBtn;
    private DropdownSelectButton<String> hostKeyPolicySelectBtn;

    public TerminalConnectionSettingsPanel() {
        setLayout(new BorderLayout());
        setOpaque(false);
        add(createComponent(), BorderLayout.CENTER);
    }

    @Override
    public String getCardKey() {
        return CARD_KEY;
    }

    @Override
    public JComponent createComponent() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 0, 6, 12);
        gbc.anchor = GridBagConstraints.WEST;

        // 1. SSH 网络与心跳
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_SSH_CONNECTION)), gbc);

        gbc.gridy = 1;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_DEFAULT_PORT)), gbc);

        gbc.gridx = 1;
        defaultPortField = new JTextField(String.valueOf(AppConstants.DEFAULT_SSH_PORT));
        defaultPortField.setPreferredSize(new Dimension(COMPACT_FIELD_WIDTH, 30));
        defaultPortField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        defaultPortField.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        form.add(defaultPortField, gbc);

        gbc.gridx = 0;
        gbc.gridy = 2;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_CONNECT_TIMEOUT)), gbc);

        gbc.gridx = 1;
        timeoutSelectBtn = new DropdownSelectButton<>(new Integer[]{10, 15, 30, 60});
        timeoutSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        timeoutSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        timeoutSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(timeoutSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 3;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_KEEPALIVE_INTERVAL)), gbc);

        gbc.gridx = 1;
        keepAliveSelectBtn = new DropdownSelectButton<>(new Integer[]{15, 30, 60, 120});
        keepAliveSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        keepAliveSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        keepAliveSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(keepAliveSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 4;
        gbc.gridwidth = 2;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_KEEPALIVE)), gbc);

        gbc.gridx = 0;
        gbc.gridy = 5;
        gbc.gridwidth = 1;
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_HOST_KEY_POLICY)), gbc);

        gbc.gridx = 1;
        hostKeyPolicySelectBtn = new DropdownSelectButton<>(item -> switch (item != null ? item : BoviniServerKeyVerifier.POLICY_PROMPT) {
            case BoviniServerKeyVerifier.POLICY_AUTO_ACCEPT -> I18nUtils.getString("settings.hostkey.auto_accept", "自动接受并更新公钥");
            case BoviniServerKeyVerifier.POLICY_STRICT -> I18nUtils.getString("settings.hostkey.strict", "严格校验阻断连接");
            case BoviniServerKeyVerifier.POLICY_OFF -> I18nUtils.getString("settings.hostkey.off", "完全跳过公钥校验 (StrictHostKeyChecking=no)");
            default -> I18nUtils.getString("settings.hostkey.prompt", "变更时提示确认并更新 (推荐)");
        });
        hostKeyPolicySelectBtn.addItem(BoviniServerKeyVerifier.POLICY_PROMPT);
        hostKeyPolicySelectBtn.addItem(BoviniServerKeyVerifier.POLICY_AUTO_ACCEPT);
        hostKeyPolicySelectBtn.addItem(BoviniServerKeyVerifier.POLICY_STRICT);
        hostKeyPolicySelectBtn.addItem(BoviniServerKeyVerifier.POLICY_OFF);
        hostKeyPolicySelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        hostKeyPolicySelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        hostKeyPolicySelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(hostKeyPolicySelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 6;
        gbc.gridwidth = 2;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.SETTINGS_DESC_HOST_KEY_POLICY)), gbc);

        // 底部垂直弹性填充
        gbc.gridx = 0;
        gbc.gridy = 7;
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        form.add(Box.createGlue(), gbc);

        return wrapForm(form);
    }

    @Override
    public void loadFromConfig(AppConfig config) {
        if (config == null) return;
        if (defaultPortField != null) {
            defaultPortField.setText(String.valueOf(config.getDefaultPort()));
        }
        if (timeoutSelectBtn != null) {
            timeoutSelectBtn.setSelectedItem(config.getSshTimeoutSeconds());
        }
        if (keepAliveSelectBtn != null) {
            keepAliveSelectBtn.setSelectedItem(config.getSshKeepAliveInterval());
        }
        if (hostKeyPolicySelectBtn != null) {
            hostKeyPolicySelectBtn.setSelectedItem(config.getSshHostKeyPolicy());
        }
    }

    @Override
    public void applyToConfig(AppConfig config) {
        if (config == null) return;
        if (defaultPortField != null) {
            try {
                int port = Integer.parseInt(defaultPortField.getText().trim());
                if (port > 0 && port <= 65535) {
                    config.setDefaultPort(port);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        if (timeoutSelectBtn != null && timeoutSelectBtn.getSelectedItem() != null) {
            config.setSshTimeoutSeconds(timeoutSelectBtn.getSelectedItem());
        }
        if (keepAliveSelectBtn != null && keepAliveSelectBtn.getSelectedItem() != null) {
            config.setSshKeepAliveInterval(keepAliveSelectBtn.getSelectedItem());
        }
        if (hostKeyPolicySelectBtn != null && hostKeyPolicySelectBtn.getSelectedItem() != null) {
            config.setSshHostKeyPolicy(hostKeyPolicySelectBtn.getSelectedItem());
        }
    }

    @Override
    public void resetDefaults() {
        if (defaultPortField != null) {
            defaultPortField.setText(String.valueOf(AppConstants.DEFAULT_SSH_PORT));
        }
        if (timeoutSelectBtn != null) {
            timeoutSelectBtn.setSelectedItem(15);
        }
        if (keepAliveSelectBtn != null) {
            keepAliveSelectBtn.setSelectedItem(30);
        }
    }

    private JPanel wrapForm(JPanel formContent) {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.setBorder(new EmptyBorder(12, 16, 16, 16));
        wrapper.add(formContent, BorderLayout.NORTH);
        return wrapper;
    }

    private JLabel createFormLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        return label;
    }

    private JLabel createDescriptionLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        label.setForeground(UIManager.getColor("Label.disabledForeground"));
        return label;
    }

    public JTextField getDefaultPortField() {
        return defaultPortField;
    }

    public DropdownSelectButton<Integer> getTimeoutSelectBtn() {
        return timeoutSelectBtn;
    }

    public DropdownSelectButton<Integer> getKeepAliveSelectBtn() {
        return keepAliveSelectBtn;
    }
}
