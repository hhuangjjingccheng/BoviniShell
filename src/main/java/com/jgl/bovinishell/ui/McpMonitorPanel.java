package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.core.event.McpAuditEvent;
import com.jgl.bovinishell.core.event.McpServerStateEvent;
import com.jgl.bovinishell.core.event.OpenLocalFileEvent;
import com.jgl.bovinishell.mcp.logging.McpOperationFileLogger;
import com.jgl.bovinishell.mcp.security.McpAuditRecord;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.mcp.security.McpSecurityPolicy;
import com.jgl.bovinishell.mcp.server.EmbeddedMcpHttpServer;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.dialog.McpUsageGuideDialog;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneLayout;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.HierarchyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.beans.Beans;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Window;

/**
 * 右侧 MCP 服务与安全审计监控面板 (McpMonitorPanel)。
 * <p>
 * 负责实时展示内置 MCP Server 运行状态、一键复制 AI 客户端接入 JSON 配置，
 * 并流式呈现 AI 工具调用的实时安全审计流水卡片（包含只读放行、人工授权、草稿注入与高危拦截）。
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class McpMonitorPanel extends RoundedCardPanel implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(McpMonitorPanel.class);
    private JLabel titleLabel;
    private JButton guideBtn;
    private JLabel statusBadgeLabel;
    private JButton policyQuickBtn;
    private JLabel auditTitleLabel;
    private JButton clearBtn;
    private JPanel listPanel;
    private JScrollPane scroll;
    private JPanel emptyPanel;
    private final List<McpAuditRecord> records = new ArrayList<>();

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public McpMonitorPanel() {
        initComponents();
        initData();
        if (!Beans.isDesignTime()) {
            initEvents();
            AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO).addChangeListener(this::repaint);
        }
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        setLayout(new BorderLayout());

        // 1. 顶部主标题栏 ("MCP 服务"，严格对齐 NotificationPanel 标题条结构)
        JPanel topHeader = new JPanel(new BorderLayout());
        topHeader.setOpaque(false);
        topHeader.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        topHeader.setBorder(ThemeUtils.createHeaderBorder());

        titleLabel = new JLabel(I18nUtils.getString(I18nKeys.MCP_TITLE));
        titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        topHeader.add(titleLabel, BorderLayout.WEST);

        guideBtn = createToolbarLinkButton(I18nUtils.getString(I18nKeys.MCP_GUIDE_BTN));
        guideBtn.setToolTipText(I18nUtils.getString(I18nKeys.MCP_GUIDE_BTN_TOOLTIP));
        // topHeader 净内容高 28px（ThemeUtils.createHeaderBorder 已对称预留顶部 1px 高光与底部 1px 分割线）；
        // 通过上下对称 4px 留白使按钮高 20px（与下方「清空日志」一致）且在净内容区严格居中
        JPanel guideBtnWrapper = new JPanel(new BorderLayout());
        guideBtnWrapper.setOpaque(false);
        guideBtnWrapper.setBorder(new EmptyBorder(4, 0, 4, 0));
        guideBtnWrapper.add(guideBtn, BorderLayout.CENTER);
        topHeader.add(guideBtnWrapper, BorderLayout.EAST);

        // 2. 标题区域下方独立状态行 (左侧: 运行状态徽标, 右侧: 安全策略快捷切换 / 一键只读止血开关)
        JPanel statusHeader = new JPanel(new BorderLayout());
        statusHeader.setOpaque(false);
        statusHeader.setPreferredSize(new Dimension(-1, 28));
        statusHeader.setBorder(new EmptyBorder(4, 12, 4, 12));

        statusBadgeLabel = new JLabel("○ " + I18nUtils.getString(I18nKeys.MCP_STATUS_STOPPED));
        statusBadgeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        statusBadgeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        statusBadgeLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        statusHeader.add(statusBadgeLabel, BorderLayout.WEST);

        policyQuickBtn = createToolbarLinkButton(I18nUtils.getString(I18nKeys.MCP_POLICY_SHORT_GUARDED) + " ▾");
        policyQuickBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        policyQuickBtn.setToolTipText(I18nUtils.getString(I18nKeys.MCP_POLICY_QUICK_TOOLTIP));
        statusHeader.add(policyQuickBtn, BorderLayout.EAST);

        // 3. 下方审计日志操作工具栏 (左侧: "MCP 实时调用审计日志", 右侧: "清空日志")
        JPanel subHeader = new JPanel(new BorderLayout());
        subHeader.setOpaque(false);
        subHeader.setPreferredSize(new Dimension(-1, 28));
        subHeader.setBorder(new EmptyBorder(2, 12, 6, 12));

        auditTitleLabel = new JLabel(I18nUtils.getString(I18nKeys.MCP_AUDIT_TITLE));
        auditTitleLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        auditTitleLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        subHeader.add(auditTitleLabel, BorderLayout.WEST);

        clearBtn = createToolbarLinkButton(I18nUtils.getString(I18nKeys.MCP_AUDIT_CLEAR));
        subHeader.add(clearBtn, BorderLayout.EAST);

        JPanel headerContainer = new JPanel();
        headerContainer.setLayout(new BoxLayout(headerContainer, BoxLayout.Y_AXIS));
        headerContainer.setOpaque(false);
        headerContainer.add(topHeader);
        headerContainer.add(statusHeader);
        headerContainer.add(subHeader);
        add(headerContainer, BorderLayout.NORTH);

        // 3. 审计卡片列表滚动容器
        listPanel = new ScrollableListPanel();
        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));
        listPanel.setOpaque(false);
        listPanel.setBorder(new EmptyBorder(2, 10, 10, 10));

        scroll = new JScrollPane(listPanel) {
            @Override
            public boolean isOptimizedDrawingEnabled() {
                return false;
            }

            @Override
            public void setLayout(LayoutManager layout) {
                super.setLayout(new OverlayScrollPaneLayout());
            }
        };
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setLayout(new OverlayScrollPaneLayout());
        ScrollBarUtils.applyIdeaScrollBar(scroll);

        scroll.getViewport().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                listPanel.revalidate();
                listPanel.repaint();
            }
        });
        add(scroll, BorderLayout.CENTER);

        // 4. 初始化空状态视图
        emptyPanel = createEmptyPanel();
    }

    /**
     * 创建与「清空日志」完全一致样式的轻量级蓝色文字工具栏按钮（含统一圆角与悬停效果）。
     */
    private static JButton createToolbarLinkButton(String text) {
        JButton btn = new JButton(text);
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.putClientProperty(FlatClientProperties.STYLE, "arc: 4; margin: 1,4,1,4;");
        btn.setFocusable(false);
        btn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        btn.setForeground(ThemeUtils.getInfoColor());
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    /**
     * 初始化运行状态与历史审计记录
     */
    private void initData() {
        if (Beans.isDesignTime()) {
            records.add(new McpAuditRecord("10:30:00", "bovini_list_sessions", "LocalShell", "{}", "ALLOWED", 12L));
            rebuildList();
            return;
        }
        refreshServerStatus();
        try {
            McpSecurityGateway gateway = AppContext.getService(McpSecurityGateway.class);
            if (gateway != null) {
                records.clear();
                records.addAll(gateway.getAuditHistory());
            }
        } catch (Throwable t) {
            log.debug("刷新 MCP 审计日志历史失败: {}", t.getMessage());
        }
        rebuildList();
    }

    /**
     * 绑定运行时按钮与 EventBus 订阅事件
     */
    private void initEvents() {
        guideBtn.addActionListener(e -> showUsageGuideDialog());
        policyQuickBtn.addActionListener(e -> showPolicyQuickMenu());
        clearBtn.addActionListener(e -> clearAuditLogs());
        statusBadgeLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                toggleServerState();
            }
        });

        try {
            EventBusManager.subscribeWeak(this, McpAuditEvent.class, event -> {
                if (event != null && event.getRecord() != null) {
                    if (SwingUtilities.isEventDispatchThread()) {
                        addAuditRecord(event.getRecord());
                    } else {
                        SwingUtilities.invokeLater(() -> addAuditRecord(event.getRecord()));
                    }
                }
            });
            EventBusManager.subscribeWeak(this, McpServerStateEvent.class, event -> {
                if (SwingUtilities.isEventDispatchThread()) {
                    refreshServerStatus();
                } else {
                    SwingUtilities.invokeLater(this::refreshServerStatus);
                }
            });
            EventBusManager.subscribeWeak(this, AppConfigChangedEvent.class, event -> {
                AppConfig changedCfg = event != null ? event.getConfig() : null;
                if (SwingUtilities.isEventDispatchThread()) {
                    refreshServerStatus(changedCfg);
                } else {
                    SwingUtilities.invokeLater(() -> refreshServerStatus(changedCfg));
                }
            });
            addHierarchyListener(e -> {
                if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing()) {
                    refreshServerStatus();
                }
            });
        } catch (Throwable t) {
            log.debug("初始化 MCP 监控事件订阅失败: {}", t.getMessage());
        }
    }

    /**
     * 刷新顶部 MCP Server 运行状态徽标
     */
    @Override
    public void refreshTheme() {
        if (titleLabel != null) {
            titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        }
        if (guideBtn != null) {
            guideBtn.setForeground(ThemeUtils.getInfoColor());
        }
        if (clearBtn != null) {
            clearBtn.setForeground(ThemeUtils.getInfoColor());
        }
        refreshServerStatus();
        refreshPolicyBadge();
        repaint();
    }

    public void refreshServerStatus() {
        refreshServerStatus(null);
    }

    public void refreshServerStatus(AppConfig configOverride) {
        boolean running = false;
        int port = AppConstants.DEFAULT_MCP_PORT;
        String errorMessage = null;
        int failedPort = 0;
        try {
            EmbeddedMcpHttpServer server = AppContext.getService(EmbeddedMcpHttpServer.class);
            if (server != null) {
                running = server.isRunning();
                port = server.getActivePort();
                errorMessage = server.getLastErrorMessage();
                failedPort = server.getFailedPort();
            }
        } catch (Throwable t) {
            log.debug("获取 MCP Server 状态失败: {}", t.getMessage());
        }
        if (running) {
            statusBadgeLabel.setText("● " + I18nUtils.getString(I18nKeys.MCP_STATUS_RUNNING, String.valueOf(port)));
            statusBadgeLabel.setForeground(ThemeUtils.getSuccessColor());
            statusBadgeLabel.setToolTipText("http://" + AppConstants.DEFAULT_MCP_HOST + ":" + port + "/mcp");
        } else if (errorMessage != null && !errorMessage.isBlank()) {
            int displayPort = failedPort > 0 ? failedPort : port;
            statusBadgeLabel.setText("⚠ " + I18nUtils.getString(I18nKeys.MCP_STATUS_PORT_OCCUPIED, String.valueOf(displayPort)));
            statusBadgeLabel.setForeground(ThemeUtils.getWarningColor());
            statusBadgeLabel.setToolTipText(I18nUtils.getString(I18nKeys.MCP_STATUS_PORT_OCCUPIED_TIP, String.valueOf(displayPort)));
        } else {
            statusBadgeLabel.setText("○ " + I18nUtils.getString(I18nKeys.MCP_STATUS_STOPPED));
            statusBadgeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
            statusBadgeLabel.setToolTipText(null);
        }
        refreshPolicyBadge(configOverride);
    }

    /**
     * 刷新状态栏右侧当前 MCP 安全策略快捷切换按钮文案与语义色。
     */
    public void refreshPolicyBadge() {
        refreshPolicyBadge(null);
    }

    public void refreshPolicyBadge(AppConfig configOverride) {
        if (policyQuickBtn == null) {
            return;
        }
        McpSecurityPolicy policy = resolveCurrentSecurityPolicy(configOverride);
        String shortLabel = switch (policy) {
            case READ_ONLY -> I18nUtils.getString(I18nKeys.MCP_POLICY_SHORT_READ_ONLY);
            case DRAFT_ONLY -> I18nUtils.getString(I18nKeys.MCP_POLICY_SHORT_DRAFT_ONLY);
            case GUARDED -> I18nUtils.getString(I18nKeys.MCP_POLICY_SHORT_GUARDED);
            case AUTO_APPROVE -> I18nUtils.getString(I18nKeys.MCP_POLICY_SHORT_AUTO_APPROVE);
        };
        Color color = switch (policy) {
            case READ_ONLY -> ThemeUtils.getWarningColor();
            case DRAFT_ONLY -> ThemeUtils.getInfoColor();
            case GUARDED -> ThemeUtils.getSuccessColor();
            case AUTO_APPROVE -> ThemeUtils.getDangerColor();
        };
        policyQuickBtn.setText(shortLabel + " ▾");
        policyQuickBtn.setForeground(color);
        policyQuickBtn.revalidate();
        policyQuickBtn.repaint();
    }

    private McpSecurityPolicy resolveCurrentSecurityPolicy(AppConfig configOverride) {
        if (configOverride != null && configOverride.getMcp() != null) {
            return McpSecurityPolicy.fromString(configOverride.getMcp().getSecurityPolicy());
        }
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                AppConfig cfg = repo.loadConfig();
                if (cfg != null && cfg.getMcp() != null) {
                    return McpSecurityPolicy.fromString(cfg.getMcp().getSecurityPolicy());
                }
            }
        } catch (Throwable ignored) {
        }
        return McpSecurityPolicy.GUARDED;
    }

    private void showPolicyQuickMenu() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        McpSecurityPolicy current = resolveCurrentSecurityPolicy(null);
        JPopupMenu menu = new JPopupMenu();
        addPolicyMenuItem(menu, McpSecurityPolicy.READ_ONLY, I18nKeys.MCP_POLICY_SHORT_READ_ONLY, I18nKeys.MCP_POLICY_READ_ONLY, current);
        addPolicyMenuItem(menu, McpSecurityPolicy.DRAFT_ONLY, I18nKeys.MCP_POLICY_SHORT_DRAFT_ONLY, I18nKeys.MCP_POLICY_DRAFT_ONLY, current);
        addPolicyMenuItem(menu, McpSecurityPolicy.GUARDED, I18nKeys.MCP_POLICY_SHORT_GUARDED, I18nKeys.MCP_POLICY_GUARDED, current);
        addPolicyMenuItem(menu, McpSecurityPolicy.AUTO_APPROVE, I18nKeys.MCP_POLICY_SHORT_AUTO_APPROVE, I18nKeys.MCP_POLICY_AUTO_APPROVE, current);
        menu.show(policyQuickBtn, 0, policyQuickBtn.getHeight());
    }

    private void addPolicyMenuItem(JPopupMenu menu, McpSecurityPolicy target, String labelKey, String tooltipKey, McpSecurityPolicy current) {
        String prefix = (target == current) ? "✓ " : "   ";
        JMenuItem item = new JMenuItem(prefix + I18nUtils.getString(labelKey));
        item.setFont(FontUtils.getUIFont(target == current ? Font.BOLD : Font.PLAIN, 12f));
        item.setToolTipText(I18nUtils.getString(tooltipKey));
        item.addActionListener(e -> switchSecurityPolicy(target));
        menu.add(item);
    }

    /**
     * 立即切换全局 MCP 安全策略并撤销既有临时租约与熔断器状态（支持一键切回只读止血），同时广播配置变更与设置页保持双向同步。
     */
    public void switchSecurityPolicy(McpSecurityPolicy newPolicy) {
        if (newPolicy == null) {
            return;
        }
        AppConfig savedCfg = null;
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                AppConfig cfg = repo.loadConfig();
                if (cfg == null) {
                    cfg = new AppConfig();
                }
                McpConfig mcp = cfg.getMcp();
                if (mcp == null) {
                    mcp = new McpConfig();
                    cfg.setMcp(mcp);
                }
                mcp.setSecurityPolicy(newPolicy.name());
                repo.saveConfig(cfg);
                savedCfg = cfg;
            }
            McpSecurityGateway gateway = AppContext.getService(McpSecurityGateway.class);
            if (gateway != null) {
                gateway.clearApprovalLeases();
                gateway.resetCircuitBreakers();
            }
            if (savedCfg != null) {
                EventBusManager.post(new AppConfigChangedEvent(savedCfg));
            }
        } catch (Throwable t) {
            log.warn("快捷切换 MCP 安全策略失败: {}", t.getMessage());
        }
        refreshPolicyBadge(savedCfg);
    }

    /**
     * 点击顶部状态徽章时直接切换嵌入式 MCP Server 的启停状态并持久化配置
     */
    public void toggleServerState() {
        try {
            ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
            AppConfig appConfig = configRepo != null ? configRepo.loadConfig() : null;
            if (appConfig == null) {
                return;
            }
            McpConfig mcpConfig = appConfig.getMcp();
            if (mcpConfig == null) {
                mcpConfig = new McpConfig();
                appConfig.setMcp(mcpConfig);
            }
            EmbeddedMcpHttpServer server = AppContext.getService(EmbeddedMcpHttpServer.class);
            boolean currentlyRunning = server != null && server.isRunning();
            mcpConfig.setEnabled(!currentlyRunning);
            configRepo.saveConfig(appConfig);
            if (server != null) {
                server.syncWithConfig(mcpConfig);
            }
            EventBusManager.post(new AppConfigChangedEvent(appConfig));
            refreshServerStatus(appConfig);
        } catch (Throwable t) {
            log.debug("切换 MCP 服务启停状态失败: {}", t.getMessage());
        }
    }

    /**
     * 追加或按 {@code turnId} 原地更新一条问答级安全审计日志卡片
     *
     * @param record 审计日志记录
     */
    public void addAuditRecord(McpAuditRecord record) {
        if (record == null) {
            return;
        }
        if (listPanel.isAncestorOf(emptyPanel)) {
            listPanel.remove(emptyPanel);
        }
        String turnId = record.turnId();
        if (turnId != null && !turnId.isBlank()) {
            records.removeIf(existing -> existing != null && turnId.equals(existing.turnId()));
        }
        records.add(0, record);
        while (records.size() > AppConstants.MCP_AUDIT_LOG_MAX_SIZE) {
            records.remove(records.size() - 1);
        }
        rebuildList();
    }

    /**
     * 清空全部安全审计日志记录
     */
    public void clearAuditLogs() {
        records.clear();
        try {
            McpSecurityGateway gateway = AppContext.getService(McpSecurityGateway.class);
            if (gateway != null) {
                gateway.clearAuditHistory();
            }
        } catch (Throwable t) {
            log.debug("清空 MCP 审计历史异常: {}", t.getMessage());
        }
        rebuildList();
    }

    /**
     * 获取当前面板展示的审计日志只读列表
     *
     * @return 审计日志集合
     */
    public List<McpAuditRecord> getRecords() {
        return Collections.unmodifiableList(records);
    }

    public JLabel getStatusBadgeLabel() {
        return statusBadgeLabel;
    }

    public JButton getClearBtn() {
        return clearBtn;
    }

    public JButton getGuideBtn() {
        return guideBtn;
    }

    public JButton getPolicyQuickBtn() {
        return policyQuickBtn;
    }

    /**
     * 打开 MCP 使用说明与 Codex 提问模板弹窗。
     */
    public void showUsageGuideDialog() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        Window owner = SwingUtilities.getWindowAncestor(this);
        McpUsageGuideDialog dialog = new McpUsageGuideDialog(owner);
        dialog.setVisible(true);
    }

    private void rebuildList() {
        listPanel.removeAll();
        if (records.isEmpty()) {
            listPanel.add(emptyPanel);
        } else {
            for (int i = 0; i < records.size(); i++) {
                if (i > 0) {
                    listPanel.add(Box.createVerticalStrut(6));
                }
                listPanel.add(buildAuditCard(records.get(i)));
            }
            listPanel.add(Box.createVerticalGlue());
        }
        listPanel.revalidate();
        listPanel.repaint();
    }

    private JPanel buildAuditCard(McpAuditRecord record) {
        final boolean[] hoveredState = new boolean[]{false};
        JPanel card = new JPanel(new BorderLayout(8, 0)) {
            @Override
            public Dimension getMaximumSize() {
                Dimension pref = getPreferredSize();
                return new Dimension(Integer.MAX_VALUE, pref.height);
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color bg = hoveredState[0]
                            ? (ThemeUtils.isDark() ? new Color(255, 255, 255, 26) : new Color(0, 0, 0, 16))
                            : (ThemeUtils.isDark() ? new Color(255, 255, 255, 14) : new Color(0, 0, 0, 8));
                    g2.setColor(bg);
                    g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 8, 8));
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        card.setOpaque(false);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setBorder(new EmptyBorder(9, 10, 9, 10));
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        String cardTip = I18nUtils.getString(I18nKeys.MCP_AUDIT_CARD_TOOLTIP);
        card.setToolTipText(cardTip);

        // 1. 左侧决策状态圆形图标
        JLabel iconLabel = new JLabel(new DecisionStatusIcon(record.status()));
        iconLabel.setVerticalAlignment(SwingConstants.TOP);
        iconLabel.setBorder(new EmptyBorder(2, 0, 0, 0));
        card.add(iconLabel, BorderLayout.WEST);

        // 2. 右侧详情
        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setOpaque(false);
        content.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel titleRow = new JPanel(new BorderLayout(6, 0)) {
            @Override
            public Dimension getMaximumSize() {
                Dimension pref = getPreferredSize();
                return new Dimension(Integer.MAX_VALUE, pref.height);
            }
        };
        titleRow.setOpaque(false);
        titleRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        String titleText = record.toolName() + " · " + record.sessionTarget();
        WrappingTextArea titleArea = new WrappingTextArea(titleText);
        titleArea.setAlignmentX(Component.LEFT_ALIGNMENT);
        titleArea.setForeground(ThemeUtils.getInfoColor());
        titleArea.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        titleRow.add(titleArea, BorderLayout.CENTER);

        JLabel timeLbl = new JLabel(record.timestamp());
        timeLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
        timeLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        timeLbl.setVerticalAlignment(SwingConstants.TOP);
        timeLbl.setBorder(new EmptyBorder(1, 4, 0, 0));
        titleRow.add(timeLbl, BorderLayout.EAST);

        content.add(titleRow);

        String detailText = "[" + record.status() + "] (" + record.durationMs() + "ms)"
                + (record.summary() != null && !record.summary().isBlank()
                ? "\n" + record.summary() : "");
        content.add(Box.createVerticalStrut(3));
        WrappingTextArea subArea = new WrappingTextArea(detailText);
        subArea.setAlignmentX(Component.LEFT_ALIGNMENT);
        Color subColor = ThemeUtils.isDark() ? new Color(0xAA, 0xAC, 0xB3) : new Color(0x60, 0x63, 0x68);
        subArea.setForeground(subColor);
        subArea.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        content.add(subArea);

        card.add(content, BorderLayout.CENTER);

        // 3. 为卡片及其所有子组件统一绑定悬停反馈与双击直达当天 MCP 日志文件交互
        MouseAdapter cardInteraction = new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                if (!hoveredState[0]) {
                    hoveredState[0] = true;
                    card.repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (hoveredState[0]) {
                    Point pt = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), card);
                    if (!card.contains(pt)) {
                        hoveredState[0] = false;
                        card.repaint();
                    }
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2) {
                    openAuditLogForRecordAsync(record);
                }
            }
        };
        installCardInteractionRecursively(card, cardInteraction, cardTip);
        return card;
    }

    private static void installCardInteractionRecursively(Component comp, MouseAdapter adapter, String tooltip) {
        comp.addMouseListener(adapter);
        comp.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        if (comp instanceof JComponent jc) {
            jc.setToolTipText(tooltip);
        }
        if (comp instanceof Container container) {
            for (Component child : container.getComponents()) {
                installCardInteractionRecursively(child, adapter, tooltip);
            }
        }
    }

    /**
     * 异步读取并定位按天 MCP 日志文件，杜绝大体积审计日志在真机 Swing EDT 同步读取造成卡顿；
     * 单元测试环境下走确定性同步分发以兼容合成双击事件断言。
     */
    public void openAuditLogForRecordAsync(McpAuditRecord record) {
        if (record == null) {
            return;
        }
        if (AppConstants.isUnitTestEnvironment()) {
            openAuditLogForRecord(record);
            return;
        }
        AppExecutors.io().execute(() -> {
            McpOperationFileLogger logger = resolveOperationLogger();
            Path logFile = logger.resolveLogFileForRecord(record);
            if (logFile == null || !Files.isRegularFile(logFile)) {
                String missingName = logFile != null ? logFile.getFileName().toString() : "mcp.log";
                SwingUtilities.invokeLater(() ->
                        ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.MCP_AUDIT_LOG_NOT_FOUND, missingName)));
                return;
            }
            OpenLocalFileEvent openEvent = buildOpenAuditLogEvent(logFile, record);
            SwingUtilities.invokeLater(() -> EventBusManager.post(openEvent));
        });
    }

    /**
     * 双击审计记录卡片后，打开对应的按天 MCP 日志文件并精确定位至该条调用日志的具体位置。
     *
     * @param record 目标 MCP 审计记录
     * @return 若成功触发打开并定位返回 true，否则返回 false
     */
    public boolean openAuditLogForRecord(McpAuditRecord record) {
        if (record == null) {
            return false;
        }
        McpOperationFileLogger logger = resolveOperationLogger();
        Path logFile = logger.resolveLogFileForRecord(record);
        if (logFile == null || !Files.isRegularFile(logFile)) {
            String missingName = logFile != null ? logFile.getFileName().toString() : "mcp.log";
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.MCP_AUDIT_LOG_NOT_FOUND, missingName));
            return false;
        }
        EventBusManager.post(buildOpenAuditLogEvent(logFile, record));
        return true;
    }

    private McpOperationFileLogger resolveOperationLogger() {
        McpOperationFileLogger logger = null;
        try {
            logger = AppContext.getService(McpOperationFileLogger.class);
        } catch (Throwable t) {
            log.trace("从容器获取 McpOperationFileLogger 降级使用默认实例: {}", t.getMessage());
        }
        return logger != null ? logger : McpOperationFileLogger.getDefaultInstance();
    }

    private OpenLocalFileEvent buildOpenAuditLogEvent(Path logFile, McpAuditRecord record) {
        int startLine = 1;
        int endLine = 1;
        String startMarker = null;
        String endMarker = null;
        int stepCount = record.stepCount();
        try {
            String content = Files.readString(logFile, StandardCharsets.UTF_8);
            McpOperationFileLogger.LogEntryLocation loc = McpOperationFileLogger.locateAuditEntry(content, record);
            if (loc != null) {
                startLine = loc.oneBasedLine();
                endLine = loc.endOneBasedLine();
                startMarker = loc.searchMarker();
                endMarker = loc.endSearchMarker();
                stepCount = loc.stepCount();
            }
        } catch (Exception e) {
            log.warn("读取 MCP 日志文件用于精确定位失败 [{}]: {}", logFile, e.getMessage());
        }
        return new OpenLocalFileEvent(
                logFile.toFile(), startLine, endLine, startMarker, endMarker, stepCount);
    }

    private JPanel createEmptyPanel() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(40, 16, 16, 16));

        JLabel emptyIcon = new JLabel(AppIcons.AI.get(AppIcons.SIZE_LARGE, UIManager.getColor("Label.disabledForeground")));
        emptyIcon.setAlignmentX(Component.CENTER_ALIGNMENT);
        p.add(emptyIcon);
        p.add(Box.createVerticalStrut(10));

        JLabel emptyLbl = new JLabel(I18nUtils.getString(I18nKeys.MCP_AUDIT_EMPTY));
        emptyLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        emptyLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
        emptyLbl.setAlignmentX(Component.CENTER_ALIGNMENT);
        p.add(emptyLbl);

        return p;
    }

    private static class DecisionStatusIcon implements Icon {
        private final String status;
        private static final int SIZE = 16;

        DecisionStatusIcon(String status) {
            this.status = status != null ? status.toUpperCase() : "ALLOWED";
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color circleColor;
                if (status.contains("DRAFT")) {
                    circleColor = ThemeUtils.getWarningColor();
                } else if (status.contains("BLOCK") || status.contains("REJECT") || status.contains("ERR")) {
                    circleColor = ThemeUtils.getDangerColor();
                } else {
                    circleColor = ThemeUtils.getSuccessColor();
                }
                g2.setColor(circleColor);
                g2.fillOval(x + 1, y + 1, 14, 14);

                g2.setColor(Color.WHITE);
                if (status.contains("DRAFT")) {
                    g2.fillRect(x + 7, y + 4, 2, 5);
                    g2.fillOval(x + 7, y + 10, 2, 2);
                } else if (status.contains("BLOCK") || status.contains("REJECT") || status.contains("ERR")) {
                    g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.drawLine(x + 5, y + 5, x + 11, y + 11);
                    g2.drawLine(x + 11, y + 5, x + 5, y + 11);
                } else {
                    g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.drawLine(x + 4, y + 8, x + 7, y + 11);
                    g2.drawLine(x + 7, y + 11, x + 12, y + 5);
                }
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return SIZE;
        }

        @Override
        public int getIconHeight() {
            return SIZE;
        }
    }

    private static class ScrollableListPanel extends JPanel implements Scrollable {
        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 64;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    private static class WrappingTextArea extends JTextArea {
        WrappingTextArea(String text) {
            super(text);
            setLineWrap(true);
            setWrapStyleWord(true);
            setEditable(false);
            setFocusable(false);
            setHighlighter(null);
            setOpaque(false);
            setMargin(new Insets(0, 0, 0, 0));
            setBorder(BorderFactory.createEmptyBorder());
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            int w = getTargetWidth();
            if (w > 0) {
                setSize(w, Short.MAX_VALUE);
                return super.getPreferredSize();
            }
            return d;
        }

        @Override
        public Dimension getMaximumSize() {
            Dimension pref = getPreferredSize();
            return new Dimension(Integer.MAX_VALUE, pref.height);
        }

        private int getTargetWidth() {
            if (getWidth() > 0) {
                return getWidth();
            }
            Container p = getParent();
            if (p != null && p.getWidth() > 0) {
                if (p.getLayout() instanceof BorderLayout bl) {
                    Component east = bl.getLayoutComponent(BorderLayout.EAST);
                    int eastW = (east != null && east.isVisible()) ? east.getPreferredSize().width + bl.getHgap() : 0;
                    Component west = bl.getLayoutComponent(BorderLayout.WEST);
                    int westW = (west != null && west.isVisible()) ? west.getPreferredSize().width + bl.getHgap() : 0;
                    return Math.max(50, p.getWidth() - eastW - westW);
                }
                return p.getWidth();
            }
            Container ancestor = p;
            while (ancestor != null) {
                if (ancestor.getWidth() > 0) {
                    int w = ancestor.getWidth();
                    if (ancestor instanceof ScrollableListPanel) {
                        w -= 20;
                    }
                    w -= 44;
                    return Math.max(50, w);
                }
                ancestor = ancestor.getParent();
            }
            return -1;
        }
    }

    private static class OverlayScrollPaneLayout extends ScrollPaneLayout {
        @Override
        public void layoutContainer(Container parent) {
            super.layoutContainer(parent);
            Insets insets = parent.getInsets();
            int availW = parent.getWidth() - insets.left - insets.right;
            int availH = parent.getHeight() - insets.top - insets.bottom;
            if (viewport != null) {
                viewport.setBounds(insets.left, insets.top, availW, availH);
            }
            if (vsb != null && vsb.isVisible()) {
                int sbW = vsb.getPreferredSize().width;
                if (sbW <= 0) {
                    sbW = 8;
                }
                vsb.setBounds(parent.getWidth() - insets.right - sbW - 1, insets.top, sbW, availH);
                try {
                    if (parent.getComponentZOrder(vsb) != 0) {
                        parent.setComponentZOrder(vsb, 0);
                    }
                } catch (Exception e) {
                    log.trace("调整滚动条 Z-Order 异常: {}", e.getMessage());
                }
            }
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO);
        if (renderer.hasWallpaper()) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                renderer.paintWallpaper(g2, getWidth(), getHeight(), getArc(), ThemeUtils.isDark());
            } finally {
                g2.dispose();
            }
        } else {
            super.paintComponent(g);
        }
    }
}
