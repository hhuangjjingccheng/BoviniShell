package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.monitor.ServerInspectionCollector;
import com.jgl.bovinishell.core.monitor.ServerInspectionSnapshot;
import com.jgl.bovinishell.core.monitor.ServerInspectionSnapshot.*;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.MetricBar;
import com.jgl.bovinishell.ui.components.RoundedSelectionTable;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.NativeFileChooser;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * 资深运维服务器深度诊断独立窗口 (ServerDetailDialog - 方案 C)。
 * <p>
 * 架构设计为完全独立的顶层 {@link JFrame} 窗口（无主窗口 owner 绑定，且开启 {@link Dialog.ModalExclusionType#APPLICATION_EXCLUDE}）：
 * <ul>
 *   <li>彻底不阻塞主窗口及任何终端/SFTP/设置操作，支持自由拖动到屏幕一侧、副屏或独立最小化/分屏对照查看；</li>
 *   <li>支持多台主机同时各自打开独立诊断窗口并行对比；顶栏可选一键「置顶」按需悬浮；</li>
 *   <li>左侧 6 大运维分类导航（总览与健康诊断 / 进程与资源 / 存储与 Inode / 网络与监听端口 / 服务与容器 / 内核与安全）；</li>
 *   <li>右键菜单打通当前终端排障闭环（进程 lsof/kill、挂载点 du/inode 热点、端口 ss 连接、systemd/Docker/JVM 日志下钻）。</li>
 * </ul>
 */
public class ServerDetailDialog extends JFrame implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(ServerDetailDialog.class);

    public static final String CARD_OVERVIEW = "overview";
    public static final String CARD_PROCESSES = "processes";
    public static final String CARD_STORAGE = "storage";
    public static final String CARD_NETWORK = "network";
    public static final String CARD_SERVICES = "services";
    public static final String CARD_KERNEL = "kernel";

    private static final String[] NAV_KEYS = {
            CARD_OVERVIEW, CARD_PROCESSES, CARD_STORAGE, CARD_NETWORK, CARD_SERVICES, CARD_KERNEL
    };

    /**
     * 诊断表格默认最大展示行数：大于 10 条默认展示 10 行（其余通过表格内滚动查看），小于等于 10 条完整展示全部。
     */
    public static final int MAX_DEFAULT_VISIBLE_ROWS = 10;
    private static String[] buildNavLabels() {
        return new String[]{
                I18nUtils.getString(I18nKeys.SERVER_DIAG_NAV_OVERVIEW),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_NAV_PROCESSES),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_NAV_STORAGE),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_NAV_NETWORK),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_NAV_SERVICES),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_NAV_KERNEL)
        };
    }

    private static final Map<String, ServerDetailDialog> OPEN_DIALOGS = new ConcurrentHashMap<>();

    private final String hostIp;
    private final SshService sshService;
    private final Consumer<String> terminalCommandSender;
    private final AtomicBoolean collecting = new AtomicBoolean(false);

    private volatile ServerInspectionSnapshot latestSnapshot;
    private ScheduledFuture<?> autoRefreshFuture;

    // 标题栏与顶栏工具组件
    private DialogTitleBarPanel titleBarPanel;
    private JToggleButton pinTopToggle;
    private DropdownSelectButton<String> autoRefreshCombo;
    private JButton refreshBtn;
    private JButton exportBtn;
    private JLabel footerStatusLabel;

    // 左侧导航与右侧卡片区
    private JList<String> navList;
    private DefaultListModel<String> navListModel;
    private CardLayout cardLayout;
    private JPanel cardPanel;

    // 1. 总览页组件
    private JPanel alertsContainer;
    private MetricBar cpuKpiBar;
    private JLabel cpuDetailLabel;
    private MetricBar memKpiBar;
    private JLabel memDetailLabel;
    private MetricBar swapKpiBar;
    private JLabel swapDetailLabel;
    private JLabel loadKpiValueLabel;
    private JLabel procStatDetailLabel;
    private JPanel hostSpecGrid;

    // 2. 进程页组件
    private DropdownSelectButton<String> procModeSelect;
    private JTextField procSearchField;
    private DefaultTableModel procTableModel;
    private JTable procTable;
    private TableRowSorter<DefaultTableModel> procSorter;

    // 3. 存储页组件
    private JCheckBox hideVirtualFsCheckBox;
    private DefaultTableModel diskTableModel;
    private JTable diskTable;
    private DefaultTableModel blockTableModel;
    private JTable blockTable;
    private DefaultTableModel ioTableModel;
    private JTable ioTable;

    // 4. 网络页组件
    private JLabel tcpEstVal;
    private JLabel tcpTwVal;
    private JLabel tcpCwVal;
    private JLabel tcpListenVal;
    private JLabel tcpSynVal;
    private JLabel tcpTotalVal;
    private JLabel routeDnsLabel;
    private JTextField portSearchField;
    private DefaultTableModel portTableModel;
    private JTable portTable;
    private TableRowSorter<DefaultTableModel> portSorter;
    private DefaultTableModel netIfTableModel;
    private JTable netIfTable;

    // 5. 服务与容器页组件
    private DefaultTableModel failedSvcTableModel;
    private JTable failedSvcTable;
    private DefaultTableModel activeSvcTableModel;
    private JTable activeSvcTable;
    private DefaultTableModel containerTableModel;
    private JTable containerTable;
    private DefaultTableModel jvmTableModel;
    private JTable jvmTable;
    private DefaultTableModel gpuTableModel;
    private JTable gpuTable;
    private JTextArea cronArea;

    // 6. 内核与安全页组件
    private JPanel kernelSpecGrid;
    private JTextArea oomLogArea;
    private JTextArea kernelErrLogArea;
    private JTextArea recentLoginArea;

    /**
     * 打开或激活指定主机的服务器深度诊断独立顶层窗口。
     */
    public static void openOrFocus(Window referenceWindow, String hostIp, SshService sshService,
                                   Consumer<String> terminalCommandSender) {
        String key = (hostIp != null && !hostIp.isBlank()) ? hostIp.trim() : "default";
        ServerDetailDialog existing = OPEN_DIALOGS.get(key);
        if (existing != null && existing.isDisplayable()) {
            if ((existing.getExtendedState() & Frame.ICONIFIED) != 0) {
                existing.setExtendedState(existing.getExtendedState() & ~Frame.ICONIFIED);
            }
            existing.setVisible(true);
            existing.toFront();
            existing.requestFocus();
            existing.refreshAsync();
            return;
        }
        ServerDetailDialog window = new ServerDetailDialog(referenceWindow, key, sshService, terminalCommandSender);
        OPEN_DIALOGS.put(key, window);
        window.setVisible(true);
        window.refreshAsync();
    }

    public ServerDetailDialog(Window referenceWindow, String hostIp, SshService sshService, Consumer<String> terminalCommandSender) {
        super(I18nUtils.getString(I18nKeys.SERVER_DIAG_TITLE) + " — " + (hostIp != null ? hostIp : ""));
        this.hostIp = hostIp != null ? hostIp : "";
        this.sshService = sshService;
        this.terminalCommandSender = terminalCommandSender;

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        // 关键架构保障：完全独立于主窗口，即使主窗口打开了模态设置/新建会话弹窗，本诊断窗口依然可自由查看与拖动
        setModalExclusionType(Dialog.ModalExclusionType.APPLICATION_EXCLUDE);
        setAlwaysOnTop(false);
        if (referenceWindow instanceof Frame f && f.getIconImages() != null && !f.getIconImages().isEmpty()) {
            setIconImages(f.getIconImages());
        }

        setSize(1060, 700);
        setMinimumSize(new Dimension(860, 560));
        positionIndependently(referenceWindow);

        initUI();
        initShortcutsAndLifecycle();
        DialogWallpaperSupport.install(this);
    }

    /**
     * 智能错位定位独立窗口：优先基于参考窗口所在屏幕向右下方微偏（多实例自动阶梯错开），
     * 并严格约束在屏幕可用工作区内，方便用户直观拖至一侧或副屏进行分屏对照。
     */
    private void positionIndependently(Window referenceWindow) {
        try {
            GraphicsConfiguration gc = referenceWindow != null && referenceWindow.getGraphicsConfiguration() != null
                    ? referenceWindow.getGraphicsConfiguration()
                    : GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration();
            Rectangle bounds = gc.getBounds();
            Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(gc);
            int usableX = bounds.x + insets.left;
            int usableY = bounds.y + insets.top;
            int usableW = Math.max(getWidth(), bounds.width - insets.left - insets.right);
            int usableH = Math.max(getHeight(), bounds.height - insets.top - insets.bottom);

            int stagger = Math.min(OPEN_DIALOGS.size(), 5) * 28;
            int targetX;
            int targetY;
            if (referenceWindow != null && referenceWindow.isShowing()) {
                Point refLoc = referenceWindow.getLocationOnScreen();
                targetX = refLoc.x + 56 + stagger;
                targetY = refLoc.y + 42 + stagger;
            } else {
                targetX = usableX + (usableW - getWidth()) / 2 + stagger;
                targetY = usableY + (usableH - getHeight()) / 2 + stagger;
            }

            targetX = Math.clamp(targetX, usableX, usableX + usableW - getWidth());
            targetY = Math.clamp(targetY, usableY, usableY + usableH - getHeight());
            setLocation(targetX, targetY);
        } catch (Throwable ignored) {
            setLocationRelativeTo(null);
        }
    }

    private void initUI() {
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        MacWindowUtils.applyStandaloneWindowTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        JPanel root = new JPanel(new BorderLayout());
        root.setOpaque(false);
        root.setBackground(cardBg);

        // 1. 统一 34px 标题栏 + 右侧工具槽
        titleBarPanel = new DialogTitleBarPanel(
                this,
                I18nUtils.getString(I18nKeys.SERVER_DIAG_TITLE),
                AppIcons.COMPUTER.get(AppIcons.SIZE_SMALL, ThemeUtils.getInfoColor())
        );
        titleBarPanel.setBadgeText(hostIp);

        JPanel trailingTools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        trailingTools.setOpaque(false);

        pinTopToggle = new JToggleButton(I18nUtils.getString(I18nKeys.SERVER_DIAG_BTN_PIN));
        pinTopToggle.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        pinTopToggle.putClientProperty(FlatClientProperties.STYLE,
                "arc: " + ThemeUtils.getComponentArc() + "; margin: 2,8,2,8; focusWidth: 0; innerFocusWidth: 0;");
        pinTopToggle.setFocusable(false);
        pinTopToggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        pinTopToggle.setToolTipText(I18nUtils.getString(I18nKeys.SERVER_DIAG_BTN_PIN_TOOLTIP));
        pinTopToggle.addActionListener(e -> {
            boolean pinned = pinTopToggle.isSelected();
            setAlwaysOnTop(pinned);
            pinTopToggle.setText(I18nUtils.getString(pinned ? I18nKeys.SERVER_DIAG_BTN_PINNED : I18nKeys.SERVER_DIAG_BTN_PIN));
        });

        autoRefreshCombo = new DropdownSelectButton<>(new String[]{
                I18nUtils.getString(I18nKeys.SERVER_DIAG_AUTOREFRESH_OFF),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_AUTOREFRESH_3S),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_AUTOREFRESH_5S),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_AUTOREFRESH_10S)
        });
        autoRefreshCombo.setCornerArc(ThemeUtils.getComponentArc());
        autoRefreshCombo.setPreferredSize(new Dimension(124, 24));
        autoRefreshCombo.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        autoRefreshCombo.addSelectionListener(this::onAutoRefreshIntervalChanged);

        refreshBtn = createSmallToolbarBtn(I18nUtils.getString(I18nKeys.SERVER_DIAG_BTN_REFRESH), AppIcons.REFRESH);
        refreshBtn.setToolTipText("重新采集服务器全量指标 (⌘+R)");
        refreshBtn.addActionListener(e -> refreshAsync());

        exportBtn = createSmallToolbarBtn(I18nUtils.getString(I18nKeys.SERVER_DIAG_BTN_EXPORT), AppIcons.DOWNLOAD);
        exportBtn.setToolTipText("导出 Markdown / JSON 巡检报告或复制到剪贴板");
        exportBtn.addActionListener(e -> showExportMenu());

        trailingTools.add(pinTopToggle);
        trailingTools.add(autoRefreshCombo);
        trailingTools.add(refreshBtn);
        trailingTools.add(exportBtn);
        titleBarPanel.setTrailingComponent(trailingTools);
        root.add(titleBarPanel, BorderLayout.NORTH);

        // 2. 主体：左侧导航 + 右侧 CardLayout 内容区
        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);

        body.add(buildLeftNavPanel(), BorderLayout.WEST);

        cardLayout = new CardLayout();
        cardPanel = new JPanel(cardLayout);
        cardPanel.setOpaque(false);
        cardPanel.add(wrapInScroll(buildOverviewCard()), CARD_OVERVIEW);
        cardPanel.add(wrapInScroll(buildProcessesCard()), CARD_PROCESSES);
        cardPanel.add(wrapInScroll(buildStorageCard()), CARD_STORAGE);
        cardPanel.add(wrapInScroll(buildNetworkCard()), CARD_NETWORK);
        cardPanel.add(wrapInScroll(buildServicesCard()), CARD_SERVICES);
        cardPanel.add(wrapInScroll(buildKernelSecurityCard()), CARD_KERNEL);
        body.add(cardPanel, BorderLayout.CENTER);
        root.add(body, BorderLayout.CENTER);

        // 3. 底部状态栏
        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicMatteBorder(1, 0, 0, 0, ThemeUtils::getHeaderSeparatorColor),
                new EmptyBorder(7, 14, 7, 14)
        ));

        footerStatusLabel = new JLabel(I18nUtils.getString(I18nKeys.SERVER_DIAG_STATUS_READY));
        footerStatusLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        markMutedLabel(footerStatusLabel);
        footer.add(footerStatusLabel, BorderLayout.WEST);

        JButton closeBtn = new JButton(I18nUtils.getString(I18nKeys.SERVER_DIAG_BTN_CLOSE));
        closeBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        closeBtn.putClientProperty(FlatClientProperties.STYLE,
                "arc: " + ThemeUtils.getComponentArc() + "; margin: 2,14,2,14; focusWidth: 0; innerFocusWidth: 0;");
        closeBtn.setFocusable(false);
        closeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        closeBtn.addActionListener(e -> dispose());
        footer.add(closeBtn, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(root);
    }

    private JPanel buildLeftNavPanel() {
        JPanel navWrap = new JPanel(new BorderLayout());
        navWrap.setOpaque(false);
        navWrap.setPreferredSize(new Dimension(186, -1));
        navWrap.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicMatteBorder(0, 0, 0, 1, ThemeUtils::getHeaderSeparatorColor),
                new EmptyBorder(10, 8, 10, 8)
        ));

        navListModel = new DefaultListModel<>();
        for (String label : buildNavLabels()) {
            navListModel.addElement(label);
        }

        navList = new JList<>(navListModel);
        navList.setOpaque(false);
        navList.setSelectionBackground(new Color(0, 0, 0, 0));
        navList.putClientProperty(FlatClientProperties.STYLE,
                "selectionBackground: #00000000; selectionInactiveBackground: #00000000;");
        navList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        navList.setSelectedIndex(0);
        navList.setFixedCellHeight(32);
        navList.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        navList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean isSelected, boolean cellHasFocus) {
                JLabel lbl = new JLabel(value != null ? value.toString() : "") {
                    @Override
                    protected void paintComponent(Graphics g) {
                        if (isSelected) {
                            Graphics2D g2 = (Graphics2D) g.create();
                            try {
                                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                                g2.setColor(ThemeUtils.getSelectionBackground());
                                g2.fillRoundRect(0, 1, getWidth(), getHeight() - 2, 8, 8);
                            } finally {
                                g2.dispose();
                            }
                        }
                        super.paintComponent(g);
                    }
                };
                lbl.setOpaque(false);
                lbl.setFont(FontUtils.getUIFont(isSelected ? Font.BOLD : Font.PLAIN, 12.5f));
                lbl.setForeground(isSelected ? ThemeUtils.getSelectionForeground() : UIManager.getColor("Label.foreground"));
                lbl.setBorder(new EmptyBorder(0, 10, 0, 10));
                return lbl;
            }
        });
        navList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                int idx = navList.getSelectedIndex();
                if (idx >= 0 && idx < NAV_KEYS.length) {
                    cardLayout.show(cardPanel, NAV_KEYS[idx]);
                }
            }
        });

        navWrap.add(navList, BorderLayout.CENTER);
        return navWrap;
    }

    // ==================== 1. 总览与健康诊断 ====================

    private JPanel buildOverviewCard() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(12, 16, 16, 16));

        p.add(createSectionHeader("健康诊断告警"));
        p.add(Box.createVerticalStrut(6));
        alertsContainer = new JPanel();
        alertsContainer.setLayout(new BoxLayout(alertsContainer, BoxLayout.Y_AXIS));
        alertsContainer.setOpaque(false);
        alertsContainer.setAlignmentX(Component.LEFT_ALIGNMENT);
        alertsContainer.add(createMutedHintLabel("正在采集服务器基线指标..."));
        p.add(alertsContainer);
        p.add(Box.createVerticalStrut(12));

        p.add(createSectionHeader("核心资源水位"));
        p.add(Box.createVerticalStrut(8));

        JPanel kpiGrid = new JPanel(new GridLayout(2, 2, 10, 10));
        kpiGrid.setOpaque(false);
        kpiGrid.setAlignmentX(Component.LEFT_ALIGNMENT);

        cpuKpiBar = new MetricBar();
        cpuDetailLabel = createSubStatLabel("us 0% · sy 0% · wa 0% · st 0%");
        kpiGrid.add(createKpiCard("CPU 使用率与细分", cpuKpiBar, cpuDetailLabel));

        memKpiBar = new MetricBar();
        memDetailLabel = createSubStatLabel("可用 0 MB · Buffers 0 · Cached 0 · Slab 0");
        kpiGrid.add(createKpiCard("物理内存构成", memKpiBar, memDetailLabel));

        swapKpiBar = new MetricBar();
        swapDetailLabel = createSubStatLabel("已用 0 MB / 总计 0 MB");
        kpiGrid.add(createKpiCard("Swap 交换空间", swapKpiBar, swapDetailLabel));

        loadKpiValueLabel = new JLabel("0.00 / 0.00 / 0.00");
        loadKpiValueLabel.setFont(FontUtils.getTerminalFont(Font.BOLD, 14f));
        loadKpiValueLabel.setForeground(UIManager.getColor("Label.foreground"));
        procStatDetailLabel = createSubStatLabel("总进程 0 · 运行 0 · 僵尸 0 · D状态 0");
        kpiGrid.add(createKpiCard("系统负载 (1/5/15m) 与进程态", loadKpiValueLabel, procStatDetailLabel));
        kpiGrid.setMaximumSize(new Dimension(Integer.MAX_VALUE, Math.max(156, kpiGrid.getPreferredSize().height)));

        p.add(kpiGrid);
        p.add(Box.createVerticalStrut(14));

        p.add(createSectionHeader("主机与硬件基线"));
        p.add(Box.createVerticalStrut(8));
        hostSpecGrid = new JPanel(new GridLayout(0, 2, 14, 6));
        hostSpecGrid.setOpaque(false);
        hostSpecGrid.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel specCard = wrapCardBorder(hostSpecGrid);
        specCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(specCard);

        return p;
    }

    // ==================== 2. 进程与资源 ====================

    private JPanel buildProcessesCard() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(12, 16, 16, 16));

        JPanel toolbar = new JPanel(new BorderLayout(8, 0));
        toolbar.setOpaque(false);
        toolbar.setAlignmentX(Component.LEFT_ALIGNMENT);

        procModeSelect = new DropdownSelectButton<>(new String[]{"Top 15 CPU 进程", "Top 15 内存进程", "异常进程 (Z 僵尸 / D 不可中断)"});
        procModeSelect.setCornerArc(ThemeUtils.getCardArc());
        procModeSelect.setPreferredSize(new Dimension(220, 28));
        procModeSelect.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        procModeSelect.addSelectionListener(mode -> populateProcessTable());
        toolbar.add(procModeSelect, BorderLayout.WEST);

        procSearchField = createSearchField("过滤 PID / 用户 / 命令行...");
        procSearchField.getDocument().addDocumentListener(simpleDocListener(this::applyProcessFilter));
        toolbar.add(procSearchField, BorderLayout.CENTER);
        toolbar.setMaximumSize(new Dimension(Integer.MAX_VALUE, Math.max(32, toolbar.getPreferredSize().height)));
        p.add(toolbar);
        p.add(Box.createVerticalStrut(8));

        procTableModel = new DefaultTableModel(
                new String[]{"PID", "PPID", "用户", "状态", "CPU%", "MEM%", "RSS(MB)", "运行时长", "命令行"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }

            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return switch (columnIndex) {
                    case 0, 1 -> Integer.class;
                    case 4, 5, 6 -> Double.class;
                    default -> String.class;
                };
            }
        };

        procTable = createCleanTable(procTableModel);
        procSorter = new TableRowSorter<>(procTableModel);
        procTable.setRowSorter(procSorter);
        setColumnWidths(procTable, new int[]{62, 62, 74, 48, 56, 56, 72, 82, 320});
        procTable.setDefaultRenderer(Object.class, createProcessCellRenderer());
        procTable.setDefaultRenderer(Integer.class, createProcessCellRenderer());
        procTable.setDefaultRenderer(Double.class, createProcessCellRenderer());
        attachProcessContextMenu();

        JScrollPane procScroll = wrapTableInScroll(procTable);
        procScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(procScroll);
        p.add(Box.createVerticalStrut(8));

        JLabel tip = createMutedHintLabel("提示：右键任意进程可一键发送 lsof / /proc/status / pstree / kill -15 到当前 SSH 终端。");
        p.add(tip);
        return p;
    }

    // ==================== 3. 存储与 Inode ====================

    private JPanel buildStorageCard() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(12, 16, 16, 16));

        hideVirtualFsCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_HIDE_VIRTUAL_FS), true);
        hideVirtualFsCheckBox.setOpaque(false);
        hideVirtualFsCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        hideVirtualFsCheckBox.addActionListener(e -> populateDiskTable());
        p.add(createInlineHeaderRow("文件系统空间与 Inode 水位", hideVirtualFsCheckBox));
        p.add(Box.createVerticalStrut(6));

        diskTableModel = new DefaultTableModel(
                new String[]{"挂载点", "文件系统", "类型", "总容量", "已用", "可用", "空间%", "Inode总数", "Inode%"}, 0) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        };
        diskTable = createCleanTable(diskTableModel);
        setColumnWidths(diskTable, new int[]{145, 130, 56, 62, 62, 62, 58, 78, 60});
        diskTable.setDefaultRenderer(Object.class, createStorageAlertRenderer());
        attachStorageContextMenu();
        JScrollPane diskScroll = wrapTableInScroll(diskTable);
        diskScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(diskScroll);
        p.add(Box.createVerticalStrut(12));

        blockTableModel = new DefaultTableModel(
                new String[]{"设备", "类型", "容量", "介质", "FS", "挂载点", "型号"}, 0) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        };
        blockTable = createCleanTable(blockTableModel);
        setColumnWidths(blockTable, new int[]{56, 46, 56, 68, 48, 66, 90});

        ioTableModel = new DefaultTableModel(
                new String[]{"块设备", "读次数", "写次数", "读(MB)", "写(MB)", "队列"}, 0) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        };
        ioTable = createCleanTable(ioTableModel);
        setColumnWidths(ioTable, new int[]{58, 72, 72, 74, 74, 44});

        JPanel lowerSplit = new JPanel(new GridLayout(1, 2, 10, 0));
        lowerSplit.setOpaque(false);
        lowerSplit.setAlignmentX(Component.LEFT_ALIGNMENT);
        lowerSplit.add(wrapTitledTable("物理块设备 (lsblk)", blockTable));
        lowerSplit.add(wrapTitledTable("磁盘累计 I/O (/proc/diskstats)", ioTable));
        p.add(lowerSplit);
        p.add(Box.createVerticalStrut(8));

        p.add(createMutedHintLabel("提示：右键任意挂载点可一键在终端排查大目录 (du -shx) 或小文件 Inode 热点。"));
        return p;
    }

    // ==================== 4. 网络与监听端口 ====================

    private JPanel buildNetworkCard() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(12, 16, 16, 16));

        // 顶部 TCP 状态条 + 路由/DNS
        JPanel tcpGrid = new JPanel(new GridLayout(1, 6, 8, 0));
        tcpGrid.setOpaque(false);
        tcpGrid.setAlignmentX(Component.LEFT_ALIGNMENT);

        tcpEstVal = createTcpPillValue();
        tcpTwVal = createTcpPillValue();
        tcpCwVal = createTcpPillValue();
        tcpListenVal = createTcpPillValue();
        tcpSynVal = createTcpPillValue();
        tcpTotalVal = createTcpPillValue();

        tcpGrid.add(createMiniPillCard("ESTABLISHED", tcpEstVal));
        tcpGrid.add(createMiniPillCard("TIME_WAIT", tcpTwVal));
        tcpGrid.add(createMiniPillCard("CLOSE_WAIT", tcpCwVal));
        tcpGrid.add(createMiniPillCard("LISTEN", tcpListenVal));
        tcpGrid.add(createMiniPillCard("SYN_RECV", tcpSynVal));
        tcpGrid.add(createMiniPillCard("总 TCP 连接", tcpTotalVal));
        tcpGrid.setMaximumSize(new Dimension(Integer.MAX_VALUE, Math.max(56, tcpGrid.getPreferredSize().height)));
        p.add(tcpGrid);
        p.add(Box.createVerticalStrut(6));

        routeDnsLabel = createSubStatLabel("默认路由: —   |   DNS: —");
        routeDnsLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(routeDnsLabel);
        p.add(Box.createVerticalStrut(10));

        // 监听端口（带搜索 + 右键下钻）
        portSearchField = createSearchField("搜索端口 / 协议 / 进程名...");
        portSearchField.setPreferredSize(new Dimension(240, 26));
        portSearchField.getDocument().addDocumentListener(simpleDocListener(this::applyPortFilter));
        p.add(createInlineHeaderRow("监听端口与进程映射 (ss -tulnp)", portSearchField));
        p.add(Box.createVerticalStrut(6));

        portTableModel = new DefaultTableModel(new String[]{
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_PROTO),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_LISTEN_ADDR),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_PORT),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_STATE),
                "PID",
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_PROCESS)
        }, 0) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        };
        portTable = createCleanTable(portTableModel);
        portSorter = new TableRowSorter<>(portTableModel);
        portTable.setRowSorter(portSorter);
        setColumnWidths(portTable, new int[]{56, 150, 72, 76, 72, 180});
        attachPortContextMenu();
        JScrollPane portScroll = wrapTableInScroll(portTable);
        portScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(portScroll);
        p.add(Box.createVerticalStrut(12));

        // 网卡接口与错误丢包统计
        netIfTableModel = new DefaultTableModel(
                new String[]{"网卡", "状态", "MTU", "IPv4", "MAC", "RX(MB)", "TX(MB)", "错误/丢包"}, 0) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        };
        netIfTable = createCleanTable(netIfTableModel);
        setColumnWidths(netIfTable, new int[]{78, 56, 54, 130, 122, 74, 74, 82});
        p.add(wrapTitledTable("网卡接口与错误丢包统计", netIfTable));
        p.add(Box.createVerticalStrut(8));

        p.add(createMutedHintLabel("提示：右键任意监听端口可一键在终端查看该端口实时连接 (ss -tnp) 或进程详情 (ps -fp)。"));
        return p;
    }

    // ==================== 5. 服务与容器运行时 ====================

    private JPanel buildServicesCard() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(12, 16, 16, 16));

        failedSvcTableModel = new DefaultTableModel(new String[]{
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_FAILED_UNIT),
                "Load", "Active", "Sub",
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_DESC)
        }, 0) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        };
        failedSvcTable = createCleanTable(failedSvcTableModel);
        attachServiceContextMenu(failedSvcTable);
        p.add(wrapTitledTable("异常 / 失败的 Systemd 服务（右键一键看日志）", failedSvcTable));
        p.add(Box.createVerticalStrut(10));

        containerTableModel = new DefaultTableModel(new String[]{
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_RUNTIME),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_CONTAINER_ID),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_NAME),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_IMAGE),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_STATE),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_PORTS)
        }, 0) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        };
        containerTable = createCleanTable(containerTableModel);
        attachContainerContextMenu();
        p.add(wrapTitledTable("Docker / Podman 容器列表（右键查看日志/资源）", containerTable));
        p.add(Box.createVerticalStrut(10));

        jvmTableModel = new DefaultTableModel(new String[]{
                "PID",
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_JVM_MAIN),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_JVM_ARGS)
        }, 0) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        };
        jvmTable = createCleanTable(jvmTableModel);
        attachJvmContextMenu();
        p.add(wrapTitledTable("JVM 进程探测 (jps，右键一键 jstat / jstack)", jvmTable));
        p.add(Box.createVerticalStrut(10));

        gpuTableModel = new DefaultTableModel(new String[]{
                "GPU#",
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_GPU_MODEL),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_GPU_UTIL),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_GPU_MEM),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_GPU_TEMP),
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_GPU_POWER)
        }, 0) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        };
        gpuTable = createCleanTable(gpuTableModel);
        p.add(wrapTitledTable("NVIDIA GPU 硬件状态 (nvidia-smi)", gpuTable));
        p.add(Box.createVerticalStrut(10));

        activeSvcTableModel = new DefaultTableModel(new String[]{
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_ACTIVE_UNIT),
                "Load", "Active", "Sub",
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COL_DESC)
        }, 0) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        };
        activeSvcTable = createCleanTable(activeSvcTableModel);
        attachServiceContextMenu(activeSvcTable);
        p.add(wrapTitledTable("运行中的 Systemd 服务（前 40 项，右键查日志）", activeSvcTable));
        p.add(Box.createVerticalStrut(10));

        cronArea = createReadOnlyLogArea(1);
        p.add(wrapAdaptiveLogCard("当前用户 Crontab 定时任务", cronArea));
        return p;
    }

    // ==================== 6. 内核参数与安全 ====================

    private JPanel buildKernelSecurityCard() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(12, 16, 16, 16));

        JPanel quickBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        quickBtns.setOpaque(false);
        JButton dmesgBtn = createSmallToolbarBtn("终端跟踪 dmesg", AppIcons.TERMINAL);
        dmesgBtn.addActionListener(e -> dispatchToTerminal("dmesg -Tw 2>/dev/null || dmesg -w", false));
        JButton sysctlBtn = createSmallToolbarBtn("查看全部 sysctl", AppIcons.TERMINAL);
        sysctlBtn.addActionListener(e -> dispatchToTerminal("sysctl -a 2>/dev/null | head -n 80", false));
        quickBtns.add(dmesgBtn);
        quickBtns.add(sysctlBtn);
        p.add(createInlineHeaderRow("文件句柄、内核参数与安全基线", quickBtns));
        p.add(Box.createVerticalStrut(8));

        kernelSpecGrid = new JPanel(new GridLayout(0, 2, 14, 6));
        kernelSpecGrid.setOpaque(false);
        JPanel kernelCard = wrapCardBorder(kernelSpecGrid);
        kernelCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(kernelCard);
        p.add(Box.createVerticalStrut(12));

        oomLogArea = createReadOnlyLogArea(1);
        p.add(wrapAdaptiveLogCard("OOM Killer 历史击杀记录 (dmesg)", oomLogArea));
        p.add(Box.createVerticalStrut(10));

        kernelErrLogArea = createReadOnlyLogArea(1);
        p.add(wrapAdaptiveLogCard("近期内核严重错误日志 (dmesg err/crit)", kernelErrLogArea));
        p.add(Box.createVerticalStrut(10));

        recentLoginArea = createReadOnlyLogArea(1);
        p.add(wrapAdaptiveLogCard("最近系统登录审计 (last)", recentLoginArea));
        return p;
    }

    // ==================== 数据采集与刷新 ====================

    public void refreshAsync() {
        if (sshService == null || !sshService.isConnected()) {
            footerStatusLabel.setText(I18nUtils.getString(I18nKeys.SERVER_DIAG_STATUS_DISCONNECTED));
            return;
        }
        if (!collecting.compareAndSet(false, true)) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            refreshBtn.setEnabled(false);
            refreshBtn.setText(I18nUtils.getString(I18nKeys.SERVER_DIAG_BTN_REFRESHING));
            footerStatusLabel.setText(I18nUtils.getString(I18nKeys.SERVER_DIAG_STATUS_COLLECTING));
        });

        AppExecutors.executeVirtual(() -> {
            try {
                ServerInspectionSnapshot snap = ServerInspectionCollector.collect(hostIp, sshService);
                SwingUtilities.invokeLater(() -> applySnapshot(snap));
            } catch (Exception ex) {
                log.warn("采集服务器深度巡检信息失败: {}", ex.getMessage());
                SwingUtilities.invokeLater(() -> {
                    footerStatusLabel.setText(I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COLLECT_FAILED_SHORT, ex.getMessage()));
                    ToastUtils.showError(this, I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_COLLECT_FAILED_TOAST, ex.getMessage()));
                });
            } finally {
                collecting.set(false);
                SwingUtilities.invokeLater(() -> {
                    refreshBtn.setEnabled(true);
                    refreshBtn.setText(I18nUtils.getString(I18nKeys.SERVER_DIAG_BTN_REFRESH));
                });
            }
        });
    }

    /**
     * 将采集完成的巡检快照渲染至全部 6 个视图（也供单元测试直接注入快照验证 UI 渲染）。
     */
    public void applySnapshot(ServerInspectionSnapshot snap) {
        if (snap == null) {
            return;
        }
        this.latestSnapshot = snap;

        int alertCount = snap.getHealthAlerts().size();
        String badgeStatus = alertCount > 0
                ? I18nUtils.getString(I18nKeys.SERVER_DIAG_BADGE_ALERTS, alertCount)
                : I18nUtils.getString(I18nKeys.SERVER_DIAG_BADGE_HEALTHY);
        titleBarPanel.setBadgeText(hostIp + "  ·  " + badgeStatus);
        String overviewBase = I18nUtils.getString(I18nKeys.SERVER_DIAG_NAV_OVERVIEW);
        navListModel.set(0, alertCount > 0 ? overviewBase + " (" + alertCount + ")" : overviewBase);
        String servicesBase = I18nUtils.getString(I18nKeys.SERVER_DIAG_NAV_SERVICES);
        navListModel.set(4, !snap.getFailedServices().isEmpty()
                ? servicesBase + " (" + snap.getFailedServices().size() + " 异常)"
                : servicesBase);

        renderOverview(snap);
        populateProcessTable();
        populateDiskTable();
        populateBlockAndIoTables(snap);
        renderNetwork(snap);
        renderServicesAndRuntimes(snap);
        renderKernelAndSecurity(snap);

        footerStatusLabel.setText(String.format(Locale.ROOT,
                "最近采集: %s  ·  耗时 %d ms  ·  主机会话: %s (%s)  ·  ⌘+R 刷新",
                snap.getCollectedAt(), snap.getCollectDurationMs(), snap.getHostname(), snap.getHostIp()));
        revalidate();
        repaint();
    }

    private void renderOverview(ServerInspectionSnapshot s) {
        alertsContainer.removeAll();
        if (s.getHealthAlerts().isEmpty()) {
            JLabel okLabel = new JLabel(I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_BASELINE_ALL_OK),
                    AppIcons.CHECK_ROUNDED.get(AppIcons.SIZE_SMALL, ThemeUtils.getSuccessColor()),
                    SwingConstants.LEFT);
            okLabel.setForeground(ThemeUtils.getSuccessColor());
            okLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
            JPanel okCard = wrapCardBorder(okLabel);
            okCard.setAlignmentX(Component.LEFT_ALIGNMENT);
            alertsContainer.add(okCard);
        } else {
            for (HealthAlert alert : s.getHealthAlerts()) {
                alertsContainer.add(buildAlertRow(alert));
                alertsContainer.add(Box.createVerticalStrut(6));
            }
        }

        cpuKpiBar.updateMetrics((int) Math.round(s.getCpuUsedPct()),
                String.format(Locale.ROOT, "%.1f%%", s.getCpuUsedPct()),
                s.getLogicalCores() + " vCPU");
        String cpuText = String.format(Locale.ROOT,
                "us %.1f%% · sy %.1f%% · wa %.1f%% · st %.1f%% · id %.1f%%",
                s.getCpuUserPct(), s.getCpuSysPct(), s.getCpuIowaitPct(), s.getCpuStealPct(), s.getCpuIdlePct());
        cpuDetailLabel.setText(cpuText);
        cpuDetailLabel.setToolTipText(cpuText);

        memKpiBar.updateMetrics((int) Math.round(s.getMemUsedPct()),
                String.format(Locale.ROOT, "%.0f%%", s.getMemUsedPct()),
                formatMb(s.getMemUsedMb()) + " / " + formatMb(s.getMemTotalMb()));
        String memText = String.format(Locale.ROOT,
                "可用 %s · Buffers %s · Cached %s · Slab %s",
                formatMb(s.getMemAvailableMb()), formatMb(s.getMemBuffersMb()),
                formatMb(s.getMemCachedMb()), formatMb(s.getMemSlabMb()));
        memDetailLabel.setText(memText);
        memDetailLabel.setToolTipText(memText);

        swapKpiBar.updateMetrics((int) Math.round(s.getSwapUsedPct()),
                String.format(Locale.ROOT, "%.0f%%", s.getSwapUsedPct()),
                formatMb(s.getSwapUsedMb()) + " / " + formatMb(s.getSwapTotalMb()));
        String swapText = s.getSwapTotalMb() > 0
                ? String.format(Locale.ROOT, "空闲 %s · swappiness=%s", formatMb(s.getSwapFreeMb()), s.getSwappiness())
                : "未开启 Swap 分区";
        swapDetailLabel.setText(swapText);
        swapDetailLabel.setToolTipText(swapText);

        loadKpiValueLabel.setText(String.format(Locale.ROOT, "%.2f   %.2f   %.2f", s.getLoad1(), s.getLoad5(), s.getLoad15()));
        if (s.getLogicalCores() > 0 && s.getLoad1() > s.getLogicalCores() * 1.5) {
            loadKpiValueLabel.setForeground(ThemeUtils.getDangerColor());
        } else {
            loadKpiValueLabel.setForeground(UIManager.getColor("Label.foreground"));
        }
        String procStatText = String.format(Locale.ROOT,
                "总进程 %d · 运行 %d · 僵尸(Z) %d · 不可中断(D) %d",
                s.getTotalProcesses(), s.getRunningProcesses(), s.getZombieProcesses(), s.getUninterruptibleProcesses());
        procStatDetailLabel.setText(procStatText);
        procStatDetailLabel.setToolTipText(procStatText);

        hostSpecGrid.removeAll();
        addKvItem(hostSpecGrid, "主机名 (Hostname)", s.getHostname());
        addKvItem(hostSpecGrid, "IP 地址", s.getHostIp());
        addKvItem(hostSpecGrid, "操作系统", s.getOsPrettyName());
        addKvItem(hostSpecGrid, "内核版本", s.getKernelVersion() + " (" + s.getArchitecture() + ")");
        addKvItem(hostSpecGrid, "虚拟化环境", s.getVirtualization());
        addKvItem(hostSpecGrid, "CPU 型号", s.getCpuModel());
        addKvItem(hostSpecGrid, "CPU 拓扑 / 主频", s.getPhysicalSockets() + " 插槽 / " + s.getPhysicalCores()
                + " 物理核 / " + s.getLogicalCores() + " 逻辑核 (" + s.getCpuMhz() + ")");
        addKvItem(hostSpecGrid, "持续运行时长", s.getUptimePretty() + " (开机: " + s.getBootTime() + ")");
        addKvItem(hostSpecGrid, "时区 / NTP 同步", s.getTimezone() + " · " + s.getNtpStatus());
        addKvItem(hostSpecGrid, "当前用户 / 在线会话", s.getCurrentUser() + " · " + s.getLoggedInUsers());
    }

    private JPanel buildAlertRow(HealthAlert alert) {
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        Color accent = alert.severity() == AlertSeverity.CRITICAL
                ? ThemeUtils.getDangerColor()
                : ThemeUtils.getWarningColor();

        JPanel textCol = new JPanel();
        textCol.setLayout(new BoxLayout(textCol, BoxLayout.Y_AXIS));
        textCol.setOpaque(false);

        JLabel title = new JLabel("[" + alert.category() + "] " + alert.title());
        title.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        title.setForeground(accent);
        title.setMinimumSize(new Dimension(0, 18));
        title.setToolTipText(title.getText());
        textCol.add(title);

        JLabel detail = new JLabel(alert.detail());
        detail.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        markMutedLabel(detail);
        detail.setMinimumSize(new Dimension(0, 16));
        detail.setToolTipText(detail.getText());
        textCol.add(detail);
        textCol.setMinimumSize(new Dimension(0, 36));
        row.add(textCol, BorderLayout.CENTER);

        if (alert.suggestedCommand() != null && !alert.suggestedCommand().isBlank()) {
            JButton diagBtn = createSmallToolbarBtn("终端排查", AppIcons.TERMINAL);
            diagBtn.setToolTipText(alert.suggestedCommand());
            diagBtn.addActionListener(e -> dispatchToTerminal(alert.suggestedCommand(), false));
            row.add(diagBtn, BorderLayout.EAST);
        }

        boolean isCritical = alert.severity() == AlertSeverity.CRITICAL;
        JPanel card = createRoundedBorderedCard(
                row,
                () -> isCritical ? ThemeUtils.getDangerColor() : ThemeUtils.getWarningColor(),
                new EmptyBorder(6, 10, 6, 10)
        );
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, Math.max(58, card.getPreferredSize().height)));
        return card;
    }

    private void populateProcessTable() {
        procTableModel.setRowCount(0);
        if (latestSnapshot == null) return;
        int idx = procModeSelect != null ? procModeSelect.getSelectedIndex() : 0;
        List<ProcessEntry> list = switch (idx) {
            case 1 -> latestSnapshot.getTopMemProcesses();
            case 2 -> latestSnapshot.getAbnormalProcesses();
            default -> latestSnapshot.getTopCpuProcesses();
        };
        for (ProcessEntry pe : list) {
            procTableModel.addRow(new Object[]{
                    pe.pid(), pe.ppid(), pe.user(), pe.state(),
                    pe.cpuPct(), pe.memPct(), Math.round(pe.rssMb() * 10.0) / 10.0,
                    pe.elapsed(), pe.command()
            });
        }
        applyProcessFilter();
    }

    private void populateDiskTable() {
        diskTableModel.setRowCount(0);
        if (latestSnapshot == null) return;
        boolean hideVirtual = hideVirtualFsCheckBox == null || hideVirtualFsCheckBox.isSelected();
        for (DiskUsageEntry d : latestSnapshot.getDiskUsages()) {
            if (hideVirtual && d.virtualFs()) continue;
            diskTableModel.addRow(new Object[]{
                    d.mountPoint(), d.filesystem(), d.fsType(),
                    d.size(), d.used(), d.avail(),
                    d.usePct() + "%", d.inodesTotal(), d.inodeUsePct() + "%"
            });
        }
        syncTableScrollHeight(diskTable);
    }

    private void populateBlockAndIoTables(ServerInspectionSnapshot s) {
        blockTableModel.setRowCount(0);
        for (BlockDeviceEntry b : s.getBlockDevices()) {
            blockTableModel.addRow(new Object[]{
                    b.name(), b.type(), b.size(), b.mediaType(), b.fsType(), b.mountPoint(), b.model()
            });
        }
        ioTableModel.setRowCount(0);
        for (DiskIoEntry io : s.getDiskIos()) {
            ioTableModel.addRow(new Object[]{
                    io.device(), io.readsCompleted(), io.writesCompleted(),
                    String.format(Locale.ROOT, "%.1f", io.readMb()),
                    String.format(Locale.ROOT, "%.1f", io.writeMb()),
                    io.ioInProgress()
            });
        }
        syncPairedTableScrollHeights(blockTable, ioTable);
    }

    private void renderNetwork(ServerInspectionSnapshot s) {
        TcpStateSummary t = s.getTcpStates();
        tcpEstVal.setText(String.valueOf(t.established()));
        tcpTwVal.setText(String.valueOf(t.timeWait()));
        tcpTwVal.setForeground(t.timeWait() >= 2000 ? ThemeUtils.getWarningColor() : UIManager.getColor("Label.foreground"));
        tcpCwVal.setText(String.valueOf(t.closeWait()));
        tcpCwVal.setForeground(t.closeWait() >= 50 ? ThemeUtils.getDangerColor() : UIManager.getColor("Label.foreground"));
        tcpListenVal.setText(String.valueOf(t.listen()));
        tcpSynVal.setText(String.valueOf(t.synRecv()));
        tcpTotalVal.setText(String.valueOf(t.total()));

        routeDnsLabel.setText(I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_DEFAULT_ROUTE_PREFIX) + s.getDefaultRoute() + "   |   DNS: "
                + (s.getDnsServers().isEmpty() ? "—" : String.join(", ", s.getDnsServers())));

        portTableModel.setRowCount(0);
        for (ListeningPortEntry lp : s.getListeningPorts()) {
            portTableModel.addRow(new Object[]{
                    lp.protocol(), lp.localAddress(), lp.port(), lp.state(), lp.pid(), lp.processName()
            });
        }
        applyPortFilter();

        netIfTableModel.setRowCount(0);
        for (NetworkInterfaceEntry ni : s.getNetworkInterfaces()) {
            long errSum = ni.rxErrors() + ni.txErrors();
            long dropSum = ni.rxDropped() + ni.txDropped();
            netIfTableModel.addRow(new Object[]{
                    ni.name(), ni.state(), ni.mtu(), ni.ipv4(), ni.mac(),
                    String.format(Locale.ROOT, "%.1f", ni.rxMb()),
                    String.format(Locale.ROOT, "%.1f", ni.txMb()),
                    errSum + " / " + dropSum
            });
        }
        syncTableScrollHeight(netIfTable);
    }

    private void renderServicesAndRuntimes(ServerInspectionSnapshot s) {
        failedSvcTableModel.setRowCount(0);
        for (SystemdServiceEntry svc : s.getFailedServices()) {
            failedSvcTableModel.addRow(new Object[]{svc.unit(), svc.loadState(), svc.activeState(), svc.subState(), svc.description()});
        }
        syncTableScrollHeight(failedSvcTable);

        activeSvcTableModel.setRowCount(0);
        for (SystemdServiceEntry svc : s.getActiveServices()) {
            activeSvcTableModel.addRow(new Object[]{svc.unit(), svc.loadState(), svc.activeState(), svc.subState(), svc.description()});
        }
        syncTableScrollHeight(activeSvcTable);

        containerTableModel.setRowCount(0);
        for (ContainerEntry c : s.getContainers()) {
            containerTableModel.addRow(new Object[]{c.runtime(), c.id(), c.name(), c.image(), c.status(), c.ports()});
        }
        syncTableScrollHeight(containerTable);

        jvmTableModel.setRowCount(0);
        for (JvmProcessEntry j : s.getJvmProcesses()) {
            jvmTableModel.addRow(new Object[]{j.pid(), j.mainClass(), j.args()});
        }
        syncTableScrollHeight(jvmTable);

        gpuTableModel.setRowCount(0);
        for (GpuEntry g : s.getGpus()) {
            gpuTableModel.addRow(new Object[]{
                    g.index(), g.name(), g.utilPct() + "%",
                    String.format(Locale.ROOT, "%.0f / %.0f", g.memUsedMb(), g.memTotalMb()),
                    g.tempC() + "°C", g.powerDraw()
            });
        }
        syncTableScrollHeight(gpuTable);

        cronArea.setText(normalizeDisplayLogText(s.getCronSummary(), I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_NO_CRONTAB)));
        cronArea.setCaretPosition(0);
        syncLogAreaHeight(cronArea);
    }

    private void renderKernelAndSecurity(ServerInspectionSnapshot s) {
        kernelSpecGrid.removeAll();
        String fdUsage = s.getMaxFileHandles() > 0
                ? String.format(Locale.ROOT, "%d / %d (%.2f%%)",
                s.getOpenFileHandles(), s.getMaxFileHandles(), s.getOpenFileHandles() * 100.0 / s.getMaxFileHandles())
                : "—";
        addKvItem(kernelSpecGrid, "系统打开文件句柄 (file-nr)", fdUsage);
        addKvItem(kernelSpecGrid, "单进程限制 (ulimit -n / -u)", s.getUlimitNofile() + " / " + s.getUlimitNproc());
        addKvItem(kernelSpecGrid, "net.core.somaxconn", s.getSomaxconn());
        addKvItem(kernelSpecGrid, "vm.swappiness", s.getSwappiness());
        addKvItem(kernelSpecGrid, "ip_local_port_range", s.getIpLocalPortRange());
        addKvItem(kernelSpecGrid, "tcp_tw_reuse / overcommit", s.getTcpTwReuse() + " / " + s.getOvercommitMemory());
        addKvItem(kernelSpecGrid, "SELinux 状态", s.getSelinuxStatus());
        addKvItem(kernelSpecGrid, "防火墙状态", s.getFirewallStatus());
        addKvItem(kernelSpecGrid, "SSH 近期认证失败计数", String.valueOf(s.getSshFailedLoginCount()));
        addKvItem(kernelSpecGrid, "OOM Killer 记录数", String.valueOf(s.getOomEvents().size()));

        oomLogArea.setText(normalizeDisplayLogText(String.join("\n", s.getOomEvents()), I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_NO_OOM)));
        oomLogArea.setCaretPosition(0);
        syncLogAreaHeight(oomLogArea);
        kernelErrLogArea.setText(normalizeDisplayLogText(String.join("\n", s.getKernelErrors()), I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_NO_KERNEL_ERR)));
        kernelErrLogArea.setCaretPosition(0);
        syncLogAreaHeight(kernelErrLogArea);
        recentLoginArea.setText(normalizeDisplayLogText(String.join("\n", s.getRecentLogins()), I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_NO_RECENT_LOGIN)));
        recentLoginArea.setCaretPosition(0);
        syncLogAreaHeight(recentLoginArea);
    }

    // ==================== 方案 C：右键终端联动闭环 ====================

    private void attachProcessContextMenu() {
        procTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) { handlePopup(e); }
            @Override
            public void mouseReleased(MouseEvent e) { handlePopup(e); }
            private void handlePopup(MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                int viewRow = procTable.rowAtPoint(e.getPoint());
                if (viewRow < 0) return;
                procTable.setRowSelectionInterval(viewRow, viewRow);
                int modelRow = procTable.convertRowIndexToModel(viewRow);
                String pid = String.valueOf(procTableModel.getValueAt(modelRow, 0));
                String cmd = String.valueOf(procTableModel.getValueAt(modelRow, 8));

                JPopupMenu menu = new JPopupMenu();
                menu.add(createMenuItem("复制 PID (" + pid + ")", () -> copyToClipboard(pid)));
                menu.add(createMenuItem("复制完整命令行", () -> copyToClipboard(cmd)));
                menu.addSeparator();
                menu.add(createMenuItem("终端查看打开文件句柄 (lsof -p " + pid + ")",
                        () -> dispatchToTerminal("lsof -p " + pid + " 2>/dev/null | head -n 50", false)));
                menu.add(createMenuItem("终端查看内存与状态 (/proc/" + pid + "/status)",
                        () -> dispatchToTerminal("cat /proc/" + pid + "/status 2>/dev/null | grep -E 'Name|State|Threads|VmRSS|VmSwap|FDSize'", false)));
                menu.add(createMenuItem("终端查看线程树 (ps -Lf -p " + pid + ")",
                        () -> dispatchToTerminal("ps -Lf -p " + pid + " | head -n 40", false)));
                menu.addSeparator();
                menu.add(createMenuItem("发送优雅终止信号 (kill -15 " + pid + ")...",
                        () -> dispatchToTerminal("kill -15 " + pid, true)));
                menu.show(procTable, e.getX(), e.getY());
            }
        });
    }

    private void attachStorageContextMenu() {
        diskTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) { handlePopup(e); }
            @Override
            public void mouseReleased(MouseEvent e) { handlePopup(e); }
            private void handlePopup(MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                int row = diskTable.rowAtPoint(e.getPoint());
                if (row < 0) return;
                diskTable.setRowSelectionInterval(row, row);
                String mount = String.valueOf(diskTableModel.getValueAt(row, 0));
                String safeMount = "/".equals(mount) ? "" : "'" + mount.replace("'", "'\\''") + "'";

                JPopupMenu menu = new JPopupMenu();
                menu.add(createMenuItem("复制挂载点路径 (" + mount + ")", () -> copyToClipboard(mount)));
                menu.addSeparator();
                menu.add(createMenuItem("终端排查大目录 Top20 (du -shx)",
                        () -> dispatchToTerminal("du -shx " + safeMount + "/* 2>/dev/null | sort -hr | head -n 20", false)));
                menu.add(createMenuItem("终端排查 Inode 小文件热点目录",
                        () -> dispatchToTerminal("find " + (safeMount.isEmpty() ? "/" : safeMount)
                                + " -xdev -printf '%h\\n' 2>/dev/null | sort | uniq -c | sort -nr | head -n 15", false)));
                menu.show(diskTable, e.getX(), e.getY());
            }
        });
    }

    private void attachPortContextMenu() {
        portTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) { handlePopup(e); }
            @Override
            public void mouseReleased(MouseEvent e) { handlePopup(e); }
            private void handlePopup(MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                int viewRow = portTable.rowAtPoint(e.getPoint());
                if (viewRow < 0) return;
                portTable.setRowSelectionInterval(viewRow, viewRow);
                int modelRow = portTable.convertRowIndexToModel(viewRow);
                String addr = String.valueOf(portTableModel.getValueAt(modelRow, 1));
                String port = String.valueOf(portTableModel.getValueAt(modelRow, 2));
                String pid = String.valueOf(portTableModel.getValueAt(modelRow, 4));

                JPopupMenu menu = new JPopupMenu();
                menu.add(createMenuItem("复制监听地址 (" + addr + ":" + port + ")", () -> copyToClipboard(addr + ":" + port)));
                menu.addSeparator();
                menu.add(createMenuItem("终端查看端口连接明细 (ss -tnp sport = :" + port + ")",
                        () -> dispatchToTerminal("ss -tnp sport = :" + port + " | head -n 40", false)));
                if (pid != null && pid.matches("\\d+")) {
                    menu.add(createMenuItem("终端查看关联进程详情 (ps -fp " + pid + ")",
                            () -> dispatchToTerminal("ps -fp " + pid + " -o pid,ppid,user,pcpu,pmem,etime,args", false)));
                }
                menu.show(portTable, e.getX(), e.getY());
            }
        });
    }

    private void attachServiceContextMenu(JTable table) {
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) { handlePopup(e); }
            @Override
            public void mouseReleased(MouseEvent e) { handlePopup(e); }
            private void handlePopup(MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                int row = table.rowAtPoint(e.getPoint());
                if (row < 0) return;
                table.setRowSelectionInterval(row, row);
                String unit = String.valueOf(table.getModel().getValueAt(row, 0));

                JPopupMenu menu = new JPopupMenu();
                menu.add(createMenuItem("终端查看服务状态 (systemctl status)",
                        () -> dispatchToTerminal("systemctl status " + unit + " --no-pager", false)));
                menu.add(createMenuItem("终端查看最近 80 行日志 (journalctl)",
                        () -> dispatchToTerminal("journalctl -u " + unit + " -n 80 --no-pager", false)));
                menu.add(createMenuItem("复制服务名称", () -> copyToClipboard(unit)));
                menu.show(table, e.getX(), e.getY());
            }
        });
    }

    private void attachContainerContextMenu() {
        containerTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) { handlePopup(e); }
            @Override
            public void mouseReleased(MouseEvent e) { handlePopup(e); }
            private void handlePopup(MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                int row = containerTable.rowAtPoint(e.getPoint());
                if (row < 0) return;
                containerTable.setRowSelectionInterval(row, row);
                String runtime = String.valueOf(containerTableModel.getValueAt(row, 0));
                String id = String.valueOf(containerTableModel.getValueAt(row, 1));
                String name = String.valueOf(containerTableModel.getValueAt(row, 2));

                JPopupMenu menu = new JPopupMenu();
                menu.add(createMenuItem("终端查看容器日志 (tail 100)",
                        () -> dispatchToTerminal(runtime + " logs --tail 100 " + id, false)));
                menu.add(createMenuItem("终端查看容器实时资源 (stats)",
                        () -> dispatchToTerminal(runtime + " stats --no-stream " + id, false)));
                menu.add(createMenuItem("复制容器名称 (" + name + ")", () -> copyToClipboard(name)));
                menu.show(containerTable, e.getX(), e.getY());
            }
        });
    }

    private void attachJvmContextMenu() {
        jvmTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) { handlePopup(e); }
            @Override
            public void mouseReleased(MouseEvent e) { handlePopup(e); }
            private void handlePopup(MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                int row = jvmTable.rowAtPoint(e.getPoint());
                if (row < 0) return;
                jvmTable.setRowSelectionInterval(row, row);
                String pid = String.valueOf(jvmTableModel.getValueAt(row, 0));

                JPopupMenu menu = new JPopupMenu();
                menu.add(createMenuItem("终端查看 GC 水位 (jstat -gcutil)",
                        () -> dispatchToTerminal("jstat -gcutil " + pid + " 1000 5", false)));
                menu.add(createMenuItem("终端查看线程状态统计 (jstack)",
                        () -> dispatchToTerminal("jstack " + pid + " | grep 'java.lang.Thread.State' | sort | uniq -c", false)));
                menu.add(createMenuItem("复制 JVM PID (" + pid + ")", () -> copyToClipboard(pid)));
                menu.show(jvmTable, e.getX(), e.getY());
            }
        });
    }

    /**
     * 安全下发运维诊断命令至当前活动 SSH 终端（敏感操作二次确认，无终端回调时自动降级复制到剪贴板）。
     */
    public void dispatchToTerminal(String command, boolean requireConfirm) {
        if (command == null || command.isBlank()) {
            return;
        }
        if (requireConfirm) {
            int ans = JOptionPane.showConfirmDialog(
                    this,
                    "确认将以下敏感运维指令发送至当前 SSH 终端执行？\n\n" + command,
                    "高危指令二次确认",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE
            );
            if (ans != JOptionPane.YES_OPTION) {
                return;
            }
        }
        if (terminalCommandSender != null) {
            terminalCommandSender.accept(command);
            ToastUtils.showSuccess(this, I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_TOAST_CMD_SENT));
        } else {
            copyToClipboard(command);
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_TOAST_CMD_COPIED_FALLBACK));
        }
    }

    // ==================== 导出与自动轮询 ====================

    private void showExportMenu() {
        if (latestSnapshot == null) {
            ToastUtils.showWarning(this, I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_TOAST_REFRESH_FIRST));
            return;
        }
        JPopupMenu menu = new JPopupMenu();
        menu.add(createMenuItem("复制 Markdown 巡检报告到剪贴板", () -> {
            copyToClipboard(latestSnapshot.toMarkdownReport());
            ToastUtils.showSuccess(this, I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_TOAST_MD_COPIED));
        }));
        menu.add(createMenuItem("导出 Markdown 文件 (.md)...", () -> saveReportToFile("md", latestSnapshot.toMarkdownReport())));
        menu.add(createMenuItem("导出 JSON 结构化数据 (.json)...", () -> saveReportToFile("json", latestSnapshot.toJsonReport())));
        menu.show(exportBtn, 0, exportBtn.getHeight());
    }

    private void saveReportToFile(String ext, String content) {
        String safeHost = hostIp.replaceAll("[^a-zA-Z0-9._-]", "_");
        String defaultName = "server-inspect-" + safeHost + "." + ext;
        NativeFileChooser.saveFile(
                this,
                I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_EXPORT_TITLE),
                SftpBrowserWidget.getDefaultDownloadDir(),
                defaultName,
                NativeFileChooser.FileFilter.of(ext.toUpperCase(Locale.ROOT) + " (*." + ext + ")", ext)
        ).ifPresent(chosen -> {
            File selectedFile = chosen.getName().toLowerCase(Locale.ROOT).endsWith("." + ext)
                    ? chosen
                    : new File(chosen.getParentFile(), chosen.getName() + "." + ext);
            AppExecutors.io().execute(() -> {
                try {
                    Files.writeString(selectedFile.toPath(), content, StandardCharsets.UTF_8);
                    SwingUtilities.invokeLater(() -> ToastUtils.showSuccess(this, I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_TOAST_EXPORTED, selectedFile.getName())));
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> ToastUtils.showError(this, I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_TOAST_EXPORT_FAILED, ex.getMessage())));
                }
            });
        });
    }

    private void onAutoRefreshIntervalChanged(String selected) {
        stopAutoRefresh();
        int seconds = 0;
        if (selected != null) {
            if (selected.equals(I18nUtils.getString(I18nKeys.SERVER_DIAG_AUTOREFRESH_3S)) || selected.contains("3")) {
                seconds = 3;
            } else if (selected.equals(I18nUtils.getString(I18nKeys.SERVER_DIAG_AUTOREFRESH_5S)) || selected.contains("5")) {
                seconds = 5;
            } else if (selected.equals(I18nUtils.getString(I18nKeys.SERVER_DIAG_AUTOREFRESH_10S)) || selected.contains("10")) {
                seconds = 10;
            }
        }
        if (seconds > 0 && !AppExecutors.isShuttingDown()) {
            autoRefreshFuture = AppExecutors.scheduleMonitorWithFixedDelay(
                    () -> {
                        if (isDisplayable() && isShowing()) {
                            refreshAsync();
                        }
                    },
                    seconds, seconds, TimeUnit.SECONDS
            );
        }
    }

    private void stopAutoRefresh() {
        if (autoRefreshFuture != null) {
            autoRefreshFuture.cancel(false);
            autoRefreshFuture = null;
        }
    }

    private void initShortcutsAndLifecycle() {
        JRootPane rp = getRootPane();
        rp.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeDialog");
        rp.getActionMap().put("closeDialog", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) { dispose(); }
        });
        int menuMask = MacWindowUtils.isMac() ? KeyEvent.META_DOWN_MASK : KeyEvent.CTRL_DOWN_MASK;
        rp.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_R, menuMask), "refreshMetrics");
        rp.getActionMap().put("refreshMetrics", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) { refreshAsync(); }
        });
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                stopAutoRefresh();
                OPEN_DIALOGS.remove(hostIp, ServerDetailDialog.this);
            }
        });
    }

    @Override
    public void dispose() {
        stopAutoRefresh();
        OPEN_DIALOGS.remove(hostIp, this);
        super.dispose();
    }

    // ==================== 过滤与渲染辅助 ====================

    private void applyProcessFilter() {
        applyTableTextFilter(procSorter, procSearchField);
        syncTableScrollHeight(procTable);
    }

    private void applyPortFilter() {
        applyTableTextFilter(portSorter, portSearchField);
        syncTableScrollHeight(portTable);
    }

    private static void applyTableTextFilter(TableRowSorter<DefaultTableModel> sorter, JTextField searchField) {
        if (sorter == null || searchField == null) return;
        String q = searchField.getText() != null ? searchField.getText().trim() : "";
        if (q.isEmpty()) {
            sorter.setRowFilter(null);
        } else {
            sorter.setRowFilter(RowFilter.regexFilter("(?i)" + Pattern.quote(q)));
        }
    }

    private DefaultTableCellRenderer createProcessCellRenderer() {
        return new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                JLabel l = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                l.setOpaque(false);
                l.setBorder(new EmptyBorder(0, 6, 0, 6));
                l.setFont(column == 8 ? FontUtils.getTerminalFont(Font.PLAIN, 11.5f) : FontUtils.getUIFont(Font.PLAIN, 11.5f));
                l.setHorizontalAlignment((column == 0 || column == 1 || column == 4 || column == 5 || column == 6)
                        ? SwingConstants.RIGHT : SwingConstants.LEFT);
                if (!isSelected) {
                    int mr = table.convertRowIndexToModel(row);
                    String st = String.valueOf(procTableModel.getValueAt(mr, 3));
                    if (st.startsWith("Z") || st.startsWith("D")) {
                        l.setForeground(ThemeUtils.getDangerColor());
                    } else if (column == 4 && value instanceof Double d && d >= 70.0) {
                        l.setForeground(ThemeUtils.getWarningColor());
                    } else {
                        l.setForeground(UIManager.getColor("Label.foreground"));
                    }
                } else {
                    l.setForeground(ThemeUtils.getSelectionForeground());
                }
                if (column == 8 && value != null) {
                    l.setToolTipText(value.toString());
                }
                return l;
            }
        };
    }

    private DefaultTableCellRenderer createStorageAlertRenderer() {
        return new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                JLabel l = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                l.setOpaque(false);
                l.setBorder(new EmptyBorder(0, 6, 0, 6));
                l.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
                l.setHorizontalAlignment(column >= 3 ? SwingConstants.RIGHT : SwingConstants.LEFT);
                if (!isSelected) {
                    if ((column == 6 || column == 8) && value != null) {
                        int pct = parsePctFromCell(value.toString());
                        if (pct >= 95) {
                            l.setForeground(ThemeUtils.getDangerColor());
                        } else if (pct >= 85) {
                            l.setForeground(ThemeUtils.getWarningColor());
                        } else {
                            l.setForeground(UIManager.getColor("Label.foreground"));
                        }
                    } else {
                        l.setForeground(UIManager.getColor("Label.foreground"));
                    }
                } else {
                    l.setForeground(ThemeUtils.getSelectionForeground());
                }
                return l;
            }
        };
    }

    private static int parsePctFromCell(String s) {
        try {
            return Integer.parseInt(s.replace("%", "").trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private static JTable createCleanTable(DefaultTableModel model) {
        RoundedSelectionTable table = new RoundedSelectionTable(model) {
            @Override
            public Color getGridColor() {
                return ThemeUtils.getTableHeaderSeparatorColor();
            }
        };
        table.setShowGrid(true);
        table.setShowHorizontalLines(true);
        table.setShowVerticalLines(true);
        table.setIntercellSpacing(new Dimension(1, 1));
        table.setGridColor(ThemeUtils.getTableHeaderSeparatorColor());
        table.setDefaultRenderer(Object.class, createDefaultDiagnosticCellRenderer());
        return table;
    }

    private static DefaultTableCellRenderer createDefaultDiagnosticCellRenderer() {
        return new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                JLabel label = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                label.setOpaque(false);
                label.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
                label.setBorder(new EmptyBorder(0, 6, 0, 6));
                label.setForeground(isSelected ? ThemeUtils.getSelectionForeground() : UIManager.getColor("Label.foreground"));
                if (value != null && !value.toString().isBlank()) {
                    label.setToolTipText(value.toString());
                } else {
                    label.setToolTipText(null);
                }
                return label;
            }
        };
    }

    private static void setColumnWidths(JTable t, int[] widths) {
        for (int i = 0; i < widths.length && i < t.getColumnModel().getColumnCount(); i++) {
            t.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
    }

    /**
     * 计算表格应默认展示的行数：大于 10 条默认展示 10 行，小于等于 10 条展示全部。
     */
    public static int computeVisibleRows(int totalRowCount) {
        if (totalRowCount <= 0) {
            return 0;
        }
        return Math.min(totalRowCount, MAX_DEFAULT_VISIBLE_ROWS);
    }

    /**
     * 根据表格当前可见行数计算其 JScrollPane 精确高度（表头 + min(rowCount, 10) 行内容 + 边框）。
     */
    static int computeScrollPaneHeightForTable(JTable table) {
        int visibleRows = computeVisibleRows(table.getRowCount());
        int rowHeight = table.getRowHeight() > 0 ? table.getRowHeight() : 26;
        int headerHeight = (table.getTableHeader() != null && table.getTableHeader().getPreferredSize().height > 0)
                ? table.getTableHeader().getPreferredSize().height
                : 26;
        int bodyHeight = visibleRows > 0 ? visibleRows * rowHeight : 22;
        return headerHeight + bodyHeight + 2;
    }

    private static void syncTableScrollHeight(JTable table) {
        if (table == null) return;
        applyTableScrollHeight(table, computeScrollPaneHeightForTable(table));
    }

    private static void syncPairedTableScrollHeights(JTable leftTable, JTable rightTable) {
        if (leftTable == null && rightTable == null) return;
        int leftH = leftTable != null ? computeScrollPaneHeightForTable(leftTable) : 0;
        int rightH = rightTable != null ? computeScrollPaneHeightForTable(rightTable) : 0;
        int syncedH = Math.max(leftH, rightH);
        if (leftTable != null) {
            applyTableScrollHeight(leftTable, syncedH);
        }
        if (rightTable != null) {
            applyTableScrollHeight(rightTable, syncedH);
        }
    }

    private static void applyTableScrollHeight(JTable table, int scrollHeight) {
        JScrollPane sp = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, table);
        if (sp == null) return;
        Dimension pref = new Dimension(0, scrollHeight);
        sp.setPreferredSize(pref);
        sp.setMinimumSize(new Dimension(0, scrollHeight));
        sp.setMaximumSize(new Dimension(Integer.MAX_VALUE, scrollHeight));
        Container parent = sp.getParent();
        if (parent instanceof JComponent parentComp) {
            if (Boolean.TRUE.equals(parentComp.getClientProperty("serverDiag.titledTableWrap"))) {
                parentComp.setPreferredSize(null);
                parentComp.setMaximumSize(new Dimension(Integer.MAX_VALUE, parentComp.getPreferredSize().height));
            }
            parentComp.revalidate();
            if (parentComp.getParent() instanceof JComponent grandParent) {
                grandParent.revalidate();
            }
        }
        sp.revalidate();
    }

    /**
     * 规范化日志/文本展示内容：去除首尾多余空白行，为空时回退提示文案。
     */
    private static String normalizeDisplayLogText(String raw, String emptyFallback) {
        if (raw == null || raw.isBlank()) {
            return emptyFallback;
        }
        String normalized = raw.replace("\r\n", "\n").replace('\r', '\n').strip();
        return normalized.isEmpty() ? emptyFallback : normalized;
    }

    /**
     * 计算开启自动折行 (lineWrap=true) 的 JTextArea 在给定可用宽度下的实际视觉行数，
     * 避免 JTextArea.getLineCount() 只统计逻辑换行符导致长日志折行后底部文字被裁切。
     */
    public static int computeWrappedVisualLineCount(JTextArea area, int availableWidth) {
        if (area == null) {
            return 1;
        }
        String text = area.getText();
        if (text == null || text.isEmpty()) {
            return 1;
        }
        FontMetrics fm = area.getFontMetrics(area.getFont());
        Insets insets = area.getInsets();
        int contentWidth = availableWidth - insets.left - insets.right - 12;
        if (contentWidth <= 80) {
            contentWidth = 680;
        }
        String[] logicalLines = text.split("\n", -1);
        int visualLines = 0;
        for (String line : logicalLines) {
            if (line.isEmpty()) {
                visualLines += 1;
                continue;
            }
            int lineWidth = fm != null ? fm.stringWidth(line) : line.length() * 7;
            if (lineWidth <= contentWidth) {
                visualLines += 1;
            } else {
                int currentWidth = 0;
                int wrapped = 1;
                for (int i = 0; i < line.length(); i++) {
                    int cw = fm != null ? fm.charWidth(line.charAt(i)) : 7;
                    if (currentWidth + cw > contentWidth && currentWidth > 0) {
                        wrapped++;
                        currentWidth = cw;
                    } else {
                        currentWidth += cw;
                    }
                }
                visualLines += wrapped;
            }
        }
        return Math.max(1, visualLines);
    }

    private static void syncLogAreaHeight(JTextArea area) {
        if (area == null) return;
        JScrollPane sp = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, area);
        if (sp == null) return;
        int vpWidth = sp.getViewport() != null ? sp.getViewport().getWidth() : 0;
        int visualLines = computeWrappedVisualLineCount(area, vpWidth);
        int visibleLines = Math.min(visualLines, MAX_DEFAULT_VISIBLE_ROWS);
        FontMetrics fm = area.getFontMetrics(area.getFont());
        int lineHeight = fm != null && fm.getHeight() > 0 ? fm.getHeight() : 16;
        Insets areaInsets = area.getInsets();
        // 额外预留 8px 底部呼吸缓冲，避免末行下伸部 (g/y/p/j) 或边框像素裁切
        int scrollHeight = visibleLines * lineHeight + areaInsets.top + areaInsets.bottom + 8;
        if (sp.getPreferredSize() != null && sp.getPreferredSize().height == scrollHeight) {
            return;
        }
        sp.setPreferredSize(new Dimension(0, scrollHeight));
        sp.setMinimumSize(new Dimension(0, scrollHeight));
        sp.setMaximumSize(new Dimension(Integer.MAX_VALUE, scrollHeight));
        Container parent = sp.getParent();
        if (parent instanceof JComponent parentComp) {
            parentComp.setPreferredSize(null);
            parentComp.setMaximumSize(new Dimension(Integer.MAX_VALUE, parentComp.getPreferredSize().height));
            parentComp.revalidate();
            if (parentComp.getParent() instanceof JComponent grandParent) {
                grandParent.revalidate();
            }
        }
        sp.revalidate();
    }

    /**
     * 嵌套滚动转发：当内部表格/日志区无需滚动或已滚到顶/底边界时，将滚轮事件平滑转发给外层页面 JScrollPane，避免滚动卡顿。
     */
    private static void installWheelForwarding(JScrollPane innerScroll) {
        innerScroll.addMouseWheelListener(e -> {
            JScrollBar vBar = innerScroll.getVerticalScrollBar();
            boolean canScrollInner = vBar != null && vBar.isVisible()
                    && vBar.getMaximum() - vBar.getVisibleAmount() > 0;
            boolean atTop = !canScrollInner || vBar.getValue() <= vBar.getMinimum();
            boolean atBottom = !canScrollInner || vBar.getValue() + vBar.getVisibleAmount() >= vBar.getMaximum();
            if (!canScrollInner || (e.getWheelRotation() < 0 && atTop) || (e.getWheelRotation() > 0 && atBottom)) {
                Container parent = innerScroll.getParent();
                JScrollPane outerScroll = parent != null
                        ? (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, parent)
                        : null;
                if (outerScroll != null) {
                    outerScroll.dispatchEvent(SwingUtilities.convertMouseEvent(innerScroll, e, outerScroll));
                }
            }
        });
    }

    private static Color resolveCardBorderColor() {
        return AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper()
                ? ThemeUtils.getGlassBorderColor()
                : ThemeUtils.getInputBorderColor();
    }

    private static JScrollPane createRoundedContentScrollPane(Component view) {
        JScrollPane sp = new JScrollPane(view) {
            @Override
            public void setColumnHeaderView(Component headerView) {
                super.setColumnHeaderView(headerView);
                if (getColumnHeader() != null) {
                    getColumnHeader().setOpaque(false);
                }
            }

            @Override
            protected void paintComponent(Graphics g) {
                if (AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper()) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        int arc = ThemeUtils.getCardArc();
                        g2.setColor(ThemeUtils.isDark() ? new Color(18, 20, 24, 140) : new Color(255, 255, 255, 140));
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
                    } finally {
                        g2.dispose();
                    }
                }
                super.paintComponent(g);
            }

            @Override
            protected void paintChildren(Graphics g) {
                int w = getWidth();
                int h = getHeight();
                if (w > 2 && h > 2) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        int innerArc = Math.max(0, ThemeUtils.getCardArc() - 2);
                        g2.clip(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, innerArc, innerArc));
                        super.paintChildren(g2);
                    } finally {
                        g2.dispose();
                    }
                } else {
                    super.paintChildren(g);
                }
            }
        };
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        ScrollBarUtils.applyIdeaScrollBar(sp);
        sp.setBorder(ThemeUtils.createDynamicRoundedBorder(
                1,
                ThemeUtils.getCardArc(),
                ServerDetailDialog::resolveCardBorderColor
        ));
        return sp;
    }

    private static JScrollPane wrapTableInScroll(JTable table) {
        JScrollPane sp = createRoundedContentScrollPane(table);
        sp.setColumnHeaderView(table.getTableHeader());
        if (sp.getColumnHeader() != null) {
            sp.getColumnHeader().setOpaque(false);
        }
        JPanel headerCorner = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setColor(ThemeUtils.getTableHeaderSeparatorColor());
                    // 使用 fillRect 与 MatteBorder / FlatTableHeaderUI.paintBottomSeparator 像素严格对齐，杜绝 Retina 2x 屏上 1px 折线错位
                    g2.fillRect(0, getHeight() - 1, getWidth(), 1);
                } finally {
                    g2.dispose();
                }
            }
        };
        headerCorner.setOpaque(false);
        sp.setCorner(JScrollPane.UPPER_RIGHT_CORNER, headerCorner);
        installWheelForwarding(sp);
        int initHeight = computeScrollPaneHeightForTable(table);
        sp.setPreferredSize(new Dimension(0, initHeight));
        sp.setMinimumSize(new Dimension(0, initHeight));
        sp.setMaximumSize(new Dimension(Integer.MAX_VALUE, initHeight));
        return sp;
    }

    private static JPanel wrapTitledTable(String title, JTable table) {
        JPanel p = new JPanel(new BorderLayout(0, 4));
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.putClientProperty("serverDiag.titledTableWrap", Boolean.TRUE);
        p.add(createSectionHeader(title), BorderLayout.NORTH);
        p.add(wrapTableInScroll(table), BorderLayout.CENTER);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        return p;
    }

    private static JTextArea createReadOnlyLogArea(int rows) {
        JTextArea area = new JTextArea(rows, 40);
        area.setEditable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(false);
        area.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
        area.setForeground(UIManager.getColor("Label.foreground"));
        area.setBorder(new EmptyBorder(6, 8, 6, 8));
        return area;
    }

    private static JPanel wrapAdaptiveLogCard(String title, JTextArea area) {
        JPanel p = new JPanel(new BorderLayout(0, 4));
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(createSectionHeader(title), BorderLayout.NORTH);
        JScrollPane sp = createRoundedContentScrollPane(area);
        installWheelForwarding(sp);
        sp.getViewport().addComponentListener(new ComponentAdapter() {
            private int lastWidth = -1;

            @Override
            public void componentResized(ComponentEvent e) {
                int w = sp.getViewport().getWidth();
                if (w > 0 && w != lastWidth) {
                    lastWidth = w;
                    syncLogAreaHeight(area);
                }
            }
        });
        p.add(sp, BorderLayout.CENTER);
        syncLogAreaHeight(area);
        return p;
    }

    private static JScrollPane wrapInScroll(JComponent content) {
        ViewportWidthTrackingPanel wrapper = new ViewportWidthTrackingPanel(content);
        JScrollPane sp = new JScrollPane(wrapper);
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.setBorder(null);
        sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        ScrollBarUtils.applyIdeaScrollBar(sp);
        return sp;
    }

    /**
     * 强制跟踪 JScrollPane 视口宽度的容器，彻底杜绝长文本（CPU 型号/内核版本/详情条）将右侧卡片挤出视口造成截断遮挡。
     */
    private static final class ViewportWidthTrackingPanel extends JPanel implements Scrollable {
        ViewportWidthTrackingPanel(JComponent content) {
            super(new BorderLayout());
            setOpaque(false);
            add(content, BorderLayout.NORTH);
        }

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
            return Math.max(visibleRect.height - 32, 32);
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

    private static JPanel createKpiCard(String title, JComponent centerComp, JLabel footerLabel) {
        JPanel inner = new JPanel(new BorderLayout(0, 6));
        inner.setOpaque(false);
        inner.setMinimumSize(new Dimension(0, 64));
        JLabel titleLbl = new JLabel(title);
        titleLbl.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        markMutedLabel(titleLbl);
        inner.add(titleLbl, BorderLayout.NORTH);
        inner.add(centerComp, BorderLayout.CENTER);
        inner.add(footerLabel, BorderLayout.SOUTH);
        JPanel card = wrapCardBorder(inner);
        card.setMinimumSize(new Dimension(0, 76));
        return card;
    }

    private static JPanel createMiniPillCard(String label, JLabel valueLabel) {
        JPanel inner = new JPanel(new BorderLayout(0, 2));
        inner.setOpaque(false);
        JLabel t = new JLabel(label);
        t.setFont(FontUtils.getUIFont(Font.PLAIN, 10.5f));
        markMutedLabel(t);
        t.setHorizontalAlignment(SwingConstants.CENTER);
        inner.add(t, BorderLayout.NORTH);
        inner.add(valueLabel, BorderLayout.CENTER);
        return wrapCardBorder(inner);
    }

    private static JLabel createTcpPillValue() {
        JLabel l = new JLabel("0", SwingConstants.CENTER);
        l.setFont(FontUtils.getTerminalFont(Font.BOLD, 14f));
        l.setForeground(UIManager.getColor("Label.foreground"));
        return l;
    }

    private static JPanel wrapCardBorder(JComponent content) {
        return createRoundedBorderedCard(content, ServerDetailDialog::resolveCardBorderColor, new EmptyBorder(8, 10, 8, 10));
    }

    private static JPanel createRoundedBorderedCard(JComponent content, Supplier<Color> borderColorSupplier, EmptyBorder padding) {
        JPanel card = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                if (AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper()) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        int arc = ThemeUtils.getCardArc();
                        g2.setColor(ThemeUtils.isDark() ? new Color(18, 20, 24, 140) : new Color(255, 255, 255, 140));
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
                    } finally {
                        g2.dispose();
                    }
                }
                super.paintComponent(g);
            }
        };
        card.setOpaque(false);
        card.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicRoundedBorder(
                        1,
                        ThemeUtils.getCardArc(),
                        borderColorSupplier
                ),
                padding
        ));
        card.add(content, BorderLayout.CENTER);
        return card;
    }

    private static TitledSeparator createSectionHeader(String title) {
        TitledSeparator sep = new TitledSeparator(title);
        sep.setAlignmentX(Component.LEFT_ALIGNMENT);
        return sep;
    }

    /**
     * 构建左侧分组标题 + 右侧控件（搜索框/勾选框/快捷按钮）的同行栏，
     * 使用动态首选高度与垂直居中对齐，杜绝固定高度硬编码导致的标题上下裁切或遮挡。
     */
    private static JPanel createInlineHeaderRow(String title, JComponent rightControl) {
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);

        TitledSeparator sep = new TitledSeparator(title);
        sep.setBorder(new EmptyBorder(4, 0, 4, 0));
        row.add(sep, BorderLayout.CENTER);

        if (rightControl != null) {
            JPanel rightWrap = new JPanel(new GridBagLayout());
            rightWrap.setOpaque(false);
            rightWrap.add(rightControl);
            row.add(rightWrap, BorderLayout.EAST);
        }

        int prefH = Math.max(30, row.getPreferredSize().height);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, prefH));
        return row;
    }

    private static void addKvItem(JPanel grid, String key, String val) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.setMinimumSize(new Dimension(0, 20));
        JLabel k = new JLabel(key + ":");
        k.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        markMutedLabel(k);
        JLabel v = new JLabel(val != null && !val.isBlank() ? val : "—");
        v.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
        v.setForeground(UIManager.getColor("Label.foreground"));
        v.setMinimumSize(new Dimension(0, 18));
        v.setToolTipText(v.getText());
        row.add(k, BorderLayout.WEST);
        row.add(v, BorderLayout.CENTER);
        grid.add(row);
    }

    private static JLabel createSubStatLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        markMutedLabel(l);
        l.setMinimumSize(new Dimension(0, 16));
        return l;
    }

    private static JLabel createMutedHintLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        markMutedLabel(l);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private static void markMutedLabel(JLabel label) {
        label.putClientProperty("serverDiag.mutedLabel", Boolean.TRUE);
        label.setForeground(UIManager.getColor("Label.disabledForeground"));
    }

    private static void syncMutedLabelsRecursively(Container root, Color mutedFg) {
        if (root == null) return;
        for (Component c : root.getComponents()) {
            if (c instanceof JLabel lbl && Boolean.TRUE.equals(lbl.getClientProperty("serverDiag.mutedLabel"))) {
                lbl.setForeground(mutedFg);
            }
            if (c instanceof Container sub) {
                syncMutedLabelsRecursively(sub, mutedFg);
            }
        }
    }

    private static JTextField createSearchField(String placeholder) {
        JTextField tf = new JTextField();
        tf.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, placeholder);
        tf.putClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON, true);
        tf.putClientProperty(FlatClientProperties.STYLE, "arc: " + ThemeUtils.getCardArc() + "; margin: 2,8,2,8;");
        tf.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        return tf;
    }

    private static JButton createSmallToolbarBtn(String text, AppIcons icon) {
        JButton b = new JButton(text);
        if (icon != null) {
            b.setIcon(icon.get(AppIcons.SIZE_SMALL));
        }
        b.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        b.putClientProperty(FlatClientProperties.STYLE,
                "arc: " + ThemeUtils.getComponentArc() + "; margin: 2,8,2,8; focusWidth: 0; innerFocusWidth: 0;");
        b.setFocusable(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    private static JMenuItem createMenuItem(String label, Runnable action) {
        JMenuItem item = new JMenuItem(label);
        item.addActionListener(e -> action.run());
        return item;
    }

    private static DocumentListener simpleDocListener(Runnable r) {
        return new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { r.run(); }
            @Override public void removeUpdate(DocumentEvent e) { r.run(); }
            @Override public void changedUpdate(DocumentEvent e) { r.run(); }
        };
    }

    private void copyToClipboard(String text) {
        if (text == null) return;
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.SERVER_DIAG_UI_TOAST_COPIED));
        } catch (Exception ignored) {
        }
    }

    private static String formatMb(long mb) {
        if (mb >= 1024) {
            return String.format(Locale.ROOT, "%.1f GB", mb / 1024.0);
        }
        return mb + " MB";
    }

    @Override
    public void refreshTheme() {
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);
        if (titleBarPanel != null) {
            titleBarPanel.setLeadingIcon(AppIcons.COMPUTER.get(AppIcons.SIZE_SMALL, ThemeUtils.getInfoColor()));
            titleBarPanel.refreshTheme();
        }
        DialogWallpaperSupport.syncContainerOpacityForWallpaper(getContentPane());

        Color fg = UIManager.getColor("Label.foreground");
        Color mutedFg = UIManager.getColor("Label.disabledForeground");
        syncMutedLabelsRecursively(getContentPane(), mutedFg);
        JLabel[] valueLabels = {loadKpiValueLabel, tcpEstVal, tcpTwVal, tcpCwVal, tcpListenVal, tcpSynVal, tcpTotalVal};
        for (JLabel label : valueLabels) {
            if (label != null) {
                label.setForeground(fg);
            }
        }
        JTextArea[] logAreas = {cronArea, oomLogArea, kernelErrLogArea, recentLoginArea};
        for (JTextArea area : logAreas) {
            if (area != null) {
                area.setForeground(fg);
            }
        }

        JTable[] allTables = {
                procTable, diskTable, blockTable, ioTable, portTable, netIfTable,
                failedSvcTable, activeSvcTable, containerTable, jvmTable, gpuTable
        };
        Color tableSep = ThemeUtils.getTableHeaderSeparatorColor();
        for (JTable t : allTables) {
            if (t != null) {
                t.setGridColor(tableSep);
                t.repaint();
                if (t.getTableHeader() != null) {
                    t.getTableHeader().repaint();
                }
            }
        }
        if (latestSnapshot != null) {
            renderOverview(latestSnapshot);
            renderNetwork(latestSnapshot);
            renderKernelAndSecurity(latestSnapshot);
        }
        if (navList != null) {
            navList.repaint();
        }
        revalidate();
        repaint();
    }

    // ==================== 测试访问器 ====================

    public JList<String> getNavList() { return navList; }
    public DropdownSelectButton<String> getAutoRefreshCombo() { return autoRefreshCombo; }
    public DropdownSelectButton<String> getProcModeSelect() { return procModeSelect; }
    public JTable getProcTable() { return procTable; }
    public JTable getDiskTable() { return diskTable; }
    public JTable getBlockTable() { return blockTable; }
    public JTable getIoTable() { return ioTable; }
    public JTable getPortTable() { return portTable; }
    public JTable getNetIfTable() { return netIfTable; }
    public JTable getFailedSvcTable() { return failedSvcTable; }
    public JTable getActiveSvcTable() { return activeSvcTable; }
    public JTable getContainerTable() { return containerTable; }
    public JTable getJvmTable() { return jvmTable; }
    public JTable getGpuTable() { return gpuTable; }
    public JTextArea getCronArea() { return cronArea; }
    public JTextArea getOomLogArea() { return oomLogArea; }
    public JTextArea getKernelErrLogArea() { return kernelErrLogArea; }
    public JTextArea getRecentLoginArea() { return recentLoginArea; }
    public JCheckBox getHideVirtualFsCheckBox() { return hideVirtualFsCheckBox; }
    public ServerInspectionSnapshot getLatestSnapshot() { return latestSnapshot; }
    public void selectCategory(int index) {
        if (index >= 0 && index < NAV_KEYS.length) {
            navList.setSelectedIndex(index);
            cardLayout.show(cardPanel, NAV_KEYS[index]);
        }
    }
}
