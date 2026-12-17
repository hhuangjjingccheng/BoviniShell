package com.jgl.bovinishell.ui.dialog.settings;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.security.McpSecurityPolicy;
import com.jgl.bovinishell.mcp.server.EmbeddedMcpHttpServer;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.beans.Beans;
import java.util.function.Consumer;

/**
 * MCP 本地总线与外部 Agent 交互配置面板 (McpSettingsPanel)。
 * <p>
 * 管理嵌入式 MCP HTTP/SSE 服务的端口监听、安全 Token 认证、命令执行安全护栏策略与客户端配置一键生成导出。
 */
public class McpSettingsPanel extends JPanel implements SettingsSection {

    private static final Logger log = LoggerFactory.getLogger(McpSettingsPanel.class);
    public static final String CARD_KEY = "card_mcp_server";

    private static final float LABEL_FONT_SIZE = 12.5f;
    private static final int STANDARD_FIELD_WIDTH = 320;
    private static final int COMPACT_FIELD_WIDTH = 120;
    private static final int MEDIUM_FIELD_WIDTH = 180;

    private final Window parentWindow;

    private JCheckBox mcpEnabledCheckBox;
    private JTextField mcpPortField;
    private JTextField mcpAuthTokenField;
    private JButton mcpRegenTokenBtn;
    private JButton mcpCopyConfigBtn;
    private DropdownSelectButton<String> mcpPolicySelectBtn;
    private DropdownSelectButton<Integer> mcpTimeoutSelectBtn;
    private DropdownSelectButton<Integer> mcpMaxOutputSelectBtn;
    private JCheckBox mcpSecretRedactionCheckBox;
    private JCheckBox mcpAutoBackupCheckBox;
    private JCheckBox mcpSensitiveReadGuardCheckBox;
    private JCheckBox mcpLanScanToolCheckBox;
    private Consumer<McpConfig> onExternalConfigSyncedCallback;

    public McpSettingsPanel(Window parentWindow) {
        this.parentWindow = parentWindow;
        setLayout(new BorderLayout());
        setOpaque(false);
        add(createComponent(), BorderLayout.CENTER);
        if (!Beans.isDesignTime()) {
            initEventBusSync();
        }
    }

    /**
     * 设置外部配置热同步回调（例如用户在右侧 MCP 服务面板切换审批策略或启停状态后，通知 SettingsDialog 同步刷新基线）。
     */
    public void setOnExternalConfigSyncedCallback(Consumer<McpConfig> callback) {
        this.onExternalConfigSyncedCallback = callback;
    }

    private void initEventBusSync() {
        try {
            EventBusManager.subscribeWeak(this, AppConfigChangedEvent.class, event -> {
                if (event == null || event.getConfig() == null || event.getConfig().getMcp() == null) {
                    return;
                }
                McpConfig updatedMcp = event.getConfig().getMcp();
                Runnable syncTask = () -> syncExternalMcpState(updatedMcp);
                if (SwingUtilities.isEventDispatchThread()) {
                    syncTask.run();
                } else {
                    SwingUtilities.invokeLater(syncTask);
                }
            });
        } catch (Throwable t) {
            log.debug("初始化 McpSettingsPanel 配置同步订阅失败: {}", t.getMessage());
        }
    }

    /**
     * 响应外部（如 MCP 服务侧边栏快捷菜单）发起的 MCP 审批策略或服务启停状态变更，实时同步下拉选项与开关显示。
     */
    public void syncExternalMcpState(McpConfig updatedMcp) {
        if (updatedMcp == null) {
            return;
        }
        boolean syncedAny = false;
        if (mcpPolicySelectBtn != null) {
            int targetIdx = getIndexByMcpPolicy(updatedMcp.getSecurityPolicy());
            if (mcpPolicySelectBtn.getSelectedIndex() != targetIdx) {
                mcpPolicySelectBtn.setSelectedIndex(targetIdx);
                syncedAny = true;
            }
        }
        if (mcpEnabledCheckBox != null && mcpEnabledCheckBox.isSelected() != updatedMcp.isEnabled()) {
            mcpEnabledCheckBox.setSelected(updatedMcp.isEnabled());
            syncedAny = true;
        }
        if (mcpLanScanToolCheckBox != null && mcpLanScanToolCheckBox.isSelected() != updatedMcp.isLanScanToolEnabled()) {
            mcpLanScanToolCheckBox.setSelected(updatedMcp.isLanScanToolEnabled());
            syncedAny = true;
        }
        if (syncedAny && onExternalConfigSyncedCallback != null) {
            onExternalConfigSyncedCallback.accept(updatedMcp);
        }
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

        // 1. 本地 MCP Server 监听与认证
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.MCP_SECTION_SERVER)), gbc);

        gbc.gridy = 1;
        gbc.insets = new Insets(4, 0, 4, 12);
        mcpEnabledCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.MCP_ENABLE_CHECKBOX));
        mcpEnabledCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        mcpEnabledCheckBox.setOpaque(false);
        mcpEnabledCheckBox.putClientProperty(FlatClientProperties.STYLE,
                "icon.borderColor: #8C959F; icon.background: #1E1F22; "
                        + "icon.selectedBackground: #3574F0; icon.selectedBorderColor: #3574F0; "
                        + "icon.checkmarkColor: #FFFFFF;");
        form.add(mcpEnabledCheckBox, gbc);

        gbc.gridy = 2;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.MCP_PORT_LABEL)), gbc);

        gbc.gridx = 1;
        mcpPortField = new JTextField(String.valueOf(AppConstants.DEFAULT_MCP_PORT));
        mcpPortField.setPreferredSize(new Dimension(COMPACT_FIELD_WIDTH, 30));
        mcpPortField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        mcpPortField.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        form.add(mcpPortField, gbc);

        gbc.gridx = 0;
        gbc.gridy = 3;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.MCP_TOKEN_LABEL)), gbc);

        gbc.gridx = 1;
        JPanel tokenRow = new JPanel(new BorderLayout(6, 0));
        tokenRow.setOpaque(false);
        tokenRow.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        tokenRow.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        tokenRow.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));

        mcpAuthTokenField = new JTextField();
        mcpAuthTokenField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        mcpAuthTokenField.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));

        mcpRegenTokenBtn = new JButton(I18nUtils.getString(I18nKeys.MCP_TOKEN_REGENERATE));
        mcpRegenTokenBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        mcpRegenTokenBtn.setPreferredSize(new Dimension(90, 30));
        mcpRegenTokenBtn.setMinimumSize(new Dimension(90, 30));
        mcpRegenTokenBtn.setFocusable(false);

        tokenRow.add(mcpAuthTokenField, BorderLayout.CENTER);
        tokenRow.add(mcpRegenTokenBtn, BorderLayout.EAST);
        form.add(tokenRow, gbc);

        gbc.gridx = 0;
        gbc.gridy = 4;
        gbc.gridwidth = 1;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.MCP_CLIENT_CONFIG_LABEL)), gbc);

        gbc.gridx = 1;
        mcpCopyConfigBtn = new JButton(I18nUtils.getString(I18nKeys.MCP_BTN_COPY_CONFIG));
        mcpCopyConfigBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        mcpCopyConfigBtn.setPreferredSize(new Dimension(150, 30));
        mcpCopyConfigBtn.setFocusable(false);
        mcpCopyConfigBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        form.add(mcpCopyConfigBtn, gbc);

        // 2. 安全围栏与执行策略
        gbc.gridx = 0;
        gbc.gridy = 5;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.MCP_SECTION_SECURITY)), gbc);

        gbc.gridy = 6;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.MCP_POLICY_LABEL)), gbc);

        gbc.gridx = 1;
        mcpPolicySelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.MCP_POLICY_READ_ONLY),
                I18nUtils.getString(I18nKeys.MCP_POLICY_DRAFT_ONLY),
                I18nUtils.getString(I18nKeys.MCP_POLICY_GUARDED),
                I18nUtils.getString(I18nKeys.MCP_POLICY_AUTO_APPROVE)
        });
        mcpPolicySelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        mcpPolicySelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        mcpPolicySelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(mcpPolicySelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 7;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.MCP_TIMEOUT_LABEL)), gbc);

        gbc.gridx = 1;
        mcpTimeoutSelectBtn = new DropdownSelectButton<>(new Integer[]{10, 15, 30, 60, 120});
        mcpTimeoutSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        mcpTimeoutSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        mcpTimeoutSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(mcpTimeoutSelectBtn, gbc);

        gbc.gridx = 0;
        gbc.gridy = 8;
        form.add(createFormLabel(I18nUtils.getString(I18nKeys.MCP_MAX_OUTPUT_LABEL)), gbc);

        gbc.gridx = 1;
        mcpMaxOutputSelectBtn = new DropdownSelectButton<>(new Integer[]{4096, 8192, 16384, 32768, 65536});
        mcpMaxOutputSelectBtn.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        mcpMaxOutputSelectBtn.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        mcpMaxOutputSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(mcpMaxOutputSelectBtn, gbc);

        // 2.1 高级安全防护开关（凭据脱敏、写前备份、高敏读取拦截）
        gbc.gridx = 0;
        gbc.gridy = 9;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(10, 0, 2, 12);
        mcpSecretRedactionCheckBox = createGuardCheckBox(I18nUtils.getString(I18nKeys.MCP_GUARD_SECRET_REDACTION));
        form.add(mcpSecretRedactionCheckBox, gbc);

        gbc.gridy = 10;
        gbc.insets = new Insets(2, 0, 2, 12);
        mcpAutoBackupCheckBox = createGuardCheckBox(I18nUtils.getString(I18nKeys.MCP_GUARD_AUTO_BACKUP));
        form.add(mcpAutoBackupCheckBox, gbc);

        gbc.gridy = 11;
        gbc.insets = new Insets(2, 0, 2, 12);
        mcpSensitiveReadGuardCheckBox = createGuardCheckBox(I18nUtils.getString(I18nKeys.MCP_GUARD_SENSITIVE_READ));
        form.add(mcpSensitiveReadGuardCheckBox, gbc);

        gbc.gridy = 12;
        gbc.insets = new Insets(2, 0, 6, 12);
        mcpLanScanToolCheckBox = createGuardCheckBox(I18nUtils.getString(I18nKeys.MCP_GUARD_LAN_SCAN));
        form.add(mcpLanScanToolCheckBox, gbc);

        // 底部垂直弹性填充，吸收多余高度
        gbc.gridx = 0;
        gbc.gridy = 13;
        gbc.gridwidth = 2;
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        form.add(Box.createGlue(), gbc);

        initListeners();
        return wrapForm(form);
    }

    private void initListeners() {
        mcpRegenTokenBtn.addActionListener(e -> {
            mcpAuthTokenField.setText(McpConfig.generateRandomToken());
        });

        mcpCopyConfigBtn.addActionListener(e -> {
            try {
                int portVal = AppConstants.DEFAULT_MCP_PORT;
                try {
                    int p = Integer.parseInt(mcpPortField.getText().trim());
                    if (p > 0 && p <= 65535) portVal = p;
                } catch (Exception ignored) {
                }
                String json = EmbeddedMcpHttpServer.buildClientConfigJson(portVal, mcpAuthTokenField.getText().trim());
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(json), null);
                ToastUtils.showToast(parentWindow != null ? parentWindow : this, I18nUtils.getString(I18nKeys.MCP_COPY_CONFIG_SUCCESS));
            } catch (Exception ex) {
                log.warn("复制 MCP 客户端配置异常: {}", ex.getMessage());
            }
        });
    }

    @Override
    public void loadFromConfig(AppConfig config) {
        if (config == null) return;
        McpConfig mcp = config.getMcp();
        if (mcp != null) {
            if (mcpEnabledCheckBox != null) {
                mcpEnabledCheckBox.setSelected(mcp.isEnabled());
            }
            if (mcpPortField != null) {
                mcpPortField.setText(String.valueOf(mcp.getPort()));
            }
            if (mcpAuthTokenField != null) {
                mcpAuthTokenField.setText(mcp.getAuthToken());
            }
            if (mcpPolicySelectBtn != null) {
                mcpPolicySelectBtn.setSelectedIndex(getIndexByMcpPolicy(mcp.getSecurityPolicy()));
            }
            if (mcpTimeoutSelectBtn != null) {
                mcpTimeoutSelectBtn.setSelectedItem(mcp.getCommandTimeoutSeconds());
            }
            if (mcpMaxOutputSelectBtn != null) {
                mcpMaxOutputSelectBtn.setSelectedItem(mcp.getMaxOutputChars());
            }
            if (mcpSecretRedactionCheckBox != null) {
                mcpSecretRedactionCheckBox.setSelected(mcp.isSecretRedactionEnabled());
            }
            if (mcpAutoBackupCheckBox != null) {
                mcpAutoBackupCheckBox.setSelected(mcp.isAutoBackupBeforeWrite());
            }
            if (mcpSensitiveReadGuardCheckBox != null) {
                mcpSensitiveReadGuardCheckBox.setSelected(mcp.isSensitiveReadProtection());
            }
            if (mcpLanScanToolCheckBox != null) {
                mcpLanScanToolCheckBox.setSelected(mcp.isLanScanToolEnabled());
            }
        }
    }

    /**
     * 仅将当前表单控件值写入目标 {@link AppConfig}（无运行时副作用，专供脏检查快照比对使用）。
     */
    public void applyToConfigReadOnly(AppConfig config) {
        if (config == null) return;
        McpConfig mcp = config.getMcp();
        if (mcp == null) return;

        if (mcpEnabledCheckBox != null) {
            mcp.setEnabled(mcpEnabledCheckBox.isSelected());
        }
        if (mcpPortField != null) {
            try {
                int mcpPort = Integer.parseInt(mcpPortField.getText().trim());
                if (mcpPort > 0 && mcpPort <= 65535) {
                    mcp.setPort(mcpPort);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        if (mcpAuthTokenField != null && !mcpAuthTokenField.getText().isBlank()) {
            mcp.setAuthToken(mcpAuthTokenField.getText().trim());
        }
        if (mcpPolicySelectBtn != null) {
            mcp.setSecurityPolicy(getMcpPolicyByIndex(mcpPolicySelectBtn.getSelectedIndex()));
        }
        if (mcpTimeoutSelectBtn != null && mcpTimeoutSelectBtn.getSelectedItem() != null) {
            mcp.setCommandTimeoutSeconds(mcpTimeoutSelectBtn.getSelectedItem());
        }
        if (mcpMaxOutputSelectBtn != null && mcpMaxOutputSelectBtn.getSelectedItem() != null) {
            mcp.setMaxOutputChars(mcpMaxOutputSelectBtn.getSelectedItem());
        }
        if (mcpSecretRedactionCheckBox != null) {
            mcp.setSecretRedactionEnabled(mcpSecretRedactionCheckBox.isSelected());
        }
        if (mcpAutoBackupCheckBox != null) {
            mcp.setAutoBackupBeforeWrite(mcpAutoBackupCheckBox.isSelected());
        }
        if (mcpSensitiveReadGuardCheckBox != null) {
            mcp.setSensitiveReadProtection(mcpSensitiveReadGuardCheckBox.isSelected());
        }
        if (mcpLanScanToolCheckBox != null) {
            mcp.setLanScanToolEnabled(mcpLanScanToolCheckBox.isSelected());
        }
    }

    @Override
    public void applyToConfig(AppConfig config) {
        if (config == null) return;
        McpConfig mcp = config.getMcp();
        if (mcp == null) return;

        String previousPolicy = mcp.getSecurityPolicy();
        applyToConfigReadOnly(config);

        if (!previousPolicy.equals(mcp.getSecurityPolicy())) {
            try {
                McpSecurityGateway gateway = AppContext.getService(McpSecurityGateway.class);
                if (gateway != null) {
                    gateway.clearApprovalLeases();
                    gateway.resetCircuitBreakers();
                }
            } catch (Throwable ignored) {
            }
        }

        try {
            EmbeddedMcpHttpServer mcpServer = AppContext.getService(EmbeddedMcpHttpServer.class);
            if (mcpServer != null) {
                mcpServer.syncWithConfig(mcp);
            }
        } catch (Exception e) {
            log.warn("同步 MCP Server 配置失败: {}", e.getMessage());
        }
    }

    @Override
    public void resetDefaults() {
        if (mcpEnabledCheckBox != null) mcpEnabledCheckBox.setSelected(true);
        if (mcpPortField != null) mcpPortField.setText(String.valueOf(AppConstants.DEFAULT_MCP_PORT));
        if (mcpPolicySelectBtn != null) mcpPolicySelectBtn.setSelectedIndex(getIndexByMcpPolicy(AppConstants.DEFAULT_MCP_SECURITY_POLICY));
        if (mcpTimeoutSelectBtn != null) mcpTimeoutSelectBtn.setSelectedItem(AppConstants.DEFAULT_MCP_TIMEOUT_SECONDS);
        if (mcpMaxOutputSelectBtn != null) mcpMaxOutputSelectBtn.setSelectedItem(AppConstants.DEFAULT_MCP_MAX_OUTPUT_CHARS);
        if (mcpSecretRedactionCheckBox != null) mcpSecretRedactionCheckBox.setSelected(true);
        if (mcpAutoBackupCheckBox != null) mcpAutoBackupCheckBox.setSelected(true);
        if (mcpSensitiveReadGuardCheckBox != null) mcpSensitiveReadGuardCheckBox.setSelected(true);
        if (mcpLanScanToolCheckBox != null) mcpLanScanToolCheckBox.setSelected(true);
    }

    private JCheckBox createGuardCheckBox(String text) {
        JCheckBox cb = new JCheckBox(text);
        cb.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        cb.setOpaque(false);
        cb.putClientProperty(FlatClientProperties.STYLE,
                "icon.borderColor: #8C959F; icon.background: #1E1F22; "
                        + "icon.selectedBackground: #3574F0; icon.selectedBorderColor: #3574F0; "
                        + "icon.checkmarkColor: #FFFFFF;");
        return cb;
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

    public static String getMcpPolicyByIndex(int index) {
        return switch (index) {
            case 0 -> McpSecurityPolicy.READ_ONLY.name();
            case 1 -> McpSecurityPolicy.DRAFT_ONLY.name();
            case 3 -> McpSecurityPolicy.AUTO_APPROVE.name();
            default -> McpSecurityPolicy.GUARDED.name();
        };
    }

    public static int getIndexByMcpPolicy(String policy) {
        McpSecurityPolicy parsed = McpSecurityPolicy.fromString(policy);
        return switch (parsed) {
            case READ_ONLY -> 0;
            case DRAFT_ONLY -> 1;
            case GUARDED -> 2;
            case AUTO_APPROVE -> 3;
        };
    }

    // 供外部测试或 SettingsDialog 委托访问的 Getter
    public JCheckBox getMcpEnabledCheckBox() {
        return mcpEnabledCheckBox;
    }

    public JTextField getMcpPortField() {
        return mcpPortField;
    }

    public JTextField getMcpAuthTokenField() {
        return mcpAuthTokenField;
    }

    public DropdownSelectButton<String> getMcpPolicySelectBtn() {
        return mcpPolicySelectBtn;
    }

    public JButton getMcpCopyConfigBtn() {
        return mcpCopyConfigBtn;
    }

    public JButton getMcpRegenTokenBtn() {
        return mcpRegenTokenBtn;
    }

    public DropdownSelectButton<Integer> getMcpTimeoutSelectBtn() {
        return mcpTimeoutSelectBtn;
    }

    public DropdownSelectButton<Integer> getMcpMaxOutputSelectBtn() {
        return mcpMaxOutputSelectBtn;
    }

    public JCheckBox getMcpLanScanToolCheckBox() {
        return mcpLanScanToolCheckBox;
    }
}
