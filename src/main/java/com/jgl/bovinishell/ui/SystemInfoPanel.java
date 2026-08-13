package com.jgl.bovinishell.ui;

import javax.swing.*;
import java.awt.*;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 右侧系统信息面板 (SystemInfoPanel)
 * 展示远程服务器 CPU/内存/交换/网络状态（对标截图第2张右侧）
 */
public class SystemInfoPanel extends RoundedCardPanel {
    private static final Logger log = LoggerFactory.getLogger(SystemInfoPanel.class);

    
    
    
    
    
    
    private static final Color ACCENT     = new Color(0x35, 0x74, 0xF0);
    private static final Color NET_UP_CLR = new Color(0xFF, 0x5F, 0x57);
    private static final Color NET_DN_CLR = new Color(0x28, 0xC8, 0x40);
    private static final Color PING_CLR   = new Color(0x00, 0xBE, 0xBE);

    private final JProgressBar cpuBar    = makeBar();
    private final JProgressBar memBar    = makeBar();
    private final JProgressBar swapBar   = makeBar();
    private final JProgressBar diskBar   = makeBar();
    private final JLabel cpuLabel  = makeValueLabel("0%");
    private final JLabel memLabel  = makeValueLabel("0%");
    private final JLabel swapLabel = makeValueLabel("0%");
    private final JLabel diskLabel = makeValueLabel("0%");
    private final JLabel memDetail  = makeDetailLabel("0/0");
    private final JLabel swapDetail = makeDetailLabel("0/0");
    private final JLabel diskDetail = makeDetailLabel("0/0");
    private final JLabel sysLabel  = makeDetailLabel(" — ");
    private final JLabel upLabel   = makeDetailLabel(" — ");
    private final JLabel loadLabel = makeDetailLabel(" — ");
    private final JLabel upVal     = makeDetailLabel("0 B/s");
    private final JLabel dnVal     = makeDetailLabel("0 B/s");

    private final JLabel statusDot = new JLabel("\u25CF");
    private final JLabel ipLabel   = new JLabel(" — ");

    private com.jgl.bovinishell.ssh.SshService currentSshService;
    private java.util.concurrent.ScheduledExecutorService monitorScheduler;
    private java.util.concurrent.ScheduledFuture<?> monitorFuture;

    public SystemInfoPanel() {
        setLayout(new BorderLayout());
        // removed setOpaque, setBackground, setBorder

        add(buildHeader(), BorderLayout.NORTH);
        add(buildContent(), BorderLayout.CENTER);
        
        com.jgl.bovinishell.core.EventBusManager.subscribe(com.jgl.bovinishell.core.event.SessionSwitchedEvent.class, this::onSessionSwitched);
        com.jgl.bovinishell.core.EventBusManager.subscribe(com.jgl.bovinishell.core.event.SshSessionStatusEvent.class, this::onSessionStatus);
    }
    
    public void onSessionSwitched(com.jgl.bovinishell.core.event.SessionSwitchedEvent event) {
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
    
    public void onSessionStatus(com.jgl.bovinishell.core.event.SshSessionStatusEvent event) {
        if (event.getSshService() == currentSshService && event.getStatus() == com.jgl.bovinishell.core.event.SshSessionStatusEvent.Status.DISCONNECTED) {
            stopMonitoring();
        }
    }
    
    private void startMonitoring(com.jgl.bovinishell.ssh.SshService sshService) {
        if (this.currentSshService == sshService && monitorFuture != null && !monitorFuture.isCancelled()) {
            return; // Already monitoring this service
        }
        stopMonitoring();
        this.currentSshService = sshService;
        statusDot.setForeground(new Color(0x28, 0xC8, 0x40)); // Green dot
        
        if (monitorScheduler == null || monitorScheduler.isShutdown()) {
            monitorScheduler = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "System-Monitor-Thread");
                t.setDaemon(true);
                return t;
            });
        }
        
        monitorFuture = monitorScheduler.scheduleAtFixedRate(
            new com.jgl.bovinishell.core.monitor.SystemMonitorTask(currentSshService, this::updateUIWithMetrics),
            0, 3, java.util.concurrent.TimeUnit.SECONDS
        );
    }
    
    private void stopMonitoring() {
        if (monitorFuture != null) {
            monitorFuture.cancel(false);
            monitorFuture = null;
        }
        this.currentSshService = null;
        SwingUtilities.invokeLater(() -> {
            statusDot.setForeground(new Color(0x86, 0x8A, 0x91)); // Gray dot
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
        sysLabel.setText("—");
        upLabel.setText("—");
        loadLabel.setText("—");
        cpuBar.setValue(0); cpuLabel.setText("0%");
        memBar.setValue(0); memLabel.setText("0%"); memDetail.setText("0/0");
        swapBar.setValue(0); swapLabel.setText("0%"); swapDetail.setText("0/0");
        diskBar.setValue(0); diskLabel.setText("0%"); diskDetail.setText("0/0");
        upVal.setText("0 B/s");
        dnVal.setText("0 B/s");
    }
    
    private void updateUIWithMetrics(com.jgl.bovinishell.core.monitor.SystemMetrics metrics) {
        if (metrics == null) return;
        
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

    private JPanel buildHeader() {
        JPanel h = new JPanel(new BorderLayout());
        h.setOpaque(false);
        h.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Component.borderColor")),
            BorderFactory.createEmptyBorder(6, 10, 6, 10)));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        left.setOpaque(false);
        JLabel title = new JLabel("同步状态");
        title.setForeground(UIManager.getColor("Label.foreground"));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
        statusDot.setForeground(new Color(0x86, 0x8A, 0x91));
        statusDot.setFont(statusDot.getFont().deriveFont(10f));
        left.add(title); left.add(statusDot);
        h.add(left, BorderLayout.WEST);
        return h;
    }

    private JPanel buildContent() {
        JPanel wrap = new JPanel();
        wrap.setLayout(new BoxLayout(wrap, BoxLayout.Y_AXIS));
        wrap.setOpaque(false);
        wrap.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

        // IP 行
        JPanel ipRow = row();
        JLabel ipLbl = new JLabel("IP");
        ipLbl.setForeground(UIManager.getColor("Label.disabledForeground")); ipLbl.setFont(ipLbl.getFont().deriveFont(11f));
        ipLabel.setForeground(UIManager.getColor("Label.foreground")); ipLabel.setFont(ipLabel.getFont().deriveFont(11f));
        JButton copyBtn = new JButton("复制"); copyBtn.putClientProperty("JButton.buttonType", "toolBarButton"); copyBtn.setFocusable(false); copyBtn.setFont(copyBtn.getFont().deriveFont(10f));
        ipRow.add(ipLbl); ipRow.add(Box.createHorizontalGlue()); ipRow.add(ipLabel); ipRow.add(copyBtn);
        wrap.add(ipRow);
        wrap.add(Box.createVerticalStrut(4));

        // 系统信息按钮
        JButton sysInfoBtn = new JButton("系统信息");
        sysInfoBtn.putClientProperty("JButton.buttonType", "default");
        sysInfoBtn.setFocusable(false);
        sysInfoBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        sysInfoBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
        wrap.add(sysInfoBtn);
        wrap.add(Box.createVerticalStrut(8));

        sysLabel.setForeground(UIManager.getColor("Label.foreground")); sysLabel.setFont(sysLabel.getFont().deriveFont(11f));
        upLabel.setForeground(UIManager.getColor("Label.foreground")); upLabel.setFont(upLabel.getFont().deriveFont(11f));
        loadLabel.setForeground(UIManager.getColor("Label.foreground")); loadLabel.setFont(loadLabel.getFont().deriveFont(11f));

        // 文本属性行
        wrap.add(infoRow("系统", sysLabel));
        wrap.add(Box.createVerticalStrut(2));
        wrap.add(infoRow("运行", upLabel));
        wrap.add(Box.createVerticalStrut(2));
        wrap.add(infoRow("负载", loadLabel));
        wrap.add(Box.createVerticalStrut(8));

        // 进度条行
        wrap.add(progressRow("CPU",  cpuBar,  cpuLabel,  null));        wrap.add(Box.createVerticalStrut(4));
        wrap.add(progressRow("内存", memBar,  memLabel,  memDetail));  wrap.add(Box.createVerticalStrut(4));
        wrap.add(progressRow("交换", swapBar, swapLabel, swapDetail)); wrap.add(Box.createVerticalStrut(4));
        wrap.add(progressRow("磁盘", diskBar, diskLabel, diskDetail)); wrap.add(Box.createVerticalStrut(8));

        // 命令小标题
        JLabel cmdLbl = sectionLabel("命令");
        wrap.add(cmdLbl);
        wrap.add(Box.createVerticalStrut(4));

        JTextArea cmdArea = new JTextArea();
        cmdArea.setBackground(UIManager.getColor("TextField.background"));
        cmdArea.setForeground(UIManager.getColor("Label.foreground"));
        cmdArea.setCaretColor(UIManager.getColor("Label.foreground"));
        cmdArea.setFont(new Font("Monospaced", Font.PLAIN, 11));
        cmdArea.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")),
            BorderFactory.createEmptyBorder(4, 6, 4, 6)));
        JScrollPane cmdScroll = new JScrollPane(cmdArea);
        cmdScroll.setBorder(null); cmdScroll.setPreferredSize(new Dimension(0, 80));
        cmdScroll.setAlignmentX(Component.LEFT_ALIGNMENT); cmdScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 80));
        wrap.add(cmdScroll);
        wrap.add(Box.createVerticalStrut(4));

        // 表格占位符
        JLabel tableEmpty = new JLabel("表中无内容");
        tableEmpty.setForeground(UIManager.getColor("Label.disabledForeground")); tableEmpty.setFont(tableEmpty.getFont().deriveFont(11f));
        tableEmpty.setAlignmentX(Component.LEFT_ALIGNMENT);
        wrap.add(tableEmpty);
        wrap.add(Box.createVerticalStrut(8));

        // 网络占位
        JPanel netRow = row();
        JLabel upIcon = new JLabel("\u2191"); upIcon.setForeground(NET_UP_CLR); upIcon.setFont(upIcon.getFont().deriveFont(Font.BOLD, 11f));
        upVal.setForeground(UIManager.getColor("Label.disabledForeground")); upVal.setFont(upVal.getFont().deriveFont(11f));
        JLabel dnIcon = new JLabel("\u2193"); dnIcon.setForeground(NET_DN_CLR); dnIcon.setFont(dnIcon.getFont().deriveFont(Font.BOLD, 11f));
        dnVal.setForeground(UIManager.getColor("Label.disabledForeground")); dnVal.setFont(dnVal.getFont().deriveFont(11f));
        netRow.add(upIcon); netRow.add(upVal); netRow.add(Box.createHorizontalStrut(8));
        netRow.add(dnIcon); netRow.add(dnVal);
        wrap.add(netRow);
        wrap.add(Box.createVerticalStrut(2));

        JPanel pingRow = row();
        JLabel pingVal  = new JLabel("0ms"); pingVal.setForeground(PING_CLR); pingVal.setFont(pingVal.getFont().deriveFont(Font.BOLD, 11f));
        JButton localBtn = new JButton("本机"); localBtn.putClientProperty("JButton.buttonType", "toolBarButton"); localBtn.setFocusable(false); localBtn.setFont(localBtn.getFont().deriveFont(10f));
        pingRow.add(pingVal); pingRow.add(Box.createHorizontalGlue()); pingRow.add(localBtn);
        wrap.add(pingRow);

        JScrollPane outerScroll = new JScrollPane(wrap);
        outerScroll.setBorder(null); outerScroll.setOpaque(false); outerScroll.getViewport().setOpaque(false);
        JPanel outer = new JPanel(new BorderLayout());
        outer.setOpaque(false); outer.add(outerScroll);
        return outer;
    }

    private JPanel row() { JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0)); p.setOpaque(false); p.setAlignmentX(Component.LEFT_ALIGNMENT); p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22)); return p; }

    private JPanel infoRow(String key, JLabel v) {
        JPanel p = row();
        JLabel k = new JLabel(key); k.setForeground(UIManager.getColor("Label.disabledForeground")); k.setFont(k.getFont().deriveFont(11f));
        p.add(k); p.add(Box.createHorizontalStrut(4)); p.add(v);
        return p;
    }

    private JPanel progressRow(String label, JProgressBar bar, JLabel pct, JLabel detail) {
        JPanel p = row();
        JLabel lbl = new JLabel(label); lbl.setForeground(UIManager.getColor("Label.disabledForeground")); lbl.setFont(lbl.getFont().deriveFont(11f)); lbl.setPreferredSize(new Dimension(30, 16));
        bar.setAlignmentX(Component.CENTER_ALIGNMENT);
        p.add(lbl); p.add(bar); p.add(pct);
        if (detail != null) { p.add(Box.createHorizontalStrut(4)); p.add(detail); }
        return p;
    }

    private JLabel sectionLabel(String text) { JLabel l = new JLabel(text); l.setForeground(UIManager.getColor("Label.disabledForeground")); l.setFont(l.getFont().deriveFont(Font.BOLD, 11f)); l.setAlignmentX(Component.LEFT_ALIGNMENT); return l; }

    private static JProgressBar makeBar() {
        JProgressBar b = new JProgressBar(0, 100); b.setValue(0);
        b.setPreferredSize(new Dimension(80, 10)); b.setStringPainted(false);
        return b;
    }
    private static JLabel makeValueLabel(String t) { JLabel l = new JLabel(t); l.setForeground(new Color(0x35, 0x74, 0xF0)); l.setFont(l.getFont().deriveFont(10f)); return l; }
    private static JLabel makeDetailLabel(String t) { JLabel l = new JLabel(t); l.setForeground(new Color(0xA9, 0xB7, 0xC6)); l.setFont(l.getFont().deriveFont(10f)); return l; }
}
