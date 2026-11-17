package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.PortForwardRule;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.config.SessionManager;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.model.domain.ValidationResult;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.WindowUtils;
import org.apache.sshd.common.util.net.SshdSocketAddress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.WindowConstants;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.util.ArrayList;
import java.util.List;

/**
 * 可视化 SSH 端口转发隧道配置与实时管理对话框。
 * <p>
 * 支持三种标准 SSH 隧道模式：
 * <ul>
 *   <li>本地转发 (-L)：将本机监听端口流量通过 SSH 隧道转发至远端目标地址</li>
 *   <li>远程转发 (-R)：将远端服务器监听端口流量通过 SSH 隧道转发回本机可达地址</li>
 *   <li>动态代理 (-D)：在本机启动 SOCKS5 动态代理服务器</li>
 * </ul>
 * 同时支持离线会话规则预设与在线运行时一键启停隧道。
 */
public class PortForwardDialog extends JDialog {
    private static final Logger log = LoggerFactory.getLogger(PortForwardDialog.class);

    private final List<PortForwardRule> workingRules = new ArrayList<>();
    private final SessionConfig liveSessionConfig;
    private final SshService liveSshService;
    private boolean confirmed = false;

    private DialogTitleBarPanel titleBarPanel;
    private JTable ruleTable;
    private RuleTableModel tableModel;

    private JTextField nameField;
    private DropdownSelectButton<String> typeSelectBtn;
    private JTextField bindHostField;
    private JTextField bindPortField;
    private JLabel lblTargetHost;
    private JTextField targetHostField;
    private JLabel lblTargetPort;
    private JTextField targetPortField;
    private JCheckBox autoStartCheck;

    private JButton addRuleBtn;
    private JButton toggleTunnelBtn;
    private JButton deleteRuleBtn;
    private JButton cancelBtn;
    private JButton okBtn;

    public PortForwardDialog(Window owner, List<PortForwardRule> initialRules,
                             SessionConfig liveSessionConfig, SshService liveSshService) {
        super(owner, I18nUtils.getString(I18nKeys.PORT_FORWARD_DIALOG_TITLE), ModalityType.APPLICATION_MODAL);
        this.liveSessionConfig = liveSessionConfig;
        this.liveSshService = liveSshService;
        if (initialRules != null) {
            for (PortForwardRule r : initialRules) {
                if (r != null) {
                    this.workingRules.add(r.copy());
                }
            }
        }
        initUI();
        initEvents();
    }

    /**
     * 打开会话配置态端口转发编辑弹窗
     *
     * @param owner        父级窗口
     * @param currentRules 当前规则集合
     * @return 若用户点击确定则返回更新后的规则列表，若取消则返回 null
     */
    public static List<PortForwardRule> showConfigDialog(Window owner, List<PortForwardRule> currentRules) {
        PortForwardDialog dialog = new PortForwardDialog(owner, currentRules, null, null);
        dialog.setVisible(true);
        return dialog.confirmed ? dialog.getWorkingRules() : null;
    }

    /**
     * 打开在线 SSH 会话的实时端口转发隧道管理弹窗
     *
     * @param owner         父级窗口
     * @param sessionConfig 当前关联的会话配置
     * @param sshService    当前活动 SSH 服务实例
     */
    public static void showLiveDialog(Window owner, SessionConfig sessionConfig, SshService sshService) {
        List<PortForwardRule> rules = sessionConfig != null ? sessionConfig.getPortForwardRules() : new ArrayList<>();
        PortForwardDialog dialog = new PortForwardDialog(owner, rules, sessionConfig, sshService);
        dialog.setVisible(true);
    }

    private void initUI() {
        setSize(680, 480);
        setLocationRelativeTo(getOwner());
        setResizable(false);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        WindowUtils.installEscapeCloseOperation(this);

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        getContentPane().setLayout(new BorderLayout(0, 0));

        String titleText = I18nUtils.getString(I18nKeys.PORT_FORWARD_DIALOG_TITLE);
        if (liveSessionConfig != null && liveSessionConfig.getDisplayName() != null) {
            titleText += " — " + liveSessionConfig.getDisplayName();
        }
        titleBarPanel = new DialogTitleBarPanel(this, titleText);
        getContentPane().add(titleBarPanel, BorderLayout.NORTH);

        JPanel centerPanel = new JPanel(new BorderLayout(0, 10));
        centerPanel.setOpaque(false);
        centerPanel.setBorder(new EmptyBorder(12, 20, 10, 20));

        // 1. 顶部新增规则表单区
        JPanel addFormPanel = createAddRuleFormPanel();
        centerPanel.add(addFormPanel, BorderLayout.NORTH);

        // 2. 中部规则列表表格
        tableModel = new RuleTableModel();
        ruleTable = new JTable(tableModel);
        ruleTable.setOpaque(false);
        ruleTable.setRowHeight(28);
        ruleTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        ruleTable.setShowGrid(false);
        ruleTable.setIntercellSpacing(new Dimension(0, 0));
        ruleTable.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        ruleTable.getTableHeader().setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        ruleTable.getTableHeader().setReorderingAllowed(false);

        ruleTable.getColumnModel().getColumn(0).setPreferredWidth(110);
        ruleTable.getColumnModel().getColumn(1).setPreferredWidth(65);
        ruleTable.getColumnModel().getColumn(2).setPreferredWidth(135);
        ruleTable.getColumnModel().getColumn(3).setPreferredWidth(135);
        ruleTable.getColumnModel().getColumn(4).setPreferredWidth(65);
        ruleTable.getColumnModel().getColumn(5).setPreferredWidth(130);

        DefaultTableCellRenderer statusRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value,
                                                           boolean isSelected, boolean hasFocus, int row, int column) {
                JLabel lbl = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                String text = value != null ? value.toString() : "";
                if (!isSelected) {
                    if (text.startsWith("●")) {
                        lbl.setForeground(new Color(0x10, 0xB9, 0x81));
                    } else {
                        lbl.setForeground(UIManagerColorHelper.getMutedForeground());
                    }
                }
                return lbl;
            }
        };
        ruleTable.getColumnModel().getColumn(5).setCellRenderer(statusRenderer);

        JScrollPane scrollPane = new JScrollPane(ruleTable) {
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                try {
                    g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    if (hasWp) {
                        g2.setColor(ThemeUtils.getGlassCardBackground());
                    } else {
                        g2.setColor(ThemeUtils.isDark() ? new Color(24, 26, 32) : new Color(248, 250, 252));
                    }
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true),
                new EmptyBorder(2, 2, 2, 2)
        ));
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);
        centerPanel.add(scrollPane, BorderLayout.CENTER);

        getContentPane().add(centerPanel, BorderLayout.CENTER);

        // 3. 底部操作按钮区
        JPanel bottomBar = new JPanel(new BorderLayout());
        bottomBar.setOpaque(false);
        bottomBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(10, 20, 10, 20)
        ));

        JPanel leftActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftActions.setOpaque(false);

        toggleTunnelBtn = new JButton(I18nUtils.getString(I18nKeys.PORT_FORWARD_BTN_TOGGLE));
        toggleTunnelBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        toggleTunnelBtn.setFocusable(false);
        toggleTunnelBtn.setVisible(liveSshService != null);

        deleteRuleBtn = new JButton(I18nUtils.getString(I18nKeys.PORT_FORWARD_BTN_DELETE),
                AppIcons.TAG_MINUS.get(AppIcons.SIZE_SMALL));
        deleteRuleBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        deleteRuleBtn.setFocusable(false);

        leftActions.add(toggleTunnelBtn);
        leftActions.add(deleteRuleBtn);
        bottomBar.add(leftActions, BorderLayout.WEST);

        JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightActions.setOpaque(false);

        cancelBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        cancelBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        cancelBtn.setFocusable(false);
        cancelBtn.setVisible(liveSshService == null);

        okBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_OK));
        okBtn.putClientProperty("JButton.buttonType", "default");
        okBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        okBtn.setFocusable(false);

        rightActions.add(cancelBtn);
        rightActions.add(okBtn);
        bottomBar.add(rightActions, BorderLayout.EAST);

        getContentPane().add(bottomBar, BorderLayout.SOUTH);
        DialogWallpaperSupport.install(this);
        updateTargetFieldsVisibility();
    }

    private JPanel createAddRuleFormPanel() {
        JPanel form = new JPanel(new GridBagLayout()) {
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                try {
                    g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    if (hasWp) {
                        g2.setColor(ThemeUtils.getGlassCardBackground());
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    }
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        form.setOpaque(false);
        form.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true),
                new EmptyBorder(8, 10, 8, 10)
        ));

        // 第一行：类型 + 名称 + 自动启动
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(3, 4, 3, 4);
        gbc.anchor = GridBagConstraints.WEST;

        gbc.gridx = 0;
        gbc.gridy = 0;
        form.add(new JLabel(I18nUtils.getString(I18nKeys.PORT_FORWARD_LABEL_TYPE)), gbc);

        typeSelectBtn = new DropdownSelectButton<>();
        typeSelectBtn.addItem(I18nUtils.getString(I18nKeys.PORT_FORWARD_TYPE_LOCAL));
        typeSelectBtn.addItem(I18nUtils.getString(I18nKeys.PORT_FORWARD_TYPE_REMOTE));
        typeSelectBtn.addItem(I18nUtils.getString(I18nKeys.PORT_FORWARD_TYPE_DYNAMIC));
        typeSelectBtn.setSelectedIndex(0);

        gbc.gridx = 1;
        gbc.gridwidth = 3;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 0.6;
        form.add(typeSelectBtn, gbc);

        gbc.gridx = 4;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        form.add(new JLabel(I18nUtils.getString(I18nKeys.PORT_FORWARD_LABEL_NAME)), gbc);

        nameField = new JTextField("Tunnel-1");
        gbc.gridx = 5;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 0.4;
        form.add(nameField, gbc);

        // 第二行：监听主机 + 监听端口 + 目标主机 + 目标端口
        gbc.gridy = 1;
        gbc.gridx = 0;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        form.add(new JLabel(I18nUtils.getString(I18nKeys.PORT_FORWARD_LABEL_BIND_HOST)), gbc);

        bindHostField = new JTextField("127.0.0.1");
        gbc.gridx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 0.3;
        form.add(bindHostField, gbc);

        gbc.gridx = 2;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        form.add(new JLabel(I18nUtils.getString(I18nKeys.PORT_FORWARD_LABEL_BIND_PORT)), gbc);

        bindPortField = new JTextField("8080");
        gbc.gridx = 3;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 0.2;
        form.add(bindPortField, gbc);

        lblTargetHost = new JLabel(I18nUtils.getString(I18nKeys.PORT_FORWARD_LABEL_TARGET_HOST));
        gbc.gridx = 4;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        form.add(lblTargetHost, gbc);

        targetHostField = new JTextField("127.0.0.1");
        gbc.gridx = 5;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 0.35;
        form.add(targetHostField, gbc);

        // 第三行：目标端口 + 自动启动复选框 + 新增按钮
        gbc.gridy = 2;
        gbc.gridx = 0;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        lblTargetPort = new JLabel(I18nUtils.getString(I18nKeys.PORT_FORWARD_LABEL_TARGET_PORT));
        form.add(lblTargetPort, gbc);

        targetPortField = new JTextField("80");
        gbc.gridx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 0.25;
        form.add(targetPortField, gbc);

        autoStartCheck = new JCheckBox(I18nUtils.getString(I18nKeys.PORT_FORWARD_CHECK_AUTO_START), true);
        autoStartCheck.setOpaque(false);
        autoStartCheck.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        gbc.gridx = 2;
        gbc.gridwidth = 3;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        form.add(autoStartCheck, gbc);

        addRuleBtn = new JButton(I18nUtils.getString(I18nKeys.PORT_FORWARD_BTN_ADD),
                AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_SMALL));
        addRuleBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        addRuleBtn.setFocusable(false);
        gbc.gridx = 5;
        gbc.gridwidth = 1;
        gbc.anchor = GridBagConstraints.EAST;
        form.add(addRuleBtn, gbc);

        return form;
    }

    private void updateTargetFieldsVisibility() {
        boolean isDynamic = typeSelectBtn != null && typeSelectBtn.getSelectedIndex() == 2;
        if (lblTargetHost != null) lblTargetHost.setEnabled(!isDynamic);
        if (targetHostField != null) targetHostField.setEnabled(!isDynamic);
        if (lblTargetPort != null) lblTargetPort.setEnabled(!isDynamic);
        if (targetPortField != null) targetPortField.setEnabled(!isDynamic);
    }

    private void initEvents() {
        typeSelectBtn.addActionListener(e -> updateTargetFieldsVisibility());
        addRuleBtn.addActionListener(e -> addNewRule());
        deleteRuleBtn.addActionListener(e -> deleteSelectedRule());
        toggleTunnelBtn.addActionListener(e -> toggleSelectedTunnel());
        cancelBtn.addActionListener(e -> {
            confirmed = false;
            dispose();
        });
        okBtn.addActionListener(e -> {
            confirmed = true;
            if (liveSessionConfig != null) {
                persistLiveSessionRules();
            }
            dispose();
        });
    }

    private void addNewRule() {
        int bindPort;
        try {
            bindPort = Integer.parseInt(bindPortField.getText().trim());
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this,
                    I18nUtils.getString(I18nKeys.PORT_FORWARD_ERR_INVALID_RULE),
                    I18nUtils.getString(I18nKeys.COMMON_ERROR),
                    JOptionPane.ERROR_MESSAGE);
            return;
        }

        int typeIdx = typeSelectBtn.getSelectedIndex();
        PortForwardRule.ForwardType type = switch (typeIdx) {
            case 1 -> PortForwardRule.ForwardType.REMOTE;
            case 2 -> PortForwardRule.ForwardType.DYNAMIC;
            default -> PortForwardRule.ForwardType.LOCAL;
        };

        int targetPort = 0;
        String targetHost = targetHostField.getText().trim();
        if (type != PortForwardRule.ForwardType.DYNAMIC) {
            try {
                targetPort = Integer.parseInt(targetPortField.getText().trim());
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(this,
                        I18nUtils.getString(I18nKeys.PORT_FORWARD_ERR_INVALID_RULE),
                        I18nUtils.getString(I18nKeys.COMMON_ERROR),
                        JOptionPane.ERROR_MESSAGE);
                return;
            }
        }

        String name = nameField.getText().trim();
        if (name.isEmpty()) {
            name = type.name() + "-" + bindPort;
        }
        String bindHost = bindHostField.getText().trim();
        if (bindHost.isEmpty()) {
            bindHost = "127.0.0.1";
        }

        PortForwardRule rule = new PortForwardRule(
                name, type, bindHost, bindPort, targetHost, targetPort, autoStartCheck.isSelected());
        ValidationResult validation = rule.validate();
        if (!validation.isValid()) {
            JOptionPane.showMessageDialog(this,
                    I18nUtils.getString(I18nKeys.PORT_FORWARD_ERR_INVALID_RULE),
                    I18nUtils.getString(I18nKeys.COMMON_ERROR),
                    JOptionPane.ERROR_MESSAGE);
            return;
        }

        workingRules.add(rule);
        if (liveSshService != null && liveSshService.isConnected() && rule.isAutoStart()) {
            try {
                SshdSocketAddress bound = liveSshService.startPortForwarding(rule);
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.PORT_FORWARD_TOAST_STARTED, bound.toString()));
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this,
                        ex.getMessage(),
                        I18nUtils.getString(I18nKeys.COMMON_ERROR),
                        JOptionPane.ERROR_MESSAGE);
            }
        }
        if (liveSessionConfig != null) {
            persistLiveSessionRules();
        }
        tableModel.fireTableDataChanged();
        int lastIdx = workingRules.size() - 1;
        if (lastIdx >= 0) {
            ruleTable.setRowSelectionInterval(lastIdx, lastIdx);
        }
        nameField.setText("Tunnel-" + (workingRules.size() + 1));
    }

    private void deleteSelectedRule() {
        int row = ruleTable.getSelectedRow();
        if (row < 0 || row >= workingRules.size()) {
            return;
        }
        PortForwardRule rule = workingRules.remove(row);
        if (liveSshService != null && rule != null && liveSshService.isPortForwardingActive(rule.getId())) {
            try {
                liveSshService.stopPortForwarding(rule.getId());
            } catch (Exception e) {
                log.debug("停止端口转发异常 [{}]: {}", rule.getId(), e.getMessage());
            }
        }
        if (liveSessionConfig != null) {
            persistLiveSessionRules();
        }
        tableModel.fireTableDataChanged();
    }

    private void toggleSelectedTunnel() {
        if (liveSshService == null || !liveSshService.isConnected()) {
            return;
        }
        int row = ruleTable.getSelectedRow();
        if (row < 0 || row >= workingRules.size()) {
            return;
        }
        PortForwardRule rule = workingRules.get(row);
        try {
            if (liveSshService.isPortForwardingActive(rule.getId())) {
                liveSshService.stopPortForwarding(rule.getId());
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.PORT_FORWARD_TOAST_STOPPED, rule.toSummaryString()));
            } else {
                SshdSocketAddress bound = liveSshService.startPortForwarding(rule);
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.PORT_FORWARD_TOAST_STARTED, bound.toString()));
            }
            tableModel.fireTableRowsUpdated(row, row);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    ex.getMessage(),
                    I18nUtils.getString(I18nKeys.COMMON_ERROR),
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private void persistLiveSessionRules() {
        if (liveSessionConfig == null) {
            return;
        }
        liveSessionConfig.setPortForwardRules(workingRules);
        try {
            SessionRepository repo = AppContext.getService(SessionRepository.class);
            if (repo != null) {
                repo.save(liveSessionConfig);
                return;
            }
        } catch (Exception e) {
            log.debug("通过 SessionRepository 持久化端口转发规则异常: {}", e.getMessage());
        }
        List<SessionConfig> all = SessionManager.loadSessions();
        all.removeIf(s -> s.getId().equals(liveSessionConfig.getId()));
        all.add(liveSessionConfig);
        SessionManager.saveSessions(all);
    }

    public List<PortForwardRule> getWorkingRules() {
        List<PortForwardRule> copy = new ArrayList<>();
        for (PortForwardRule r : workingRules) {
            if (r != null) {
                copy.add(r.copy());
            }
        }
        return copy;
    }

    public JTable getRuleTable() {
        return ruleTable;
    }

    public JButton getAddRuleBtn() {
        return addRuleBtn;
    }

    public JButton getToggleTunnelBtn() {
        return toggleTunnelBtn;
    }

    public JButton getDeleteRuleBtn() {
        return deleteRuleBtn;
    }

    private static class UIManagerColorHelper {
        static Color getMutedForeground() {
            return ThemeUtils.isDark() ? new Color(0x9D, 0xA0, 0xA8) : new Color(0x6C, 0x70, 0x7E);
        }
    }

    private class RuleTableModel extends AbstractTableModel {
        private final String[] columns = {
                I18nUtils.getString(I18nKeys.PORT_FORWARD_COL_NAME),
                I18nUtils.getString(I18nKeys.PORT_FORWARD_COL_TYPE),
                I18nUtils.getString(I18nKeys.PORT_FORWARD_COL_BIND),
                I18nUtils.getString(I18nKeys.PORT_FORWARD_COL_TARGET),
                I18nUtils.getString(I18nKeys.PORT_FORWARD_COL_AUTO),
                I18nUtils.getString(I18nKeys.PORT_FORWARD_COL_STATUS)
        };

        @Override
        public int getRowCount() {
            return workingRules.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Class<?> getColumnClass(int columnIndex) {
            return columnIndex == 4 ? Boolean.class : String.class;
        }

        @Override
        public boolean isCellEditable(int rowIndex, int columnIndex) {
            return columnIndex == 4;
        }

        @Override
        public void setValueAt(Object aValue, int rowIndex, int columnIndex) {
            if (columnIndex == 4 && rowIndex >= 0 && rowIndex < workingRules.size() && aValue instanceof Boolean b) {
                workingRules.get(rowIndex).setAutoStart(b);
                if (liveSessionConfig != null) {
                    persistLiveSessionRules();
                }
                fireTableCellUpdated(rowIndex, columnIndex);
            }
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            if (rowIndex < 0 || rowIndex >= workingRules.size()) {
                return null;
            }
            PortForwardRule r = workingRules.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> r.getName();
                case 1 -> switch (r.getEffectiveType()) {
                    case REMOTE -> "-R (远程)";
                    case DYNAMIC -> "-D (SOCKS5)";
                    default -> "-L (本地)";
                };
                case 2 -> r.getEffectiveBindHost() + ":" + r.getBindPort();
                case 3 -> r.getEffectiveType() == PortForwardRule.ForwardType.DYNAMIC
                        ? "SOCKS5 Dynamic"
                        : (r.getEffectiveTargetHost() + ":" + r.getTargetPort());
                case 4 -> r.isAutoStart();
                case 5 -> {
                    if (liveSshService != null) {
                        SshService.ActivePortForward active = liveSshService.getActivePortForward(r.getId());
                        if (active != null && liveSshService.isConnected()) {
                            String addr = active.getBoundAddress() != null
                                    ? active.getBoundAddress().getHostName() + ":" + active.getBoundAddress().getPort()
                                    : (r.getEffectiveBindHost() + ":" + r.getBindPort());
                            yield I18nUtils.getString(I18nKeys.PORT_FORWARD_STATUS_ACTIVE, addr);
                        }
                        yield I18nUtils.getString(I18nKeys.PORT_FORWARD_STATUS_STOPPED);
                    }
                    yield I18nUtils.getString(I18nKeys.PORT_FORWARD_STATUS_CONFIGURED);
                }
                default -> "";
            };
        }
    }
}
