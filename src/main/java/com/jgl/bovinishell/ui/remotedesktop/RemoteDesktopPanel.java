package com.jgl.bovinishell.ui.remotedesktop;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.MountSftpEvent;
import com.jgl.bovinishell.remotedesktop.CompanionSftpConnector;
import com.jgl.bovinishell.remotedesktop.CompanionSftpConnector.CompanionSftpResult;
import com.jgl.bovinishell.remotedesktop.SshTunnelEndpointResolver.ResolvedEndpoint;
import com.jgl.bovinishell.remotedesktop.rdp.NativeRdpSessionLauncher;
import com.jgl.bovinishell.remotedesktop.rdp.NativeRdpSessionLauncher.ManagedRdpSession;
import com.jgl.bovinishell.remotedesktop.vnc.RfbVncClient;
import com.jgl.bovinishell.remotedesktop.vnc.VncKeysymMapper;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ssh.SftpServiceImpl;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.ThemeRefreshable;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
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
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Desktop;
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
import java.awt.datatransfer.Transferable;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Supplier;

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

    private volatile SessionConfig config;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    private volatile RfbVncClient vncClient;
    private volatile ManagedRdpSession rdpSession;
    private volatile SshService companionSshService;
    private volatile SessionConfig companionSshConfig;
    private volatile String companionSftpFailureReason;
    private volatile boolean rdpInErrorState;
    private volatile boolean scaleFit;
    private volatile boolean viewOnly;
    private volatile String lastSyncedClipboard = "";

    private Consumer<Boolean> connectionStateListener;
    private Runnable onReconnectRequested;
    private Consumer<SshService> companionSftpReadyListener;
    private Supplier<String> remoteUploadDirSupplier;
    private Consumer<SshService> onRemoteUploadCompleted;
    private CompanionSftpConnector companionSftpConnector = new CompanionSftpConnector();

    // 顶部控制条组件
    private JPanel toolbarPanel;
    private JLabel statusLabel;
    private JCheckBox fitCheckBox;
    private JCheckBox viewOnlyCheckBox;
    private JButton cadButton;
    private JButton typeClipboardButton;
    private JButton refreshScreenButton;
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
    private JTextArea rdpDescArea;
    private JTextArea rdpDropHintArea;
    private JButton rdpRelaunchButton;
    private JButton rdpOpenSharedDriveButton;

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

        typeClipboardButton = createToolbarButton(I18nUtils.getString(I18nKeys.DESKTOP_TOOLBAR_TYPE_CLIPBOARD), AppIcons.EDIT);
        typeClipboardButton.setVisible(config.isVnc());

        refreshScreenButton = createToolbarButton(I18nUtils.getString(I18nKeys.DESKTOP_TOOLBAR_REFRESH), AppIcons.REFRESH);
        refreshScreenButton.setVisible(config.isVnc());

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
        vncScrollPane.setFocusable(false);
        vncScrollPane.getViewport().setFocusable(false);
        ScrollBarUtils.applyIdeaScrollBar(vncScrollPane);

        rdpContainerPanel = new JPanel(new GridBagLayout());
        rdpContainerPanel.setOpaque(true);

        rdpStatusCard = new RoundedCardPanel();
        rdpStatusCard.setArc(14);
        rdpStatusCard.setLayout(new BoxLayout(rdpStatusCard, BoxLayout.Y_AXIS));
        rdpStatusCard.setBorder(new EmptyBorder(24, 28, 24, 28));

        rdpTitleLabel = new JLabel(
                I18nUtils.getString(I18nKeys.DESKTOP_RDP_EXTERNAL_TITLE),
                AppIcons.COMPUTER.get(AppIcons.SIZE_MEDIUM),
                SwingConstants.LEFT
        );
        rdpTitleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 15f));
        rdpTitleLabel.setAlignmentX(LEFT_ALIGNMENT);

        String initialEndpoint = formatInitialEndpoint();
        String initialTunnelStatus = config.hasJumpHost()
                ? I18nUtils.getString(I18nKeys.DESKTOP_STATUS_TUNNELING)
                : I18nUtils.getString(I18nKeys.DESKTOP_RDP_TUNNEL_DIRECT);

        rdpEndpointLabel = new JLabel(initialEndpoint);
        rdpEndpointLabel.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        rdpEndpointLabel.setAlignmentX(LEFT_ALIGNMENT);

        rdpDescArea = new WrappingDescArea(480);
        rdpDescArea.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        rdpDescArea.setAlignmentX(LEFT_ALIGNMENT);
        rdpDescArea.setText(formatRdpDescription(initialEndpoint, initialTunnelStatus));

        rdpDropHintArea = new WrappingDescArea(480);
        rdpDropHintArea.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        rdpDropHintArea.setAlignmentX(LEFT_ALIGNMENT);
        rdpDropHintArea.setText(I18nUtils.getString(I18nKeys.DESKTOP_RDP_DROP_HINT));

        rdpRelaunchButton = new JButton(
                I18nUtils.getString(I18nKeys.DESKTOP_RDP_BTN_RELAUNCH),
                AppIcons.PLAY.get(AppIcons.SIZE_SMALL)
        );
        rdpRelaunchButton.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        rdpRelaunchButton.setFocusable(false);

        rdpOpenSharedDriveButton = new JButton(
                I18nUtils.getString(I18nKeys.DESKTOP_RDP_SHARED_BTN),
                AppIcons.FOLDER.get(AppIcons.SIZE_SMALL)
        );
        rdpOpenSharedDriveButton.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        rdpOpenSharedDriveButton.setFocusable(false);
        rdpOpenSharedDriveButton.setVisible(config.isRdpSharedDriveEnabled());
    }

    private void initLayout() {
        JPanel actionsPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actionsPanel.setOpaque(false);
        actionsPanel.add(fitCheckBox);
        actionsPanel.add(viewOnlyCheckBox);
        actionsPanel.add(typeClipboardButton);
        actionsPanel.add(refreshScreenButton);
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
        rdpStatusCard.add(rdpDescArea);
        rdpStatusCard.add(Box.createVerticalStrut(8));
        rdpStatusCard.add(rdpDropHintArea);
        rdpStatusCard.add(Box.createVerticalStrut(16));
        JPanel rdpActionRow = new JPanel();
        rdpActionRow.setLayout(new BoxLayout(rdpActionRow, BoxLayout.X_AXIS));
        rdpActionRow.setOpaque(false);
        rdpActionRow.setAlignmentX(LEFT_ALIGNMENT);
        rdpActionRow.add(rdpRelaunchButton);
        rdpActionRow.add(Box.createHorizontalStrut(8));
        rdpActionRow.add(rdpOpenSharedDriveButton);
        rdpStatusCard.add(rdpActionRow);
        rdpContainerPanel.add(rdpStatusCard);

        centerCardPanel.add(vncScrollPane, CARD_VNC);
        centerCardPanel.add(rdpContainerPanel, CARD_RDP);
        centerCardLayout.show(centerCardPanel, config.isRdp() ? CARD_RDP : CARD_VNC);

        add(toolbarPanel, BorderLayout.NORTH);
        add(centerCardPanel, BorderLayout.CENTER);
        installFileDropTransferHandlers();
    }

    private void initEvents() {
        fitCheckBox.addActionListener(e -> {
            scaleFit = fitCheckBox.isSelected();
            vncCanvasPanel.revalidate();
            vncCanvasPanel.repaint();
        });

        viewOnlyCheckBox.addActionListener(e -> viewOnly = viewOnlyCheckBox.isSelected());

        typeClipboardButton.addActionListener(e -> {
            vncCanvasPanel.requestFocusInWindow();
            typeClipboardToRemote();
        });

        refreshScreenButton.addActionListener(e -> {
            vncCanvasPanel.requestFocusInWindow();
            RfbVncClient client = vncClient;
            if (client != null && client.isConnected()) {
                client.enqueueFullRefresh();
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.DESKTOP_TOAST_REFRESHED), ToastType.INFO);
            }
        });

        cadButton.addActionListener(e -> {
            vncCanvasPanel.requestFocusInWindow();
            RfbVncClient client = vncClient;
            if (client != null && client.isConnected() && !viewOnly) {
                client.enqueueCtrlAltDelete();
            }
        });

        screenshotButton.addActionListener(e -> captureVncScreenshot());

        sftpButton.addActionListener(e -> handleMountSftpClicked());

        rdpOpenSharedDriveButton.addActionListener(e -> openSharedDriveFolder());

        reconnectButton.addActionListener(e -> {
            if (onReconnectRequested != null) {
                onReconnectRequested.run();
            } else {
                reconnectAsync();
            }
        });

        rdpRelaunchButton.addActionListener(e -> AppExecutors.virtualIo().execute(() -> {
            boolean configChanged = refreshConfigFromRepository();
            ManagedRdpSession session = rdpSession;
            try {
                if (!configChanged && !rdpInErrorState && session != null && session.isActive()) {
                    session.relaunchClient();
                    String resLabel = config.getRdpResolution() != null ? config.getRdpResolution() : "Fit";
                    updateStatusOnEdt(
                            I18nUtils.getString(I18nKeys.DESKTOP_STATUS_CONNECTED, config.getDisplayName(), resLabel),
                            true
                    );
                } else {
                    reconnectAsync().join();
                }
            } catch (Exception ex) {
                log.warn("Failed to relaunch RDP client: {}", ex.getMessage());
                String errMsg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
                showRdpErrorOnEdt(errMsg);
                SwingUtilities.invokeLater(() -> ToastUtils.showToast(this, errMsg, ToastType.ERROR));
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

    public void setCompanionSftpReadyListener(Consumer<SshService> companionSftpReadyListener) {
        this.companionSftpReadyListener = companionSftpReadyListener;
    }

    public void setRemoteUploadDirSupplier(Supplier<String> remoteUploadDirSupplier) {
        this.remoteUploadDirSupplier = remoteUploadDirSupplier;
    }

    public void setOnRemoteUploadCompleted(Consumer<SshService> onRemoteUploadCompleted) {
        this.onRemoteUploadCompleted = onRemoteUploadCompleted;
    }

    public void setCompanionSftpConnector(CompanionSftpConnector connector) {
        if (connector != null) {
            this.companionSftpConnector = connector;
        }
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
            refreshConfigFromRepository();
            closeActiveResourcesOnly();
            connectAsync().join();
        }, AppExecutors.virtualIo());
    }

    /**
     * 重连或重新唤起前同步 SessionRepository 中用户刚保存的最新凭据/端口/分辨率配置，
     * 避免修改密码后点「重新唤醒原生 RDP 窗口」仍沿用旧凭据导致再次认证失败。
     */
    private boolean refreshConfigFromRepository() {
        SessionConfig current = this.config;
        if (current == null || current.getId() == null || current.getId().isBlank()) {
            return false;
        }
        try {
            SessionRepository repo = AppContext.getService(SessionRepository.class);
            if (repo == null) {
                return false;
            }
            for (SessionConfig saved : repo.findAll()) {
                if (saved != null && current.getId().equals(saved.getId())) {
                    SessionConfig latest = saved.copy();
                    boolean changed = !Objects.equals(current.getHost(), latest.getHost())
                            || current.getEffectivePort() != latest.getEffectivePort()
                            || !Objects.equals(current.getUsername(), latest.getUsername())
                            || !Objects.equals(current.getPassword(), latest.getPassword())
                            || !Objects.equals(current.getRdpDomain(), latest.getRdpDomain())
                            || !Objects.equals(current.getRdpResolution(), latest.getRdpResolution());
                    this.config = latest;
                    return changed;
                }
            }
        } catch (Throwable t) {
            log.debug("Refreshing latest session config skipped: {}", t.getMessage());
        }
        return false;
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
        connectCompanionSftpAsync();
    }

    private void connectRdpInternal() {
        NativeRdpSessionLauncher launcher = new NativeRdpSessionLauncher();
        ManagedRdpSession session = launcher.launch(config);
        if (closed.get()) {
            session.close();
            return;
        }
        this.rdpSession = session;
        this.rdpInErrorState = false;
        session.setOnProcessExitListener((exitCode, detail) -> {
            if (closed.get()) {
                return;
            }
            updateStatusOnEdt(I18nUtils.getString(I18nKeys.DESKTOP_STATUS_DISCONNECTED), false);
            if (!NativeRdpSessionLauncher.isNormalUserDisconnect(exitCode, detail)) {
                String friendlyMsg = NativeRdpSessionLauncher.formatProcessExitMessage(exitCode, detail);
                showRdpErrorOnEdt(friendlyMsg);
                SwingUtilities.invokeLater(() -> ToastUtils.showToast(this, friendlyMsg, ToastType.ERROR));
            }
        });
        ResolvedEndpoint ep = session.getEndpoint();
        String resLabel = config.getRdpResolution() != null ? config.getRdpResolution() : "Fit";
        String endpointSummary = ep.describeSummary();
        String tunnelStatus = ep.isTunneled()
                ? I18nUtils.getString(I18nKeys.DESKTOP_RDP_TUNNEL_ACTIVE,
                ep.getJumpDisplayName() != null ? ep.getJumpDisplayName() : "SSH")
                : I18nUtils.getString(I18nKeys.DESKTOP_RDP_TUNNEL_DIRECT);
        SwingUtilities.invokeLater(() -> {
            rdpTitleLabel.setText(I18nUtils.getString(I18nKeys.DESKTOP_RDP_EXTERNAL_TITLE));
            rdpTitleLabel.setForeground(ThemeUtils.isDark() ? new Color(0xEC, 0xEF, 0xF4) : new Color(0x1E, 0x1F, 0x22));
            rdpEndpointLabel.setText(endpointSummary);
            rdpDescArea.setText(formatRdpDescription(endpointSummary, tunnelStatus));
            rdpOpenSharedDriveButton.setVisible(config.isRdpSharedDriveEnabled());
            rdpStatusCard.revalidate();
            rdpStatusCard.repaint();
        });
        updateStatusOnEdt(
                I18nUtils.getString(I18nKeys.DESKTOP_STATUS_CONNECTED, config.getDisplayName(), resLabel),
                true
        );
        connectCompanionSftpAsync();
    }

    /**
     * 在后台虚拟线程异步建立指向目标 RDP/VNC 主机的伴生 SFTP 通道（绝不阻塞桌面建连，也不阻塞 Swing EDT）。
     */
    private void connectCompanionSftpAsync() {
        AppExecutors.virtualIo().execute(() -> {
            if (closed.get()) {
                return;
            }
            SessionConfig snapshot = this.config;
            CompanionSftpResult result = companionSftpConnector.connect(snapshot);
            if (closed.get()) {
                if (result.sshService() != null) {
                    result.sshService().disconnect();
                }
                return;
            }
            this.companionSshConfig = result.effectiveSshConfig();
            if (result.connected() && result.sshService() != null) {
                SshService old = this.companionSshService;
                this.companionSshService = result.sshService();
                this.companionSftpFailureReason = null;
                if (old != null && old != result.sshService()) {
                    old.disconnect();
                }
                SwingUtilities.invokeLater(() -> sftpButton.setEnabled(true));
                Consumer<SshService> listener = this.companionSftpReadyListener;
                if (listener != null) {
                    listener.accept(result.sshService());
                }
            } else {
                this.companionSftpFailureReason = result.failureReason();
                SwingUtilities.invokeLater(() -> sftpButton.setEnabled(isConnected()));
            }
        });
    }

    private void handleMountSftpClicked() {
        SshService ssh = getEffectiveSshService();
        if (ssh != null && ssh.isConnected()) {
            Consumer<SshService> listener = this.companionSftpReadyListener;
            if (listener != null) {
                listener.accept(ssh);
            }
            EventBusManager.post(new MountSftpEvent(ssh));
            return;
        }
        // 未就绪时先后台重探一次；若仍不可达则给出清晰引导（Windows OpenSSH 开启命令 / VNC 伴生 SSH 绑定提示）
        ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.DESKTOP_SFTP_COMPANION_CONNECTING), ToastType.INFO);
        AppExecutors.virtualIo().execute(() -> {
            CompanionSftpResult result = companionSftpConnector.connect(this.config);
            if (closed.get()) {
                if (result.sshService() != null) {
                    result.sshService().disconnect();
                }
                return;
            }
            this.companionSshConfig = result.effectiveSshConfig();
            if (result.connected() && result.sshService() != null) {
                SshService old = this.companionSshService;
                this.companionSshService = result.sshService();
                this.companionSftpFailureReason = null;
                if (old != null && old != result.sshService()) {
                    old.disconnect();
                }
                Consumer<SshService> listener = this.companionSftpReadyListener;
                if (listener != null) {
                    listener.accept(result.sshService());
                }
                EventBusManager.post(new MountSftpEvent(result.sshService()));
                String host = result.effectiveSshConfig() != null ? result.effectiveSshConfig().getHost() : config.getHost();
                int port = result.effectiveSshConfig() != null ? result.effectiveSshConfig().getPort() : config.getCompanionSshPort();
                SwingUtilities.invokeLater(() -> ToastUtils.showToast(
                        this,
                        I18nUtils.getString(I18nKeys.DESKTOP_SFTP_COMPANION_READY, host, port),
                        ToastType.SUCCESS
                ));
            } else {
                this.companionSftpFailureReason = result.failureReason();
                String host = result.effectiveSshConfig() != null ? result.effectiveSshConfig().getHost() : config.getHost();
                int port = result.effectiveSshConfig() != null ? result.effectiveSshConfig().getPort() : config.getCompanionSshPort();
                String reason = result.failureReason() != null ? result.failureReason() : "Connection refused";
                SwingUtilities.invokeLater(() -> {
                    String msg = I18nUtils.getString(I18nKeys.DESKTOP_SFTP_WINDOWS_HINT_BODY, host, port, reason);
                    JOptionPane.showMessageDialog(
                            SwingUtilities.getWindowAncestor(this),
                            msg,
                            I18nUtils.getString(I18nKeys.DESKTOP_SFTP_WINDOWS_HINT_TITLE),
                            JOptionPane.INFORMATION_MESSAGE
                    );
                });
            }
        });
    }

    private void openSharedDriveFolder() {
        AppExecutors.virtualIo().execute(() -> {
            Path dir = NativeRdpSessionLauncher.resolveRdpSharedDriveDir(this.config, true);
            if (dir == null) {
                return;
            }
            try {
                if (Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().open(dir.toFile());
                }
            } catch (Exception ex) {
                log.warn("Failed to open RDP shared drive folder {}: {}", dir, ex.getMessage());
                SwingUtilities.invokeLater(() -> ToastUtils.showToast(this, dir.toString(), ToastType.INFO));
            }
        });
    }

    /**
     * 为 RDP 托管卡片与 VNC 图形画布统一安装文件/文件夹/压缩包拖拽上传处理器。
     */
    private void installFileDropTransferHandlers() {
        TransferHandler dropHandler = new RemoteDesktopDropHandler();
        setTransferHandler(dropHandler);
        centerCardPanel.setTransferHandler(dropHandler);
        vncCanvasPanel.setTransferHandler(dropHandler);
        vncScrollPane.setTransferHandler(dropHandler);
        vncScrollPane.getViewport().setTransferHandler(dropHandler);
        rdpContainerPanel.setTransferHandler(dropHandler);
        rdpStatusCard.setTransferHandler(dropHandler);
        rdpDescArea.setTransferHandler(dropHandler);
        rdpDropHintArea.setTransferHandler(dropHandler);
    }

    /**
     * 处理拖拽入远程桌面面板的本地文件、文件夹与压缩包（优先经由伴生 SFTP 异步上传；RDP 无 SSH 时自动降级同步至共享盘）。
     */
    public boolean handleDroppedFiles(List<File> files) {
        if (files == null || files.isEmpty() || closed.get()) {
            return false;
        }
        List<File> nonNullFiles = files.stream().filter(Objects::nonNull).toList();
        if (nonNullFiles.isEmpty()) {
            return false;
        }
        Supplier<String> dirSupplier = this.remoteUploadDirSupplier;
        String preferredRemoteDir = dirSupplier != null ? dirSupplier.get() : null;
        AppExecutors.virtualIo().execute(() -> {
            List<File> validFiles = nonNullFiles.stream().filter(File::exists).toList();
            if (validFiles.isEmpty()) {
                return;
            }
            SshService ssh = getEffectiveSshService();
            if (ssh != null && ssh.isConnected()) {
                uploadDroppedViaSftp(ssh, validFiles, preferredRemoteDir);
                return;
            }
            if (config.isRdp() && config.isRdpSharedDriveEnabled()) {
                copyDroppedToRdpSharedDrive(validFiles);
                return;
            }
            SwingUtilities.invokeLater(() -> ToastUtils.showToast(
                    this,
                    I18nUtils.getString(I18nKeys.DESKTOP_SFTP_DROP_NO_CHANNEL),
                    ToastType.WARNING
            ));
        });
        return true;
    }

    private void uploadDroppedViaSftp(SshService ssh, List<File> files, String preferredRemoteDir) {
        SftpServiceImpl sftpService = new SftpServiceImpl(ssh);
        try {
            String targetDir = preferredRemoteDir;
            if (targetDir == null || targetDir.isBlank()) {
                targetDir = SftpBrowserWidget.normalizeRemotePath(sftpService.canonicalPath(".").join());
            } else {
                targetDir = SftpBrowserWidget.normalizeRemotePath(targetDir);
            }
            String finalTargetDir = targetDir;
            SwingUtilities.invokeLater(() -> ToastUtils.showToast(
                    this,
                    I18nUtils.getString(I18nKeys.DESKTOP_SFTP_DROP_UPLOADING, files.size(), finalTargetDir),
                    ToastType.INFO
            ));
            sftpService.uploadFiles(files, finalTargetDir).join();
            Consumer<SshService> completedCb = this.onRemoteUploadCompleted;
            if (completedCb != null) {
                completedCb.accept(ssh);
            }
            SwingUtilities.invokeLater(() -> ToastUtils.showToast(
                    this,
                    I18nUtils.getString(I18nKeys.DESKTOP_SFTP_DROP_DONE, files.size(), finalTargetDir),
                    ToastType.SUCCESS
            ));
        } catch (Exception ex) {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            String msg = cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
            log.warn("Remote desktop SFTP drag-and-drop upload failed: {}", msg);
            SwingUtilities.invokeLater(() -> ToastUtils.showToast(
                    this,
                    I18nUtils.getString(I18nKeys.DESKTOP_SFTP_DROP_FAILED, msg),
                    ToastType.ERROR
            ));
        }
    }

    private void copyDroppedToRdpSharedDrive(List<File> files) {
        Path sharedDir = NativeRdpSessionLauncher.resolveRdpSharedDriveDir(this.config, true);
        if (sharedDir == null) {
            SwingUtilities.invokeLater(() -> ToastUtils.showToast(
                    this,
                    I18nUtils.getString(I18nKeys.DESKTOP_SFTP_DROP_NO_CHANNEL),
                    ToastType.WARNING
            ));
            return;
        }
        try {
            int copied = NativeRdpSessionLauncher.copyItemsToSharedDrive(files, sharedDir);
            SwingUtilities.invokeLater(() -> ToastUtils.showToast(
                    this,
                    I18nUtils.getString(I18nKeys.DESKTOP_RDP_SHARED_COPIED, copied, sharedDir.toString()),
                    ToastType.SUCCESS
            ));
        } catch (Exception ex) {
            String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            log.warn("Copying dropped items to RDP shared drive failed: {}", msg);
            SwingUtilities.invokeLater(() -> ToastUtils.showToast(
                    this,
                    I18nUtils.getString(I18nKeys.DESKTOP_RDP_SHARED_COPY_FAILED, msg),
                    ToastType.ERROR
            ));
        }
    }

    private final class RemoteDesktopDropHandler extends TransferHandler {
        @Override
        public boolean canImport(TransferSupport support) {
            if (!support.isDrop()) {
                return false;
            }
            return support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
                    || support.isDataFlavorSupported(DataFlavor.stringFlavor);
        }

        @Override
        public boolean importData(TransferSupport support) {
            if (!canImport(support)) {
                return false;
            }
            List<File> dropped = extractDroppedFiles(support.getTransferable());
            return handleDroppedFiles(dropped);
        }
    }

    public static List<File> extractDroppedFiles(Transferable transferable) {
        if (transferable == null) {
            return List.of();
        }
        try {
            if (transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                Object data = transferable.getTransferData(DataFlavor.javaFileListFlavor);
                if (data instanceof List<?> rawList) {
                    return rawList.stream()
                            .filter(File.class::isInstance)
                            .map(File.class::cast)
                            .toList();
                }
            }
            if (transferable.isDataFlavorSupported(DataFlavor.stringFlavor)) {
                Object strObj = transferable.getTransferData(DataFlavor.stringFlavor);
                if (strObj instanceof String text) {
                    List<File> parsed = new ArrayList<>();
                    for (String line : text.split("\\r?\\n")) {
                        String trimmed = line.trim();
                        if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                            continue;
                        }
                        if (trimmed.startsWith("file:")) {
                            try {
                                parsed.add(new File(new URI(trimmed)));
                            } catch (Exception ignoredUri) {
                                log.debug("Skipping malformed file URI in drop payload: {}", trimmed);
                            }
                        } else {
                            File candidate = new File(trimmed);
                            if (candidate.exists()) {
                                parsed.add(candidate);
                            }
                        }
                    }
                    return parsed;
                }
            }
        } catch (Exception ex) {
            log.debug("Extracting dropped files failed: {}", ex.getMessage());
        }
        return List.of();
    }

    private void showRdpErrorOnEdt(String friendlyMsg) {
        this.rdpInErrorState = true;
        SwingUtilities.invokeLater(() -> {
            rdpTitleLabel.setText(I18nUtils.getString(I18nKeys.DESKTOP_RDP_ERROR_TITLE));
            rdpTitleLabel.setForeground(ThemeUtils.getDangerColor());
            rdpDescArea.setText(friendlyMsg);
            rdpStatusCard.revalidate();
            rdpStatusCard.repaint();
        });
    }

    private String formatInitialEndpoint() {
        String host = config.getHost() != null ? config.getHost().trim() : "";
        if (host.isEmpty()) {
            return "-";
        }
        return host + ":" + config.getEffectivePort();
    }

    private static String formatRdpDescription(String endpointText, String tunnelStatusText) {
        return I18nUtils.getString(
                I18nKeys.DESKTOP_RDP_EXTERNAL_DESC,
                endpointText != null ? endpointText : "-",
                tunnelStatusText != null ? tunnelStatusText : "-"
        );
    }

    public String getRdpDescriptionText() {
        return rdpDescArea != null ? rdpDescArea.getText() : "";
    }

    private void updateStatusOnEdt(String text, boolean isConnected) {
        SwingUtilities.invokeLater(() -> {
            statusLabel.setText(text);
            sftpButton.setEnabled(isConnected || getEffectiveSshService() != null);
            if (connectionStateListener != null) {
                connectionStateListener.accept(isConnected);
            }
        });
    }

    private void typeClipboardToRemote() {
        if (viewOnly) {
            return;
        }
        RfbVncClient client = vncClient;
        if (client == null || !client.isConnected()) {
            return;
        }
        try {
            if (!Toolkit.getDefaultToolkit().getSystemClipboard().isDataFlavorAvailable(DataFlavor.stringFlavor)) {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.DESKTOP_TOAST_CLIPBOARD_EMPTY), ToastType.WARNING);
                return;
            }
            Object data = Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
            if (!(data instanceof String text) || text.isEmpty()) {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.DESKTOP_TOAST_CLIPBOARD_EMPTY), ToastType.WARNING);
                return;
            }
            lastSyncedClipboard = text;
            client.enqueueClientCutText(text);
            client.enqueueTypeText(text);
        } catch (Exception ex) {
            log.debug("Failed to read local clipboard for VNC typing: {}", ex.getMessage());
        }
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

    /**
     * 获取当前远程桌面会话可用的远程 SFTP SSH 通道：优先返回目标主机伴生 {@link SshService}，未就绪时回退跳板隧道 SSH。
     */
    public SshService getEffectiveSshService() {
        SshService companion = this.companionSshService;
        if (companion != null && companion.isConnected()) {
            return companion;
        }
        return getTunnelSshService();
    }

    public SshService getCompanionSshService() {
        return companionSshService;
    }

    public String getCompanionSftpFailureReason() {
        return companionSftpFailureReason;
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
        rdpTitleLabel.setForeground(rdpInErrorState ? ThemeUtils.getDangerColor() : fg);
        rdpEndpointLabel.setForeground(accent);
        Color mutedDesc = isDark ? new Color(0xA8, 0xB0, 0xBD) : new Color(0x55, 0x5D, 0x6B);
        rdpDescArea.setForeground(mutedDesc);
        if (rdpDropHintArea != null) {
            rdpDropHintArea.setForeground(mutedDesc);
        }
        repaint();
    }

    private void closeActiveResourcesOnly() {
        SshService companion = this.companionSshService;
        this.companionSshService = null;
        RfbVncClient vc = this.vncClient;
        this.vncClient = null;
        ManagedRdpSession rs = this.rdpSession;
        this.rdpSession = null;
        Runnable teardown = () -> {
            if (companion != null) {
                companion.disconnect();
            }
            if (vc != null) {
                vc.close();
            }
            if (rs != null) {
                rs.close();
            }
        };
        if (SwingUtilities.isEventDispatchThread()) {
            AppExecutors.virtualIo().execute(teardown);
        } else {
            teardown.run();
        }
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            closeActiveResourcesOnly();
        }
    }

    /**
     * 固定换行宽度、自适应高度的只读多行说明文本组件，彻底消除中文长句在 BoxLayout 中的水平截断。
     */
    private static final class WrappingDescArea extends JTextArea {
        private final int targetWidth;

        WrappingDescArea(int targetWidth) {
            this.targetWidth = targetWidth;
            setEditable(false);
            setFocusable(false);
            setOpaque(false);
            setLineWrap(true);
            setWrapStyleWord(true);
            setBorder(BorderFactory.createEmptyBorder());
        }

        @Override
        public Dimension getPreferredSize() {
            setSize(new Dimension(targetWidth, Short.MAX_VALUE));
            Dimension pref = super.getPreferredSize();
            return new Dimension(targetWidth, pref.height);
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }
    }

    /**
     * 嵌入式零拷贝 VNC 画布（单张 TYPE_INT_ARGB_PRE 缓冲渲染 + 脏矩形局部重绘 + 严格 FIFO 键鼠事件转发）。
     */
    private final class VncCanvasPanel extends JPanel implements Scrollable {
        private final Map<Integer, Integer> pressedKeysymsByCode = new HashMap<>();
        private final Map<Character, Integer> suppressedTypedChars = new HashMap<>();
        private boolean pointerButtonPressedInsideViewport;

        VncCanvasPanel() {
            setOpaque(true);
            setFocusable(true);
            // 禁用本地中文 IME 预编辑拦截，确保密码框与终端按键原始直通远端 X11
            enableInputMethods(false);
            setFocusTraversalKeysEnabled(false);
            setFocusTraversalKeys(0, Set.of());
            setFocusTraversalKeys(1, Set.of());
            setCursor(Cursor.getPredefinedCursor(Cursor.DEFAULT_CURSOR));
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
                    // 点击四周黑边留白区时仅获取焦点，不向远端屏幕边缘 (x, 0) 发送误点（避免误触 GNOME 顶栏/热角）
                    if (!isInsideRemoteViewport(e.getX(), e.getY())) {
                        pointerButtonPressedInsideViewport = false;
                        return;
                    }
                    pointerButtonPressedInsideViewport = true;
                    int mask = toRfbButtonMask(e) | toRfbButtonBit(e.getButton());
                    dispatchPointer(e.getX(), e.getY(), mask, false);
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (viewOnly) {
                        return;
                    }
                    int mask = toRfbButtonMask(e) & ~toRfbButtonBit(e.getButton());
                    if (!pointerButtonPressedInsideViewport && mask == 0) {
                        return;
                    }
                    pointerButtonPressedInsideViewport = (mask != 0);
                    dispatchPointer(e.getX(), e.getY(), mask, false);
                }

                @Override
                public void mouseMoved(MouseEvent e) {
                    if (!viewOnly && isInsideRemoteViewport(e.getX(), e.getY())) {
                        int mask = toRfbButtonMask(e);
                        dispatchPointer(e.getX(), e.getY(), mask, mask == 0);
                    }
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (!viewOnly && pointerButtonPressedInsideViewport) {
                        dispatchPointer(e.getX(), e.getY(), toRfbButtonMask(e), false);
                    }
                }

                @Override
                public void mouseWheelMoved(MouseWheelEvent e) {
                    if (viewOnly || !isInsideRemoteViewport(e.getX(), e.getY())) {
                        return;
                    }
                    int rotation = e.getWheelRotation();
                    if (rotation == 0) {
                        return;
                    }
                    int baseMask = toRfbButtonMask(e);
                    int wheelBit = rotation < 0 ? (1 << 3) : (1 << 4);
                    int steps = Math.min(5, Math.abs(rotation));
                    for (int i = 0; i < steps; i++) {
                        dispatchPointer(e.getX(), e.getY(), baseMask | wheelBit, false);
                        dispatchPointer(e.getX(), e.getY(), baseMask, false);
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
                    RfbVncClient client = vncClient;
                    // macOS Cmd+V 转为逐字键入本地剪贴板文本，避免向 Linux 发送无效的 Meta+v 触发 Super/锁屏异常
                    if (MacWindowUtils.isMac() && e.isMetaDown() && !e.isControlDown() && !e.isAltDown()
                            && e.getKeyCode() == KeyEvent.VK_V) {
                        if (client != null && client.isConnected()) {
                            Integer metaKs = pressedKeysymsByCode.remove(KeyEvent.VK_META);
                            if (metaKs != null && metaKs > 0) {
                                client.enqueueKeyEvent(false, metaKs);
                            }
                            recordSuppressedTypedChar(e.getKeyChar());
                            typeClipboardToRemote();
                        }
                        e.consume();
                        return;
                    }
                    int keysym = VncKeysymMapper.toX11Keysym(e);
                    if (keysym > 0) {
                        if (client != null && client.isConnected()) {
                            pressedKeysymsByCode.put(e.getKeyCode(), keysym);
                            recordSuppressedTypedChar(e.getKeyChar());
                            client.enqueueKeyEvent(true, keysym);
                        }
                        e.consume();
                    }
                }

                @Override
                public void keyTyped(KeyEvent e) {
                    if (viewOnly) {
                        return;
                    }
                    char ch = e.getKeyChar();
                    if (consumeSuppressedTypedChar(ch)) {
                        e.consume();
                        return;
                    }
                    if (e.isControlDown() || e.isAltDown() || e.isMetaDown()) {
                        e.consume();
                        return;
                    }
                    int keysym = VncKeysymMapper.toKeysymForChar(ch);
                    if (keysym > 0 && ch >= 0x20) {
                        RfbVncClient client = vncClient;
                        if (client != null && client.isConnected()) {
                            client.enqueueKeyEvent(true, keysym);
                            client.enqueueKeyEvent(false, keysym);
                        }
                    }
                    e.consume();
                }

                @Override
                public void keyReleased(KeyEvent e) {
                    if (viewOnly) {
                        return;
                    }
                    Integer recorded = pressedKeysymsByCode.remove(e.getKeyCode());
                    int keysym = recorded != null ? recorded : VncKeysymMapper.toX11Keysym(e);
                    if (keysym > 0) {
                        RfbVncClient client = vncClient;
                        if (client != null && client.isConnected()) {
                            client.enqueueKeyEvent(false, keysym);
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

                @Override
                public void focusLost(FocusEvent e) {
                    // 失焦时自动释放所有未抬起的修饰键/普通键，防止远端卡键
                    RfbVncClient client = vncClient;
                    if (client != null && client.isConnected() && !pressedKeysymsByCode.isEmpty()) {
                        for (Integer ks : pressedKeysymsByCode.values()) {
                            if (ks != null && ks > 0) {
                                client.enqueueKeyEvent(false, ks);
                            }
                        }
                    }
                    pressedKeysymsByCode.clear();
                    suppressedTypedChars.clear();
                    pointerButtonPressedInsideViewport = false;
                }
            });
        }

        private void recordSuppressedTypedChar(char ch) {
            if (ch >= 0x20 && ch != KeyEvent.CHAR_UNDEFINED) {
                suppressedTypedChars.merge(ch, 1, Integer::sum);
            }
        }

        private boolean consumeSuppressedTypedChar(char ch) {
            Integer count = suppressedTypedChars.get(ch);
            if (count == null || count <= 0) {
                return false;
            }
            if (count == 1) {
                suppressedTypedChars.remove(ch);
            } else {
                suppressedTypedChars.put(ch, count - 1);
            }
            return true;
        }

        private boolean isInsideRemoteViewport(int canvasX, int canvasY) {
            RfbVncClient client = vncClient;
            if (client == null || !client.isConnected()) {
                return false;
            }
            int fbW = client.getFramebufferWidth();
            int fbH = client.getFramebufferHeight();
            if (fbW <= 0 || fbH <= 0) {
                return false;
            }
            Rectangle vp = VncKeysymMapper.computeViewportRect(getWidth(), getHeight(), fbW, fbH, scaleFit);
            return vp.contains(canvasX, canvasY);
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
                        client.enqueueClientCutText(text);
                    }
                }
            } catch (Exception ex) {
                log.trace("Local clipboard read skipped: {}", ex.getMessage());
            }
        }

        private int toRfbButtonMask(MouseEvent e) {
            int mods = e.getModifiersEx();
            int mask = 0;
            if ((mods & InputEvent.BUTTON1_DOWN_MASK) != 0) {
                mask |= 1;
            }
            if ((mods & InputEvent.BUTTON2_DOWN_MASK) != 0) {
                mask |= 2;
            }
            if ((mods & InputEvent.BUTTON3_DOWN_MASK) != 0) {
                mask |= 4;
            }
            return mask;
        }

        private int toRfbButtonBit(int awtButton) {
            return switch (awtButton) {
                case MouseEvent.BUTTON1 -> 1;
                case MouseEvent.BUTTON2 -> 2;
                case MouseEvent.BUTTON3 -> 4;
                default -> 0;
            };
        }

        private void dispatchPointer(int canvasX, int canvasY, int mask, boolean coalesceHover) {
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
            if (coalesceHover && mask == 0) {
                client.enqueuePointerMove(remotePt.x, remotePt.y);
            } else {
                client.enqueuePointerEvent(mask, remotePt.x, remotePt.y);
            }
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
                int px = Math.max(0, vp.x + (int) Math.floor(rx * sx) - 2);
                int py = Math.max(0, vp.y + (int) Math.floor(ry * sy) - 2);
                int pw = (int) Math.ceil(rw * sx) + 4;
                int ph = (int) Math.ceil(rh * sy) + 4;
                repaint(px, py, pw, ph);
            });
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 24;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return 120;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return scaleFit;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return scaleFit;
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
