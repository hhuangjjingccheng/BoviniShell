package com.jgl.bovinishell.ui.remotedesktop;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.MountSftpEvent;
import com.jgl.bovinishell.remotedesktop.SshTunnelEndpointResolver.ResolvedEndpoint;
import com.jgl.bovinishell.remotedesktop.rdp.NativeRdpSessionLauncher;
import com.jgl.bovinishell.remotedesktop.rdp.NativeRdpSessionLauncher.ManagedRdpSession;
import com.jgl.bovinishell.remotedesktop.vnc.RfbVncClient;
import com.jgl.bovinishell.remotedesktop.vnc.VncKeysymMapper;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.ToastUtils.ToastType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

/**
 * 统一远程图形桌面工作台组件 (RemoteDesktopPanel)。
 * <p>
 * 同时承载纯 Java 21 嵌入式 RFB 3.8 VNC 零拷贝图形画布与自动 SSH 跳板隧道托管的原生 RDP 通道，
 * 严格遵循 WindowBuilder 三段式构造契约 ({@code initComponents / initLayout / initEvents})。
 */
public class RemoteDesktopPanel extends JPanel implements ThemeRefreshable, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(RemoteDesktopPanel.class);
    private static final String CARD_VNC = "VNC";
    private static final String CARD_RDP = "RDP";
    private static final DateTimeFormatter SCREENSHOT_TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final SessionConfig config;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    private volatile RfbVncClient vncClient;
    private volatile ManagedRdpSession rdpSession;
    private volatile boolean scaleFit;
    private volatile boolean viewOnly;
    private volatile String lastSyncedClipboard = "";

    private Consumer<Boolean> connectionStateListener;
    private Runnable onReconnectRequested;

    // 顶部控制条组件
    private JPanel toolbarPanel;
    private JLabel statusLabel;
    private JCheckBox fitCheckBox;
    private JCheckBox viewOnlyCheckBox;
    private JButton cadButton;
    private JButton screenshotButton;
    private JButton sftpButton;
    private JButton reconnectButton;

    // 中央多协议卡片视口
    private CardLayout centerCardLayout;
    private JPanel centerCardPanel;
    private VncCanvasPanel vncCanvasPanel;
    private JScrollPane vncScrollPane;

    // RDP 受管卡片组件
    private JPanel rdpContainerPanel;
    private RoundedCardPanel rdpStatusCard;
    private JLabel rdpTitleLabel;
    private JLabel rdpEndpointLabel;
    private JLabel rdpDescLabel;
    private JButton rdpRelaunchButton;

    public RemoteDesktopPanel(SessionConfig config) {
        super(new BorderLayout());
        this.config = config != null ? config.copy() : new SessionConfig();
        this.scaleFit = this.config.isRemoteDesktopScaleFit();
        this.viewOnly = this.config.isRemoteDesktopViewOnly();
        initComponents();
        initLayout();
        initEvents();
        refreshTheme();
    }

    private void initComponents() {
        setOpaque(true);

        toolbarPanel = new JPanel(new BorderLayout(8, 0));
        toolbarPanel.setPreferredSize(new Dimension(0, 32));
        toolbarPanel.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createHeaderBorder(),
                new EmptyBorder(2, 10, 2, 10)
        ));

        String initialStatus = config.hasJumpHost()
                ? I18nUtils.getString(I18nKeys.DESKTOP_STATUS_TUNNELING)
                : I18nUtils.getString(I18nKeys.DESKTOP_STATUS_CONNECTING);
        statusLabel = new JLabel(initialStatus, AppIcons.COMPUTER_BOX.get(AppIcons.SIZE_SMALL), SwingConstants.LEFT);
        statusLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));

        fitCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.DESKTOP_TOOLBAR_FIT), scaleFit);
        fitCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        fitCheckBox.setOpaque(false);
        fitCheckBox.setFocusable(false);
        fitCheckBox.setVisible(config.isVnc());

        viewOnlyCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.DESKTOP_TOOLBAR_VIEWONLY), viewOnly);
        viewOnlyCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        viewOnlyCheckBox.setOpaque(false);
        viewOnlyCheckBox.setFocusable(false);
        viewOnlyCheckBox.setVisible(config.isVnc());

        cadButton = createToolbarButton(I18nUtils.getString(I18nKeys.DESKTOP_TOOLBAR_CAD), AppIcons.SHIELD_KEY);
        cadButton.setVisible(config.isVnc());

        screenshotButton = createToolbarButton(I18nUtils.getString(I18nKeys.DESKTOP_TOOLBAR_SCREENSHOT), AppIcons.WINDOW);
        screenshotButton.setVisible(config.isVnc());

        sftpButton = createToolbarButton(I18nUtils.getString(I18nKeys.DESKTOP_TOOLBAR_SFTP), AppIcons.SFTP);
        sftpButton.setEnabled(false);

        reconnectButton = createToolbarButton(I18nUtils.getString(I18nKeys.DESKTOP_TOOLBAR_RECONNECT), AppIcons.REFRESH);

        centerCardLayout = new CardLayout();
        centerCardPanel = new JPanel(centerCardLayout);
        centerCardPanel.setOpaque(true);

        vncCanvasPanel = new VncCanvasPanel();
        vncScrollPane = new JScrollPane(vncCanvasPanel);
        vncScrollPane.setBorder(BorderFactory.createEmptyBorder());
        ScrollBarUtils.applyIdeaScrollBar(vncScrollPane);

        rdpContainerPanel = new JPanel(new GridBagLayout());
        rdpContainerPanel.setOpaque(true);

        rdpStatusCard = new RoundedCardPanel();
        rdpStatusCard.setArc(14);
        rdpStatusCard.setLayout(new BoxLayout(rdpStatusCard, BoxLayout.Y_AXIS));
        rdpStatusCard.setBorder(new EmptyBorder(24, 28, 24, 28));
        rdpStatusCard.setPreferredSize(new Dimension(520, 230));

        rdpTitleLabel = new JLabel(
                I18nUtils.getString(I18nKeys.DESKTOP_RDP_EXTERNAL_TITLE),
                AppIcons.COMPUTER.get(AppIcons.SIZE_MEDIUM),
                SwingConstants.LEFT
        );
        rdpTitleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 15f));
        rdpTitleLabel.setAlignmentX(LEFT_ALIGNMENT);

        rdpEndpointLabel = new JLabel(config.getHost() + ":" + config.getEffectivePort());
        rdpEndpointLabel.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        rdpEndpointLabel.setAlignmentX(LEFT_ALIGNMENT);

        rdpDescLabel = new JLabel("<html><body style='width:420px'>"
                + I18nUtils.getString(I18nKeys.DESKTOP_RDP_EXTERNAL_DESC)
                + "</body></html>");
        rdpDescLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        rdpDescLabel.setAlignmentX(LEFT_ALIGNMENT);

        rdpRelaunchButton = new JButton(
                I18nUtils.getString(I18nKeys.DESKTOP_RDP_BTN_RELAUNCH),
                AppIcons.PLAY.get(AppIcons.SIZE_SMALL)
        );
        rdpRelaunchButton.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        rdpRelaunchButton.setFocusable(false);
        rdpRelaunchButton.setAlignmentX(LEFT_ALIGNMENT);
    }

    private void initLayout() {
        JPanel actionsPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actionsPanel.setOpaque(false);
        actionsPanel.add(fitCheckBox);
        actionsPanel.add(viewOnlyCheckBox);
        actionsPanel.add(cadButton);
        actionsPanel.add(screenshotButton);
        actionsPanel.add(sftpButton);
        actionsPanel.add(reconnectButton);

        toolbarPanel.add(statusLabel, BorderLayout.WEST);
        toolbarPanel.add(actionsPanel, BorderLayout.EAST);

        rdpStatusCard.add(rdpTitleLabel);
        rdpStatusCard.add(Box.createVerticalStrut(10));
        rdpStatusCard.add(rdpEndpointLabel);
        rdpStatusCard.add(Box.createVerticalStrut(10));
        rdpStatusCard.add(rdpDescLabel);
        rdpStatusCard.add(Box.createVerticalStrut(18));
        rdpStatusCard.add(rdpRelaunchButton);
        rdpContainerPanel.add(rdpStatusCard);

        centerCardPanel.add(vncScrollPane, CARD_VNC);
        centerCardPanel.add(rdpContainerPanel, CARD_RDP);
        centerCardLayout.show(centerCardPanel, config.isRdp() ? CARD_RDP : CARD_VNC);

        add(toolbarPanel, BorderLayout.NORTH);
        add(centerCardPanel, BorderLayout.CENTER);
    }

    private void initEvents() {
        fitCheckBox.addActionListener(e -> {
            scaleFit = fitCheckBox.isSelected();
            vncCanvasPanel.revalidate();
            vncCanvasPanel.repaint();
        });

        viewOnlyCheckBox.addActionListener(e -> viewOnly = viewOnlyCheckBox.isSelected());

        cadButton.addActionListener(e -> {
            RfbVncClient client = vncClient;
            if (client != null && client.isConnected() && !viewOnly) {
                AppExecutors.virtualIo().execute(client::sendCtrlAltDelete);
            }
        });

        screenshotButton.addActionListener(e -> captureVncScreenshot());

        sftpButton.addActionListener(e -> {
            SshService ssh = getTunnelSshService();
            if (ssh != null && ssh.isConnected()) {
                EventBusManager.post(new MountSftpEvent(ssh));
            }
        });

        reconnectButton.addActionListener(e -> {
            if (onReconnectRequested != null) {
                onReconnectRequested.run();
            } else {
                reconnectAsync();
            }
        });

        rdpRelaunchButton.addActionListener(e -> AppExecutors.virtualIo().execute(() -> {
            ManagedRdpSession session = rdpSession;
            try {
                if (session != null && session.isActive()) {
                    session.relaunchClient();
                } else {
                    reconnectAsync().join();
                }
            } catch (Exception ex) {
                log.warn("Failed to relaunch RDP client: {}", ex.getMessage());
                SwingUtilities.invokeLater(() -> ToastUtils.showToast(this, ex.getMessage(), ToastType.ERROR));
            }
        }));
    }

    private static JButton createToolbarButton(String text, AppIcons icon) {
        JButton btn = new JButton(text, icon.get(AppIcons.SIZE_TINY));
        btn.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        btn.setFocusable(false);
        btn.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
        return btn;
    }

    public void setConnectionStateListener(Consumer<Boolean> connectionStateListener) {
        this.connectionStateListener = connectionStateListener;
    }

    public void setOnReconnectRequested(Runnable onReconnectRequested) {
        this.onReconnectRequested = onReconnectRequested;
    }

    /**
     * 在后台虚拟线程建立远程图形桌面会话（VNC 内嵌连接或自动 SSH 隧道托管原生 RDP 启动）。
     */
    public CompletableFuture<Void> connectAsync() {
        return CompletableFuture.runAsync(() -> {
            if (closed.get()) {
                return;
            }
            updateStatusOnEdt(
                    config.hasJumpHost()
                            ? I18nUtils.getString(I18nKeys.DESKTOP_STATUS_TUNNELING)
                            : I18nUtils.getString(I18nKeys.DESKTOP_STATUS_CONNECTING),
                    false
            );
            if (config.isRdp()) {
                connectRdpInternal();
            } else {
                connectVncInternal();
            }
        }, AppExecutors.virtualIo());
    }

    public CompletableFuture<Void> reconnectAsync() {
        return CompletableFuture.runAsync(() -> {
            closeActiveResourcesOnly();
            connectAsync().join();
        }, AppExecutors.virtualIo());
    }

    private void connectVncInternal() {
        RfbVncClient client = new RfbVncClient(config);
        client.setDirtyRectListener(new RfbVncClient.DirtyRectListener() {
            @Override
            public void onDirtyRect(int x, int y, int width, int height) {
                vncCanvasPanel.scheduleDirtyRepaint(x, y, width, height);
            }

            @Override
            public void onDesktopResized(int newWidth, int newHeight) {
                SwingUtilities.invokeLater(() -> {
                    statusLabel.setText(I18nUtils.getString(
                            I18nKeys.DESKTOP_STATUS_CONNECTED,
                            config.getDisplayName(),
                            newWidth + "x" + newHeight
                    ));
                    vncCanvasPanel.revalidate();
                    vncCanvasPanel.repaint();
                });
            }
        });
        client.setServerClipboardListener(remoteText -> {
            if (!config.isRemoteDesktopClipboardSync() || remoteText == null || remoteText.isEmpty()) {
                return;
            }
            lastSyncedClipboard = remoteText;
            SwingUtilities.invokeLater(() -> {
                try {
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(remoteText), null);
                } catch (Exception ex) {
                    log.debug("Updating local clipboard from VNC skipped: {}", ex.getMessage());
                }
            });
        });
        client.setDisconnectListener(cause -> {
            String reason = cause != null && cause.getMessage() != null ? cause.getMessage() : "EOF";
            updateStatusOnEdt(I18nUtils.getString(I18nKeys.DESKTOP_STATUS_DISCONNECTED, reason), false);
        });

        client.connect();
        if (closed.get()) {
            client.close();
            return;
        }
        this.vncClient = client;
        String resSummary = client.getFramebufferWidth() + "x" + client.getFramebufferHeight();
        updateStatusOnEdt(
                I18nUtils.getString(I18nKeys.DESKTOP_STATUS_CONNECTED, config.getDisplayName(), resSummary),
                true
        );
        SwingUtilities.invokeLater(() -> {
            vncCanvasPanel.revalidate();
            vncCanvasPanel.repaint();
            vncCanvasPanel.requestFocusInWindow();
        });
    }

    private void connectRdpInternal() {
        NativeRdpSessionLauncher launcher = new NativeRdpSessionLauncher();
        ManagedRdpSession session = launcher.launch(config);
        if (closed.get()) {
            session.close();
            return;
        }
        this.rdpSession = session;
        ResolvedEndpoint ep = session.getEndpoint();
        String resLabel = config.getRdpResolution() != null ? config.getRdpResolution() : "Fit";
        SwingUtilities.invokeLater(() -> rdpEndpointLabel.setText(ep.describeSummary()));
        updateStatusOnEdt(
                I18nUtils.getString(I18nKeys.DESKTOP_STATUS_CONNECTED, config.getDisplayName(), resLabel),
                true
        );
    }

    private void updateStatusOnEdt(String text, boolean isConnected) {
        SwingUtilities.invokeLater(() -> {
            statusLabel.setText(text);
            SshService jumpSsh = getTunnelSshService();
            sftpButton.setEnabled(jumpSsh != null && jumpSsh.isConnected());
            if (connectionStateListener != null) {
                connectionStateListener.accept(isConnected);
            }
        });
    }

    private void captureVncScreenshot() {
        RfbVncClient client = vncClient;
        if (client == null || client.getFramebuffer() == null) {
            return;
        }
        AppExecutors.virtualIo().execute(() -> {
            try {
                Path downloadDir = Path.of(System.getProperty("user.home"), "Desktop", "BoviniShellDownload");
                Files.createDirectories(downloadDir);
                String fileName = "vnc-" + LocalDateTime.now().format(SCREENSHOT_TS) + ".png";
                Path outPath = downloadDir.resolve(fileName);
                BufferedImage snapshot;
                ReentrantLock fbLock = client.getFramebufferLock();
                fbLock.lock();
                try {
                    BufferedImage src = client.getFramebuffer();
                    snapshot = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g2 = snapshot.createGraphics();
                    g2.drawImage(src, 0, 0, null);
                    g2.dispose();
                } finally {
                    fbLock.unlock();
                }
                ImageIO.write(snapshot, "PNG", outPath.toFile());
                SwingUtilities.invokeLater(() -> ToastUtils.showToast(
                        this,
                        I18nUtils.getString(I18nKeys.DESKTOP_TOAST_SCREENSHOT, outPath.toString()),
                        ToastType.SUCCESS
                ));
            } catch (Exception ex) {
                log.warn("Failed to capture VNC screenshot: {}", ex.getMessage());
                SwingUtilities.invokeLater(() -> ToastUtils.showToast(this, ex.getMessage(), ToastType.ERROR));
            }
        });
    }

    public boolean isConnected() {
        if (closed.get()) {
            return false;
        }
        if (config.isRdp()) {
            ManagedRdpSession rs = rdpSession;
            return rs != null && rs.isActive();
        }
        RfbVncClient vc = vncClient;
        return vc != null && vc.isConnected();
    }

    public SshService getTunnelSshService() {
        if (config.isRdp()) {
            ManagedRdpSession rs = rdpSession;
            return rs != null ? rs.getEndpoint().getTunnelSshService() : null;
        }
        RfbVncClient vc = vncClient;
        return vc != null && vc.getResolvedEndpoint() != null
                ? vc.getResolvedEndpoint().getTunnelSshService()
                : null;
    }

    public void requestFocusInDesktop() {
        if (config.isVnc() && vncCanvasPanel != null) {
            vncCanvasPanel.requestFocusInWindow();
        }
    }

    @Override
    public void refreshTheme() {
        boolean isDark = ThemeUtils.isDark();
        Color bg = isDark ? new Color(0x11, 0x13, 0x17) : new Color(0xEC, 0xEF, 0xF4);
        Color toolbarBg = isDark ? new Color(0x1E, 0x21, 0x28) : new Color(0xF6, 0xF8, 0xFA);
        Color fg = isDark ? new Color(0xEC, 0xEF, 0xF4) : new Color(0x1E, 0x1F, 0x22);
        Color accent = isDark ? new Color(0x58, 0x9D, 0xF6) : new Color(0x35, 0x74, 0xF0);

        setBackground(bg);
        toolbarPanel.setBackground(toolbarBg);
        toolbarPanel.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createHeaderBorder(),
                new EmptyBorder(2, 10, 2, 10)
        ));
        statusLabel.setForeground(fg);
        fitCheckBox.setForeground(fg);
        viewOnlyCheckBox.setForeground(fg);

        centerCardPanel.setBackground(bg);
        vncCanvasPanel.setBackground(new Color(0x0E, 0x10, 0x14));
        rdpContainerPanel.setBackground(bg);
        rdpTitleLabel.setForeground(fg);
        rdpEndpointLabel.setForeground(accent);
        rdpDescLabel.setForeground(isDark ? new Color(0xA8, 0xB0, 0xBD) : new Color(0x55, 0x5D, 0x6B));
        repaint();
    }

    private void closeActiveResourcesOnly() {
        RfbVncClient vc = this.vncClient;
        this.vncClient = null;
        if (vc != null) {
            vc.close();
        }
        ManagedRdpSession rs = this.rdpSession;
        this.rdpSession = null;
        if (rs != null) {
            rs.close();
        }
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            closeActiveResourcesOnly();
        }
    }

    /**
     * 嵌入式零拷贝 VNC 画布（单张 TYPE_INT_ARGB_PRE 缓冲渲染 + 脏矩形局部重绘 + HiDPI 键鼠逆映射）。
     */
    private final class VncCanvasPanel extends JPanel {
        private int activeMouseButtonMask = 0;

        VncCanvasPanel() {
            setOpaque(true);
            setFocusable(true);
            setFocusTraversalKeysEnabled(false);
            setFocusTraversalKeys(0, Set.of());
            setFocusTraversalKeys(1, Set.of());
            setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
            bindInputListeners();
        }

        private void bindInputListeners() {
            MouseAdapter mouseHandler = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    requestFocusInWindow();
                    if (viewOnly) {
                        return;
                    }
                    activeMouseButtonMask |= toRfbButtonBit(e.getButton());
                    dispatchPointer(e.getX(), e.getY(), activeMouseButtonMask);
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (viewOnly) {
                        return;
                    }
                    activeMouseButtonMask &= ~toRfbButtonBit(e.getButton());
                    dispatchPointer(e.getX(), e.getY(), activeMouseButtonMask);
                }

                @Override
                public void mouseMoved(MouseEvent e) {
                    if (!viewOnly) {
                        dispatchPointer(e.getX(), e.getY(), activeMouseButtonMask);
                    }
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (!viewOnly) {
                        dispatchPointer(e.getX(), e.getY(), activeMouseButtonMask);
                    }
                }

                @Override
                public void mouseWheelMoved(MouseWheelEvent e) {
                    if (viewOnly) {
                        return;
                    }
                    int rotation = e.getWheelRotation();
                    if (rotation == 0) {
                        return;
                    }
                    int wheelBit = rotation < 0 ? (1 << 3) : (1 << 4);
                    int steps = Math.min(5, Math.abs(rotation));
                    for (int i = 0; i < steps; i++) {
                        dispatchPointer(e.getX(), e.getY(), activeMouseButtonMask | wheelBit);
                        dispatchPointer(e.getX(), e.getY(), activeMouseButtonMask);
                    }
                }
            };
            addMouseListener(mouseHandler);
            addMouseMotionListener(mouseHandler);
            addMouseWheelListener(mouseHandler);

            addKeyListener(new KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    if (viewOnly) {
                        return;
                    }
                    int keysym = VncKeysymMapper.toX11Keysym(e);
                    if (keysym > 0) {
                        RfbVncClient client = vncClient;
                        if (client != null && client.isConnected()) {
                            AppExecutors.virtualIo().execute(() -> client.sendKeyEvent(true, keysym));
                        }
                        e.consume();
                    }
                }

                @Override
                public void keyReleased(KeyEvent e) {
                    if (viewOnly) {
                        return;
                    }
                    int keysym = VncKeysymMapper.toX11Keysym(e);
                    if (keysym > 0) {
                        RfbVncClient client = vncClient;
                        if (client != null && client.isConnected()) {
                            AppExecutors.virtualIo().execute(() -> client.sendKeyEvent(false, keysym));
                        }
                        e.consume();
                    }
                }
            });

            addFocusListener(new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent e) {
                    syncLocalClipboardToRemoteIfChanged();
                }
            });
        }

        private void syncLocalClipboardToRemoteIfChanged() {
            if (viewOnly || !config.isRemoteDesktopClipboardSync()) {
                return;
            }
            RfbVncClient client = vncClient;
            if (client == null || !client.isConnected()) {
                return;
            }
            try {
                if (Toolkit.getDefaultToolkit().getSystemClipboard().isDataFlavorAvailable(DataFlavor.stringFlavor)) {
                    Object data = Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
                    if (data instanceof String text && !text.isEmpty() && !text.equals(lastSyncedClipboard)) {
                        lastSyncedClipboard = text;
                        AppExecutors.virtualIo().execute(() -> client.sendClientCutText(text));
                    }
                }
            } catch (Exception ex) {
                log.trace("Local clipboard read skipped: {}", ex.getMessage());
            }
        }

        private int toRfbButtonBit(int awtButton) {
            return switch (awtButton) {
                case MouseEvent.BUTTON1 -> 1;
                case MouseEvent.BUTTON2 -> 2;
                case MouseEvent.BUTTON3 -> 4;
                default -> 0;
            };
        }

        private void dispatchPointer(int canvasX, int canvasY, int mask) {
            RfbVncClient client = vncClient;
            if (client == null || !client.isConnected()) {
                return;
            }
            int fbW = client.getFramebufferWidth();
            int fbH = client.getFramebufferHeight();
            if (fbW <= 0 || fbH <= 0) {
                return;
            }
            Rectangle vp = VncKeysymMapper.computeViewportRect(getWidth(), getHeight(), fbW, fbH, scaleFit);
            Point remotePt = VncKeysymMapper.mapCanvasToRemotePoint(canvasX, canvasY, vp, fbW, fbH);
            AppExecutors.virtualIo().execute(() -> client.sendPointerEvent(mask, remotePt.x, remotePt.y));
        }

        void scheduleDirtyRepaint(int rx, int ry, int rw, int rh) {
            SwingUtilities.invokeLater(() -> {
                RfbVncClient client = vncClient;
                if (client == null) {
                    repaint();
                    return;
                }
                int fbW = client.getFramebufferWidth();
                int fbH = client.getFramebufferHeight();
                if (fbW <= 0 || fbH <= 0) {
                    repaint();
                    return;
                }
                Rectangle vp = VncKeysymMapper.computeViewportRect(getWidth(), getHeight(), fbW, fbH, scaleFit);
                double sx = (double) vp.width / fbW;
                double sy = (double) vp.height / fbH;
                int px = vp.x + (int) Math.floor(rx * sx) - 2;
                int py = vp.y + (int) Math.floor(ry * sy) - 2;
                int pw = (int) Math.ceil(rw * sx) + 4;
                int ph = (int) Math.ceil(rh * sy) + 4;
                repaint(px, py, pw, ph);
            });
        }

        @Override
        public Dimension getPreferredSize() {
            RfbVncClient client = vncClient;
            if (!scaleFit && client != null && client.getFramebufferWidth() > 0 && client.getFramebufferHeight() > 0) {
                return new Dimension(client.getFramebufferWidth(), client.getFramebufferHeight());
            }
            return new Dimension(640, 480);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            RfbVncClient client = vncClient;
            if (client == null || client.getFramebuffer() == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                ReentrantLock fbLock = client.getFramebufferLock();
                fbLock.lock();
                try {
                    BufferedImage fb = client.getFramebuffer();
                    if (fb == null) {
                        return;
                    }
                    int fbW = fb.getWidth();
                    int fbH = fb.getHeight();
                    Rectangle vp = VncKeysymMapper.computeViewportRect(getWidth(), getHeight(), fbW, fbH, scaleFit);
                    g2.setRenderingHint(
                            RenderingHints.KEY_INTERPOLATION,
                            scaleFit
                                    ? RenderingHints.VALUE_INTERPOLATION_BILINEAR
                                    : RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR
                    );
                    g2.drawImage(fb, vp.x, vp.y, vp.width, vp.height, null);
                } finally {
                    fbLock.unlock();
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
