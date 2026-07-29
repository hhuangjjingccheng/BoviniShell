package com.jgl.fxshell.ui;

import javax.swing.*;
import java.awt.*;

/**
 * 右侧系统信息面板 (SystemInfoPanel)
 * 展示远程服务器 CPU/内存/交换/网络状态（对标截图第2张右侧）
 */
public class SystemInfoPanel extends JPanel {

    
    
    
    
    
    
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

    private final JLabel statusDot = new JLabel("\u25CF");
    private final JLabel ipLabel   = new JLabel(" — ");

    public SystemInfoPanel() {
        setLayout(new BorderLayout());
        setOpaque(true);
        setBackground(UIManager.getColor("Panel.background"));
        setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, UIManager.getColor("Component.borderColor")));

        add(buildHeader(), BorderLayout.NORTH);
        add(buildContent(), BorderLayout.CENTER);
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

        // 文本属性行
        wrap.add(infoRow("系统", "—"));
        wrap.add(Box.createVerticalStrut(2));
        wrap.add(infoRow("运行", "—"));
        wrap.add(Box.createVerticalStrut(2));
        wrap.add(infoRow("负载", "—"));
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
        JLabel upVal  = new JLabel("0 B/s"); upVal.setForeground(UIManager.getColor("Label.disabledForeground")); upVal.setFont(upVal.getFont().deriveFont(11f));
        JLabel dnIcon = new JLabel("\u2193"); dnIcon.setForeground(NET_DN_CLR); dnIcon.setFont(dnIcon.getFont().deriveFont(Font.BOLD, 11f));
        JLabel dnVal  = new JLabel("0 B/s"); dnVal.setForeground(UIManager.getColor("Label.disabledForeground")); dnVal.setFont(dnVal.getFont().deriveFont(11f));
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
        outerScroll.setBorder(null); outerScroll.getViewport().setBackground(UIManager.getColor("Panel.background"));
        JPanel outer = new JPanel(new BorderLayout());
        outer.setOpaque(false); outer.add(outerScroll);
        return outer;
    }

    private JPanel row() { JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0)); p.setOpaque(false); p.setAlignmentX(Component.LEFT_ALIGNMENT); p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 22)); return p; }

    private JPanel infoRow(String key, String val) {
        JPanel p = row();
        JLabel k = new JLabel(key); k.setForeground(UIManager.getColor("Label.disabledForeground")); k.setFont(k.getFont().deriveFont(11f));
        JLabel v = new JLabel(val); v.setForeground(UIManager.getColor("Label.foreground"));  v.setFont(v.getFont().deriveFont(11f));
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
