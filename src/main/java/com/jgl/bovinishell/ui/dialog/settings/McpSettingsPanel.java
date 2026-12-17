package com.jgl.bovinishell.ui.dialog.settings;

import com.formdev.flatlaf.FlatClientProperties;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.mcp.core.McpCapabilityRegistry;
import com.jgl.bovinishell.mcp.job.McpBackgroundJobManager;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.security.McpSecurityPolicy;
import com.jgl.bovinishell.mcp.server.EmbeddedMcpHttpServer;
import com.jgl.bovinishell.mcp.server.EmbeddedMcpHttpServer.McpClientConfigFormat;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.ui.dialog.McpUsageGuideDialog;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.beans.Beans;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Consumer;

/**
 * MCP 本地总线与外部 Agent 交互配置面板 (McpSettingsPanel)。
 * <p>
 * 严格遵循 {@code bovinishell-settings-layout} 的 {@code 130px + 320px} 表单栅格规范，
 * 分四组管理：嵌入式 MCP Server 配置与客户端接入、安全护栏与超时控制、审批租约/限流/生产环境识别，以及高权限工具域按需开关。
 */
public class McpSettingsPanel extends JPanel implements SettingsSection {

    private static final Logger log = LoggerFactory.getLogger(McpSettingsPanel.class);
    public static final String CARD_KEY = "card_mcp_server";

    private static final float LABEL_FONT_SIZE = 12.5f;
    private static final int STANDARD_LABEL_WIDTH = 130;
    private static final int STANDARD_FIELD_WIDTH = 320;
    private static final int COMPACT_FIELD_WIDTH = 120;
    private static final int ROW_HEIGHT = 30;

    private final Window parentWindow;

    // 1. 嵌入式 MCP Server 与接入配置
    private JTextArea mcpRuntimeStatusArea;
    private JCheckBox mcpEnabledCheckBox;
    private JTextField mcpPortField;
    private JTextField mcpAuthTokenField;
    private JButton mcpRegenTokenBtn;
    private DropdownSelectButton<String> mcpClientFormatSelectBtn;
    private JButton mcpCopyConfigBtn;
    private JButton mcpUsageGuideBtn;
    private JButton mcpSelfCheckBtn;

    // 2. 安全护栏与超时控制
    private DropdownSelectButton<String> mcpPolicySelectBtn;
    private JTextArea mcpPolicyHintArea;
    private DropdownSelectButton<Integer> mcpTimeoutSelectBtn;
    private DropdownSelectButton<Integer> mcpMaxOutputSelectBtn;
    private JCheckBox mcpSecretRedactionCheckBox;
    private JCheckBox mcpAutoBackupCheckBox;
    private JCheckBox mcpSensitiveReadGuardCheckBox;

    // 3. 审批租约、限流与生产环境识别
    private DropdownSelectButton<Integer> mcpApprovalTimeoutSelectBtn;
    private DropdownSelectButton<Integer> mcpLeaseMinutesSelectBtn;
    private DropdownSelectButton<Integer> mcpRateLimitSelectBtn;
    private DropdownSelectButton<Integer> mcpCircuitLimitSelectBtn;
    private JTextField mcpProdPatternsField;

    // 4. 高权限工具域按需开关
    private JCheckBox mcpLanScanToolCheckBox;
    private JCheckBox mcpBackgroundJobsToolCheckBox;
    private JCheckBox mcpBatchPlaybookToolCheckBox;
    private JCheckBox mcpTunnelManageToolCheckBox;

    private Consumer<McpConfig> onExternalConfigSyncedCallback;

    public McpSettingsPanel(Window parentWindow) {
        this.parentWindow = parentWindow;
        setLayout(new BorderLayout());
        setOpaque(false);
        add(createComponent(), BorderLayout.CENTER);
        if (!Beans.isDesignTime()) {
            initEventBusSync();
            refreshRuntimeStatus();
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
                updatePolicyHintText(targetIdx);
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
        if (mcpBackgroundJobsToolCheckBox != null
                && mcpBackgroundJobsToolCheckBox.isSelected() != updatedMcp.isBackgroundJobsToolEnabled()) {
            mcpBackgroundJobsToolCheckBox.setSelected(updatedMcp.isBackgroundJobsToolEnabled());
            syncedAny = true;
        }
        if (mcpBatchPlaybookToolCheckBox != null
                && mcpBatchPlaybookToolCheckBox.isSelected() != updatedMcp.isBatchAndPlaybookToolEnabled()) {
            mcpBatchPlaybookToolCheckBox.setSelected(updatedMcp.isBatchAndPlaybookToolEnabled());
            syncedAny = true;
        }
        if (mcpTunnelManageToolCheckBox != null
                && mcpTunnelManageToolCheckBox.isSelected() != updatedMcp.isTunnelManageToolEnabled()) {
            mcpTunnelManageToolCheckBox.setSelected(updatedMcp.isTunnelManageToolEnabled());
            syncedAny = true;
        }
        refreshRuntimeStatus();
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
        gbc.anchor = GridBagConstraints.WEST;

        int row = 0;

        // ==================== 1. 嵌入式 MCP Server 配置 ====================
        addSectionSeparator(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_SECTION_SERVER), true);

        // 1.0 运行态摘要行（跨 2 列，无边框紧凑提示）
        gbc.gridx = 0;
        gbc.gridy = row++;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(0, 0, 6, 0);
        mcpRuntimeStatusArea = createWrappingHintArea(
                I18nUtils.getString(I18nKeys.MCP_SETTINGS_STATUS_STOPPED, AppConstants.MCP_PROTOCOL_VERSION, 0),
                STANDARD_LABEL_WIDTH + 12 + STANDARD_FIELD_WIDTH
        );
        form.add(mcpRuntimeStatusArea, gbc);

        // 1.1 启用复选框
        gbc.gridx = 0;
        gbc.gridy = row++;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 4, 12);
        mcpEnabledCheckBox = createCheckBox(I18nUtils.getString(I18nKeys.MCP_ENABLE_CHECKBOX), LABEL_FONT_SIZE);
        form.add(mcpEnabledCheckBox, gbc);

        // 1.2 监听端口
        mcpPortField = new JTextField(String.valueOf(AppConstants.DEFAULT_MCP_PORT));
        mcpPortField.setPreferredSize(new Dimension(COMPACT_FIELD_WIDTH, ROW_HEIGHT));
        mcpPortField.setMinimumSize(new Dimension(COMPACT_FIELD_WIDTH, ROW_HEIGHT));
        mcpPortField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        mcpPortField.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        addFieldRow(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_PORT_LABEL), mcpPortField);

        // 1.3 鉴权 Token 复合行（320x30）
        JPanel tokenRow = createStandardRowContainer(new BorderLayout(6, 0));
        mcpAuthTokenField = new JTextField();
        mcpAuthTokenField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        mcpAuthTokenField.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));

        mcpRegenTokenBtn = createCompactRowButton(I18nUtils.getString(I18nKeys.MCP_TOKEN_REGENERATE), 90);
        tokenRow.add(mcpAuthTokenField, BorderLayout.CENTER);
        tokenRow.add(mcpRegenTokenBtn, BorderLayout.EAST);
        addFieldRow(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_TOKEN_LABEL), tokenRow);

        // 1.4 客户端接入格式下拉（320x30）
        mcpClientFormatSelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.MCP_CLIENT_FORMAT_CURSOR_JSON),
                I18nUtils.getString(I18nKeys.MCP_CLIENT_FORMAT_CODEX_TOML),
                I18nUtils.getString(I18nKeys.MCP_CLIENT_FORMAT_CLAUDE_CLI)
        });
        configureStandardDropdown(mcpClientFormatSelectBtn);
        addFieldRow(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_CLIENT_FORMAT_LABEL), mcpClientFormatSelectBtn);

        // 1.5 快捷操作复合行（320x30 三等分：3*102 + 2*7 = 320 零余数，保证左边缘与 Port 输入框 0px 严苛对齐且右边缘严苛落于 320px）
        JPanel quickActionRow = createStandardRowContainer(new GridLayout(1, 3, 7, 0));
        mcpCopyConfigBtn = createCompactRowButton(I18nUtils.getString(I18nKeys.MCP_BTN_COPY_SHORT), 102);
        mcpUsageGuideBtn = createCompactRowButton(I18nUtils.getString(I18nKeys.MCP_BTN_GUIDE_SHORT), 102);
        mcpSelfCheckBtn = createCompactRowButton(I18nUtils.getString(I18nKeys.MCP_BTN_SELF_CHECK), 102);
        quickActionRow.add(mcpCopyConfigBtn);
        quickActionRow.add(mcpUsageGuideBtn);
        quickActionRow.add(mcpSelfCheckBtn);
        addFieldRow(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_QUICK_ACTIONS_LABEL), quickActionRow);

        // ==================== 2. AI 操作安全护栏与超时控制 ====================
        addSectionSeparator(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_SECTION_SECURITY), false);

        // 2.1 安全审批策略 + 动态说明
        mcpPolicySelectBtn = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.MCP_POLICY_READ_ONLY),
                I18nUtils.getString(I18nKeys.MCP_POLICY_DRAFT_ONLY),
                I18nUtils.getString(I18nKeys.MCP_POLICY_GUARDED),
                I18nUtils.getString(I18nKeys.MCP_POLICY_AUTO_APPROVE)
        });
        configureStandardDropdown(mcpPolicySelectBtn);
        addFieldRow(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_POLICY_LABEL), mcpPolicySelectBtn);

        mcpPolicyHintArea = createWrappingHintArea(
                I18nUtils.getString(I18nKeys.MCP_POLICY_HINT_GUARDED),
                STANDARD_FIELD_WIDTH
        );
        addFieldHintRow(form, gbc, row++, mcpPolicyHintArea);

        // 2.2 命令超时
        mcpTimeoutSelectBtn = new DropdownSelectButton<>(new Integer[]{10, 15, 30, 60, 120});
        mcpTimeoutSelectBtn.setTrailingUnit(I18nUtils.getString(I18nKeys.MCP_GOVERNANCE_UNIT_SEC));
        configureStandardDropdown(mcpTimeoutSelectBtn);
        addFieldRow(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_TIMEOUT_LABEL), mcpTimeoutSelectBtn);

        // 2.3 最大输出字符数 + OutputStore 提示
        mcpMaxOutputSelectBtn = new DropdownSelectButton<>(new Integer[]{4096, 8192, 16384, 32768, 65536});
        configureStandardDropdown(mcpMaxOutputSelectBtn);
        addFieldRow(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_MAX_OUTPUT_LABEL), mcpMaxOutputSelectBtn);

        addFieldHintRow(form, gbc, row++, createWrappingHintArea(
                I18nUtils.getString(I18nKeys.MCP_MAX_OUTPUT_HINT),
                STANDARD_FIELD_WIDTH
        ));

        // 2.4 核心安全防护复选框
        mcpSecretRedactionCheckBox = createCheckBox(I18nUtils.getString(I18nKeys.MCP_GUARD_SECRET_REDACTION), 12f);
        addFullWidthCheckBoxRow(form, gbc, row++, mcpSecretRedactionCheckBox, new Insets(8, 0, 2, 12));

        mcpAutoBackupCheckBox = createCheckBox(I18nUtils.getString(I18nKeys.MCP_GUARD_AUTO_BACKUP), 12f);
        addFullWidthCheckBoxRow(form, gbc, row++, mcpAutoBackupCheckBox, new Insets(2, 0, 2, 12));

        mcpSensitiveReadGuardCheckBox = createCheckBox(I18nUtils.getString(I18nKeys.MCP_GUARD_SENSITIVE_READ), 12f);
        addFullWidthCheckBoxRow(form, gbc, row++, mcpSensitiveReadGuardCheckBox, new Insets(2, 0, 4, 12));

        // ==================== 3. 审批租约、限流与生产环境识别 ====================
        addSectionSeparator(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_SECTION_GOVERNANCE), false);

        mcpApprovalTimeoutSelectBtn = new DropdownSelectButton<>(new Integer[]{10, 30, 60, 120, 300});
        mcpApprovalTimeoutSelectBtn.setTrailingUnit(I18nUtils.getString(I18nKeys.MCP_GOVERNANCE_UNIT_SEC));
        configureStandardDropdown(mcpApprovalTimeoutSelectBtn);
        addFieldRow(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_GOVERNANCE_APPROVAL_TIMEOUT), mcpApprovalTimeoutSelectBtn);

        mcpLeaseMinutesSelectBtn = new DropdownSelectButton<>(new Integer[]{1, 5, 15, 30, 60});
        mcpLeaseMinutesSelectBtn.setTrailingUnit(I18nUtils.getString(I18nKeys.MCP_GOVERNANCE_UNIT_MIN));
        configureStandardDropdown(mcpLeaseMinutesSelectBtn);
        addFieldRow(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_GOVERNANCE_LEASE_MINUTES), mcpLeaseMinutesSelectBtn);

        mcpRateLimitSelectBtn = new DropdownSelectButton<>(val ->
                (val == null || val <= 0)
                        ? I18nUtils.getString(I18nKeys.MCP_GOVERNANCE_UNLIMITED)
                        : String.valueOf(val));
        for (int v : new int[]{0, 5, 10, 15, 30, 60}) {
            mcpRateLimitSelectBtn.addItem(v);
        }
        mcpRateLimitSelectBtn.setTrailingUnitExtractor(val ->
                (val == null || val <= 0) ? "" : I18nUtils.getString(I18nKeys.MCP_GOVERNANCE_UNIT_PER_MIN));
        configureStandardDropdown(mcpRateLimitSelectBtn);
        addFieldRow(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_GOVERNANCE_RATE_LIMIT), mcpRateLimitSelectBtn);

        mcpCircuitLimitSelectBtn = new DropdownSelectButton<>(val ->
                (val == null || val <= 0)
                        ? I18nUtils.getString(I18nKeys.MCP_GOVERNANCE_DISABLED)
                        : String.valueOf(val));
        for (int v : new int[]{0, 2, 3, 5, 10}) {
            mcpCircuitLimitSelectBtn.addItem(v);
        }
        mcpCircuitLimitSelectBtn.setTrailingUnitExtractor(val ->
                (val == null || val <= 0) ? "" : I18nUtils.getString(I18nKeys.MCP_GOVERNANCE_UNIT_TIMES));
        configureStandardDropdown(mcpCircuitLimitSelectBtn);
        addFieldRow(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_GOVERNANCE_CIRCUIT_LIMIT), mcpCircuitLimitSelectBtn);

        mcpProdPatternsField = new JTextField();
        mcpProdPatternsField.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, ROW_HEIGHT));
        mcpProdPatternsField.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, ROW_HEIGHT));
        mcpProdPatternsField.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, ROW_HEIGHT));
        mcpProdPatternsField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        mcpProdPatternsField.putClientProperty(
                FlatClientProperties.PLACEHOLDER_TEXT,
                I18nUtils.getString(I18nKeys.MCP_GOVERNANCE_PROD_PATTERNS_PLACEHOLDER)
        );
        mcpProdPatternsField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        addFieldRow(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_GOVERNANCE_PROD_PATTERNS), mcpProdPatternsField);

        addFieldHintRow(form, gbc, row++, createWrappingHintArea(
                I18nUtils.getString(I18nKeys.MCP_GOVERNANCE_PROD_PATTERNS_HINT),
                STANDARD_FIELD_WIDTH
        ));

        // ==================== 4. 高权限工具域按需开关 ====================
        addSectionSeparator(form, gbc, row++, I18nUtils.getString(I18nKeys.MCP_SECTION_CAPABILITIES), false);

        mcpLanScanToolCheckBox = createCheckBox(I18nUtils.getString(I18nKeys.MCP_GUARD_LAN_SCAN), 12f);
        addFullWidthCheckBoxRow(form, gbc, row++, mcpLanScanToolCheckBox, new Insets(4, 0, 2, 12));

        mcpBackgroundJobsToolCheckBox = createCheckBox(I18nUtils.getString(I18nKeys.MCP_GUARD_BACKGROUND_JOBS), 12f);
        addFullWidthCheckBoxRow(form, gbc, row++, mcpBackgroundJobsToolCheckBox, new Insets(2, 0, 2, 12));

        mcpBatchPlaybookToolCheckBox = createCheckBox(I18nUtils.getString(I18nKeys.MCP_GUARD_BATCH_PLAYBOOK), 12f);
        addFullWidthCheckBoxRow(form, gbc, row++, mcpBatchPlaybookToolCheckBox, new Insets(2, 0, 2, 12));

        mcpTunnelManageToolCheckBox = createCheckBox(I18nUtils.getString(I18nKeys.MCP_GUARD_TUNNEL_MANAGE), 12f);
        addFullWidthCheckBoxRow(form, gbc, row++, mcpTunnelManageToolCheckBox, new Insets(2, 0, 6, 12));

        // 底部垂直弹性填充，吸收多余高度
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.gridwidth = 2;
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        gbc.insets = new Insets(0, 0, 0, 0);
        form.add(Box.createGlue(), gbc);

        initListeners();
        return wrapForm(form);
    }

    private void initListeners() {
        mcpRegenTokenBtn.addActionListener(e -> {
            mcpAuthTokenField.setText(McpConfig.generateRandomToken());
            ToastUtils.showToast(parentWindow != null ? parentWindow : this,
                    I18nUtils.getString(I18nKeys.MCP_TOKEN_REGENERATED_TOAST));
        });

        mcpCopyConfigBtn.addActionListener(e -> copySelectedClientConfig());
        mcpUsageGuideBtn.addActionListener(e -> openUsageGuideDialog());
        mcpSelfCheckBtn.addActionListener(e -> runConnectivitySelfCheck());

        mcpPolicySelectBtn.addSelectionListener(selected ->
                updatePolicyHintText(mcpPolicySelectBtn.getSelectedIndex()));
    }

    private void copySelectedClientConfig() {
        try {
            int portVal = parsePortOrDefault();
            McpClientConfigFormat format = getClientFormatByIndex(mcpClientFormatSelectBtn.getSelectedIndex());
            String configText = EmbeddedMcpHttpServer.buildClientConfig(
                    format, portVal, mcpAuthTokenField.getText().trim());
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(configText), null);
            String label = mcpClientFormatSelectBtn.getSelectedItem();
            String toast = (format == McpClientConfigFormat.CURSOR_JSON)
                    ? I18nUtils.getString(I18nKeys.MCP_COPY_CONFIG_SUCCESS)
                    : I18nUtils.getString(I18nKeys.MCP_COPY_CONFIG_FORMAT_SUCCESS, label != null ? label : format.name());
            ToastUtils.showToast(parentWindow != null ? parentWindow : this, toast);
        } catch (Exception ex) {
            log.warn("复制 MCP 客户端配置异常: {}", ex.getMessage());
        }
    }

    private void openUsageGuideDialog() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        Window owner = parentWindow != null ? parentWindow : SwingUtilities.getWindowAncestor(this);
        McpUsageGuideDialog dialog = new McpUsageGuideDialog(owner);
        dialog.setVisible(true);
    }

    /**
     * 在虚拟线程中执行本地 MCP 回环自检（{@code initialize} → {@code tools/list} → {@code DELETE /mcp}），绝不阻塞 EDT。
     */
    private void runConnectivitySelfCheck() {
        EmbeddedMcpHttpServer server = resolveServiceQuietly(EmbeddedMcpHttpServer.class);
        if (server == null || !server.isRunning()) {
            ToastUtils.showWarning(parentWindow != null ? parentWindow : this,
                    I18nUtils.getString(I18nKeys.MCP_SELF_CHECK_STOPPED));
            refreshRuntimeStatus();
            return;
        }
        int activePort = server.getActivePort();
        String token = mcpAuthTokenField.getText().trim();
        mcpSelfCheckBtn.setEnabled(false);
        ToastUtils.showToast(parentWindow != null ? parentWindow : this,
                I18nUtils.getString(I18nKeys.MCP_SELF_CHECK_RUNNING));

        AppExecutors.executeVirtual(() -> {
            long startMs = System.currentTimeMillis();
            try {
                HttpClient client = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(3))
                        .build();
                URI endpoint = URI.create("http://" + AppConstants.DEFAULT_MCP_HOST + ":" + activePort + "/mcp");
                String initBody = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{"
                        + "\"protocolVersion\":\"" + AppConstants.MCP_PROTOCOL_VERSION + "\","
                        + "\"capabilities\":{},\"clientInfo\":{\"name\":\"bovinishell-self-check\",\"version\":\"1.0\"}}}";
                HttpRequest initReq = HttpRequest.newBuilder(endpoint)
                        .timeout(Duration.ofSeconds(4))
                        .header("Authorization", "Bearer " + token)
                        .header("Content-Type", "application/json")
                        .header("Accept", "application/json, text/event-stream")
                        .POST(HttpRequest.BodyPublishers.ofString(initBody, StandardCharsets.UTF_8))
                        .build();
                HttpResponse<String> initResp = client.send(initReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (initResp.statusCode() != 200) {
                    throw new IllegalStateException("HTTP " + initResp.statusCode());
                }
                JsonObject initJson = JsonParser.parseString(initResp.body()).getAsJsonObject();
                String negotiated = initJson.has("result") && initJson.getAsJsonObject("result").has("protocolVersion")
                        ? initJson.getAsJsonObject("result").get("protocolVersion").getAsString()
                        : AppConstants.MCP_PROTOCOL_VERSION;
                String sessionId = initResp.headers().firstValue("Mcp-Session-Id").orElse(null);

                HttpRequest.Builder listBuilder = HttpRequest.newBuilder(endpoint)
                        .timeout(Duration.ofSeconds(4))
                        .header("Authorization", "Bearer " + token)
                        .header("Content-Type", "application/json")
                        .header("Accept", "application/json, text/event-stream")
                        .POST(HttpRequest.BodyPublishers.ofString(
                                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\",\"params\":{}}",
                                StandardCharsets.UTF_8));
                if (sessionId != null && !sessionId.isBlank()) {
                    listBuilder.header("Mcp-Session-Id", sessionId);
                }
                HttpResponse<String> listResp = client.send(listBuilder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (listResp.statusCode() != 200) {
                    throw new IllegalStateException("tools/list HTTP " + listResp.statusCode());
                }
                JsonObject listJson = JsonParser.parseString(listResp.body()).getAsJsonObject();
                int toolCount = 0;
                if (listJson.has("result") && listJson.getAsJsonObject("result").has("tools")) {
                    JsonArray tools = listJson.getAsJsonObject("result").getAsJsonArray("tools");
                    toolCount = tools.size();
                }

                // 立即清理自检临时会话，避免残留活跃会话计数
                if (sessionId != null && !sessionId.isBlank()) {
                    HttpRequest deleteReq = HttpRequest.newBuilder(endpoint)
                            .timeout(Duration.ofSeconds(2))
                            .header("Authorization", "Bearer " + token)
                            .header("Mcp-Session-Id", sessionId)
                            .DELETE()
                            .build();
                    client.send(deleteReq, HttpResponse.BodyHandlers.discarding());
                }

                long elapsedMs = Math.max(1L, System.currentTimeMillis() - startMs);
                int finalTools = toolCount;
                SwingUtilities.invokeLater(() -> {
                    mcpSelfCheckBtn.setEnabled(true);
                    refreshRuntimeStatus();
                    ToastUtils.showSuccess(parentWindow != null ? parentWindow : this,
                            I18nUtils.getString(I18nKeys.MCP_SELF_CHECK_OK, negotiated, finalTools, elapsedMs));
                });
            } catch (Exception ex) {
                String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
                SwingUtilities.invokeLater(() -> {
                    mcpSelfCheckBtn.setEnabled(true);
                    refreshRuntimeStatus();
                    ToastUtils.showWarning(parentWindow != null ? parentWindow : this,
                            I18nUtils.getString(I18nKeys.MCP_SELF_CHECK_FAIL, msg));
                });
            }
        });
    }

    /**
     * 刷新顶部 MCP 运行态摘要（端口状态、协议版本、已启用工具数、活跃会话数与后台作业数）。
     */
    public void refreshRuntimeStatus() {
        if (mcpRuntimeStatusArea == null) {
            return;
        }
        EmbeddedMcpHttpServer server = resolveServiceQuietly(EmbeddedMcpHttpServer.class);
        McpCapabilityRegistry registry = resolveServiceQuietly(McpCapabilityRegistry.class);
        McpBackgroundJobManager jobManager = resolveServiceQuietly(McpBackgroundJobManager.class);

        int toolCount = registry != null ? registry.listTools().size() : 0;
        int sessionCount = (server != null && server.getSessionRegistry() != null) ? server.getSessionRegistry().size() : 0;
        int runningJobs = jobManager != null ? jobManager.getRunningJobCount() : 0;

        if (server != null && server.isRunning()) {
            mcpRuntimeStatusArea.setText(I18nUtils.getString(
                    I18nKeys.MCP_SETTINGS_STATUS_RUNNING,
                    String.valueOf(server.getActivePort()),
                    AppConstants.MCP_PROTOCOL_VERSION,
                    toolCount,
                    sessionCount,
                    runningJobs
            ));
            mcpRuntimeStatusArea.setForeground(ThemeUtils.getSuccessColor());
        } else if (server != null && server.getFailedPort() > 0) {
            mcpRuntimeStatusArea.setText(I18nUtils.getString(
                    I18nKeys.MCP_SETTINGS_STATUS_PORT_CONFLICT,
                    String.valueOf(server.getFailedPort())
            ));
            mcpRuntimeStatusArea.setForeground(ThemeUtils.getDangerColor());
        } else {
            mcpRuntimeStatusArea.setText(I18nUtils.getString(
                    I18nKeys.MCP_SETTINGS_STATUS_STOPPED,
                    AppConstants.MCP_PROTOCOL_VERSION,
                    toolCount
            ));
            mcpRuntimeStatusArea.setForeground(UIManager.getColor("Label.disabledForeground"));
        }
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
                int idx = getIndexByMcpPolicy(mcp.getSecurityPolicy());
                mcpPolicySelectBtn.setSelectedIndex(idx);
                updatePolicyHintText(idx);
            }
            selectOrAddIntegerOption(mcpTimeoutSelectBtn, mcp.getCommandTimeoutSeconds());
            selectOrAddIntegerOption(mcpMaxOutputSelectBtn, mcp.getMaxOutputChars());
            if (mcpSecretRedactionCheckBox != null) {
                mcpSecretRedactionCheckBox.setSelected(mcp.isSecretRedactionEnabled());
            }
            if (mcpAutoBackupCheckBox != null) {
                mcpAutoBackupCheckBox.setSelected(mcp.isAutoBackupBeforeWrite());
            }
            if (mcpSensitiveReadGuardCheckBox != null) {
                mcpSensitiveReadGuardCheckBox.setSelected(mcp.isSensitiveReadProtection());
            }
            selectOrAddIntegerOption(mcpApprovalTimeoutSelectBtn, mcp.getApprovalTimeoutSeconds());
            selectOrAddIntegerOption(mcpLeaseMinutesSelectBtn, mcp.getApprovalLeaseMinutes());
            selectOrAddIntegerOption(mcpRateLimitSelectBtn, mcp.getMaxMutationsPerMinute());
            selectOrAddIntegerOption(mcpCircuitLimitSelectBtn, mcp.getConsecutiveBlockCircuitLimit());
            if (mcpProdPatternsField != null) {
                mcpProdPatternsField.setText(mcp.getCustomProdPatterns());
            }
            if (mcpLanScanToolCheckBox != null) {
                mcpLanScanToolCheckBox.setSelected(mcp.isLanScanToolEnabled());
            }
            if (mcpBackgroundJobsToolCheckBox != null) {
                mcpBackgroundJobsToolCheckBox.setSelected(mcp.isBackgroundJobsToolEnabled());
            }
            if (mcpBatchPlaybookToolCheckBox != null) {
                mcpBatchPlaybookToolCheckBox.setSelected(mcp.isBatchAndPlaybookToolEnabled());
            }
            if (mcpTunnelManageToolCheckBox != null) {
                mcpTunnelManageToolCheckBox.setSelected(mcp.isTunnelManageToolEnabled());
            }
        }
        refreshRuntimeStatus();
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
                if (mcpPort >= 1024 && mcpPort <= 65535) {
                    mcp.setPort(mcpPort);
                }
            } catch (NumberFormatException e) {
                log.debug("忽略非法 MCP 端口输入，保留原端口: {}", e.getMessage());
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
        if (mcpApprovalTimeoutSelectBtn != null && mcpApprovalTimeoutSelectBtn.getSelectedItem() != null) {
            mcp.setApprovalTimeoutSeconds(mcpApprovalTimeoutSelectBtn.getSelectedItem());
        }
        if (mcpLeaseMinutesSelectBtn != null && mcpLeaseMinutesSelectBtn.getSelectedItem() != null) {
            mcp.setApprovalLeaseMinutes(mcpLeaseMinutesSelectBtn.getSelectedItem());
        }
        if (mcpRateLimitSelectBtn != null && mcpRateLimitSelectBtn.getSelectedItem() != null) {
            mcp.setMaxMutationsPerMinute(mcpRateLimitSelectBtn.getSelectedItem());
        }
        if (mcpCircuitLimitSelectBtn != null && mcpCircuitLimitSelectBtn.getSelectedItem() != null) {
            mcp.setConsecutiveBlockCircuitLimit(mcpCircuitLimitSelectBtn.getSelectedItem());
        }
        if (mcpProdPatternsField != null) {
            mcp.setCustomProdPatterns(mcpProdPatternsField.getText());
        }
        if (mcpLanScanToolCheckBox != null) {
            mcp.setLanScanToolEnabled(mcpLanScanToolCheckBox.isSelected());
        }
        if (mcpBackgroundJobsToolCheckBox != null) {
            mcp.setBackgroundJobsToolEnabled(mcpBackgroundJobsToolCheckBox.isSelected());
        }
        if (mcpBatchPlaybookToolCheckBox != null) {
            mcp.setBatchAndPlaybookToolEnabled(mcpBatchPlaybookToolCheckBox.isSelected());
        }
        if (mcpTunnelManageToolCheckBox != null) {
            mcp.setTunnelManageToolEnabled(mcpTunnelManageToolCheckBox.isSelected());
        }
    }

    @Override
    public void applyToConfig(AppConfig config) {
        if (config == null) return;
        McpConfig mcp = config.getMcp();
        if (mcp == null) return;

        String previousPolicy = mcp.getSecurityPolicy();
        applyToConfigReadOnly(config);

        McpSecurityGateway gateway = resolveServiceQuietly(McpSecurityGateway.class);
        if (gateway != null) {
            if (!previousPolicy.equals(mcp.getSecurityPolicy())) {
                gateway.clearApprovalLeases();
                gateway.resetCircuitBreakers();
            }
            gateway.onMcpConfigUpdated(mcp);
        }

        try {
            EmbeddedMcpHttpServer mcpServer = resolveServiceQuietly(EmbeddedMcpHttpServer.class);
            if (mcpServer != null) {
                mcpServer.syncWithConfig(mcp);
            }
        } catch (Exception e) {
            log.warn("同步 MCP Server 配置失败: {}", e.getMessage());
        }
        refreshRuntimeStatus();
    }

    @Override
    public void resetDefaults() {
        McpConfig defaults = new McpConfig();
        if (mcpEnabledCheckBox != null) mcpEnabledCheckBox.setSelected(defaults.isEnabled());
        if (mcpPortField != null) mcpPortField.setText(String.valueOf(defaults.getPort()));
        if (mcpPolicySelectBtn != null) {
            int idx = getIndexByMcpPolicy(defaults.getSecurityPolicy());
            mcpPolicySelectBtn.setSelectedIndex(idx);
            updatePolicyHintText(idx);
        }
        selectOrAddIntegerOption(mcpTimeoutSelectBtn, defaults.getCommandTimeoutSeconds());
        selectOrAddIntegerOption(mcpMaxOutputSelectBtn, defaults.getMaxOutputChars());
        if (mcpSecretRedactionCheckBox != null) mcpSecretRedactionCheckBox.setSelected(defaults.isSecretRedactionEnabled());
        if (mcpAutoBackupCheckBox != null) mcpAutoBackupCheckBox.setSelected(defaults.isAutoBackupBeforeWrite());
        if (mcpSensitiveReadGuardCheckBox != null) mcpSensitiveReadGuardCheckBox.setSelected(defaults.isSensitiveReadProtection());
        selectOrAddIntegerOption(mcpApprovalTimeoutSelectBtn, defaults.getApprovalTimeoutSeconds());
        selectOrAddIntegerOption(mcpLeaseMinutesSelectBtn, defaults.getApprovalLeaseMinutes());
        selectOrAddIntegerOption(mcpRateLimitSelectBtn, defaults.getMaxMutationsPerMinute());
        selectOrAddIntegerOption(mcpCircuitLimitSelectBtn, defaults.getConsecutiveBlockCircuitLimit());
        if (mcpProdPatternsField != null) mcpProdPatternsField.setText(defaults.getCustomProdPatterns());
        if (mcpLanScanToolCheckBox != null) mcpLanScanToolCheckBox.setSelected(defaults.isLanScanToolEnabled());
        if (mcpBackgroundJobsToolCheckBox != null) mcpBackgroundJobsToolCheckBox.setSelected(defaults.isBackgroundJobsToolEnabled());
        if (mcpBatchPlaybookToolCheckBox != null) mcpBatchPlaybookToolCheckBox.setSelected(defaults.isBatchAndPlaybookToolEnabled());
        if (mcpTunnelManageToolCheckBox != null) mcpTunnelManageToolCheckBox.setSelected(defaults.isTunnelManageToolEnabled());
    }

    private void updatePolicyHintText(int policyIndex) {
        if (mcpPolicyHintArea == null) {
            return;
        }
        String key = switch (policyIndex) {
            case 0 -> I18nKeys.MCP_POLICY_HINT_READ_ONLY;
            case 1 -> I18nKeys.MCP_POLICY_HINT_DRAFT_ONLY;
            case 3 -> I18nKeys.MCP_POLICY_HINT_AUTO_APPROVE;
            default -> I18nKeys.MCP_POLICY_HINT_GUARDED;
        };
        mcpPolicyHintArea.setText(I18nUtils.getString(key));
    }

    private int parsePortOrDefault() {
        if (mcpPortField == null) {
            return AppConstants.DEFAULT_MCP_PORT;
        }
        try {
            int p = Integer.parseInt(mcpPortField.getText().trim());
            if (p >= 1024 && p <= 65535) {
                return p;
            }
        } catch (NumberFormatException e) {
            log.debug("解析 MCP 端口失败，回退默认端口: {}", e.getMessage());
        }
        return AppConstants.DEFAULT_MCP_PORT;
    }

    private static <T> T resolveServiceQuietly(Class<T> type) {
        try {
            return AppContext.getService(type);
        } catch (Throwable t) {
            log.debug("解析服务 {} 不可用: {}", type.getSimpleName(), t.getMessage());
            return null;
        }
    }

    private static void selectOrAddIntegerOption(DropdownSelectButton<Integer> dropdown, int value) {
        if (dropdown == null) {
            return;
        }
        for (int i = 0; i < dropdown.getItemCount(); i++) {
            Integer item = dropdown.getItemAt(i);
            if (item != null && item == value) {
                dropdown.setSelectedIndex(i);
                return;
            }
        }
        dropdown.addItem(value);
        dropdown.setSelectedItem(value);
    }

    private void addSectionSeparator(JPanel form, GridBagConstraints gbc, int row, String title, boolean first) {
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.weighty = 0;
        gbc.insets = first ? new Insets(4, 0, 8, 0) : new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(title), gbc);
    }

    private void addFieldRow(JPanel form, GridBagConstraints gbc, int row, String labelText, JComponent field) {
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.weighty = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel(labelText), gbc);

        gbc.gridx = 1;
        form.add(field, gbc);
    }

    private void addFieldHintRow(JPanel form, GridBagConstraints gbc, int row, JTextArea hintArea) {
        gbc.gridx = 1;
        gbc.gridy = row;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.weighty = 0;
        gbc.insets = new Insets(0, 0, 4, 12);
        form.add(hintArea, gbc);
    }

    private void addFullWidthCheckBoxRow(JPanel form, GridBagConstraints gbc, int row, JCheckBox cb, Insets insets) {
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.weighty = 0;
        gbc.insets = insets;
        form.add(cb, gbc);
    }

    private static JPanel createStandardRowContainer(LayoutManager layout) {
        JPanel row = new JPanel(layout);
        row.setOpaque(false);
        Dimension d = new Dimension(STANDARD_FIELD_WIDTH, ROW_HEIGHT);
        row.setPreferredSize(d);
        row.setMinimumSize(d);
        row.setMaximumSize(d);
        return row;
    }

    private static void configureStandardDropdown(DropdownSelectButton<?> dropdown) {
        Dimension d = new Dimension(STANDARD_FIELD_WIDTH, ROW_HEIGHT);
        dropdown.setPreferredSize(d);
        dropdown.setMinimumSize(d);
        dropdown.setMaximumSize(d);
        dropdown.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
    }

    private static JButton createCompactRowButton(String text, int prefWidth) {
        JButton btn = new JButton(text);
        btn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        btn.setPreferredSize(new Dimension(prefWidth, ROW_HEIGHT));
        btn.setMinimumSize(new Dimension(64, ROW_HEIGHT));
        btn.setMaximumSize(new Dimension(STANDARD_FIELD_WIDTH, ROW_HEIGHT));
        btn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private static JCheckBox createCheckBox(String text, float fontSize) {
        JCheckBox cb = new JCheckBox(text);
        cb.setFont(FontUtils.getUIFont(Font.PLAIN, fontSize));
        cb.setOpaque(false);
        cb.putClientProperty(FlatClientProperties.STYLE,
                "icon.borderColor: #8C959F; icon.background: #1E1F22; "
                        + "icon.selectedBackground: #3574F0; icon.selectedBorderColor: #3574F0; "
                        + "icon.checkmarkColor: #FFFFFF;");
        return cb;
    }

    private static JTextArea createWrappingHintArea(String text, int maxWidth) {
        JTextArea area = new JTextArea(text) {
            @Override
            public Dimension getPreferredSize() {
                setSize(maxWidth, Integer.MAX_VALUE);
                Dimension pref = super.getPreferredSize();
                return new Dimension(maxWidth, Math.max(16, pref.height));
            }

            @Override
            public Dimension getMinimumSize() {
                Dimension pref = getPreferredSize();
                return new Dimension(Math.min(maxWidth, 240), pref.height);
            }
        };
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        area.setForeground(UIManager.getColor("Label.disabledForeground"));
        area.setMargin(new Insets(0, 0, 0, 0));
        area.setBorder(BorderFactory.createEmptyBorder());
        return area;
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
        Dimension d = new Dimension(STANDARD_LABEL_WIDTH, ROW_HEIGHT);
        label.setPreferredSize(d);
        label.setMinimumSize(d);
        return label;
    }

    public static McpClientConfigFormat getClientFormatByIndex(int index) {
        return switch (index) {
            case 1 -> McpClientConfigFormat.CODEX_TOML;
            case 2 -> McpClientConfigFormat.CLAUDE_CODE_CLI;
            default -> McpClientConfigFormat.CURSOR_JSON;
        };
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

    // ==================== 供外部测试或 SettingsDialog 委托访问的 Getter ====================

    public JTextArea getMcpRuntimeStatusArea() {
        return mcpRuntimeStatusArea;
    }

    public JCheckBox getMcpEnabledCheckBox() {
        return mcpEnabledCheckBox;
    }

    public JTextField getMcpPortField() {
        return mcpPortField;
    }

    public JTextField getMcpAuthTokenField() {
        return mcpAuthTokenField;
    }

    public DropdownSelectButton<String> getMcpClientFormatSelectBtn() {
        return mcpClientFormatSelectBtn;
    }

    public DropdownSelectButton<String> getMcpPolicySelectBtn() {
        return mcpPolicySelectBtn;
    }

    public JButton getMcpCopyConfigBtn() {
        return mcpCopyConfigBtn;
    }

    public JButton getMcpUsageGuideBtn() {
        return mcpUsageGuideBtn;
    }

    public JButton getMcpSelfCheckBtn() {
        return mcpSelfCheckBtn;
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

    public DropdownSelectButton<Integer> getMcpApprovalTimeoutSelectBtn() {
        return mcpApprovalTimeoutSelectBtn;
    }

    public DropdownSelectButton<Integer> getMcpLeaseMinutesSelectBtn() {
        return mcpLeaseMinutesSelectBtn;
    }

    public DropdownSelectButton<Integer> getMcpRateLimitSelectBtn() {
        return mcpRateLimitSelectBtn;
    }

    public DropdownSelectButton<Integer> getMcpCircuitLimitSelectBtn() {
        return mcpCircuitLimitSelectBtn;
    }

    public JTextField getMcpProdPatternsField() {
        return mcpProdPatternsField;
    }

    public JCheckBox getMcpLanScanToolCheckBox() {
        return mcpLanScanToolCheckBox;
    }

    public JCheckBox getMcpBackgroundJobsToolCheckBox() {
        return mcpBackgroundJobsToolCheckBox;
    }

    public JCheckBox getMcpBatchPlaybookToolCheckBox() {
        return mcpBatchPlaybookToolCheckBox;
    }

    public JCheckBox getMcpTunnelManageToolCheckBox() {
        return mcpTunnelManageToolCheckBox;
    }
}
