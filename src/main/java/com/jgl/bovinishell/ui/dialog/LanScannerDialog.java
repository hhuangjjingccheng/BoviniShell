package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.core.event.OpenSessionEvent;
import com.jgl.bovinishell.netscan.LanScanConfigValidator;
import com.jgl.bovinishell.netscan.LanScanCoordinator;
import com.jgl.bovinishell.netscan.LanScanCoordinator.ActiveScanHandle;
import com.jgl.bovinishell.netscan.PortProbeService;
import com.jgl.bovinishell.netscan.SubnetDiscoveryService;
import com.jgl.bovinishell.netscan.model.HostScanEvent;
import com.jgl.bovinishell.netscan.model.HostScanSnapshot;
import com.jgl.bovinishell.netscan.model.HostScanState;
import com.jgl.bovinishell.netscan.model.LanScanConfig;
import com.jgl.bovinishell.netscan.model.LanScanSummary;
import com.jgl.bovinishell.netscan.model.PingResult;
import com.jgl.bovinishell.netscan.model.SubnetCandidate;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.ui.MainWindow;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.ui.components.IpMatrixCanvas;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.NativeFileChooser;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.AbstractAction;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.JViewport;
import javax.swing.KeyStroke;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * QuickPing 局域网快速扫描独立顶层窗口 (LanScannerDialog)。
 * <p>
 * 对标 {@link ServerDetailDialog} 采用完全独立的顶层 {@link JFrame}（无主窗口 owner 绑定，
 * 开启 {@link Dialog.ModalExclusionType#APPLICATION_EXCLUDE}），彻底不遮挡、不阻塞主窗口，
 * 支持自由切换至主界面上层、独立最小化或按需开启标题栏「置顶」：
 * <ul>
 *   <li>零新增依赖跨平台 ICMP（Windows {@code IPHLPAPI.DLL} / POSIX {@code SOCK_DGRAM} / 兜底引擎）；</li>
 *   <li>80ms 节流批量刷新 1–255 双缓冲高 DPI IP 矩阵，支持 {@code F5} 启停与 {@code Esc} 停止/关闭；</li>
 *   <li>已纳管会话自动角标高亮、零依赖 ARP MAC 补齐、常见运维端口快扫、单机持续 Ping 监控、一键新建/直连 SSH 与 CSV/JSON 导出。</li>
 * </ul>
 */
public class LanScannerDialog extends JFrame implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(LanScannerDialog.class);
    private static final int UI_DRAIN_INTERVAL_MS = 80;
    private static final int DIALOG_WIDTH = 940;
    private static final int DIALOG_HEIGHT = 700;
    private static final int MIN_WIDTH = 780;
    private static final int MIN_HEIGHT = 560;

    private final MainWindow mainWindow;
    private final LanScanCoordinator coordinator;
    private final SubnetDiscoveryService subnetDiscoveryService;
    private final SessionRepository sessionRepository;

    private DialogTitleBarPanel titleBarPanel;
    private JToggleButton pinTopToggle;
    private JTextField prefixField;
    private JTextField startHostField;
    private JTextField endHostField;
    private JTextField timeoutField;
    private JTextField threadsField;
    private JButton scanBtn;
    private JButton stopBtn;
    private JButton localSubnetBtn;
    private JCheckBox onlyOnlineCheckBox;
    private JCheckBox resolveArpCheckBox;
    private JCheckBox probePortsCheckBox;
    private JButton exportCsvBtn;
    private JButton exportJsonBtn;

    private JLabel statOnlineValue;
    private JLabel statOfflineValue;
    private JLabel statPendingValue;
    private JLabel statAvgRttValue;
    private JLabel statElapsedValue;
    private JLabel statManagedValue;

    private IpMatrixCanvas matrixCanvas;
    private JScrollPane matrixScrollPane;
    private JLabel detailLabel;
    private JPanel monitorStripPanel;
    private JLabel monitorLabel;
    private JButton stopMonitorBtn;
    private JLabel statusLabel;

    private final ConcurrentLinkedQueue<HostScanEvent> eventQueue = new ConcurrentLinkedQueue<>();
    private final Timer uiDrainTimer;
    private volatile ActiveScanHandle activeScan;
    private volatile long activeGenerationId = -1L;
    private volatile long scanStartNanos = 0L;
    private volatile LanScanConfig lastConfig;
    private volatile boolean closed;
    private boolean hasCompletedOnce;

    // 单机持续 Ping 监控状态
    private volatile ScheduledFuture<?> monitorTask;
    private volatile String monitorTargetIp;
    private final AtomicInteger monitorSent = new AtomicInteger();
    private final AtomicInteger monitorReceived = new AtomicInteger();
    private final AtomicLong monitorRttSum = new AtomicLong();

    public LanScannerDialog(MainWindow mainWindow) {
        this(
                mainWindow,
                AppContext.getService(LanScanCoordinator.class),
                AppContext.getService(SubnetDiscoveryService.class),
                AppContext.getService(SessionRepository.class)
        );
    }

    public LanScannerDialog(
            Window referenceWindow,
            LanScanCoordinator coordinator,
            SubnetDiscoveryService subnetDiscoveryService,
            SessionRepository sessionRepository
    ) {
        super(I18nUtils.getString(I18nKeys.QUICKPING_DIALOG_TITLE));
        this.mainWindow = referenceWindow instanceof MainWindow mw ? mw : null;
        this.coordinator = coordinator;
        this.subnetDiscoveryService = subnetDiscoveryService;
        this.sessionRepository = sessionRepository;
        this.uiDrainTimer = new Timer(UI_DRAIN_INTERVAL_MS, e -> drainPendingEvents());
        this.uiDrainTimer.setRepeats(true);

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        // 完全独立于主窗口：点击主窗口可自由切至上层，即使主窗口打开模态弹窗也不阻塞本窗口查看与拖动
        setModalExclusionType(Dialog.ModalExclusionType.APPLICATION_EXCLUDE);
        setAlwaysOnTop(false);
        if (referenceWindow instanceof Frame f && f.getIconImages() != null && !f.getIconImages().isEmpty()) {
            setIconImages(f.getIconImages());
        }

        initComponents(referenceWindow);
        initEvents();
        detectLocalSubnetAsync(false, true);
    }

    private void initComponents(Window referenceWindow) {
        setSize(DIALOG_WIDTH, DIALOG_HEIGHT);
        setMinimumSize(new Dimension(MIN_WIDTH, MIN_HEIGHT));
        positionIndependently(referenceWindow);
        getContentPane().setLayout(new BorderLayout());

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);

        MacWindowUtils.applyStandaloneWindowTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        titleBarPanel = new DialogTitleBarPanel(
                this,
                getTitle(),
                AppIcons.QUICK_PING.get(AppIcons.SIZE_MEDIUM)
        );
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
        titleBarPanel.setTrailingComponent(pinTopToggle);
        getContentPane().add(titleBarPanel, BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(0, 10));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(10, 14, 10, 14));

        JPanel topSection = new JPanel();
        topSection.setLayout(new BoxLayout(topSection, BoxLayout.Y_AXIS));
        topSection.setOpaque(false);
        topSection.add(buildControlsCard());
        topSection.add(Box.createVerticalStrut(8));
        topSection.add(buildStatsRow());
        body.add(topSection, BorderLayout.NORTH);

        body.add(buildMatrixCard(), BorderLayout.CENTER);
        body.add(buildFooterInspector(), BorderLayout.SOUTH);

        getContentPane().add(body, BorderLayout.CENTER);
        getContentPane().add(buildStatusBar(), BorderLayout.SOUTH);

        DialogWallpaperSupport.install(this);
        installKeyboardShortcuts();
    }

    /**
     * 智能错位定位独立窗口：基于主窗口所在屏幕居中偏右下并限制在可用工作区内，
     * 方便点击主界面切换层级或拖至一侧/副屏并行对照。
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

            int targetX;
            int targetY;
            if (referenceWindow != null && referenceWindow.isShowing()) {
                Point refLoc = referenceWindow.getLocationOnScreen();
                targetX = refLoc.x + 56;
                targetY = refLoc.y + 42;
            } else {
                targetX = usableX + (usableW - getWidth()) / 2;
                targetY = usableY + (usableH - getHeight()) / 2;
            }

            targetX = Math.clamp(targetX, usableX, usableX + usableW - getWidth());
            targetY = Math.clamp(targetY, usableY, usableY + usableH - getHeight());
            setLocation(targetX, targetY);
        } catch (Throwable t) {
            log.trace("独立窗口智能错位定位失败，回退屏幕居中: {}", t.getMessage());
            setLocationRelativeTo(null);
        }
    }

    private JPanel buildControlsCard() {
        RoundedCardPanel card = new RoundedCardPanel(new BorderLayout(0, 8));
        card.setArc(10);
        card.setBorder(new EmptyBorder(10, 12, 10, 12));

        // 第一行：5 项参数输入 + 主操作按钮
        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        row1.setOpaque(false);

        prefixField = createNumericOrIpField(LanScanConfig.DEFAULT_PREFIX, 118);
        startHostField = createNumericOrIpField(String.valueOf(LanScanConfig.DEFAULT_START_HOST), 48);
        endHostField = createNumericOrIpField(String.valueOf(LanScanConfig.DEFAULT_END_HOST), 48);
        timeoutField = createNumericOrIpField(String.valueOf(LanScanConfig.DEFAULT_TIMEOUT_MS), 58);
        threadsField = createNumericOrIpField(String.valueOf(LanScanConfig.DEFAULT_THREADS), 48);

        row1.add(createFieldLabel(I18nUtils.getString(I18nKeys.QUICKPING_LABEL_PREFIX)));
        row1.add(prefixField);
        row1.add(createFieldLabel(I18nUtils.getString(I18nKeys.QUICKPING_LABEL_RANGE)));
        row1.add(startHostField);
        JLabel dash = createFieldLabel("-");
        row1.add(dash);
        row1.add(endHostField);
        row1.add(createFieldLabel(I18nUtils.getString(I18nKeys.QUICKPING_LABEL_TIMEOUT)));
        row1.add(timeoutField);
        row1.add(createFieldLabel(I18nUtils.getString(I18nKeys.QUICKPING_LABEL_THREADS)));
        row1.add(threadsField);

        scanBtn = new JButton(I18nUtils.getString(I18nKeys.QUICKPING_BTN_START), AppIcons.PLAY.get(AppIcons.SIZE_SMALL, Color.WHITE));
        scanBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        scanBtn.putClientProperty("JButton.buttonType", "default");
        scanBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,12,2,12;");
        scanBtn.setPreferredSize(new Dimension(108, 28));
        scanBtn.setFocusable(false);
        scanBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        row1.add(scanBtn);

        stopBtn = new JButton(I18nUtils.getString(I18nKeys.QUICKPING_BTN_STOP), AppIcons.STOP.get(AppIcons.SIZE_SMALL));
        stopBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        stopBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,10,2,10;");
        stopBtn.setPreferredSize(new Dimension(78, 28));
        stopBtn.setFocusable(false);
        stopBtn.setEnabled(false);
        stopBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        row1.add(stopBtn);

        localSubnetBtn = new JButton(I18nUtils.getString(I18nKeys.QUICKPING_BTN_LOCAL_SUBNET), AppIcons.REFRESH.get(AppIcons.SIZE_SMALL));
        localSubnetBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        localSubnetBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        localSubnetBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,8,2,8;");
        localSubnetBtn.setPreferredSize(new Dimension(96, 28));
        localSubnetBtn.setFocusable(false);
        localSubnetBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        row1.add(localSubnetBtn);

        // 第二行：筛选与高级探测开关 + 导出按钮
        JPanel row2 = new JPanel(new BorderLayout(8, 0));
        row2.setOpaque(false);

        JPanel togglesPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        togglesPanel.setOpaque(false);

        onlyOnlineCheckBox = createOptionCheckBox(I18nUtils.getString(I18nKeys.QUICKPING_TOGGLE_ONLY_ONLINE), false);
        resolveArpCheckBox = createOptionCheckBox(I18nUtils.getString(I18nKeys.QUICKPING_TOGGLE_RESOLVE_ARP), true);
        probePortsCheckBox = createOptionCheckBox(I18nUtils.getString(I18nKeys.QUICKPING_TOGGLE_PROBE_PORTS), false);

        togglesPanel.add(onlyOnlineCheckBox);
        togglesPanel.add(resolveArpCheckBox);
        togglesPanel.add(probePortsCheckBox);

        JPanel exportPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        exportPanel.setOpaque(false);

        exportCsvBtn = createSecondaryToolbarBtn(I18nUtils.getString(I18nKeys.QUICKPING_BTN_EXPORT_CSV), AppIcons.DOWNLOAD);
        exportJsonBtn = createSecondaryToolbarBtn(I18nUtils.getString(I18nKeys.QUICKPING_BTN_EXPORT_JSON), AppIcons.DOWNLOAD);
        exportPanel.add(exportCsvBtn);
        exportPanel.add(exportJsonBtn);

        row2.add(togglesPanel, BorderLayout.WEST);
        row2.add(exportPanel, BorderLayout.EAST);

        card.add(row1, BorderLayout.NORTH);
        card.add(row2, BorderLayout.SOUTH);
        return card;
    }

    private JPanel buildStatsRow() {
        JPanel grid = new JPanel(new GridLayout(1, 6, 8, 0));
        grid.setOpaque(false);
        grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));

        statOnlineValue = createStatValueLabel("0", new Color(0x30, 0xD1, 0x58));
        statOfflineValue = createStatValueLabel("0", UIManager.getColor("Label.disabledForeground"));
        statPendingValue = createStatValueLabel("254", UIManager.getColor("Label.foreground"));
        statAvgRttValue = createStatValueLabel("-", ThemeUtils.getPingColor());
        statElapsedValue = createStatValueLabel("0.0 s", new Color(0x0A, 0x84, 0xFF));
        statManagedValue = createStatValueLabel("0", new Color(0x35, 0x74, 0xF0));

        grid.add(wrapStatCard(I18nUtils.getString(I18nKeys.QUICKPING_STAT_ONLINE), statOnlineValue));
        grid.add(wrapStatCard(I18nUtils.getString(I18nKeys.QUICKPING_STAT_OFFLINE), statOfflineValue));
        grid.add(wrapStatCard(I18nUtils.getString(I18nKeys.QUICKPING_STAT_PENDING), statPendingValue));
        grid.add(wrapStatCard(I18nUtils.getString(I18nKeys.QUICKPING_STAT_AVG_RTT), statAvgRttValue));
        grid.add(wrapStatCard(I18nUtils.getString(I18nKeys.QUICKPING_STAT_ELAPSED), statElapsedValue));
        grid.add(wrapStatCard(I18nUtils.getString(I18nKeys.QUICKPING_STAT_MANAGED), statManagedValue));
        return grid;
    }

    private JPanel wrapStatCard(String title, JLabel valueLabel) {
        RoundedCardPanel card = new RoundedCardPanel(new BorderLayout(0, 2));
        card.setArc(8);
        card.setBorder(new EmptyBorder(6, 10, 6, 10));
        JLabel titleLbl = new JLabel(title);
        titleLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        titleLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
        card.add(titleLbl, BorderLayout.NORTH);
        card.add(valueLabel, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildMatrixCard() {
        RoundedCardPanel card = new RoundedCardPanel(new BorderLayout());
        card.setArc(10);
        card.setBorder(new EmptyBorder(4, 4, 4, 4));

        matrixCanvas = new IpMatrixCanvas();
        matrixCanvas.applyManagedIndex(LanScanCoordinator.buildManagedHostIndex(sessionRepository));

        matrixScrollPane = new JScrollPane(matrixCanvas);
        matrixScrollPane.setBorder(null);
        matrixScrollPane.setOpaque(false);
        matrixScrollPane.getViewport().setOpaque(false);
        matrixScrollPane.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        matrixScrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        matrixScrollPane.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        ScrollBarUtils.applyIdeaScrollBar(matrixScrollPane);

        card.add(matrixScrollPane, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildFooterInspector() {
        JPanel wrapper = new JPanel();
        wrapper.setLayout(new BoxLayout(wrapper, BoxLayout.Y_AXIS));
        wrapper.setOpaque(false);

        RoundedCardPanel detailCard = new RoundedCardPanel(new BorderLayout(8, 0));
        detailCard.setArc(8);
        detailCard.setBorder(new EmptyBorder(7, 12, 7, 12));
        detailLabel = new JLabel(I18nUtils.getString(I18nKeys.QUICKPING_DETAIL_HOVER_HINT));
        detailLabel.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
        detailCard.add(detailLabel, BorderLayout.CENTER);
        wrapper.add(detailCard);

        monitorStripPanel = new RoundedCardPanel(new BorderLayout(8, 0));
        ((RoundedCardPanel) monitorStripPanel).setArc(8);
        monitorStripPanel.setBorder(new EmptyBorder(6, 12, 6, 8));
        monitorStripPanel.setVisible(false);
        monitorLabel = new JLabel();
        monitorLabel.setFont(FontUtils.getTerminalFont(Font.BOLD, 11.5f));
        monitorLabel.setForeground(ThemeUtils.getPingColor());

        stopMonitorBtn = new JButton(I18nUtils.getString(I18nKeys.QUICKPING_MENU_STOP_MONITOR), AppIcons.STOP.get(AppIcons.SIZE_SMALL));
        stopMonitorBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        stopMonitorBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        stopMonitorBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 1,8,1,8;");
        stopMonitorBtn.setFocusable(false);
        stopMonitorBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        stopMonitorBtn.addActionListener(e -> stopContinuousMonitor());

        monitorStripPanel.add(monitorLabel, BorderLayout.CENTER);
        monitorStripPanel.add(stopMonitorBtn, BorderLayout.EAST);

        wrapper.add(Box.createVerticalStrut(6));
        wrapper.add(monitorStripPanel);
        return wrapper;
    }

    private JPanel buildStatusBar() {
        JPanel bar = new JPanel(new BorderLayout(8, 0));
        bar.setOpaque(false);
        bar.setBorder(ThemeUtils.createDynamicMatteBorder(1, 0, 0, 0, ThemeUtils::getHeaderSeparatorColor));

        JPanel inner = new JPanel(new BorderLayout(8, 0));
        inner.setOpaque(false);
        inner.setBorder(new EmptyBorder(5, 14, 6, 14));

        statusLabel = new JLabel(I18nUtils.getString(I18nKeys.QUICKPING_STATUS_READY));
        statusLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        statusLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        inner.add(statusLabel, BorderLayout.CENTER);
        bar.add(inner, BorderLayout.CENTER);
        return bar;
    }

    private void initEvents() {
        scanBtn.addActionListener(e -> startScanFromInputs());
        stopBtn.addActionListener(e -> stopCurrentScan());
        localSubnetBtn.addActionListener(e -> detectLocalSubnetAsync(true, false));

        onlyOnlineCheckBox.addActionListener(e -> matrixCanvas.setOnlyOnline(onlyOnlineCheckBox.isSelected()));
        exportCsvBtn.addActionListener(e -> exportReport(true));
        exportJsonBtn.addActionListener(e -> exportReport(false));

        for (JTextField field : List.of(prefixField, startHostField, endHostField, timeoutField, threadsField)) {
            field.addActionListener(e -> startScanFromInputs());
        }

        matrixCanvas.setOnHoverChanged(this::updateDetailBar);
        matrixCanvas.setOnSelectionChanged(this::updateDetailBar);
        matrixCanvas.setOnDoubleClickHost(this::handleHostDoubleClick);
        matrixCanvas.setOnContextMenuRequested(this::showHostContextMenu);

        EventBusManager.subscribeWeak(this, LocalDataSavedEvent.class, event -> {
            if (event != null && "sessions.json".equals(event.getFileName())) {
                SwingUtilities.invokeLater(() -> {
                    matrixCanvas.applyManagedIndex(LanScanCoordinator.buildManagedHostIndex(sessionRepository));
                    refreshStatsLabels();
                });
            }
        });

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                cleanupResources();
            }

            @Override
            public void windowClosed(WindowEvent e) {
                cleanupResources();
            }
        });
    }

    private void installKeyboardShortcuts() {
        JComponent root = getRootPane();
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "quickping.start");
        root.getActionMap().put("quickping.start", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                startScanFromInputs();
            }
        });

        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "quickping.escape");
        root.getActionMap().put("quickping.escape", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (isScanning()) {
                    stopCurrentScan();
                } else {
                    dispose();
                }
            }
        });
    }

    /**
     * 异步探测本机最优 IPv4 网段并自动回填输入框。
     */
    public void detectLocalSubnetAsync(boolean userTriggered) {
        detectLocalSubnetAsync(userTriggered, false);
    }

    /**
     * 异步探测本机最优 IPv4 网段并自动回填输入框；按需在识别完成后立即自动开始扫描。
     */
    public void detectLocalSubnetAsync(boolean userTriggered, boolean autoStartScan) {
        if (subnetDiscoveryService == null) {
            if (autoStartScan && !closed && !isScanning()) {
                SwingUtilities.invokeLater(() -> {
                    if (!closed && !isScanning()) {
                        startScanFromInputs();
                    }
                });
            }
            return;
        }
        AppExecutors.executeVirtual(() -> {
            Optional<SubnetCandidate> best = subnetDiscoveryService.discoverBestSubnet();
            SwingUtilities.invokeLater(() -> {
                if (closed) {
                    return;
                }
                if (!isDisplayable() && userTriggered) {
                    return;
                }
                if (best.isPresent()) {
                    SubnetCandidate c = best.get();
                    prefixField.setText(c.prefix());
                    startHostField.setText(String.valueOf(LanScanConfig.DEFAULT_START_HOST));
                    endHostField.setText(String.valueOf(LanScanConfig.DEFAULT_END_HOST));
                    if (!isScanning()) {
                        scanStartNanos = 0L;
                        statElapsedValue.setText("0.0 s");
                        matrixCanvas.resetRange(
                                c.prefix(),
                                LanScanConfig.DEFAULT_START_HOST,
                                LanScanConfig.DEFAULT_END_HOST,
                                LanScanCoordinator.buildManagedHostIndex(sessionRepository)
                        );
                        refreshStatsLabels();
                    }
                    String ifDisplay = !c.interfaceName().isBlank() ? c.interfaceName() : c.displayName();
                    statusLabel.setText(I18nUtils.getString(
                            I18nKeys.QUICKPING_STATUS_SUBNET_DETECTED,
                            c.prefix(),
                            ifDisplay,
                            c.localIp()
                    ));
                    if (autoStartScan && !isScanning()) {
                        startScanFromInputs();
                    }
                } else if (userTriggered) {
                    String msg = I18nUtils.getString(I18nKeys.QUICKPING_STATUS_SUBNET_NOT_FOUND);
                    statusLabel.setText(msg);
                    ToastUtils.showWarning(this, msg);
                } else if (autoStartScan && !isScanning()) {
                    startScanFromInputs();
                }
            });
        });
    }

    /**
     * 校验当前表单并启动新一轮并发局域网扫描。
     */
    public void startScanFromInputs() {
        LanScanConfigValidator.ValidationResult validation = LanScanConfigValidator.validate(
                prefixField.getText(),
                startHostField.getText(),
                endHostField.getText(),
                timeoutField.getText(),
                threadsField.getText(),
                resolveArpCheckBox.isSelected(),
                probePortsCheckBox.isSelected(),
                LanScanConfig.DEFAULT_OPS_PORTS
        );
        if (!validation.valid()) {
            String errText = resolveValidationMessage(validation.error());
            statusLabel.setText(errText);
            ToastUtils.showWarning(this, errText);
            return;
        }

        stopCurrentScanInternal();

        LanScanConfig config = validation.config();
        this.lastConfig = config;
        prefixField.setText(config.prefix());

        Map<String, SessionConfig> managedIndex = LanScanCoordinator.buildManagedHostIndex(sessionRepository);
        matrixCanvas.resetRange(config.prefix(), config.startHost(), config.endHost(), managedIndex);
        eventQueue.clear();
        scanStartNanos = System.nanoTime();

        setControlsForScanning(true);
        statusLabel.setText(I18nUtils.getString(
                I18nKeys.QUICKPING_STATUS_SCANNING,
                config.prefix(),
                config.startHost(),
                config.endHost(),
                config.threads()
        ));

        ActiveScanHandle handle = coordinator.startAsyncScan(config, eventQueue, (genId, cancelled) ->
                SwingUtilities.invokeLater(() -> onScanCompleted(genId, cancelled))
        );
        this.activeScan = handle;
        this.activeGenerationId = handle.generationId();
        uiDrainTimer.start();
    }

    public void stopCurrentScan() {
        ActiveScanHandle current = activeScan;
        if (current != null && !current.isFinished()) {
            current.cancel();
            stopBtn.setEnabled(false);
            stopBtn.setText(I18nUtils.getString(I18nKeys.QUICKPING_BTN_STOPPING));
        }
    }

    private void stopCurrentScanInternal() {
        ActiveScanHandle current = activeScan;
        if (current != null) {
            current.cancel();
            activeScan = null;
        }
        uiDrainTimer.stop();
    }

    private void drainPendingEvents() {
        long expectedGen = activeGenerationId;
        boolean changed = false;
        HostScanEvent ev;
        while ((ev = eventQueue.poll()) != null) {
            if (ev.generationId() != expectedGen) {
                continue;
            }
            matrixCanvas.updateSlot(ev.index(), ev.state(), ev.rttMs(), ev.macAddress(), ev.openPorts());
            changed = true;
        }
        if (changed) {
            matrixCanvas.commitBatchRepaint();
        }
        refreshStatsLabels();
    }

    private void onScanCompleted(long generationId, boolean cancelled) {
        if (generationId != activeGenerationId) {
            return;
        }
        uiDrainTimer.stop();
        drainPendingEvents();
        activeScan = null;
        hasCompletedOnce = true;
        setControlsForScanning(false);

        int online = matrixCanvas.getOnlineCount();
        int total = matrixCanvas.getHostCount();
        int scanned = online + matrixCanvas.getOfflineCount();
        double avgRtt = matrixCanvas.getAverageOnlineRttMs();
        double elapsedSec = Math.max(0.0, (System.nanoTime() - scanStartNanos) / 1_000_000_000.0);

        if (cancelled) {
            statusLabel.setText(I18nUtils.getString(
                    I18nKeys.QUICKPING_STATUS_STOPPED,
                    online,
                    scanned,
                    String.format(Locale.ROOT, "%.1f", elapsedSec)
            ));
        } else {
            statusLabel.setText(I18nUtils.getString(
                    I18nKeys.QUICKPING_STATUS_COMPLETED,
                    online,
                    total,
                    String.format(Locale.ROOT, "%.1f", avgRtt),
                    String.format(Locale.ROOT, "%.1f", elapsedSec)
            ));
        }
        refreshStatsLabels();
    }

    private void setControlsForScanning(boolean scanning) {
        scanBtn.setEnabled(!scanning);
        scanBtn.setText(I18nUtils.getString(
                hasCompletedOnce ? I18nKeys.QUICKPING_BTN_RESCAN : I18nKeys.QUICKPING_BTN_START
        ));
        stopBtn.setEnabled(scanning);
        stopBtn.setText(I18nUtils.getString(I18nKeys.QUICKPING_BTN_STOP));
        prefixField.setEditable(!scanning);
        startHostField.setEditable(!scanning);
        endHostField.setEditable(!scanning);
        timeoutField.setEditable(!scanning);
        threadsField.setEditable(!scanning);
        localSubnetBtn.setEnabled(!scanning);
    }

    private void refreshStatsLabels() {
        statOnlineValue.setText(String.valueOf(matrixCanvas.getOnlineCount()));
        statOfflineValue.setText(String.valueOf(matrixCanvas.getOfflineCount()));
        statPendingValue.setText(String.valueOf(matrixCanvas.getPendingCount()));
        statManagedValue.setText(String.valueOf(matrixCanvas.getManagedOnlineCount()));

        double avgRtt = matrixCanvas.getAverageOnlineRttMs();
        statAvgRttValue.setText(matrixCanvas.getOnlineCount() > 0
                ? String.format(Locale.ROOT, "%.1f ms", avgRtt)
                : "-");

        if (scanStartNanos > 0L) {
            double sec = Math.max(0.0, (System.nanoTime() - scanStartNanos) / 1_000_000_000.0);
            statElapsedValue.setText(String.format(Locale.ROOT, "%.1f s", sec));
        }
    }

    private void updateDetailBar(HostScanSnapshot snap) {
        if (snap == null) {
            detailLabel.setText(I18nUtils.getString(I18nKeys.QUICKPING_DETAIL_HOVER_HINT));
            return;
        }
        String stateText = switch (snap.state()) {
            case ONLINE -> I18nUtils.getString(I18nKeys.QUICKPING_STATE_ONLINE);
            case OFFLINE -> I18nUtils.getString(I18nKeys.QUICKPING_STATE_OFFLINE);
            case SCANNING -> I18nUtils.getString(I18nKeys.QUICKPING_STATE_SCANNING);
            case PENDING -> I18nUtils.getString(I18nKeys.QUICKPING_STATE_PENDING);
        };
        String rttPart = snap.state() == HostScanState.ONLINE
                ? (snap.rttMs() <= 0 ? "<1 ms" : snap.rttMs() + " ms")
                : "-";
        String macPart = !snap.macAddress().isBlank()
                ? I18nUtils.getString(I18nKeys.QUICKPING_DETAIL_MAC_FMT, snap.macAddress())
                : I18nUtils.getString(I18nKeys.QUICKPING_DETAIL_NO_MAC);
        String portsPart = !snap.openPorts().isEmpty()
                ? I18nUtils.getString(I18nKeys.QUICKPING_DETAIL_PORTS_FMT, formatPortList(snap.openPorts()))
                : I18nUtils.getString(I18nKeys.QUICKPING_DETAIL_NO_PORTS);

        StringBuilder sb = new StringBuilder();
        sb.append(snap.ip())
                .append("  ·  ").append(stateText)
                .append("  ·  ").append(rttPart)
                .append("  ·  ").append(macPart)
                .append("  ·  ").append(portsPart);
        if (snap.isManagedSession()) {
            sb.append("  ·  ").append(I18nUtils.getString(I18nKeys.QUICKPING_DETAIL_MANAGED_BADGE, snap.matchedSessionName()));
        }
        detailLabel.setText(sb.toString());
    }

    private void handleHostDoubleClick(HostScanSnapshot snap) {
        if (snap == null) {
            return;
        }
        SessionConfig managed = matrixCanvas.getManagedSessionForIp(snap.ip());
        if (managed != null) {
            EventBusManager.post(new OpenSessionEvent(managed));
            return;
        }
        openNewSshDialogForHost(snap);
    }

    private void showHostContextMenu(HostScanSnapshot snap, Point point) {
        if (snap == null) {
            return;
        }
        JPopupMenu menu = new JPopupMenu();

        SessionConfig managed = matrixCanvas.getManagedSessionForIp(snap.ip());
        if (managed != null) {
            JMenuItem connectItem = new JMenuItem(
                    I18nUtils.getString(I18nKeys.QUICKPING_MENU_CONNECT_MANAGED, managed.getName()),
                    AppIcons.FLASH.get(AppIcons.SIZE_SMALL)
            );
            connectItem.addActionListener(e -> EventBusManager.post(new OpenSessionEvent(managed)));
            menu.add(connectItem);
        }

        JMenuItem newSshItem = new JMenuItem(
                I18nUtils.getString(I18nKeys.QUICKPING_MENU_NEW_SSH, snap.ip()),
                AppIcons.ADD_ROUNDED.get(AppIcons.SIZE_SMALL)
        );
        newSshItem.addActionListener(e -> openNewSshDialogForHost(snap));
        menu.add(newSshItem);

        menu.addSeparator();

        JMenuItem copyIpItem = new JMenuItem(
                I18nUtils.getString(I18nKeys.QUICKPING_MENU_COPY_IP),
                AppIcons.FILE.get(AppIcons.SIZE_SMALL)
        );
        copyIpItem.addActionListener(e -> copyToClipboard(snap.ip()));
        menu.add(copyIpItem);

        if (!snap.macAddress().isBlank()) {
            JMenuItem copyMacItem = new JMenuItem(
                    I18nUtils.getString(I18nKeys.QUICKPING_MENU_COPY_MAC, snap.macAddress()),
                    AppIcons.FILE.get(AppIcons.SIZE_SMALL)
            );
            copyMacItem.addActionListener(e -> copyToClipboard(snap.macAddress()));
            menu.add(copyMacItem);
        }

        menu.addSeparator();

        JMenuItem probePortsItem = new JMenuItem(
                I18nUtils.getString(I18nKeys.QUICKPING_MENU_PROBE_PORTS),
                AppIcons.SEARCH.get(AppIcons.SIZE_SMALL)
        );
        probePortsItem.addActionListener(e -> probeHostPortsAsync(snap.ip()));
        menu.add(probePortsItem);

        if (snap.ip().equals(monitorTargetIp) && monitorTask != null && !monitorTask.isDone()) {
            JMenuItem stopMonItem = new JMenuItem(
                    I18nUtils.getString(I18nKeys.QUICKPING_MENU_STOP_MONITOR),
                    AppIcons.STOP.get(AppIcons.SIZE_SMALL)
            );
            stopMonItem.addActionListener(e -> stopContinuousMonitor());
            menu.add(stopMonItem);
        } else {
            JMenuItem monitorItem = new JMenuItem(
                    I18nUtils.getString(I18nKeys.QUICKPING_MENU_CONTINUOUS_PING, snap.ip()),
                    AppIcons.QUICK_PING.get(AppIcons.SIZE_SMALL)
            );
            monitorItem.addActionListener(e -> startContinuousMonitor(snap.ip()));
            menu.add(monitorItem);
        }

        menu.show(matrixCanvas, point.x, point.y);
    }

    private void openNewSshDialogForHost(HostScanSnapshot snap) {
        String folder = (mainWindow != null && mainWindow.getTerminalAreaController() != null)
                ? mainWindow.getTerminalAreaController().getCurrentFolder()
                : null;
        int defaultPort = snap.openPorts().contains(22) ? 22 : 22;
        SessionConfig created = NewSessionDialog.showNewSessionWithHost(this, snap.ip(), defaultPort, folder);
        if (created != null) {
            if (mainWindow != null) {
                mainWindow.refreshData();
            }
            matrixCanvas.applyManagedIndex(LanScanCoordinator.buildManagedHostIndex(sessionRepository));
            refreshStatsLabels();
        }
    }

    private void probeHostPortsAsync(String ip) {
        AppExecutors.executeVirtual(() -> {
            List<Integer> openPorts = coordinator.probeHostPorts(ip, LanScanConfig.DEFAULT_OPS_PORTS, 450);
            SwingUtilities.invokeLater(() -> {
                matrixCanvas.updateHostPorts(ip, openPorts);
                if (openPorts.isEmpty()) {
                    ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.QUICKPING_TOAST_PORTS_NONE, ip));
                } else {
                    ToastUtils.showSuccess(this, I18nUtils.getString(
                            I18nKeys.QUICKPING_TOAST_PORTS_PROBED, ip, formatPortList(openPorts)));
                }
            });
        });
    }

    private void startContinuousMonitor(String ip) {
        stopContinuousMonitor();
        monitorTargetIp = ip;
        monitorSent.set(0);
        monitorReceived.set(0);
        monitorRttSum.set(0);
        monitorStripPanel.setVisible(true);
        monitorLabel.setText(I18nUtils.getString(I18nKeys.QUICKPING_MONITOR_LABEL, ip, 0, "0", "-", "0.0"));
        revalidate();

        monitorTask = AppExecutors.scheduleMonitorWithFixedDelay(() -> {
            if (!ip.equals(monitorTargetIp)) {
                return;
            }
            PingResult res = coordinator.pingOnce(ip, 800);
            int sent = monitorSent.incrementAndGet();
            int recv = res.online() ? monitorReceived.incrementAndGet() : monitorReceived.get();
            long sum = res.online() ? monitorRttSum.addAndGet(res.rttMs()) : monitorRttSum.get();
            int lossPct = sent > 0 ? (int) Math.round(((sent - recv) * 100.0) / sent) : 0;
            String lastText = res.online()
                    ? (res.rttMs() <= 0 ? "<1ms" : res.rttMs() + "ms")
                    : I18nUtils.getString(I18nKeys.QUICKPING_MONITOR_TIMEOUT);
            String avgText = recv > 0 ? String.format(Locale.ROOT, "%.1f", (double) sum / recv) : "-";

            SwingUtilities.invokeLater(() -> {
                if (ip.equals(monitorTargetIp) && monitorStripPanel.isVisible()) {
                    monitorLabel.setText(I18nUtils.getString(
                            I18nKeys.QUICKPING_MONITOR_LABEL, ip, sent, lossPct, lastText, avgText));
                }
            });
        }, 0, 1, TimeUnit.SECONDS);
    }

    private void stopContinuousMonitor() {
        monitorTargetIp = null;
        ScheduledFuture<?> task = monitorTask;
        if (task != null) {
            task.cancel(true);
            monitorTask = null;
        }
        if (monitorStripPanel != null) {
            monitorStripPanel.setVisible(false);
            revalidate();
        }
    }

    private void exportReport(boolean csv) {
        List<HostScanSnapshot> snapshots = matrixCanvas.exportSnapshots(onlyOnlineCheckBox.isSelected());
        String ext = csv ? "csv" : "json";
        String prefix = prefixField.getText().trim().replaceAll("[^0-9.]", "_");
        String defaultName = "ping-test-" + (prefix.isEmpty() ? "scan" : prefix) + "." + ext;
        File chosen = NativeFileChooser.saveFile(
                this,
                I18nUtils.getString(csv ? I18nKeys.QUICKPING_BTN_EXPORT_CSV : I18nKeys.QUICKPING_BTN_EXPORT_JSON),
                null,
                defaultName,
                NativeFileChooser.FileFilter.of(ext.toUpperCase(Locale.ROOT) + " (*." + ext + ")", ext)
        ).orElse(null);
        if (chosen == null) {
            return;
        }
        File target = chosen;
        if (!target.getName().toLowerCase(Locale.ROOT).endsWith("." + ext)) {
            target = new File(target.getParentFile(), target.getName() + "." + ext);
        }
        final File finalTarget = target;
        LanScanConfig cfg = lastConfig != null
                ? lastConfig
                : new LanScanConfig(prefixField.getText().trim(), 1, 254, 200, 32, true, false);
        long elapsedMs = scanStartNanos > 0L ? (System.nanoTime() - scanStartNanos) / 1_000_000L : 0L;
        LanScanSummary summary = new LanScanSummary(
                matrixCanvas.getHostCount(),
                matrixCanvas.getOnlineCount(),
                matrixCanvas.getOfflineCount(),
                0,
                matrixCanvas.getPendingCount(),
                matrixCanvas.getAverageOnlineRttMs(),
                elapsedMs
        );
        String content = csv
                ? LanScanCoordinator.exportCsv(snapshots)
                : LanScanCoordinator.exportJson(cfg, coordinator.getActiveEngineName(), summary, snapshots);

        AppExecutors.executeVirtual(() -> {
            Path targetPath = finalTarget.toPath();
            Path tempPath = targetPath.resolveSibling(finalTarget.getName() + ".tmp");
            try {
                Files.writeString(tempPath, content, StandardCharsets.UTF_8);
                try {
                    Files.move(tempPath, targetPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException moveEx) {
                    log.trace("文件系统不支持原子移动，降级常规替换: {}", moveEx.getMessage());
                    Files.move(tempPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
                }
                SwingUtilities.invokeLater(() -> ToastUtils.showSuccess(
                        this, I18nUtils.getString(I18nKeys.QUICKPING_TOAST_EXPORTED, finalTarget.getName())));
            } catch (Exception ex) {
                log.warn("导出 QuickPing 扫描报告失败: {}", ex.getMessage());
                SwingUtilities.invokeLater(() -> ToastUtils.showError(
                        this, I18nUtils.getString(I18nKeys.QUICKPING_TOAST_EXPORT_FAILED, ex.getMessage())));
            } finally {
                try {
                    Files.deleteIfExists(tempPath);
                } catch (Exception cleanupEx) {
                    log.trace("清理导出临时文件失败: {}", cleanupEx.getMessage());
                }
            }
        });
    }

    private void copyToClipboard(String text) {
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.QUICKPING_TOAST_COPIED, text));
        } catch (Exception e) {
            log.debug("复制到剪贴板失败: {}", e.getMessage());
        }
    }

    private void cleanupResources() {
        closed = true;
        stopCurrentScanInternal();
        stopContinuousMonitor();
    }

    public boolean isScanning() {
        ActiveScanHandle h = activeScan;
        return h != null && !h.isFinished();
    }

    @Override
    public void refreshTheme() {
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);
        if (titleBarPanel != null) {
            titleBarPanel.refreshTheme();
        }
        if (statAvgRttValue != null) {
            statAvgRttValue.setForeground(ThemeUtils.getPingColor());
        }
        if (monitorLabel != null) {
            monitorLabel.setForeground(ThemeUtils.getPingColor());
        }
        if (matrixCanvas != null) {
            matrixCanvas.repaint();
        }
        repaint();
    }

    private static String resolveValidationMessage(LanScanConfigValidator.ValidationError error) {
        return switch (error) {
            case INVALID_PREFIX -> I18nUtils.getString(I18nKeys.QUICKPING_ERR_INVALID_PREFIX);
            case INVALID_START_HOST -> I18nUtils.getString(I18nKeys.QUICKPING_ERR_INVALID_START);
            case INVALID_END_HOST -> I18nUtils.getString(I18nKeys.QUICKPING_ERR_INVALID_END);
            case START_GREATER_THAN_END -> I18nUtils.getString(I18nKeys.QUICKPING_ERR_START_GT_END);
            case INVALID_TIMEOUT -> I18nUtils.getString(I18nKeys.QUICKPING_ERR_INVALID_TIMEOUT);
            case INVALID_THREADS -> I18nUtils.getString(I18nKeys.QUICKPING_ERR_INVALID_THREADS);
        };
    }

    private static String formatPortList(List<Integer> ports) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ports.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(PortProbeService.formatPortBadge(ports.get(i)));
        }
        return sb.toString();
    }

    private static JLabel createFieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        return label;
    }

    private static JLabel createStatValueLabel(String text, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(FontUtils.getTerminalFont(Font.BOLD, 15f));
        if (color != null) {
            label.setForeground(color);
        }
        return label;
    }

    private static JTextField createNumericOrIpField(String defaultValue, int width) {
        JTextField field = new JTextField(defaultValue);
        field.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        field.setPreferredSize(new Dimension(width, 28));
        field.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        return field;
    }

    private static JCheckBox createOptionCheckBox(String text, boolean selected) {
        JCheckBox cb = new JCheckBox(text, selected);
        cb.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        cb.setOpaque(false);
        cb.setFocusable(false);
        return cb;
    }

    private static JButton createSecondaryToolbarBtn(String text, AppIcons icon) {
        JButton btn = new JButton(text, icon.get(AppIcons.SIZE_SMALL));
        btn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,8,2,8;");
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    // 供单元测试验证的核心组件 Getter
    public JTextField getPrefixField() {
        return prefixField;
    }

    public JTextField getStartHostField() {
        return startHostField;
    }

    public JTextField getEndHostField() {
        return endHostField;
    }

    public JTextField getTimeoutField() {
        return timeoutField;
    }

    public JTextField getThreadsField() {
        return threadsField;
    }

    public JButton getScanBtn() {
        return scanBtn;
    }

    public JButton getStopBtn() {
        return stopBtn;
    }

    public IpMatrixCanvas getMatrixCanvas() {
        return matrixCanvas;
    }
}
