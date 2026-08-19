package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.SessionSwitchedEvent;
import com.jgl.bovinishell.core.event.SshSessionStatusEvent;
import com.jgl.bovinishell.core.monitor.SystemMetrics;
import com.jgl.bovinishell.core.monitor.SystemMonitorTask;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.beans.Beans;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 右侧系统信息面板 (SystemInfoPanel)
 * <p>
 * 完全适配 Eclipse WindowBuilder 可视化设计器。
 */
public class SystemInfoPanel extends RoundedCardPanel {
    private static final Logger log = LoggerFactory.getLogger(SystemInfoPanel.class);

    private JProgressBar cpuBar;
    private JProgressBar memBar;
    private JProgressBar swapBar;
    private JProgressBar diskBar;
    private JLabel cpuLabel;
    private JLabel memLabel;
    private JLabel swapLabel;
    private JLabel diskLabel;
    private JLabel memDetail;
    private JLabel swapDetail;
    private JLabel diskDetail;
    private JLabel sysLabel;
    private JLabel upLabel;
    private JLabel loadLabel;
    private JLabel upVal;
    private JLabel dnVal;
    private JLabel statusDot;
    private JLabel ipLabel;
    private JButton copyBtn;
    private JButton sysInfoBtn;
    private JTextArea cmdArea;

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
        }
    }

    /**
     * 纯 UI 组件初始化（可由 Eclipse WindowBuilder 直接可视化拖拽维护）
     */
    private void initComponents() {
        setLayout(new BorderLayout());

        cpuBar = new JProgressBar(0, 100);
        cpuBar.setPreferredSize(new Dimension(60, 10));
        memBar = new JProgressBar(0, 100);
        memBar.setPreferredSize(new Dimension(60, 10));
        swapBar = new JProgressBar(0, 100);
        swapBar.setPreferredSize(new Dimension(60, 10));
        diskBar = new JProgressBar(0, 100);
        diskBar.setPreferredSize(new Dimension(60, 10));

        cpuLabel = new JLabel("0%");
        cpuLabel.setForeground(ThemeUtils.getInfoColor());
        cpuLabel.setFont(cpuLabel.getFont().deriveFont(10f));

        memLabel = new JLabel("0%");
        memLabel.setForeground(ThemeUtils.getInfoColor());
        memLabel.setFont(memLabel.getFont().deriveFont(10f));

        swapLabel = new JLabel("0%");
        swapLabel.setForeground(ThemeUtils.getInfoColor());
        swapLabel.setFont(swapLabel.getFont().deriveFont(10f));

        diskLabel = new JLabel("0%");
        diskLabel.setForeground(ThemeUtils.getInfoColor());
        diskLabel.setFont(diskLabel.getFont().deriveFont(10f));

        memDetail = new JLabel("0/0");
        memDetail.setForeground(new Color(0xA9, 0xB7, 0xC6));
        memDetail.setFont(memDetail.getFont().deriveFont(10f));

        swapDetail = new JLabel("0/0");
        swapDetail.setForeground(new Color(0xA9, 0xB7, 0xC6));
        swapDetail.setFont(swapDetail.getFont().deriveFont(10f));

        diskDetail = new JLabel("0/0");
        diskDetail.setForeground(new Color(0xA9, 0xB7, 0xC6));
        diskDetail.setFont(diskDetail.getFont().deriveFont(10f));

        sysLabel = new JLabel(" — ");
        sysLabel.setForeground(UIManager.getColor("Label.foreground"));
        sysLabel.setFont(sysLabel.getFont().deriveFont(11f));

        upLabel = new JLabel(" — ");
        upLabel.setForeground(UIManager.getColor("Label.foreground"));
        upLabel.setFont(upLabel.getFont().deriveFont(11f));

        loadLabel = new JLabel(" — ");
        loadLabel.setForeground(UIManager.getColor("Label.foreground"));
        loadLabel.setFont(loadLabel.getFont().deriveFont(11f));

        upVal = new JLabel("0 B/s");
        upVal.setForeground(UIManager.getColor("Label.disabledForeground"));
        upVal.setFont(upVal.getFont().deriveFont(11f));

        dnVal = new JLabel("0 B/s");
        dnVal.setForeground(UIManager.getColor("Label.disabledForeground"));
        dnVal.setFont(dnVal.getFont().deriveFont(11f));

        statusDot = new JLabel("\u25CF");
        statusDot.setForeground(new Color(0x86, 0x8A, 0x91));
        statusDot.setFont(statusDot.getFont().deriveFont(10f));

        ipLabel = new JLabel(" — ");
        ipLabel.setForeground(UIManager.getColor("Label.foreground"));
        ipLabel.setFont(ipLabel.getFont().deriveFont(11f));

        // 1. 顶部 Header
        JPanel headerPanel = new JPanel(new BorderLayout());
        headerPanel.setOpaque(false);
        headerPanel.setPreferredSize(new Dimension(-1, ThemeUtils.getHeaderHeight()));
        headerPanel.setBorder(ThemeUtils.createHeaderBorder());

        JPanel headerLeft = new JPanel();
        headerLeft.setLayout(new BoxLayout(headerLeft, BoxLayout.X_AXIS));
        headerLeft.setOpaque(false);
        JLabel title = new JLabel("同步状态");
        title.setForeground(UIManager.getColor("Label.foreground"));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 12f));
        title.setAlignmentY(Component.CENTER_ALIGNMENT);
        statusDot.setAlignmentY(Component.CENTER_ALIGNMENT);
        headerLeft.add(title);
        headerLeft.add(Box.createHorizontalStrut(4));
        headerLeft.add(statusDot);
        headerPanel.add(headerLeft, BorderLayout.WEST);
        add(headerPanel, BorderLayout.NORTH);

        // 2. 中间内容区
        JPanel wrap = new JPanel();
        wrap.setLayout(new BoxLayout(wrap, BoxLayout.Y_AXIS));
        wrap.setOpaque(false);
        wrap.setBorder(new EmptyBorder(8, 10, 8, 10));

        // IP 行
        JPanel ipRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        ipRow.setOpaque(false);
        ipRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        ipRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));

        JLabel ipLbl = new JLabel("IP");
        ipLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
        ipLbl.setFont(ipLbl.getFont().deriveFont(11f));

        copyBtn = new JButton("复制");
        copyBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        copyBtn.setFocusable(false);
        copyBtn.setFont(copyBtn.getFont().deriveFont(10f));

        ipRow.add(ipLbl);
        ipRow.add(Box.createHorizontalGlue());
        ipRow.add(ipLabel);
        ipRow.add(copyBtn);
        wrap.add(ipRow);
        wrap.add(Box.createVerticalStrut(4));

        // 系统信息按钮
        sysInfoBtn = new JButton("系统信息");
        sysInfoBtn.putClientProperty("JButton.buttonType", "default");
        sysInfoBtn.setFocusable(false);
        sysInfoBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        sysInfoBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
        wrap.add(sysInfoBtn);
        wrap.add(Box.createVerticalStrut(8));

        // 系统文本行
        JPanel sysRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        sysRow.setOpaque(false);
        sysRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        sysRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        JLabel kSys = new JLabel("系统");
        kSys.setForeground(UIManager.getColor("Label.disabledForeground"));
        kSys.setFont(kSys.getFont().deriveFont(11f));
        sysRow.add(kSys);
        sysRow.add(Box.createHorizontalStrut(4));
        sysRow.add(sysLabel);
        wrap.add(sysRow);
        wrap.add(Box.createVerticalStrut(2));

        // 运行时间行
        JPanel upRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        upRow.setOpaque(false);
        upRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        upRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        JLabel kUp = new JLabel("运行");
        kUp.setForeground(UIManager.getColor("Label.disabledForeground"));
        kUp.setFont(kUp.getFont().deriveFont(11f));
        upRow.add(kUp);
        upRow.add(Box.createHorizontalStrut(4));
        upRow.add(upLabel);
        wrap.add(upRow);
        wrap.add(Box.createVerticalStrut(2));

        // 负载行
        JPanel loadRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        loadRow.setOpaque(false);
        loadRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        loadRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        JLabel kLoad = new JLabel("负载");
        kLoad.setForeground(UIManager.getColor("Label.disabledForeground"));
        kLoad.setFont(kLoad.getFont().deriveFont(11f));
        loadRow.add(kLoad);
        loadRow.add(Box.createHorizontalStrut(4));
        loadRow.add(loadLabel);
        wrap.add(loadRow);
        wrap.add(Box.createVerticalStrut(8));

        // CPU 进度条行
        JPanel cpuRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        cpuRow.setOpaque(false);
        cpuRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        cpuRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        JLabel lblCpu = new JLabel("CPU");
        lblCpu.setForeground(UIManager.getColor("Label.disabledForeground"));
        lblCpu.setFont(lblCpu.getFont().deriveFont(11f));
        lblCpu.setPreferredSize(new Dimension(30, 16));
        cpuRow.add(lblCpu);
        cpuRow.add(cpuBar);
        cpuRow.add(cpuLabel);
        wrap.add(cpuRow);
        wrap.add(Box.createVerticalStrut(4));

        // 内存 进度条行
        JPanel memRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        memRow.setOpaque(false);
        memRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        memRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        JLabel lblMem = new JLabel("内存");
        lblMem.setForeground(UIManager.getColor("Label.disabledForeground"));
        lblMem.setFont(lblMem.getFont().deriveFont(11f));
        lblMem.setPreferredSize(new Dimension(30, 16));
        memRow.add(lblMem);
        memRow.add(memBar);
        memRow.add(memLabel);
        memRow.add(Box.createHorizontalStrut(4));
        memRow.add(memDetail);
        wrap.add(memRow);
        wrap.add(Box.createVerticalStrut(4));

        // 交换 进度条行
        JPanel swapRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        swapRow.setOpaque(false);
        swapRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        swapRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        JLabel lblSwap = new JLabel("交换");
        lblSwap.setForeground(UIManager.getColor("Label.disabledForeground"));
        lblSwap.setFont(lblSwap.getFont().deriveFont(11f));
        lblSwap.setPreferredSize(new Dimension(30, 16));
        swapRow.add(lblSwap);
        swapRow.add(swapBar);
        swapRow.add(swapLabel);
        swapRow.add(Box.createHorizontalStrut(4));
        swapRow.add(swapDetail);
        wrap.add(swapRow);
        wrap.add(Box.createVerticalStrut(4));

        // 磁盘 进度条行
        JPanel diskRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        diskRow.setOpaque(false);
        diskRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        diskRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
        JLabel lblDisk = new JLabel("磁盘");
        lblDisk.setForeground(UIManager.getColor("Label.disabledForeground"));
        lblDisk.setFont(lblDisk.getFont().deriveFont(11f));
        lblDisk.setPreferredSize(new Dimension(30, 16));
        diskRow.add(lblDisk);
        diskRow.add(diskBar);
        diskRow.add(diskLabel);
        diskRow.add(Box.createHorizontalStrut(4));
        diskRow.add(diskDetail);
        wrap.add(diskRow);
        wrap.add(Box.createVerticalStrut(8));

        // 命令小标题
        JLabel cmdLbl = new JLabel("命令");
        cmdLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
        cmdLbl.setFont(cmdLbl.getFont().deriveFont(Font.BOLD, 11f));
        cmdLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        wrap.add(cmdLbl);
        wrap.add(Box.createVerticalStrut(4));

        cmdArea = new JTextArea();
        cmdArea.setBackground(UIManager.getColor("TextField.background"));
        cmdArea.setForeground(UIManager.getColor("Label.foreground"));
        cmdArea.setCaretColor(UIManager.getColor("Label.foreground"));
        cmdArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11f));
        cmdArea.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")),
                new EmptyBorder(4, 6, 4, 6)));

        JScrollPane cmdScroll = new JScrollPane(cmdArea);
        cmdScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        ScrollBarUtils.applyIdeaScrollBar(cmdScroll);
        cmdScroll.setPreferredSize(new Dimension(0, 80));
        cmdScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        cmdScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 80));
        wrap.add(cmdScroll);
        wrap.add(Box.createVerticalStrut(4));

        // 表格占位符
        JLabel tableEmpty = new JLabel("表中无内容");
        tableEmpty.setForeground(UIManager.getColor("Label.disabledForeground"));
        tableEmpty.setFont(tableEmpty.getFont().deriveFont(11f));
        tableEmpty.setAlignmentX(Component.LEFT_ALIGNMENT);
        wrap.add(tableEmpty);
        wrap.add(Box.createVerticalStrut(8));

        // 网络占位
        JPanel netRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        netRow.setOpaque(false);
        netRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        netRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));

        JLabel upIcon = new JLabel("\u2191");
        upIcon.setForeground(ThemeUtils.getDangerColor());
        upIcon.setFont(upIcon.getFont().deriveFont(Font.BOLD, 11f));
        JLabel dnIcon = new JLabel("\u2193");
        dnIcon.setForeground(ThemeUtils.getSuccessColor());
        dnIcon.setFont(dnIcon.getFont().deriveFont(Font.BOLD, 11f));

        netRow.add(upIcon);
        netRow.add(upVal);
        netRow.add(Box.createHorizontalStrut(8));
        netRow.add(dnIcon);
        netRow.add(dnVal);
        wrap.add(netRow);
        wrap.add(Box.createVerticalStrut(2));

        JPanel pingRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        pingRow.setOpaque(false);
        pingRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        pingRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));

        JLabel pingVal = new JLabel("0ms");
        pingVal.setForeground(ThemeUtils.getPingColor());
        pingVal.setFont(pingVal.getFont().deriveFont(Font.BOLD, 11f));
        JButton localBtn = new JButton("本机");
        localBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        localBtn.setFocusable(false);
        localBtn.setFont(localBtn.getFont().deriveFont(10f));
        pingRow.add(pingVal);
        pingRow.add(Box.createHorizontalGlue());
        pingRow.add(localBtn);
        wrap.add(pingRow);

        JScrollPane outerScroll = new JScrollPane(wrap);
        outerScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        ScrollBarUtils.applyIdeaScrollBar(outerScroll);

        JPanel outer = new JPanel(new BorderLayout());
        outer.setOpaque(false);
        outer.add(outerScroll);
        add(outer, BorderLayout.CENTER);
    }

    /**
     * 运行时事件绑定
     */
    private void initEvents() {
        copyBtn.addActionListener(e -> {
            String ip = ipLabel.getText().trim();
            if (!ip.isEmpty() && !ip.equals("—")) {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(ip), null);
            }
        });

        EventBusManager.subscribe(SessionSwitchedEvent.class, this::onSessionSwitched);
        EventBusManager.subscribe(SshSessionStatusEvent.class, this::onSessionStatus);
    }

    public void onSessionSwitched(SessionSwitchedEvent event) {
        log.info("SystemInfoPanel.onSessionSwitched received: {}", event.getIp());
        if (event.getSshService() != null && event.getSshService().getSession() != null && !event.getSshService().getSession().isClosed()) {
            log.info("SystemInfoPanel starting monitoring for IP: {}", event.getIp());
            ipLabel.setText(event.getIp() != null ? event.getIp() : "未知 IP");
            startMonitoring(event.getSshService());
        } else {
            log.info("SystemInfoPanel stopping monitoring, conditions not met");
            stopMonitoring();
            ipLabel.setText(" — ");
        }
    }

    public void onSessionStatus(SshSessionStatusEvent event) {
        if (event.getSshService() == currentSshService && event.getStatus() == SshSessionStatusEvent.Status.DISCONNECTED) {
            stopMonitoring();
        }
    }

    private void startMonitoring(SshService sshService) {
        if (this.currentSshService == sshService && monitorFuture != null && !monitorFuture.isCancelled()) {
            return;
        }
        stopMonitoring();
        this.currentSshService = sshService;
        statusDot.setForeground(ThemeUtils.getSuccessColor());
        monitorFuture = AppExecutors.scheduler().scheduleAtFixedRate(
                new SystemMonitorTask(currentSshService, this::updateUIWithMetrics),
                0, 3, TimeUnit.SECONDS
        );
    }

    private void stopMonitoring() {
        if (monitorFuture != null) {
            monitorFuture.cancel(false);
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
        cpuBar.setValue(0);
        cpuLabel.setText("0%");
        memBar.setValue(0);
        memLabel.setText("0%");
        memDetail.setText("0/0");
        swapBar.setValue(0);
        swapLabel.setText("0%");
        swapDetail.setText("0/0");
        diskBar.setValue(0);
        diskLabel.setText("0%");
        diskDetail.setText("0/0");
        upVal.setText("0 B/s");
        dnVal.setText("0 B/s");
    }

    private void updateUIWithMetrics(SystemMetrics metrics) {
        if (metrics == null || monitorFuture == null || currentSshService == null) return;
        sysLabel.setText(metrics.getSystemInfo() != null ? metrics.getSystemInfo() : "—");
        upLabel.setText(metrics.getUptime() != null ? metrics.getUptime() : "—");
        loadLabel.setText(metrics.getLoad() != null ? metrics.getLoad() : "—");
        cpuBar.setValue(metrics.getCpuUsage());
        cpuLabel.setText(metrics.getCpuUsage() + "%");
        memBar.setValue(metrics.getMemUsage());
        memLabel.setText(metrics.getMemUsage() + "%");
        memDetail.setText(metrics.getMemDetail().isEmpty() ? "0/0" : metrics.getMemDetail());
        swapBar.setValue(metrics.getSwapUsage());
        swapLabel.setText(metrics.getSwapUsage() + "%");
        swapDetail.setText(metrics.getSwapDetail().isEmpty() ? "0/0" : metrics.getSwapDetail());
        diskBar.setValue(metrics.getDiskUsage());
        diskLabel.setText(metrics.getDiskUsage() + "%");
        diskDetail.setText(metrics.getDiskDetail().isEmpty() ? "0/0" : metrics.getDiskDetail());
        upVal.setText(formatSpeed(metrics.getNetTxSpeed()));
        dnVal.setText(formatSpeed(metrics.getNetRxSpeed()));
    }

    private String formatSpeed(long bytesPerSec) {
        if (bytesPerSec < 1024) return bytesPerSec + " B/s";
        if (bytesPerSec < 1024 * 1024) return String.format("%.1f KB/s", bytesPerSec / 1024.0);
        return String.format("%.1f MB/s", bytesPerSec / (1024.0 * 1024.0));
    }
}
