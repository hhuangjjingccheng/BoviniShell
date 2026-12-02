package com.jgl.bovinishell.ui.serial;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.connection.impl.SerialConnection;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.serial.SerialLineConfig;
import com.jgl.bovinishell.serial.SerialPinState;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.dialog.DialogTitleBarPanel;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Window;
import java.beans.Beans;

/**
 * 串口调试会话顶部状态与硬件信号控制条 (SerialControlStripPanel)。
 * <p>
 * 仅在当前终端会话协议为 {@code SERIAL} 时挂载于终端面板顶部，提供：
 * 实时波特率切换、DTR/RTS 控制电平开关、CTS/DSR/DCD 硬件引脚状态灯、发送 250ms 硬件 Break 信号以及原始 HEX 报文检视窗。
 */
public class SerialControlStripPanel extends JPanel implements ThemeRefreshable {

    private static final Color PIN_ON_COLOR = new Color(0x10, 0xB9, 0x81);
    private static final Color PIN_OFF_COLOR = new Color(0x6B, 0x72, 0x80, 150);

    private SerialConnection serialConnection;
    private JLabel portSummaryLabel;
    private DropdownSelectButton<Integer> baudSelectBtn;
    private JCheckBox dtrCheck;
    private JCheckBox rtsCheck;
    private PinIndicatorLabel ctsLed;
    private PinIndicatorLabel dsrLed;
    private PinIndicatorLabel dcdLed;
    private JButton breakBtn;
    private JButton hexBtn;
    private Timer pinPollTimer;
    private boolean suppressBaudEvent = false;

    public SerialControlStripPanel() {
        this(null);
    }

    public SerialControlStripPanel(SerialConnection connection) {
        this.serialConnection = connection;
        initComponents();
        if (!Beans.isDesignTime()) {
            initData();
            initEvents();
        }
    }

    private void initComponents() {
        setLayout(new BorderLayout(8, 0));
        setOpaque(false);
        setPreferredSize(new Dimension(0, 30));
        setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createHeaderBorder(),
                new EmptyBorder(2, 10, 2, 10)
        ));

        JPanel leftPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 1));
        leftPanel.setOpaque(false);

        portSummaryLabel = new JLabel(AppIcons.TERMINAL.get(AppIcons.SIZE_SMALL));
        portSummaryLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        leftPanel.add(portSummaryLabel);

        JLabel baudLbl = new JLabel(I18nUtils.getString(I18nKeys.SERIAL_STRIP_BAUD) + ":");
        baudLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        leftPanel.add(baudLbl);

        Integer[] bauds = new Integer[SerialLineConfig.STANDARD_BAUD_RATES.length];
        for (int i = 0; i < SerialLineConfig.STANDARD_BAUD_RATES.length; i++) {
            bauds[i] = SerialLineConfig.STANDARD_BAUD_RATES[i];
        }
        baudSelectBtn = new DropdownSelectButton<>(bauds);
        baudSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        baudSelectBtn.applyInputFieldStyle();
        baudSelectBtn.setPreferredSize(new Dimension(92, 22));
        leftPanel.add(baudSelectBtn);

        dtrCheck = new JCheckBox("DTR", true);
        dtrCheck.setOpaque(false);
        dtrCheck.setFocusable(false);
        dtrCheck.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        leftPanel.add(dtrCheck);

        rtsCheck = new JCheckBox("RTS", true);
        rtsCheck.setOpaque(false);
        rtsCheck.setFocusable(false);
        rtsCheck.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        leftPanel.add(rtsCheck);

        leftPanel.add(Box.createHorizontalStrut(4));
        ctsLed = new PinIndicatorLabel("CTS");
        dsrLed = new PinIndicatorLabel("DSR");
        dcdLed = new PinIndicatorLabel("DCD");
        leftPanel.add(ctsLed);
        leftPanel.add(dsrLed);
        leftPanel.add(dcdLed);

        add(leftPanel, BorderLayout.WEST);

        JPanel rightPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 1));
        rightPanel.setOpaque(false);

        breakBtn = new JButton(I18nUtils.getString(I18nKeys.SERIAL_STRIP_BREAK), AppIcons.FLASH.get(AppIcons.SIZE_TINY));
        breakBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        breakBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        breakBtn.setToolTipText(I18nUtils.getString(I18nKeys.SERIAL_STRIP_BREAK_TOOLTIP));
        breakBtn.setFocusable(false);
        breakBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        hexBtn = new JButton(I18nUtils.getString(I18nKeys.SERIAL_STRIP_HEX), AppIcons.SEARCH.get(AppIcons.SIZE_TINY));
        hexBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        hexBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        hexBtn.setFocusable(false);
        hexBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        rightPanel.add(breakBtn);
        rightPanel.add(hexBtn);
        add(rightPanel, BorderLayout.EAST);
    }

    private void initData() {
        bindConnection(this.serialConnection);
        pinPollTimer = new Timer(800, e -> refreshPinStates());
        pinPollTimer.start();
    }

    private void initEvents() {
        baudSelectBtn.addActionListener(e -> {
            if (suppressBaudEvent || serialConnection == null) {
                return;
            }
            Integer selected = baudSelectBtn.getSelectedItem();
            if (selected != null) {
                AppExecutors.executeVirtual(() -> {
                    boolean ok = serialConnection.updateBaudRateLive(selected);
                    if (ok) {
                        SwingUtilities.invokeLater(this::updatePortSummaryText);
                    }
                });
            }
        });

        dtrCheck.addActionListener(e -> {
            if (serialConnection != null) {
                boolean on = dtrCheck.isSelected();
                AppExecutors.executeVirtual(() -> serialConnection.setDtr(on));
            }
        });

        rtsCheck.addActionListener(e -> {
            if (serialConnection != null) {
                boolean on = rtsCheck.isSelected();
                AppExecutors.executeVirtual(() -> serialConnection.setRts(on));
            }
        });

        breakBtn.addActionListener(e -> {
            if (serialConnection == null || !serialConnection.isConnected()) {
                return;
            }
            breakBtn.setEnabled(false);
            AppExecutors.executeVirtual(() -> {
                boolean sent = serialConnection.sendBreak();
                SwingUtilities.invokeLater(() -> {
                    breakBtn.setEnabled(true);
                    if (sent) {
                        Window w = SwingUtilities.getWindowAncestor(this);
                        ToastUtils.showToast(w, I18nUtils.getString(I18nKeys.SERIAL_STRIP_BREAK_SENT));
                    }
                });
            });
        });

        hexBtn.addActionListener(e -> openHexInspectorDialog());
    }

    public void bindConnection(SerialConnection connection) {
        this.serialConnection = connection;
        if (connection == null) {
            portSummaryLabel.setText("SERIAL");
            return;
        }
        SerialLineConfig cfg = connection.getActiveLineConfig();
        suppressBaudEvent = true;
        try {
            baudSelectBtn.setSelectedItem(cfg.baudRate());
        } finally {
            suppressBaudEvent = false;
        }
        dtrCheck.setSelected(cfg.dtr());
        rtsCheck.setSelected(cfg.rts());
        updatePortSummaryText();
        refreshPinStates();
    }

    private void updatePortSummaryText() {
        if (serialConnection == null) {
            return;
        }
        SerialLineConfig cfg = serialConnection.getActiveLineConfig();
        portSummaryLabel.setText(cfg.portName() + " (" + cfg.framingSummary() + ")");
    }

    private void refreshPinStates() {
        if (serialConnection == null || !isShowing()) {
            return;
        }
        SerialPinState state = serialConnection.readPinState();
        ctsLed.setActive(state.cts());
        dsrLed.setActive(state.dsr());
        dcdLed.setActive(state.dcd());
    }

    private void openHexInspectorDialog() {
        if (serialConnection == null) {
            return;
        }
        Window owner = WindowUtils.resolveDialogOwner(SwingUtilities.getWindowAncestor(this));
        JDialog dlg = new JDialog(owner, I18nUtils.getString(I18nKeys.SERIAL_STRIP_HEX_TITLE), JDialog.ModalityType.MODELESS);
        dlg.setSize(680, 420);
        dlg.setLocationRelativeTo(owner);
        WindowUtils.installEscapeCloseOperation(dlg);
        dlg.getContentPane().setLayout(new BorderLayout());
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        dlg.getContentPane().setBackground(cardBg);
        MacWindowUtils.applyDialogTrafficLights(dlg, DialogTitleBarPanel.DEFAULT_HEIGHT);
        dlg.getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        DialogTitleBarPanel titleBar = new DialogTitleBarPanel(dlg, dlg.getTitle());
        dlg.getContentPane().add(titleBar, BorderLayout.NORTH);

        JTextArea dumpArea = new JTextArea();
        dumpArea.setEditable(false);
        dumpArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        dumpArea.setText(serialConnection.getHexTapBuffer().formatHexAsciiDump());

        JScrollPane sp = new JScrollPane(dumpArea);
        ScrollBarUtils.applyIdeaScrollBar(sp);
        sp.setBorder(new EmptyBorder(8, 14, 8, 14));
        dlg.getContentPane().add(sp, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        footer.setOpaque(false);
        JButton refreshDumpBtn = new JButton(I18nUtils.getString(I18nKeys.SERVER_DIAG_BTN_REFRESH), AppIcons.REFRESH.get(AppIcons.SIZE_SMALL));
        refreshDumpBtn.addActionListener(ev -> dumpArea.setText(serialConnection.getHexTapBuffer().formatHexAsciiDump()));
        JButton clearDumpBtn = new JButton(I18nUtils.getString(I18nKeys.SERIAL_STRIP_HEX_CLEAR), AppIcons.TAG_MINUS.get(AppIcons.SIZE_SMALL));
        clearDumpBtn.addActionListener(ev -> {
            serialConnection.getHexTapBuffer().clear();
            dumpArea.setText("");
        });
        footer.add(refreshDumpBtn);
        footer.add(clearDumpBtn);
        dlg.getContentPane().add(footer, BorderLayout.SOUTH);

        DialogWallpaperSupport.install(dlg);
        dlg.setVisible(true);
    }

    @Override
    public void removeNotify() {
        if (pinPollTimer != null) {
            pinPollTimer.stop();
        }
        super.removeNotify();
    }

    @Override
    public void refreshTheme() {
        portSummaryLabel.setIcon(AppIcons.TERMINAL.get(AppIcons.SIZE_SMALL));
        breakBtn.setIcon(AppIcons.FLASH.get(AppIcons.SIZE_TINY));
        hexBtn.setIcon(AppIcons.SEARCH.get(AppIcons.SIZE_TINY));
        baudSelectBtn.applyInputFieldStyle();
        revalidate();
        repaint();
    }

    public JButton getBreakBtn() {
        return breakBtn;
    }

    public DropdownSelectButton<Integer> getBaudSelectBtn() {
        return baudSelectBtn;
    }

    private static final class PinIndicatorLabel extends JLabel {
        private boolean active;

        PinIndicatorLabel(String name) {
            super(name);
            setFont(FontUtils.getUIFont(Font.PLAIN, 10.5f));
            setBorder(new EmptyBorder(0, 11, 0, 2));
            setOpaque(false);
        }

        void setActive(boolean active) {
            if (this.active != active) {
                this.active = active;
                repaint();
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(active ? PIN_ON_COLOR : PIN_OFF_COLOR);
            int y = (getHeight() - 7) / 2;
            g2.fillOval(1, y, 7, 7);
            g2.dispose();
            super.paintComponent(g);
        }
    }
}
