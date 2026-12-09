package com.jgl.bovinishell.ui;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.OpenDetailedSystemInfoEvent;
import com.jgl.bovinishell.core.event.SessionSwitchedEvent;
import com.jgl.bovinishell.core.event.SshSessionStatusEvent;
import com.jgl.bovinishell.core.monitor.DiskMountInfo;
import com.jgl.bovinishell.core.monitor.SystemMetrics;
import com.jgl.bovinishell.core.monitor.SystemMonitorTask;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.components.MetricBar;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.beans.Beans;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.swing.table.TableColumnModel;

/**
 * 右侧系统信息面板 (SystemInfoPanel)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 * 遵循现代运维监控布局规范：
 * 1. 顶部 Header 标题栏。
 * 2. 中间卡片：IP 行、系统信息操作、基本信息（系统/运行/负载 与下方 CPU/内存 绝对左对齐）、指标胶囊条以及全量磁盘挂载点自适应高度表格。
 * 3. 底部固定区域：实时双向网络吞吐与 Ping / 本机状态，严格与上方 IP/复制 左右端点对齐。
 */
public class SystemInfoPanel extends RoundedCardPanel implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(SystemInfoPanel.class);
    private static final String[] TABLE_COLUMNS = {
            I18nUtils.getString(I18nKeys.SYSINFO_TABLE_FILESYSTEM),
            I18nUtils.getString(I18nKeys.SYSINFO_TABLE_MOUNTPOINT),
            I18nUtils.getString(I18nKeys.SYSINFO_TABLE_TOTAL_SIZE),
            I18nUtils.getString(I18nKeys.SYSINFO_TABLE_USED),
            I18nUtils.getString(I18nKeys.SYSINFO_TABLE_AVAILABLE)
    };

    private JLabel statusDot;
    private JLabel ipLabel;
    private JButton copyBtn;
    private JButton sysInfoBtn;

    private JLabel sysLabel;
    private JLabel upLabel;
    private JLabel loadLabel;

    private MetricBar cpuBar;
    private MetricBar memBar;
    private MetricBar swapBar;
    private MetricBar diskBar;

    private DefaultTableModel tableModel;
    private JTable diskTable;
    private JScrollPane tableScroll;

    private JLabel upVal;
    private JLabel dnVal;
    private JLabel pingVal;
    private JButton localBtn;

    private SshService currentSshService;
    private ScheduledFuture<?> monitorFuture;

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public SystemInfoPanel() {
        initComponents();
        if (!Beans.isDesignTime()) {
            initEvents();
            DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.SYSTEM_INFO);
            AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO).addChangeListener(() -> {
                DialogWallpaperSupport.syncAreaGlassStyle(this, AreaType.SYSTEM_INFO);
                repaint();
            });
        }
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        setLayout(new BorderLayout());

        // 1. 顶部 Header 标题栏
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setOpaque(false);
        headerPanel.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        headerPanel.setBorder(ThemeUtils.createHeaderBorder());

        JLabel title = new JLabel(I18nUtils.getString(I18nKeys.SYSINFO_SYNC_STATUS));
        title.setForeground(UIManager.getColor("Label.foreground"));
        title.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));

        statusDot = new JLabel("\u25CF");
        statusDot.setForeground(new Color(0x86, 0x8A, 0x91));
        statusDot.setFont(statusDot.getFont().deriveFont(10f));
        statusDot.setAlignmentY(Component.CENTER_ALIGNMENT);

        headerPanel.add(title, BorderLayout.WEST);
        add(headerPanel, BorderLayout.NORTH);

        // 2. 中间卡片主容器
        JPanel wrap = new JPanel();
        wrap.setLayout(new BoxLayout(wrap, BoxLayout.Y_AXIS));
        wrap.setOpaque(false);
        wrap.setBorder(new EmptyBorder(8, 10, 8, 10));

        // 2.1 IP 栏与复制按钮
        JPanel ipRow = new JPanel(new BorderLayout(6, 0));
        ipRow.setOpaque(false);
        ipRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        ipRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));

        JPanel ipLeft = new JPanel();
        ipLeft.setLayout(new BoxLayout(ipLeft, BoxLayout.X_AXIS));
        ipLeft.setOpaque(false);
        JLabel ipTag = new JLabel("IP");
        ipTag.setForeground(UIManager.getColor("Label.disabledForeground"));
        ipTag.setFont(ipTag.getFont().deriveFont(Font.BOLD, 11f));

        ipLabel = new JLabel(" — ");
        ipLabel.setForeground(UIManager.getColor("Label.foreground"));
        ipLabel.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));

        ipLeft.add(ipTag);
        ipLeft.add(Box.createHorizontalStrut(8));
        ipLeft.add(ipLabel);

        copyBtn = new JButton(I18nUtils.getString(I18nKeys.SYSINFO_COPY));
        copyBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        copyBtn.setFocusable(false);
        copyBtn.setFont(copyBtn.getFont().deriveFont(10.5f));
        copyBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        ipRow.add(ipLeft, BorderLayout.WEST);
        ipRow.add(copyBtn, BorderLayout.EAST);
        wrap.add(ipRow);
        wrap.add(Box.createVerticalStrut(6));

        // 2.2 系统信息高亮主操作按钮
        sysInfoBtn = new JButton(I18nUtils.getString(I18nKeys.SYSINFO_TITLE));
        sysInfoBtn.putClientProperty("JButton.buttonType", "default");
        sysInfoBtn.setFocusable(false);
        sysInfoBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        sysInfoBtn.setToolTipText(I18nUtils.getString(I18nKeys.SERVER_DIAG_TOOLTIP_OPEN));
        sysInfoBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        sysInfoBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
        sysInfoBtn.setFont(sysInfoBtn.getFont().deriveFont(Font.BOLD, 12f));
        wrap.add(sysInfoBtn);
        wrap.add(Box.createVerticalStrut(10));

        // 2.3 基本信息行 (系统、运行、负载) - 与下方 CPU 保持绝对左对齐
        wrap.add(createInfoRow(I18nUtils.getString(I18nKeys.SYSINFO_SYSTEM), sysLabel = new JLabel(" — ")));
        wrap.add(Box.createVerticalStrut(3));
        wrap.add(createInfoRow(I18nUtils.getString(I18nKeys.SYSINFO_UPTIME), upLabel = new JLabel(" — ")));
        wrap.add(Box.createVerticalStrut(3));
        wrap.add(createInfoRow(I18nUtils.getString(I18nKeys.SYSINFO_LOAD), loadLabel = new JLabel(" — ")));
        wrap.add(Box.createVerticalStrut(10));

        // 2.4 性能胶囊指标条 (CPU, 内存, 交换, 磁盘)
        cpuBar = new MetricBar();
        memBar = new MetricBar();
        swapBar = new MetricBar();
        diskBar = new MetricBar();

        wrap.add(createMetricRow("CPU", cpuBar));
        wrap.add(Box.createVerticalStrut(6));
        wrap.add(createMetricRow(I18nUtils.getString(I18nKeys.SYSINFO_MEMORY), memBar));
        wrap.add(Box.createVerticalStrut(6));
        wrap.add(createMetricRow(I18nUtils.getString(I18nKeys.SYSINFO_SWAP), swapBar));
        wrap.add(Box.createVerticalStrut(6));
        wrap.add(createMetricRow(I18nUtils.getString(I18nKeys.SYSINFO_DISK), diskBar));
        wrap.add(Box.createVerticalStrut(10));

        // 2.5 全量磁盘挂载点信息表格 (扩展高度适配全量挂载展示)
        tableModel = new DefaultTableModel(TABLE_COLUMNS, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        diskTable = new JTable(tableModel) {
            @Override
            public boolean getScrollableTracksViewportWidth() {
                return getParent() instanceof JViewport
                        && (((JViewport) getParent()).getWidth() > getPreferredSize().width);
            }

            @Override
            public void doLayout() {
                if (getScrollableTracksViewportWidth()) {
                    int available = getParent().getWidth();
                    int totalPref = 0;
                    for (int i = 0; i < getColumnCount(); i++) {
                        totalPref += getColumnModel().getColumn(i).getPreferredWidth();
                    }
                    int diff = available - totalPref;
                    if (diff > 0) {
                        int add0 = diff / 2;
                        int add1 = diff - add0;
                        getColumnModel().getColumn(0).setWidth(getColumnModel().getColumn(0).getPreferredWidth() + add0);
                        getColumnModel().getColumn(1).setWidth(getColumnModel().getColumn(1).getPreferredWidth() + add1);
                        for (int i = 2; i < getColumnCount(); i++) {
                            getColumnModel().getColumn(i).setWidth(getColumnModel().getColumn(i).getPreferredWidth());
                        }
                        return;
                    }
                }
                super.doLayout();
            }

            @Override
            public void paint(Graphics g) {
                super.paint(g);
                // 当视口高度大于当前行总高度时，将表头列竖线向下延伸铺满整个表格视口区域
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setColor(getGridColor());
                    TableColumnModel cm = getColumnModel();
                    int totalHeight = getHeight();
                    int rowsHeight = getRowCount() * getRowHeight();
                    if (totalHeight > rowsHeight) {
                        int x = 0;
                        for (int i = 0; i < cm.getColumnCount() - 1; i++) {
                            x += cm.getColumn(i).getWidth();
                            g2.drawLine(x - 1, rowsHeight, x - 1, totalHeight);
                        }
                    }
                } finally {
                    g2.dispose();
                }
            }
        };
        diskTable.setBackground(ThemeUtils.getCardBackgroundColor());
        diskTable.setOpaque(false);
        diskTable.setFillsViewportHeight(true);
        diskTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        diskTable.setRowHeight(22);
        diskTable.setShowGrid(false);
        diskTable.setShowVerticalLines(true);
        diskTable.setGridColor(ThemeUtils.getHeaderSeparatorColor());
        diskTable.setIntercellSpacing(new Dimension(1, 0));
        diskTable.setFont(diskTable.getFont().deriveFont(11f));

        // 表头定制：通透背景 + 统一分割线
        JTableHeader tableHeader = diskTable.getTableHeader();
        tableHeader.setFont(diskTable.getTableHeader().getFont().deriveFont(Font.BOLD, 10.5f));
        tableHeader.setReorderingAllowed(false);
        tableHeader.setResizingAllowed(true);
        tableHeader.setPreferredSize(new Dimension(-1, 24));
        tableHeader.setBackground(new Color(0, 0, 0, 0));
        tableHeader.setOpaque(false);
        tableHeader.setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setOpaque(false);
                setBackground(new Color(0, 0, 0, 0));
                setFont(table.getTableHeader().getFont());
                setForeground(UIManager.getColor("Label.disabledForeground"));
                setHorizontalAlignment(column <= 1 ? SwingConstants.LEFT : SwingConstants.RIGHT);
                setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, column < table.getColumnCount() - 1 ? 1 : 0, ThemeUtils.getHeaderSeparatorColor()),
                        new EmptyBorder(0, 4, 0, 4)
                ));
                return this;
            }
        });

        // 设置表格列宽与透明对齐渲染器（总首选宽度设为 386px，窄屏时出现水平滚动条，宽屏时自适应铺满）
        DefaultTableCellRenderer leftRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                if (isSelected) {
                    setOpaque(true);
                    setBackground(table.getSelectionBackground());
                    setForeground(table.getSelectionForeground());
                } else {
                    setOpaque(false);
                    setForeground(UIManager.getColor("Label.foreground"));
                }
                return this;
            }
        };
        leftRenderer.setHorizontalAlignment(SwingConstants.LEFT);

        DefaultTableCellRenderer rightRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                if (isSelected) {
                    setOpaque(true);
                    setBackground(table.getSelectionBackground());
                    setForeground(table.getSelectionForeground());
                } else {
                    setOpaque(false);
                    setForeground(UIManager.getColor("Label.disabledForeground"));
                }
                return this;
            }
        };
        rightRenderer.setHorizontalAlignment(SwingConstants.RIGHT);

        int[] prefWidths = {110, 120, 52, 52, 52};
        for (int i = 0; i < 5; i++) {
            diskTable.getColumnModel().getColumn(i).setPreferredWidth(prefWidths[i]);
            diskTable.getColumnModel().getColumn(i).setWidth(prefWidths[i]);
        }

        diskTable.getColumnModel().getColumn(0).setCellRenderer(leftRenderer);
        diskTable.getColumnModel().getColumn(1).setCellRenderer(leftRenderer);
        diskTable.getColumnModel().getColumn(2).setCellRenderer(rightRenderer);
        diskTable.getColumnModel().getColumn(3).setCellRenderer(rightRenderer);
        diskTable.getColumnModel().getColumn(4).setCellRenderer(rightRenderer);

        tableScroll = new JScrollPane(diskTable) {
            @Override
            public void setColumnHeaderView(Component view) {
                super.setColumnHeaderView(view);
                if (getColumnHeader() != null) {
                    getColumnHeader().setOpaque(false);
                    getColumnHeader().setBackground(new Color(0, 0, 0, 0));
                }
            }
        };
        tableScroll.setOpaque(false);
        tableScroll.getViewport().setOpaque(false);
        tableScroll.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        tableScroll.setColumnHeaderView(diskTable.getTableHeader());
        if (tableScroll.getColumnHeader() != null) {
            tableScroll.getColumnHeader().setOpaque(false);
            tableScroll.getColumnHeader().setBackground(new Color(0, 0, 0, 0));
        }
        tableScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        tableScroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        ScrollBarUtils.applyIdeaScrollBar(tableScroll);
        tableScroll.setPreferredSize(new Dimension(-1, 240));
        tableScroll.setMinimumSize(new Dimension(0, 180));
        tableScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        tableScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        tableScroll.setBorder(ThemeUtils.createDynamicLineBorder(1, true, ThemeUtils::getHeaderSeparatorColor));

        // 表头右上角角落面板：将“可用”列的下边框线向右延伸贴边，垂直滚动条起始于下边框正下方
        JPanel headerCorner = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                    g2.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);
                } finally {
                    g2.dispose();
                }
            }
        };
        headerCorner.setOpaque(false);
        tableScroll.setCorner(JScrollPane.UPPER_RIGHT_CORNER, headerCorner);

        // 双滚动条交界右下角面板：保持透明连贯
        JPanel lowerRightCorner = new JPanel();
        lowerRightCorner.setOpaque(false);
        tableScroll.setCorner(JScrollPane.LOWER_RIGHT_CORNER, lowerRightCorner);
        wrap.add(tableScroll);

        // 组装中间卡片滚动容器
        JScrollPane outerScroll = new JScrollPane(wrap);
        outerScroll.setOpaque(false);
        outerScroll.getViewport().setOpaque(false);
        outerScroll.setBorder(null);
        outerScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        ScrollBarUtils.applyIdeaScrollBar(outerScroll);

        JPanel centerPanel = new JPanel(new BorderLayout());
        centerPanel.setOpaque(false);
        centerPanel.add(outerScroll, BorderLayout.CENTER);
        add(centerPanel, BorderLayout.CENTER);

        // 3. 底部固定区域 (实时网速上下行对称分布 + Ping / 本机)
        JPanel bottomPanel = new JPanel();
        bottomPanel.setLayout(new BoxLayout(bottomPanel, BoxLayout.Y_AXIS));
        bottomPanel.setOpaque(false);
        bottomPanel.setBorder(new EmptyBorder(6, 10, 10, 10));

        JPanel netRow = new JPanel(new BorderLayout());
        netRow.setOpaque(false);
        netRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        netRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 20));

        // 左侧上行速率 (红色箭头图标)
        JPanel netUp = new JPanel();
        netUp.setLayout(new BoxLayout(netUp, BoxLayout.X_AXIS));
        netUp.setOpaque(false);

        JLabel upArrow = new JLabel(AppIcons.ARROW_UP.get(AppIcons.SIZE_TINY));

        upVal = new JLabel("0.0 KB/s");
        upVal.setForeground(UIManager.getColor("Label.foreground"));
        upVal.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11f));

        netUp.add(upArrow);
        netUp.add(Box.createHorizontalStrut(6));
        netUp.add(upVal);
        netRow.add(netUp, BorderLayout.WEST);

        // 右侧下行速率 (绿色下载箭头图标)
        JPanel netDn = new JPanel();
        netDn.setLayout(new BoxLayout(netDn, BoxLayout.X_AXIS));
        netDn.setOpaque(false);

        JLabel dnArrow = new JLabel(AppIcons.DOWNLOAD.get(AppIcons.SIZE_TINY));

        dnVal = new JLabel("0.0 KB/s");
        dnVal.setForeground(UIManager.getColor("Label.foreground"));
        dnVal.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11f));

        netDn.add(dnArrow);
        netDn.add(Box.createHorizontalStrut(6));
        netDn.add(dnVal);
        netRow.add(netDn, BorderLayout.EAST);

        bottomPanel.add(netRow);
        bottomPanel.add(Box.createVerticalStrut(4));

        JPanel pingRow = new JPanel(new BorderLayout());
        pingRow.setOpaque(false);
        pingRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        pingRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));

        pingVal = new JLabel("0ms");
        pingVal.setForeground(ThemeUtils.getPingColor());
        pingVal.setFont(FontUtils.getTerminalFont(Font.BOLD, 11f));

        localBtn = new JButton(I18nUtils.getString(I18nKeys.SYSINFO_LOCAL));
        localBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        localBtn.setFocusable(false);
        localBtn.setFont(localBtn.getFont().deriveFont(10.5f));
        localBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        pingRow.add(pingVal, BorderLayout.WEST);
        pingRow.add(localBtn, BorderLayout.EAST);
        bottomPanel.add(pingRow);

        add(bottomPanel, BorderLayout.SOUTH);
    }

    private JPanel createInfoRow(String key, JLabel valueLabel) {
        JPanel row = new JPanel();
        row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));

        JLabel keyLabel = new JLabel(key);
        keyLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        keyLabel.setFont(keyLabel.getFont().deriveFont(11f));
        keyLabel.setPreferredSize(new Dimension(36, 18));
        keyLabel.setMinimumSize(new Dimension(36, 18));
        keyLabel.setMaximumSize(new Dimension(36, 18));

        valueLabel.setForeground(UIManager.getColor("Label.foreground"));
        valueLabel.setFont(valueLabel.getFont().deriveFont(11f));

        row.add(keyLabel);
        row.add(Box.createHorizontalStrut(8));
        row.add(valueLabel);
        row.add(Box.createHorizontalGlue());
        return row;
    }

    private JPanel createMetricRow(String key, MetricBar bar) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 20));

        JLabel keyLabel = new JLabel(key);
        keyLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        keyLabel.setFont(keyLabel.getFont().deriveFont(11f));
        keyLabel.setPreferredSize(new Dimension(36, 18));
        keyLabel.setMinimumSize(new Dimension(36, 18));
        keyLabel.setMaximumSize(new Dimension(36, 18));

        row.add(keyLabel, BorderLayout.WEST);
        row.add(bar, BorderLayout.CENTER);
        return row;
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        copyBtn.addActionListener(e -> {
            String ip = ipLabel.getText().trim();
            if (!ip.isEmpty() && !ip.equals("—")) {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(ip), null);
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_COPIED));
            } else {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.FAR_RIGHT_NO_ACTIVE_CONNECTION));
            }
        });

        sysInfoBtn.addActionListener(e -> {
            if (AppExecutors.isShuttingDown()) {
                return;
            }
            if (currentSshService != null && currentSshService.getSession() != null && !currentSshService.getSession().isClosed()) {
                AppExecutors.io().execute(new SystemMonitorTask(currentSshService, this::updateUIWithMetrics));
                String ip = ipLabel.getText() != null ? ipLabel.getText().trim() : "";
                EventBusManager.post(new OpenDetailedSystemInfoEvent(ip, currentSshService));
            } else {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.FAR_RIGHT_NO_ACTIVE_CONNECTION));
            }
        });

        EventBusManager.subscribeWeak(this, SessionSwitchedEvent.class, this::onSessionSwitched);
        EventBusManager.subscribeWeak(this, SshSessionStatusEvent.class, this::onSessionStatus);
    }

    public void onSessionSwitched(SessionSwitchedEvent event) {
        if (event == null) {
            if (currentSshService != null) {
                log.info("SystemInfoPanel stopping monitoring, conditions not met");
                stopMonitoring();
            }
            ipLabel.setText(" — ");
            return;
        }
        SshService newSsh = event.getSshService();
        String newIp = event.getIp();

        // 幂等防护：若目标会话与当前监控会话一致且定时任务正常运行，直接返回，绝不重复打印日志或重复重启定时器
        if (newSsh != null && this.currentSshService == newSsh && monitorFuture != null && !monitorFuture.isCancelled()) {
            return;
        }

        if (newSsh != null && newSsh.getSession() != null && !newSsh.getSession().isClosed()) {
            log.info("SystemInfoPanel.onSessionSwitched received: {}", newIp);
            log.info("SystemInfoPanel starting monitoring for IP: {}", newIp);
            ipLabel.setText(newIp != null ? newIp : " — ");
            startMonitoring(newSsh);
        } else {
            if (currentSshService != null) {
                log.info("SystemInfoPanel stopping monitoring, conditions not met");
                stopMonitoring();
            }
            ipLabel.setText(" — ");
        }
    }

    public void onSessionStatus(SshSessionStatusEvent event) {
        if (event.getSshService() == currentSshService && event.getStatus() == SshSessionStatusEvent.Status.DISCONNECTED) {
            stopMonitoring();
        }
    }

    private void startMonitoring(SshService sshService) {
        if (AppExecutors.isShuttingDown()) {
            return;
        }
        if (this.currentSshService == sshService && monitorFuture != null && !monitorFuture.isCancelled()) {
            return;
        }
        stopMonitoring();
        this.currentSshService = sshService;
        statusDot.setForeground(ThemeUtils.getSuccessColor());
        try {
            SystemMonitorTask monitorTask = new SystemMonitorTask(currentSshService, this::updateUIWithMetrics);
            // [P0-CONC-01] 监控探测与 SSH 核心心跳调度彻底解耦：使用独立 MONITOR_SCHEDULER，且每次探测异步下发至虚拟线程池
            monitorFuture = AppExecutors.monitorScheduler().scheduleWithFixedDelay(
                    () -> {
                        if (!AppExecutors.isShuttingDown() && currentSshService != null && currentSshService.isConnected()) {
                            AppExecutors.virtualExecutor().execute(monitorTask);
                        }
                    },
                    0, 3, TimeUnit.SECONDS
            );
        } catch (RuntimeException e) {
            if (!AppExecutors.isShuttingDown()) {
                log.warn("Failed to schedule system monitor task", e);
            }
        }
    }

    private void stopMonitoring() {
        if (monitorFuture != null) {
            monitorFuture.cancel(true);
            monitorFuture = null;
        }
        this.currentSshService = null;
        SwingUtilities.invokeLater(() -> {
            statusDot.setForeground(new Color(0x86, 0x8A, 0x91));
            resetMetrics();
        });
    }

    private void resetMetrics() {
        sysLabel.setText(" — ");
        upLabel.setText(" — ");
        loadLabel.setText(" — ");
        cpuBar.updateMetrics(0, "0%", "");
        memBar.updateMetrics(0, "0%", "0 / 0");
        swapBar.updateMetrics(0, "0%", "0 / 0");
        diskBar.updateMetrics(0, "0%", "0 / 0");
        tableModel.setRowCount(0);
        upVal.setText("0.0 KB/s");
        dnVal.setText("0.0 KB/s");
    }

    private void updateUIWithMetrics(SystemMetrics metrics) {
        if (metrics == null || monitorFuture == null || currentSshService == null) return;
        sysLabel.setText(metrics.getSystemInfo() != null && !metrics.getSystemInfo().isEmpty() ? metrics.getSystemInfo() : "—");
        upLabel.setText(metrics.getUptime() != null && !metrics.getUptime().isEmpty() ? metrics.getUptime() : "—");
        loadLabel.setText(metrics.getLoad() != null && !metrics.getLoad().isEmpty() ? metrics.getLoad() : "—");

        cpuBar.updateMetrics(metrics.getCpuUsage(), metrics.getCpuUsage() + "%", "");
        memBar.updateMetrics(metrics.getMemUsage(), metrics.getMemUsage() + "%", metrics.getMemDetail());
        swapBar.updateMetrics(metrics.getSwapUsage(), metrics.getSwapUsage() + "%", metrics.getSwapDetail());
        diskBar.updateMetrics(metrics.getDiskUsage(), metrics.getDiskUsage() + "%", metrics.getDiskDetail());

        // 更新磁盘分区表格
        tableModel.setRowCount(0);
        List<DiskMountInfo> mounts = metrics.getDiskMounts();
        if (mounts != null && !mounts.isEmpty()) {
            for (DiskMountInfo m : mounts) {
                tableModel.addRow(new Object[]{
                        m.getFilesystem(),
                        m.getMountPoint(),
                        m.getTotalSize(),
                        m.getUsedSize(),
                        m.getAvailSize()
                });
            }
        }

        upVal.setText(formatSpeed(metrics.getNetTxSpeed()));
        dnVal.setText(formatSpeed(metrics.getNetRxSpeed()));
    }

    @Override
    public void refreshTheme() {
        if (diskTable != null) {
            diskTable.setBackground(ThemeUtils.getCardBackgroundColor());
            diskTable.setGridColor(ThemeUtils.getHeaderSeparatorColor());
            diskTable.repaint();
            if (diskTable.getTableHeader() != null) {
                diskTable.getTableHeader().repaint();
            }
        }
        if (pingVal != null) {
            pingVal.setForeground(ThemeUtils.getPingColor());
        }
        repaint();
    }

    private String formatSpeed(long bytesPerSec) {
        if (bytesPerSec < 1024) return bytesPerSec + " B/s";
        if (bytesPerSec < 1024 * 1024) return String.format("%.1f KB/s", bytesPerSec / 1024.0);
        return String.format("%.1f MB/s", bytesPerSec / (1024.0 * 1024.0));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            boolean isDark = ThemeUtils.isDark();
            int w = getWidth();
            int h = getHeight();
            int arc = getArc();
            ThemeUtils.paintFloatingCard(g2, w, h, arc, isDark);
            AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.SYSTEM_INFO);
            if (renderer.hasWallpaper()) {
                renderer.paintWallpaper(g2, w, h, arc, isDark);
                if (isDark) {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(new Color(255, 255, 255, 12));
                    g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
                }
            }
        } finally {
            g2.dispose();
        }
    }
}
