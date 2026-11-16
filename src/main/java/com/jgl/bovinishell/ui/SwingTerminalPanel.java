package com.jgl.bovinishell.ui;

import com.jediterm.core.util.TermSize;
import com.jediterm.terminal.CursorShape;
import com.pty4j.PtyProcess;
import com.pty4j.PtyProcessBuilder;
import com.jgl.bovinishell.connection.impl.LocalConnectionProvider;
import com.jgl.bovinishell.connection.impl.PtyProcessTtyConnector;
import com.jediterm.terminal.StyledTextConsumer;
import com.jediterm.terminal.SubstringFinder;
import com.jediterm.terminal.TerminalColor;
import com.jediterm.terminal.TerminalDataStream;
import com.jediterm.terminal.TerminalStarter;
import com.jediterm.terminal.TextStyle;
import com.jediterm.terminal.TtyBasedArrayDataStream;
import com.jediterm.terminal.TtyConnector;
import com.jediterm.terminal.model.CharBuffer;
import com.jediterm.terminal.model.JediTerminal;
import com.jediterm.terminal.model.StyleState;
import com.jediterm.terminal.model.SubCharBuffer;
import com.jediterm.terminal.model.TerminalTextBuffer;
import com.jediterm.terminal.ui.JediTermWidget;
import com.jediterm.terminal.ui.TerminalActionPresentation;
import com.jediterm.terminal.ui.TerminalPanel;
import com.jediterm.terminal.ui.settings.DefaultSettingsProvider;
import com.jediterm.terminal.ui.settings.SettingsProvider;
import com.jgl.bovinishell.ai.AiDiagnosticService;
import com.jgl.bovinishell.ai.TerminalErrorInterceptor;
import com.jgl.bovinishell.ai.TerminalErrorMatch;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.config.TerminalConfig;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.HistoryRepository;
import com.jgl.bovinishell.recording.SessionCastRecorder;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ssh.SshTtyConnector;
import com.jgl.bovinishell.terminal.buffer.MmapScrollbackBuffer;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.components.TerminalTileCard;
import com.jgl.bovinishell.util.TerminalInlineCompletionProvider;
import com.jgl.bovinishell.util.TerminalInlineCompletionProvider.CompletionCandidate;
import com.jgl.bovinishell.util.TerminalInputLineTracker;
import com.jgl.bovinishell.util.TerminalKeywordHighlighter;
import com.jgl.bovinishell.util.TerminalSelectionColorResolver;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.BoviniShellLauncher;
import com.jgl.bovinishell.ui.dialog.AiDiagnosticDialog;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.formdev.flatlaf.util.Graphics2DProxy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.InputMethodEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.font.TextHitInfo;
import java.awt.image.BufferedImage;
import java.awt.im.InputMethodRequests;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.text.AttributedCharacterIterator;
import java.text.AttributedString;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Swing 原生终端面板，直接使用 JediTerm 的 JediTermWidget，
 * <p>
 * 不再通过 JavaFX SwingNode 桥接。
 */

public class SwingTerminalPanel extends JPanel {
    private static final Logger log = LoggerFactory.getLogger(SwingTerminalPanel.class);
    public static final int MIN_TERMINAL_FONT_SIZE = 8;
    public static final int MAX_TERMINAL_FONT_SIZE = 36;
    private static volatile Integer runtimeFontSizeOverride = null;
    private static final ThreadLocal<Boolean> BROADCAST_DISPATCHING = ThreadLocal.withInitial(() -> false);

    private static final int MAX_INLINE_CANDIDATES = 6;

    private final JediTermWidget jediTermWidget;
    private SettingsProvider terminalSettingsProvider;
    private final SessionConfig config;
    private SshService sshService;
    private TtyConnector ttyConnector;
    private TerminalConnection terminalConnection;
    private boolean isDarkTheme;
    private Consumer<byte[]> rawInputBroadcastListener;
    private Runnable onReconnectRequested;
    private volatile boolean reconnecting = false;
    private Rectangle reconnectBannerBounds = null;

    // 终端内联自动补全、输出关键字语法高亮与堆外 MMAP 环形回滚状态
    private volatile boolean inlineAutocompleteEnabled = true;
    private volatile boolean keywordHighlightEnabled = true;
    private volatile boolean mmapScrollbackEnabled = true;
    private volatile MmapScrollbackBuffer mmapScrollbackBuffer;
    private volatile SessionCastRecorder castRecorder;
    private ScheduledFuture<?> recordingRepaintTask;
    private final TerminalInputLineTracker inputLineTracker = new TerminalInputLineTracker();
    private List<CompletionCandidate> inlineCandidates = Collections.emptyList();
    private int selectedCandidateIndex = 0;
    private boolean inlineSelectionTouched = false;
    private Rectangle inlinePopupBounds = null;
    private final List<Rectangle> inlineCandidateRowBounds = new ArrayList<>();
    private volatile int lastCursorCol = 1;
    private volatile int lastCursorRow = 1;

    // 终端异常错误流主动感知与 AI 智能诊断拦截状态
    private final TerminalErrorInterceptor errorInterceptor = new TerminalErrorInterceptor();
    private volatile boolean aiErrorInterceptEnabled = true;
    private volatile TerminalErrorMatch activeErrorMatch = null;
    private Rectangle aiDiagnosticCapsuleBounds = null;
    private Rectangle aiDiagnosticDismissBounds = null;
    private ScheduledFuture<?> aiDiagnosticDismissTask = null;
    private EventBusManager.Subscription appConfigSubscription = null;
    private Runnable wallpaperChangeListener = null;

    /**
     * 创建本地终端面板（用于本地 shell）
     */
    public SwingTerminalPanel() throws IOException {
        this(null, null, null);
    }

    /**
     * 基于统一 TerminalConnection 构建终端面板
     *
     * @param config     会话配置
     * @param connection 统一终端连接对象
     */
    public SwingTerminalPanel(SessionConfig config, TerminalConnection connection) throws IOException {
        this(config,
                connection != null && connection.getNativeHandle() instanceof SshService ? (SshService) connection.getNativeHandle() : null,
                connection != null ? connection.getTtyConnector() : null);
        this.terminalConnection = connection;
    }

    /**
     * 创建 SSH 终端面板
     *
     * @param config     会话配置
     * @param sshService SSH 服务
     * @param connector  已建立连接的 TtyConnector（在后台线程创建）
     */
    public SwingTerminalPanel(SessionConfig config, SshService sshService, TtyConnector connector) throws IOException {
        this.config = config;
        this.sshService = sshService;
        this.ttyConnector = connector;
        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder());
        isDarkTheme = ThemeUtils.getEffectiveTheme() != null &&
                ThemeUtils.getEffectiveTheme().toLowerCase().contains("dark");
        Color bg = isDarkTheme ? ThemeUtils.getCardBackgroundColor() : Color.WHITE;
        boolean transparent = hasWallpaper() || isAncestorCardPanel();
        setBackground(transparent ? new Color(0, 0, 0, 0) : bg);
        setOpaque(!transparent);
        // 创建 JediTerm JediTermWidget
        jediTermWidget = createTerminalWidget();
        jediTermWidget.getComponent().setBackground(transparent ? new Color(0, 0, 0, 0) : bg);
        jediTermWidget.getComponent().setOpaque(!transparent);
        add(jediTermWidget.getComponent(), BorderLayout.CENTER);

        // 绑定点击聚焦监听，确保用户点击终端任意区域立即激活光标闪烁与焦点
        setupClickToFocus(this);
        setupClickToFocus(jediTermWidget);
        if (jediTermWidget.getTerminalPanel() != null) {
            setupClickToFocus(jediTermWidget.getTerminalPanel());
        }

        // 仅在底层 TerminalPanel 开启系统输入法（IME），外层容器不抢占输入法焦点
        enableInputMethods(false);
        jediTermWidget.enableInputMethods(false);
        if (jediTermWidget.getTerminalPanel() != null) {
            jediTermWidget.getTerminalPanel().enableInputMethods(true);
        }

        // 预加载智能辅助与堆外 MMAP 环形回滚缓冲区，确保首帧 MOTD 输出亦被完整归档
        reloadAssistConfig();

        // 启动终端
        if (ttyConnector != null) {
            jediTermWidget.setTtyConnector(wrapTtyConnector(ttyConnector));
            jediTermWidget.start();
        } else if (config == null) {
            // 本地终端
            startLocalTerminal();
        }

        TerminalPanel tp = jediTermWidget.getTerminalPanel();
        if (tp != null) {
            tp.setCursorVisible(true);
            applyCursorConfig(tp);
        }

        // 应用主题
        applyTheme();
        // 允许终端视口在平铺或分屏模式下弹性伸缩，避免固定死锁
        setMinimumSize(new Dimension(0, 0));
        setPreferredSize(new Dimension(800, 600));

        // 加载终端背景壁纸、智能补全及语法高亮配置，并订阅全局配置变更事件实现热更新
        reloadAssistConfig();
        reloadWallpaperConfig();
        errorInterceptor.setErrorListener(match -> {
            if (!aiErrorInterceptEnabled) {
                return;
            }
            SwingUtilities.invokeLater(() -> showAiDiagnosticCapsule(match));
        });
        this.wallpaperChangeListener = this::applyTheme;
        TerminalWallpaperRenderer.getInstance().addWeakChangeListener(this, wallpaperChangeListener);
        this.appConfigSubscription = EventBusManager.subscribeWeak(this, AppConfigChangedEvent.class, event -> {
            runtimeFontSizeOverride = null;
            SwingUtilities.invokeLater(() -> {
                reloadAssistConfig();
                reloadWallpaperConfig();
                refreshFontAndCursor();
                applyTheme();
            });
        });
    }

    /**
     * 获取配置文件中的基准终端字号
     */
    public static int getConfiguredBaseFontSize() {
        int size = AppConfigManager.loadConfig().getTerminalFontSize();
        return size > 0 ? size : 13;
    }

    /**
     * 获取当前全局生效的终端字号（优先使用快捷键实时缩放覆盖值）
     */
    public static int getEffectiveTerminalFontSize() {
        Integer override = runtimeFontSizeOverride;
        int size = (override != null) ? override : getConfiguredBaseFontSize();
        return Math.max(MIN_TERMINAL_FONT_SIZE, Math.min(MAX_TERMINAL_FONT_SIZE, size));
    }

    /**
     * 全局缩放终端字体大小（范围 8pt ~ 36pt）
     *
     * @param delta 字号增量（正数放大，负数缩小）
     * @return 缩放后生效的字号
     */
    public static int zoomGlobalTerminalFontSize(int delta) {
        int current = getEffectiveTerminalFontSize();
        int next = Math.max(MIN_TERMINAL_FONT_SIZE, Math.min(MAX_TERMINAL_FONT_SIZE, current + delta));
        runtimeFontSizeOverride = next;
        return next;
    }

    /**
     * 重置全局终端字号至系统设置基准值
     *
     * @return 重置后生效的字号
     */
    public static int resetGlobalTerminalFontSize() {
        runtimeFontSizeOverride = null;
        return getEffectiveTerminalFontSize();
    }

    /**
     * 直接设置或清除运行时字号覆盖值
     */
    public static void setRuntimeFontSizeOverride(Integer overrideSize) {
        if (overrideSize == null) {
            runtimeFontSizeOverride = null;
        } else {
            runtimeFontSizeOverride = Math.max(MIN_TERMINAL_FONT_SIZE, Math.min(MAX_TERMINAL_FONT_SIZE, overrideSize));
        }
    }

    /**
     * 即时刷新当前终端面板的字体尺寸、网格行列尺寸与光标样式
     */
    public void refreshFontAndCursor() {
        if (jediTermWidget == null) {
            return;
        }
        TerminalPanel tp = jediTermWidget.getTerminalPanel();
        if (tp instanceof BoviniTerminalPanel btp) {
            btp.refreshFontAndResize();
        } else if (tp != null) {
            tp.repaint();
        }
        if (tp != null) {
            applyCursorConfig(tp);
        }
        revalidate();
        repaint();
    }

    public SettingsProvider getTerminalSettingsProvider() {
        return terminalSettingsProvider;
    }

    @Override
    public InputMethodRequests getInputMethodRequests() {
        TerminalPanel tp = getTerminalPanel();
        return tp != null ? tp.getInputMethodRequests() : null;
    }

    /**
     * 更新所有终端面板的主题
     */
    public static void updateAllThemes() {
        // 这里可以遍历所有打开的终端面板并更新主题
    }

    private JediTermWidget createTerminalWidget() {
        DefaultSettingsProvider settingsProvider = new DefaultSettingsProvider() {
            @Override
            public Font getTerminalFont() {
                return FontUtils.getTerminalFont(Font.PLAIN, getTerminalFontSize());
            }

            @Override
            public float getTerminalFontSize() {
                return (float) getEffectiveTerminalFontSize();
            }

            @Override
            public int caretBlinkingMs() {
                boolean blink = AppConfigManager.loadConfig().isTerminalCursorBlink();
                return blink ? 505 : 0;
            }

            @Override
            public TerminalActionPresentation getFindActionPresentation() {
                // 禁用 JediTerm 原生英文搜索条，统一交由 BoviniShell 定制悬浮搜索栏处理
                return new TerminalActionPresentation("Find", Collections.emptyList());
            }

            @Override
            public TerminalActionPresentation getClearBufferActionPresentation() {
                // 避免在 Windows/Linux 下默认劫持 Ctrl+L，将 Ctrl+L 完整归还给远程 Shell TTY
                KeyStroke ks = MacWindowUtils.isMac()
                        ? KeyStroke.getKeyStroke(KeyEvent.VK_K, InputEvent.META_DOWN_MASK)
                        : KeyStroke.getKeyStroke(KeyEvent.VK_K, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK);
                return new TerminalActionPresentation("Clear Buffer", ks);
            }

            @Override
            public TerminalActionPresentation getSelectAllActionPresentation() {
                KeyStroke ks = MacWindowUtils.isMac()
                        ? KeyStroke.getKeyStroke(KeyEvent.VK_A, InputEvent.META_DOWN_MASK)
                        : KeyStroke.getKeyStroke(KeyEvent.VK_A, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK);
                return new TerminalActionPresentation("Select All", ks);
            }

            @Override
            public TextStyle getDefaultStyle() {
                Color panelBg = isDarkTheme ? ThemeUtils.getCardBackgroundColor() : Color.WHITE;
                TerminalColor fg = isDarkTheme
                        ? new TerminalColor(new com.jediterm.core.Color(223, 225, 229))
                        : new TerminalColor(new com.jediterm.core.Color(30, 30, 30));
                TerminalColor bg = new TerminalColor(() -> {
                    if (hasWallpaper() || isAncestorCardPanel()) {
                        return new com.jediterm.core.Color(0, 0, 0, 0);
                    }
                    return new com.jediterm.core.Color(panelBg.getRed(), panelBg.getGreen(), panelBg.getBlue());
                });
                return new TextStyle(fg, bg);
            }

            @Override
            public boolean useInverseSelectionColor() {
                // 彻底关闭 JediTerm 默认反色选区模式，消除将前景色直接反转填充所导致的实心大灰白块（#DFE1E5）
                return false;
            }

            @Override
            public TextStyle getSelectionColor() {
                TerminalConfig cfg = AppConfigManager.loadConfig().getTerminal();
                boolean hasWp = hasWallpaper();
                TerminalSelectionColorResolver.ResolvedSelectionStyle resolved =
                        TerminalSelectionColorResolver.resolve(cfg, hasWp, isDarkTheme);
                TerminalColor fg = new TerminalColor(resolved.getForeground());
                TerminalColor bg = new TerminalColor(resolved::getBackground);
                return new TextStyle(fg, bg);
            }
        };
        this.terminalSettingsProvider = settingsProvider;
        return new JediTermWidget(settingsProvider) {
            @Override
            protected JScrollBar createScrollBar() {
                JScrollBar scrollBar = super.createScrollBar();
                ScrollBarUtils.applyIdeaScrollBar(scrollBar);
                return scrollBar;
            }

            @Override
            protected TerminalPanel createTerminalPanel(
                    SettingsProvider settingsProvider,
                    StyleState styleState,
                    TerminalTextBuffer textBuffer) {
                boolean transparent = hasWallpaper() || isAncestorCardPanel();
                Color bg = isDarkTheme ? ThemeUtils.getCardBackgroundColor() : Color.WHITE;
                BoviniTerminalPanel panel = new BoviniTerminalPanel(settingsProvider, textBuffer, styleState);
                panel.setBackground(transparent ? new Color(0, 0, 0, 0) : bg);
                panel.setOpaque(!transparent);
                panel.enableInputMethods(true);
                applyCursorConfig(panel);
                setupClickToFocus(panel);
                return panel;
            }

            @Override
            protected TerminalStarter createTerminalStarter(JediTerminal terminal, TtyConnector connector) {
                TerminalDataStream dataStream = new TtyBasedArrayDataStream(
                        connector,
                        () -> getTypeAheadManager().onTerminalStateChanged()
                );
                return new TerminalStarter(
                        terminal,
                        connector,
                        dataStream,
                        getTypeAheadManager(),
                        getExecutorServiceManager()
                ) {
                    @Override
                    public void sendBytes(byte[] bytes, boolean userInput) {
                        super.sendBytes(bytes, userInput);
                        if (userInput && bytes != null && bytes.length > 0) {
                            onUserTerminalInput(new String(bytes, StandardCharsets.UTF_8), bytes);
                        }
                    }

                    @Override
                    public void sendString(String string, boolean userInput) {
                        super.sendString(string, userInput);
                        if (userInput && string != null && !string.isEmpty()) {
                            onUserTerminalInput(string, string.getBytes(StandardCharsets.UTF_8));
                        }
                    }
                };
            }
        };
    }

    private class BoviniTerminalPanel extends TerminalPanel {
        private final InputMethodRequests safeInputMethodRequests = new BoviniInputMethodRequests();
        private boolean currentRunHasCustomStyle = false;

        public BoviniTerminalPanel(SettingsProvider settingsProvider,
                                   TerminalTextBuffer backBuffer,
                                   StyleState styleState) {
            super(settingsProvider, backBuffer, styleState);
            enableInputMethods(true);
            MouseAdapter reconnectBannerMouseAdapter = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        if (aiDiagnosticCapsuleBounds != null && aiDiagnosticCapsuleBounds.contains(e.getPoint())) {
                            e.consume();
                            if (aiDiagnosticDismissBounds != null && aiDiagnosticDismissBounds.contains(e.getPoint())) {
                                dismissAiDiagnosticCapsule();
                            } else {
                                openAiDiagnosticDialog();
                            }
                            return;
                        }
                        if (!isConnected() && !reconnecting
                                && reconnectBannerBounds != null && reconnectBannerBounds.contains(e.getPoint())) {
                            e.consume();
                            requestInPlaceReconnect();
                            return;
                        }
                        if (isInlineAutocompleteVisible()) {
                            if (inlinePopupBounds != null && inlinePopupBounds.contains(e.getPoint())) {
                                for (int i = 0; i < inlineCandidateRowBounds.size(); i++) {
                                    if (inlineCandidateRowBounds.get(i).contains(e.getPoint())) {
                                        e.consume();
                                        acceptInlineCompletion(i);
                                        return;
                                    }
                                }
                                e.consume();
                                return;
                            } else {
                                dismissInlineAutocomplete();
                            }
                        }
                    }
                }

                @Override
                public void mouseMoved(MouseEvent e) {
                    if (aiDiagnosticCapsuleBounds != null && aiDiagnosticCapsuleBounds.contains(e.getPoint())) {
                        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                        return;
                    }
                    if (!isConnected() && !reconnecting && reconnectBannerBounds != null
                            && reconnectBannerBounds.contains(e.getPoint())) {
                        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                        return;
                    }
                    if (isInlineAutocompleteVisible() && inlinePopupBounds != null
                            && inlinePopupBounds.contains(e.getPoint())) {
                        for (int i = 0; i < inlineCandidateRowBounds.size(); i++) {
                            if (inlineCandidateRowBounds.get(i).contains(e.getPoint())) {
                                if (selectedCandidateIndex != i) {
                                    selectedCandidateIndex = i;
                                    inlineSelectionTouched = true;
                                    repaint();
                                }
                                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                                return;
                            }
                        }
                    }
                    setCursor(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
                }
            };
            addMouseListener(reconnectBannerMouseAdapter);
            addMouseMotionListener(reconnectBannerMouseAdapter);
        }

        @Override
        public void setCursor(int x, int y) {
            super.setCursor(x, y);
            lastCursorCol = x;
            lastCursorRow = y;
        }

        @Override
        public void processKeyEvent(KeyEvent e) {
            if (e != null && !isConnected() && !reconnecting && onReconnectRequested != null) {
                if (e.getID() == KeyEvent.KEY_PRESSED
                        && (e.getKeyCode() == KeyEvent.VK_ENTER || e.getKeyCode() == KeyEvent.VK_SPACE)
                        && !e.isControlDown() && !e.isMetaDown() && !e.isAltDown()) {
                    e.consume();
                    requestInPlaceReconnect();
                    return;
                }
            }
            if (e != null && isInlineAutocompleteVisible() && e.getID() == KeyEvent.KEY_PRESSED) {
                boolean hasModifier = e.isControlDown() || e.isMetaDown() || e.isAltDown();
                if (!hasModifier) {
                    switch (e.getKeyCode()) {
                        case KeyEvent.VK_ESCAPE -> {
                            e.consume();
                            dismissInlineAutocomplete();
                            return;
                        }
                        case KeyEvent.VK_DOWN -> {
                            e.consume();
                            moveInlineSelection(1);
                            return;
                        }
                        case KeyEvent.VK_UP -> {
                            e.consume();
                            moveInlineSelection(-1);
                            return;
                        }
                        case KeyEvent.VK_TAB -> {
                            e.consume();
                            acceptSelectedInlineCompletion();
                            return;
                        }
                        case KeyEvent.VK_ENTER -> {
                            if (inlineSelectionTouched) {
                                e.consume();
                                acceptSelectedInlineCompletion();
                                return;
                            }
                        }
                        default -> {
                        }
                    }
                }
            }
            super.processKeyEvent(e);
        }

        public void refreshFontAndResize() {
            reinitFontAndResize();
            repaint();
        }

        @Override
        public com.jediterm.core.Color getWindowBackground() {
            if (hasWallpaper() || isAncestorCardPanel()) {
                return new com.jediterm.core.Color(0, 0, 0, 0);
            }
            return super.getWindowBackground();
        }

        @Override
        public Color getBackground() {
            if (hasWallpaper() || isAncestorCardPanel()) {
                return new Color(0, 0, 0, 0);
            }
            return super.getBackground();
        }

        @Override
        public Color getForeground() {
            return isDarkTheme ? new Color(223, 225, 229) : new Color(30, 30, 30);
        }

        @Override
        public InputMethodRequests getInputMethodRequests() {
            return safeInputMethodRequests;
        }

        @Override
        protected void processInputMethodEvent(InputMethodEvent e) {
            super.processInputMethodEvent(e);
            if (e != null && e.getCommittedCharacterCount() > 0 && e.getText() != null) {
                // 处理部分提交（partial commit）后仍残留未提交预编辑字符的场景
                AttributedCharacterIterator it = e.getText();
                int totalLen = it.getEndIndex() - it.getBeginIndex();
                int committed = e.getCommittedCharacterCount();
                if (totalLen > committed) {
                    StringBuilder remaining = new StringBuilder();
                    char c = it.setIndex(it.getBeginIndex() + committed);
                    while (c != AttributedCharacterIterator.DONE) {
                        if (c >= 32 && c != 127) {
                            remaining.append(c);
                        }
                        c = it.next();
                    }
                    if (!remaining.isEmpty()) {
                        setUncommittedChars(remaining.toString());
                    }
                }
            }
            // 立即触发重绘，确保拼音预编辑串回显、空格选词上屏及退格清除零延迟更新
            repaint();
        }

        private void setUncommittedChars(String chars) {
            try {
                Field f = TerminalPanel.class.getDeclaredField("myInputMethodUncommittedChars");
                f.setAccessible(true);
                f.set(this, chars);
            } catch (Exception e) {
                log.trace("反射设置输入法未提交字符失败: {}", e.getMessage());
            }
        }

        @Override
        public void paintComponent(Graphics g) {
            try {
                boolean transparent = hasWallpaper() || isAncestorCardPanel();
                Graphics2D g2 = (Graphics2D) g;
                Graphics2D proxyG2 = wrapTerminalGraphics(g2, transparent);
                super.paintComponent(proxyG2);
                if (isRecording()) {
                    paintRecordingBadge(g2);
                }
                if (activeErrorMatch != null) {
                    paintAiDiagnosticCapsule(g2);
                } else {
                    aiDiagnosticCapsuleBounds = null;
                    aiDiagnosticDismissBounds = null;
                }
                if (!isConnected() || reconnecting) {
                    inlinePopupBounds = null;
                    inlineCandidateRowBounds.clear();
                    paintReconnectBanner(g2);
                } else {
                    reconnectBannerBounds = null;
                    if (isInlineAutocompleteVisible()) {
                        paintInlineAutocompletePopup(g2);
                    } else {
                        inlinePopupBounds = null;
                        inlineCandidateRowBounds.clear();
                    }
                }
            } catch (Exception e) {
                // 捕获 JediTerm 在多线程数据流接收与行缓冲区初始化/滚动竞态下的偶发渲染异常，防止全局异常弹窗干扰
                log.debug("JediTerm paintComponent caught transient buffer exception: {}", e.getMessage());
            }
        }

        /**
         * 在光标正下方（靠近底部时自动翻转至光标上方）绘制半透明水晶玻璃内联自动补全浮窗（WindTerm 同款）
         */
        private void paintInlineAutocompletePopup(Graphics2D g2) {
            List<CompletionCandidate> candidates = inlineCandidates;
            if (candidates == null || candidates.isEmpty()) {
                inlinePopupBounds = null;
                inlineCandidateRowBounds.clear();
                return;
            }
            int panelW = getWidth();
            int panelH = getHeight();
            if (panelW < 160 || panelH < 80) {
                inlinePopupBounds = null;
                inlineCandidateRowBounds.clear();
                return;
            }

            Graphics2D popG = (Graphics2D) g2.create();
            try {
                popG.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                popG.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                Font cmdFont = FontUtils.getTerminalFont(Font.PLAIN, 12f);
                Font cmdBoldFont = FontUtils.getTerminalFont(Font.BOLD, 12f);
                Font metaFont = FontUtils.getUIFont(Font.PLAIN, 11f);
                Font hintFont = FontUtils.getUIFont(Font.PLAIN, 10.5f);

                FontMetrics cmdFm = popG.getFontMetrics(cmdFont);
                FontMetrics metaFm = popG.getFontMetrics(metaFont);
                FontMetrics hintFm = popG.getFontMetrics(hintFont);

                int count = Math.min(MAX_INLINE_CANDIDATES, candidates.size());
                int rowH = 24;
                int footerH = 20;
                int padX = 10;
                int padY = 5;

                int desiredW = 280;
                for (int i = 0; i < count; i++) {
                    CompletionCandidate c = candidates.get(i);
                    String badge = c.getSource().getBadgeText();
                    String desc = c.getDescription();
                    String rightText = (desc != null && !desc.isEmpty()) ? (desc + " · " + badge) : badge;
                    int rowNeedW = padX * 2 + cmdFm.stringWidth(c.getCommand()) + 24 + metaFm.stringWidth(rightText);
                    if (rowNeedW > desiredW) {
                        desiredW = rowNeedW;
                    }
                }
                int maxPopupW = Math.max(160, Math.min(520, panelW - 16));
                int popupW = Math.min(desiredW, maxPopupW);
                int popupH = padY * 2 + count * rowH + footerH;

                int charW = (myCharSize != null && myCharSize.width > 0) ? myCharSize.width : 8;
                int charH = (myCharSize != null && myCharSize.height > 0) ? myCharSize.height : 16;
                int col = Math.max(1, lastCursorCol);
                int row = Math.max(1, lastCursorRow);

                int anchorX = getInsetX() + (col - 1) * charW;
                int belowY = row * charH + 4;
                int aboveY = (row - 1) * charH - popupH - 4;

                int popupX = Math.max(6, Math.min(anchorX, panelW - popupW - 6));
                int popupY;
                if (belowY + popupH <= panelH - 6 || aboveY < 4) {
                    popupY = Math.min(belowY, Math.max(4, panelH - popupH - 6));
                } else {
                    popupY = aboveY;
                }

                inlinePopupBounds = new Rectangle(popupX, popupY, popupW, popupH);
                inlineCandidateRowBounds.clear();

                // 1. 轻微投影与半透明微透水晶玻璃面板背景
                Color shadowColor = isDarkTheme ? new Color(0, 0, 0, 95) : new Color(15, 23, 42, 35);
                popG.setColor(shadowColor);
                popG.fillRoundRect(popupX + 1, popupY + 2, popupW, popupH, 10, 10);

                Color glassBg = isDarkTheme ? new Color(26, 30, 38, 238) : new Color(252, 253, 255, 242);
                Color borderColor = isDarkTheme ? new Color(255, 255, 255, 42) : new Color(15, 23, 42, 36);
                popG.setColor(glassBg);
                popG.fillRoundRect(popupX, popupY, popupW, popupH, 10, 10);
                popG.setColor(borderColor);
                popG.drawRoundRect(popupX, popupY, popupW - 1, popupH - 1, 10, 10);

                Color selBg = isDarkTheme ? new Color(0x35, 0x74, 0xF0, 58) : new Color(0x35, 0x74, 0xF0, 36);
                Color accentBlue = isDarkTheme ? new Color(0x60, 0xA5, 0xFA) : new Color(0x25, 0x63, 0xEB);
                Color normalFg = isDarkTheme ? new Color(225, 228, 234) : new Color(30, 35, 45);
                Color mutedFg = isDarkTheme ? new Color(148, 156, 170) : new Color(110, 118, 132);

                int selIdx = Math.max(0, Math.min(selectedCandidateIndex, count - 1));

                // 2. 逐行绘制补全候选项
                for (int i = 0; i < count; i++) {
                    CompletionCandidate cand = candidates.get(i);
                    int rowY = popupY + padY + i * rowH;
                    Rectangle rowRect = new Rectangle(popupX + 4, rowY, popupW - 8, rowH);
                    inlineCandidateRowBounds.add(rowRect);

                    if (i == selIdx) {
                        popG.setColor(selBg);
                        popG.fillRoundRect(rowRect.x, rowRect.y, rowRect.width, rowRect.height, 6, 6);
                        popG.setColor(accentBlue);
                        popG.fillRoundRect(rowRect.x + 2, rowRect.y + 4, 3, rowRect.height - 8, 2, 2);
                    }

                    String badge = cand.getSource().getBadgeText();
                    String desc = cand.getDescription();
                    String rightText = (desc != null && !desc.isEmpty()) ? (desc + " · " + badge) : badge;
                    int rightW = metaFm.stringWidth(rightText);
                    int maxCmdPixelW = Math.max(60, popupW - padX * 2 - rightW - 18);

                    String cmd = cand.getCommand();
                    String displayCmd = ellipsizeCommand(cmd, cmdFm, maxCmdPixelW);

                    int textX = popupX + padX + 4;
                    int cmdBaselineY = rowY + ((rowH - cmdFm.getHeight()) / 2) + cmdFm.getAscent();

                    int matchStart = cand.getMatchStart();
                    int matchEnd = Math.min(displayCmd.length(), matchStart + cand.getMatchLength());
                    if (matchStart >= 0 && matchEnd > matchStart && matchStart < displayCmd.length()) {
                        String pre = displayCmd.substring(0, matchStart);
                        String hit = displayCmd.substring(matchStart, matchEnd);
                        String post = displayCmd.substring(matchEnd);

                        int curX = textX;
                        if (!pre.isEmpty()) {
                            popG.setFont(cmdFont);
                            popG.setColor(normalFg);
                            popG.drawString(pre, curX, cmdBaselineY);
                            curX += cmdFm.stringWidth(pre);
                        }
                        popG.setFont(cmdBoldFont);
                        popG.setColor(accentBlue);
                        popG.drawString(hit, curX, cmdBaselineY);
                        curX += popG.getFontMetrics(cmdBoldFont).stringWidth(hit);
                        if (!post.isEmpty()) {
                            popG.setFont(cmdFont);
                            popG.setColor(normalFg);
                            popG.drawString(post, curX, cmdBaselineY);
                        }
                    } else {
                        popG.setFont(cmdFont);
                        popG.setColor(normalFg);
                        popG.drawString(displayCmd, textX, cmdBaselineY);
                    }

                    popG.setFont(metaFont);
                    popG.setColor(mutedFg);
                    int metaBaselineY = rowY + ((rowH - metaFm.getHeight()) / 2) + metaFm.getAscent();
                    popG.drawString(rightText, popupX + popupW - padX - rightW, metaBaselineY);
                }

                // 3. 底部快捷键提示栏
                int footerTopY = popupY + padY + count * rowH + 2;
                popG.setColor(isDarkTheme ? new Color(255, 255, 255, 22) : new Color(0, 0, 0, 18));
                popG.drawLine(popupX + 8, footerTopY, popupX + popupW - 8, footerTopY);

                String hintText = I18nUtils.getString(I18nKeys.TERMINAL_AUTOCOMPLETE_FOOTER_HINT);
                popG.setFont(hintFont);
                popG.setColor(mutedFg);
                int hintBaselineY = footerTopY + ((footerH - hintFm.getHeight()) / 2) + hintFm.getAscent();
                popG.drawString(hintText, popupX + padX + 2, hintBaselineY);
            } finally {
                popG.dispose();
            }
        }

        private String ellipsizeCommand(String cmd, FontMetrics fm, int maxWidth) {
            if (cmd == null || fm.stringWidth(cmd) <= maxWidth) {
                return cmd != null ? cmd : "";
            }
            String ellipsis = "...";
            int ellipsisW = fm.stringWidth(ellipsis);
            int len = cmd.length();
            while (len > 1 && fm.stringWidth(cmd.substring(0, len)) + ellipsisW > maxWidth) {
                len--;
            }
            return cmd.substring(0, Math.max(1, len)) + ellipsis;
        }

        /**
         * 在终端断线或重连中时，于视口底部居中绘制轻量半透明悬浮重连胶囊条（不遮挡历史输出，支持点击或按 Enter/空格原地重连）
         */
        private void paintReconnectBanner(Graphics2D g2) {
            int w = getWidth();
            int h = getHeight();
            if (w < 120 || h < 50) {
                reconnectBannerBounds = null;
                return;
            }
            Graphics2D bannerG = (Graphics2D) g2.create();
            try {
                bannerG.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                bannerG.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                String text = reconnecting
                        ? I18nUtils.getString(I18nKeys.TERMINAL_RECONNECT_BANNER_RECONNECTING)
                        : I18nUtils.getString(I18nKeys.TERMINAL_RECONNECT_BANNER_DISCONNECTED);
                Font font = FontUtils.getUIFont(Font.BOLD, 12f);
                bannerG.setFont(font);
                FontMetrics fm = bannerG.getFontMetrics();
                int textW = fm.stringWidth(text);
                int pillW = Math.min(w - 24, textW + 32);
                int pillH = 30;
                int pillX = (w - pillW) / 2;
                int pillY = Math.max(8, h - pillH - 14);

                reconnectBannerBounds = new Rectangle(pillX, pillY, pillW, pillH);

                Color bg = isDarkTheme
                        ? new Color(30, 32, 38, 225)
                        : new Color(250, 251, 253, 235);
                Color border = reconnecting
                        ? new Color(0x35, 0x74, 0xF0, 190)
                        : new Color(0xEF, 0x44, 0x44, 190);
                Color fg = reconnecting
                        ? (isDarkTheme ? new Color(0x60, 0xA5, 0xFA) : new Color(0x25, 0x63, 0xEB))
                        : (isDarkTheme ? new Color(0xFC, 0xA5, 0xA5) : new Color(0xDC, 0x26, 0x26));

                bannerG.setColor(bg);
                bannerG.fillRoundRect(pillX, pillY, pillW, pillH, 14, 14);
                bannerG.setColor(border);
                bannerG.drawRoundRect(pillX, pillY, pillW - 1, pillH - 1, 14, 14);

                bannerG.setColor(fg);
                int textX = pillX + Math.max(10, (pillW - textW) / 2);
                int textY = pillY + ((pillH - fm.getHeight()) / 2) + fm.getAscent();
                bannerG.drawString(text, textX, textY);
            } finally {
                bannerG.dispose();
            }
        }

        /**
         * 当终端处于全景录像状态时，在视口右上角绘制醒目的录像胶囊徽标与呼吸闪烁红点
         */
        private void paintRecordingBadge(Graphics2D g2) {
            SessionCastRecorder rec = castRecorder;
            if (rec == null || !rec.isRecording()) {
                return;
            }
            int elapsed = (int) Math.round(rec.getElapsedSeconds());
            int mm = elapsed / 60;
            int ss = elapsed % 60;
            String text = String.format(Locale.ROOT, "REC %02d:%02d", mm, ss);

            Graphics2D badgeG = (Graphics2D) g2.create();
            try {
                badgeG.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                badgeG.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                Font font = FontUtils.getTerminalFont(Font.BOLD, 11f);
                badgeG.setFont(font);
                FontMetrics fm = badgeG.getFontMetrics();
                int textW = fm.stringWidth(text);
                int badgeW = textW + 26;
                int badgeH = 22;
                int badgeX = getWidth() - badgeW - 14;
                int badgeY = 10;

                badgeG.setColor(new Color(220, 38, 38, 220));
                badgeG.fillRoundRect(badgeX, badgeY, badgeW, badgeH, 10, 10);
                badgeG.setColor(new Color(255, 255, 255, 60));
                badgeG.drawRoundRect(badgeX, badgeY, badgeW, badgeH, 10, 10);

                // 呼吸闪烁红点
                long now = System.currentTimeMillis();
                boolean dotOn = (now / 500) % 2 == 0;
                if (dotOn) {
                    badgeG.setColor(Color.WHITE);
                    badgeG.fillOval(badgeX + 8, badgeY + 7, 8, 8);
                }

                badgeG.setColor(Color.WHITE);
                int textX = badgeX + 20;
                int textY = badgeY + ((badgeH - fm.getHeight()) / 2) + fm.getAscent();
                badgeG.drawString(text, textX, textY);
            } finally {
                badgeG.dispose();
            }
        }

        private void paintAiDiagnosticCapsule(Graphics2D g2) {
            TerminalErrorMatch match = activeErrorMatch;
            if (match == null) {
                aiDiagnosticCapsuleBounds = null;
                aiDiagnosticDismissBounds = null;
                return;
            }
            Graphics2D cg = (Graphics2D) g2.create();
            try {
                cg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                cg.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

                Font font = FontUtils.getUIFont(Font.BOLD, 12f);
                cg.setFont(font);
                FontMetrics fm = cg.getFontMetrics();

                String displayText = "⚡ AI 诊断: " + match.getTitle();
                int maxTextW = Math.max(160, Math.min(360, getWidth() - 80));
                if (fm.stringWidth(displayText) > maxTextW) {
                    while (displayText.length() > 6 && fm.stringWidth(displayText + "...") > maxTextW) {
                        displayText = displayText.substring(0, displayText.length() - 1);
                    }
                    displayText = displayText + "...";
                }

                int textW = fm.stringWidth(displayText);
                int capsuleW = textW + 50;
                int capsuleH = 28;
                int capsuleX = Math.max(12, getWidth() - capsuleW - 16);
                int capsuleY = Math.max(12, getHeight() - capsuleH - 14);

                // 胶囊主阴影与毛玻璃深靛蓝背景
                cg.setColor(new Color(15, 23, 42, 80));
                cg.fillRoundRect(capsuleX + 1, capsuleY + 2, capsuleW, capsuleH, 14, 14);

                cg.setColor(new Color(79, 70, 229, 235));
                cg.fillRoundRect(capsuleX, capsuleY, capsuleW, capsuleH, 14, 14);

                cg.setColor(new Color(255, 255, 255, 70));
                cg.drawRoundRect(capsuleX, capsuleY, capsuleW, capsuleH, 14, 14);

                // 绘制文本
                cg.setColor(Color.WHITE);
                int textY = capsuleY + ((capsuleH - fm.getHeight()) / 2) + fm.getAscent();
                cg.drawString(displayText, capsuleX + 14, textY);

                // 绘制右侧快捷关闭图标 '×'
                int closeX = capsuleX + capsuleW - 20;
                cg.setColor(new Color(255, 255, 255, 180));
                Font closeFont = FontUtils.getUIFont(Font.PLAIN, 13f);
                cg.setFont(closeFont);
                cg.drawString("×", closeX + 2, textY);

                aiDiagnosticCapsuleBounds = new Rectangle(capsuleX, capsuleY, capsuleW, capsuleH);
                aiDiagnosticDismissBounds = new Rectangle(closeX - 2, capsuleY, 20, capsuleH);
            } finally {
                cg.dispose();
            }
        }

        private Graphics2D wrapTerminalGraphics(Graphics2D g2, boolean transparent) {
            return new Graphics2DProxy(g2) {
                private char[] cachedHighlightBuf;
                private Color[] cachedHighlightColors;

                @Override
                public void fillRect(int x, int y, int width, int height) {
                    if (transparent) {
                        Color c = getColor();
                        if (c == null || c.getAlpha() == 0 || (c.getAlpha() == 255 && isNeutralBackground(c))) {
                            // 消除黑色/深灰字符背景与行尾空白填充（如 codex 对话框的 #3A3A3A / 237），透出底层壁纸与圆角卡片
                            return;
                        }
                    }
                    super.fillRect(x, y, width, height);
                }

                @Override
                public void drawChars(char[] data, int offset, int length, int x, int y) {
                    if (keywordHighlightEnabled && !currentRunHasCustomStyle
                            && data != null && length > 0 && offset >= 0
                            && TerminalKeywordHighlighter.isDefaultTerminalForeground(getColor(), isDarkTheme)) {
                        if (data != cachedHighlightBuf) {
                            cachedHighlightBuf = data;
                            cachedHighlightColors = TerminalKeywordHighlighter.highlightLine(data, isDarkTheme);
                        }
                        if (cachedHighlightColors != null && offset < cachedHighlightColors.length) {
                            Color hlColor = cachedHighlightColors[offset];
                            if (hlColor != null) {
                                Color prevColor = getColor();
                                super.setColor(hlColor);
                                try {
                                    super.drawChars(data, offset, length, x, y);
                                } finally {
                                    super.setColor(prevColor);
                                }
                                return;
                            }
                        }
                    }
                    super.drawChars(data, offset, length, x, y);
                }

                @Override
                public void drawString(String str, int x, int y) {
                    if (str != null && !str.isEmpty()) {
                        Font currentFont = getFont();
                        if (currentFont != null && hasNonDisplayableChar(currentFont, str)) {
                            Font fallbackFont = FontUtils.getUIFont(currentFont.getStyle(), currentFont.getSize2D());
                            super.setFont(fallbackFont);
                            try {
                                super.drawString(str, x, y);
                            } finally {
                                super.setFont(currentFont);
                            }
                            return;
                        }
                    }
                    super.drawString(str, x, y);
                }

                @Override
                public Graphics create() {
                    return wrapTerminalGraphics((Graphics2D) super.create(), transparent);
                }

                @Override
                public Graphics create(int x, int y, int width, int height) {
                    return wrapTerminalGraphics((Graphics2D) super.create(x, y, width, height), transparent);
                }
            };
        }

        private boolean hasNonDisplayableChar(Font font, String str) {
            for (int i = 0; i < str.length(); i++) {
                char c = str.charAt(i);
                if (c > 127 && !font.canDisplay(c)) {
                    return true;
                }
            }
            return false;
        }

        private class BoviniInputMethodRequests implements InputMethodRequests {
            @Override
            public Rectangle getTextLocation(TextHitInfo offset) {
                if (!isShowing()) {
                    return new Rectangle(0, 0, 0, 0);
                }
                try {
                    InputMethodRequests delegate = BoviniTerminalPanel.super.getInputMethodRequests();
                    Rectangle r = delegate != null ? delegate.getTextLocation(offset) : new Rectangle(0, 0, 0, 0);
                    Point screenLoc = getLocationOnScreen();
                    int minX = screenLoc.x;
                    int maxX = screenLoc.x + Math.max(0, getWidth() - 1);
                    int minY = screenLoc.y;
                    int maxY = screenLoc.y + Math.max(0, getHeight());
                    r.x = Math.max(minX, Math.min(r.x, maxX));
                    // 向下微调 4px，使系统输入法候选弹窗紧贴当前终端光标正下方，不遮挡内联预编辑文本
                    r.y = Math.max(minY, Math.min(r.y + 4, maxY));
                    r.width = 0;
                    r.height = 0;
                    return r;
                } catch (Exception e) {
                    return new Rectangle(0, 0, 0, 0);
                }
            }

            @Override
            public TextHitInfo getLocationOffset(int x, int y) {
                return TextHitInfo.leading(0);
            }

            @Override
            public int getInsertPositionOffset() {
                return 0;
            }

            @Override
            public AttributedCharacterIterator getCommittedText(int beginIndex, int endIndex, AttributedCharacterIterator.Attribute[] attributes) {
                // 关键防御：JediTerm 原生实现返回 null，会导致 macOS OpenJDK CInputMethod$3.run() 调用 theIterator.getEndIndex() 抛出 NPE。
                // 返回非空空串迭代器既彻底根除 CInputMethod 空指针异常，又完整保留原生输入法定位与空格选词上屏能力。
                return new AttributedString("").getIterator();
            }

            @Override
            public int getCommittedTextLength() {
                return 0;
            }

            @Override
            public AttributedCharacterIterator cancelLatestCommittedText(AttributedCharacterIterator.Attribute[] attributes) {
                return null;
            }

            @Override
            public AttributedCharacterIterator getSelectedText(AttributedCharacterIterator.Attribute[] attributes) {
                return new AttributedString("").getIterator();
            }
        }

        private boolean isNeutralBackground(Color c) {
            if (c == null) return false;
            int r = c.getRed();
            int g = c.getGreen();
            int b = c.getBlue();
            int max = Math.max(r, Math.max(g, b));
            int min = Math.min(r, Math.min(g, b));
            int diff = max - min;
            if (isDarkTheme) {
                // 暗色模式：过滤纯黑、深灰等中性背景（如 codex 对话框背景 #3A3A3A / 237、ANSI 0、#1E1E1E 等）
                // 最大通道不超过 95，且通道差不超过 25（确保红、绿、黄、蓝等鲜艳语法高亮与按钮背景不受影响）
                return max <= 95 && diff <= 25;
            } else {
                // 浅色模式：过滤纯白、浅灰等画布背景
                return min >= 220 && diff <= 25;
            }
        }

        @Override
        protected Font getFontToDisplay(char[] text, int start, int end, TextStyle style) {
            currentRunHasCustomStyle = style != null && (style.hasOption(TextStyle.Option.INVERSE)
                    || (terminalSettingsProvider != null && !style.equals(terminalSettingsProvider.getDefaultStyle())
                    && style.getBackground() != null
                    && !style.getBackground().equals(terminalSettingsProvider.getDefaultStyle().getBackground())));
            Font baseFont = super.getFontToDisplay(text, start, end, style);
            if (text != null && start >= 0 && end > start && start < text.length) {
                int limit = Math.min(text.length, end);
                for (int i = start; i < limit; i++) {
                    char c = text[i];
                    // 注意：JediTerm TerminalPanel.getFontToDisplay 的第 2、3 个参数为 [start, end) 索引区间而非 (offset, length)。
                    // 仅当当前绘制区间 [start, end) 内本身包含主等宽字体无法显示的非 ASCII 字符时才回退至中文字体，防止同行后续中文字符污染前半段英文等宽字体导致错位。
                    if (c > 127 && (baseFont == null || !baseFont.canDisplay(c))) {
                        return FontUtils.getUIFont(
                                baseFont != null ? baseFont.getStyle() : Font.PLAIN,
                                baseFont != null ? baseFont.getSize2D() : 13f
                        );
                    }
                }
            }
            return baseFont;
        }
    }

    private void startLocalTerminal() throws IOException {
        String[] cmd = LocalConnectionProvider.resolveShellCommand();
        File homeDir = new File(System.getProperty("user.home", "/"));
        Map<String, String> env = LocalConnectionProvider.prepareEnvironment(homeDir);
        PtyProcess ptyProcess = new PtyProcessBuilder(cmd)
                .setEnvironment(env)
                .setDirectory(homeDir.getAbsolutePath())
                .setConsole(false)
                .setInitialColumns(120)
                .setInitialRows(40)
                .start();
        ttyConnector = new PtyProcessTtyConnector("Local Terminal", ptyProcess);
        jediTermWidget.setTtyConnector(wrapTtyConnector(ttyConnector));
        jediTermWidget.start();
    }

    @Override
    protected void paintComponent(Graphics g) {
        boolean inCard = isAncestorCardPanel();
        if (!inCard) {
            if (hasWallpaper()) {
                paintWallpaper(g, getWidth(), getHeight());
            } else {
                g.setColor(isDarkTheme ? ThemeUtils.getCardBackgroundColor() : Color.WHITE);
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        }
        super.paintComponent(g);
    }

    @Override
    public void addNotify() {
        super.addNotify();
        // 当组件被加入到容器层级树时，重新应用透明度策略（确保 isAncestorCardPanel 能够准确识别圆角卡片祖先，消除连接后切换瞬态闪烁）
        applyTheme();
    }

    private boolean isAncestorCardPanel() {
        Container p = getParent();
        while (p != null) {
            if (p instanceof RoundedCardPanel) {
                return true;
            }
            p = p.getParent();
        }
        return false;
    }

    /**
     * 应用当前主题
     */
    public void applyTheme() {
        isDarkTheme = ThemeUtils.getEffectiveTheme() != null &&
                ThemeUtils.getEffectiveTheme().toLowerCase().contains("dark");
        Color bg = isDarkTheme ? ThemeUtils.getCardBackgroundColor() : Color.WHITE;
        boolean transparent = hasWallpaper() || isAncestorCardPanel();
        if (transparent) {
            setBackground(new Color(0, 0, 0, 0));
            setOpaque(false);
            if (jediTermWidget != null) {
                jediTermWidget.getComponent().setBackground(new Color(0, 0, 0, 0));
                jediTermWidget.getComponent().setOpaque(false);
                TerminalPanel terminalPanel = jediTermWidget.getTerminalPanel();
                if (terminalPanel != null) {
                    terminalPanel.setBackground(new Color(0, 0, 0, 0));
                    terminalPanel.setOpaque(false);
                    terminalPanel.repaint();
                }
            }
        } else {
            setBackground(bg);
            setOpaque(true);
            if (jediTermWidget != null) {
                jediTermWidget.getComponent().setBackground(bg);
                jediTermWidget.getComponent().setOpaque(true);
                TerminalPanel terminalPanel = jediTermWidget.getTerminalPanel();
                if (terminalPanel != null) {
                    terminalPanel.setBackground(bg);
                    terminalPanel.setOpaque(true);
                    terminalPanel.repaint();
                }
            }
        }
        revalidate();
        repaint();
    }

    public void sendCommand(String command) {
        if (ttyConnector != null) {
            try {
                ttyConnector.write((command + "\n").getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                log.error("Failed to send command to TTY", e);
            }
        }
    }

    /**
     * 直接向底层 TTY 管道发送原始字节序列（用于多终端实时键盘广播接收端，不二次触发广播）
     */
    public void sendRawBytes(byte[] bytes) {
        if (ttyConnector != null && bytes != null && bytes.length > 0 && isConnected()) {
            try {
                ttyConnector.write(bytes);
            } catch (IOException e) {
                log.debug("Failed to write broadcasted raw bytes to TTY: {}", e.getMessage());
            }
        }
    }

    /**
     * 设置实时键盘输入广播监听器（当用户在当前聚焦终端敲击键盘或输入法上屏时触发）
     */
    public void setRawInputBroadcastListener(Consumer<byte[]> listener) {
        this.rawInputBroadcastListener = listener;
    }

    /**
     * 设置断线原地重连触发回调
     */
    public void setOnReconnectRequested(Runnable onReconnectRequested) {
        this.onReconnectRequested = onReconnectRequested;
    }

    /**
     * 触发当前终端的原地一键重连
     */
    public void requestInPlaceReconnect() {
        if (reconnecting) {
            return;
        }
        Runnable callback = this.onReconnectRequested;
        if (callback != null) {
            this.reconnecting = true;
            SwingUtilities.invokeLater(this::repaint);
            callback.run();
        }
    }

    public boolean isReconnecting() {
        return reconnecting;
    }

    public void setReconnecting(boolean reconnecting) {
        this.reconnecting = reconnecting;
        SwingUtilities.invokeLater(this::repaint);
    }

    /**
     * 从全局配置同步终端内联自动补全、输出关键字语法高亮与堆外 MMAP 回滚开关
     */
    public void reloadAssistConfig() {
        AppConfig appCfg = AppConfigManager.loadConfig();
        this.inlineAutocompleteEnabled = appCfg.isTerminalInlineAutocomplete();
        this.keywordHighlightEnabled = appCfg.isTerminalKeywordHighlight();
        this.mmapScrollbackEnabled = appCfg.isTerminalMmapScrollbackEnabled();
        this.aiErrorInterceptEnabled = appCfg.getTerminal() != null && appCfg.getTerminal().isAiErrorInterceptEnabled();
        if (!this.aiErrorInterceptEnabled) {
            dismissAiDiagnosticCapsule();
        }
        if (this.mmapScrollbackEnabled && this.mmapScrollbackBuffer == null) {
            try {
                String tag = (config != null && config.getName() != null && !config.getName().isBlank())
                        ? config.getName()
                        : "local";
                this.mmapScrollbackBuffer = MmapScrollbackBuffer.createDefault(tag, appCfg.getTerminalMmapScrollbackMaxMb());
            } catch (Exception e) {
                log.warn("初始化堆外 MMAP 终端回滚缓冲区失败，自动降级为纯内存回滚: {}", e.getMessage());
            }
        }
        if (!this.inlineAutocompleteEnabled) {
            dismissInlineAutocomplete();
        }
    }

    /**
     * 获取当前终端挂载的堆外 MMAP 环形回滚缓冲区。
     *
     * @return 堆外回滚缓冲区实例（未启用时可能为 null）
     */
    public MmapScrollbackBuffer getMmapScrollbackBuffer() {
        return mmapScrollbackBuffer;
    }

    /**
     * 将当前终端堆外环形回滚缓冲区中的全量历史日志导出至指定文件。
     *
     * @param targetFile 导出文件路径
     * @return 导出的总行数
     */
    public int exportScrollbackToFile(Path targetFile) {
        MmapScrollbackBuffer buf = this.mmapScrollbackBuffer;
        return buf != null ? buf.exportToFile(targetFile) : 0;
    }

    public boolean isInlineAutocompleteEnabled() {
        return inlineAutocompleteEnabled;
    }

    public void setInlineAutocompleteEnabled(boolean enabled) {
        this.inlineAutocompleteEnabled = enabled;
        if (!enabled) {
            dismissInlineAutocomplete();
        }
        repaint();
    }

    public boolean isKeywordHighlightEnabled() {
        return keywordHighlightEnabled;
    }

    public void setKeywordHighlightEnabled(boolean enabled) {
        this.keywordHighlightEnabled = enabled;
        repaint();
    }

    /**
     * 判断当前光标跟随式内联自动补全浮窗是否处于可见状态
     */
    public boolean isInlineAutocompleteVisible() {
        if (!inlineAutocompleteEnabled || !isConnected() || reconnecting) {
            return false;
        }
        if (jediTermWidget != null && jediTermWidget.getTerminalTextBuffer() != null
                && jediTermWidget.getTerminalTextBuffer().isUsingAlternateBuffer()) {
            // 处于 vim / htop / less / tmux 等全屏备用缓冲区时自动静默，绝不弹出命令补全浮窗
            return false;
        }
        return inlineCandidates != null && !inlineCandidates.isEmpty();
    }

    public List<CompletionCandidate> getInlineCandidates() {
        return inlineCandidates != null ? Collections.unmodifiableList(inlineCandidates) : List.of();
    }

    public int getSelectedCandidateIndex() {
        return selectedCandidateIndex;
    }

    public String getTrackedCurrentInput() {
        return inputLineTracker.getCurrentInput();
    }

    /**
     * 隐藏内联自动补全浮窗
     */
    public void dismissInlineAutocomplete() {
        boolean hadPopup = inlineCandidates != null && !inlineCandidates.isEmpty();
        this.inlineCandidates = Collections.emptyList();
        this.selectedCandidateIndex = 0;
        this.inlineSelectionTouched = false;
        this.inlinePopupBounds = null;
        this.inlineCandidateRowBounds.clear();
        if (hadPopup) {
            SwingUtilities.invokeLater(this::repaint);
        }
    }

    /**
     * 上下移动内联自动补全选中项
     */
    public void moveInlineSelection(int delta) {
        if (inlineCandidates == null || inlineCandidates.isEmpty()) {
            return;
        }
        int count = Math.min(MAX_INLINE_CANDIDATES, inlineCandidates.size());
        selectedCandidateIndex = (selectedCandidateIndex + delta + count) % count;
        inlineSelectionTouched = true;
        repaint();
    }

    /**
     * 采纳当前高亮的补全候选项并写入 TTY
     */
    public boolean acceptSelectedInlineCompletion() {
        return acceptInlineCompletion(selectedCandidateIndex);
    }

    /**
     * 采纳指定索引的补全候选项并写入 TTY
     */
    public boolean acceptInlineCompletion(int index) {
        List<CompletionCandidate> candidates = inlineCandidates;
        if (candidates == null || index < 0 || index >= candidates.size()) {
            return false;
        }
        CompletionCandidate chosen = candidates.get(index);
        String currentInput = inputLineTracker.getCurrentInput();
        String payload = TerminalInlineCompletionProvider.computeCompletionWriteString(currentInput, chosen);

        dismissInlineAutocomplete();
        inputLineTracker.reset();
        inputLineTracker.feed(chosen.getCommand());

        if (!payload.isEmpty()) {
            byte[] payloadBytes = payload.getBytes(StandardCharsets.UTF_8);
            TerminalStarter starter = jediTermWidget != null ? jediTermWidget.getTerminalStarter() : null;
            if (starter != null) {
                starter.sendString(payload, false);
                dispatchBroadcastBytes(payloadBytes);
            } else if (ttyConnector != null) {
                try {
                    ttyConnector.write(payload);
                    dispatchBroadcastBytes(payloadBytes);
                } catch (IOException e) {
                    log.debug("Failed to write inline completion to TTY: {}", e.getMessage());
                }
            }
        }
        requestFocusInTerminal();
        return true;
    }

    /**
     * 供单元测试模拟用户在终端中输入字符序列以验证内联补全浮窗状态
     */
    public void simulateUserInputForAutocomplete(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        onUserTerminalInput(text, null);
    }

    private void onUserTerminalInput(String text, byte[] rawBytes) {
        if (rawBytes != null && rawBytes.length > 0) {
            dispatchBroadcastBytes(rawBytes);
        }
        if (text == null || text.isEmpty()) {
            return;
        }
        Runnable uiUpdate = () -> {
            if (text.indexOf('\r') >= 0 || text.indexOf('\n') >= 0) {
                String pendingCmd = inputLineTracker.getCurrentInput();
                recordExecutedCommandIfEligible(pendingCmd);
            }
            inputLineTracker.feed(text);
            refreshInlineAutocompleteCandidates();
        };
        if (SwingUtilities.isEventDispatchThread()) {
            uiUpdate.run();
        } else {
            SwingUtilities.invokeLater(uiUpdate);
        }
    }

    private void refreshInlineAutocompleteCandidates() {
        if (!inlineAutocompleteEnabled || !isConnected() || reconnecting
                || (jediTermWidget != null && jediTermWidget.getTerminalTextBuffer() != null
                && jediTermWidget.getTerminalTextBuffer().isUsingAlternateBuffer())) {
            dismissInlineAutocomplete();
            return;
        }
        String currentInput = inputLineTracker.getCurrentInput();
        if (currentInput == null || currentInput.isBlank()) {
            dismissInlineAutocomplete();
            return;
        }
        List<CompletionCandidate> suggestions =
                TerminalInlineCompletionProvider.suggest(currentInput, MAX_INLINE_CANDIDATES);
        if (suggestions.isEmpty()) {
            dismissInlineAutocomplete();
            return;
        }
        this.inlineCandidates = suggestions;
        this.selectedCandidateIndex = 0;
        this.inlineSelectionTouched = false;
        repaint();
    }

    private void recordExecutedCommandIfEligible(String rawCmd) {
        if (rawCmd == null) {
            return;
        }
        String cmd = rawCmd.trim();
        if (cmd.length() < 3 || cmd.length() > 200) {
            return;
        }
        String lower = cmd.toLowerCase(Locale.ROOT);
        if (lower.contains("password") || lower.contains("passwd")
                || lower.contains("secret") || lower.contains("token")) {
            return;
        }
        AppExecutors.virtualIo().execute(() -> {
            try {
                HistoryRepository repo = AppContext.getService(HistoryRepository.class);
                if (repo != null) {
                    repo.addHistory(cmd);
                }
            } catch (Exception e) {
                log.debug("保存终端执行历史记录失败: {}", e.getMessage());
            }
        });
    }

    /**
     * 弹出显示终端 AI 智能诊断浮窗胶囊（防抖并启动 15 秒自动收起定时器）
     *
     * @param match 终端捕获的错误特征模型
     */
    public void showAiDiagnosticCapsule(TerminalErrorMatch match) {
        if (match == null) {
            return;
        }
        this.activeErrorMatch = match;
        if (aiDiagnosticDismissTask != null) {
            aiDiagnosticDismissTask.cancel(false);
        }
        aiDiagnosticDismissTask = AppExecutors.scheduler().schedule(() -> {
            SwingUtilities.invokeLater(() -> {
                this.activeErrorMatch = null;
                this.aiDiagnosticCapsuleBounds = null;
                this.aiDiagnosticDismissBounds = null;
                repaint();
            });
        }, 15, TimeUnit.SECONDS);
        repaint();
    }

    /**
     * 主动关闭收起 AI 诊断气泡
     */
    public void dismissAiDiagnosticCapsule() {
        this.activeErrorMatch = null;
        this.aiDiagnosticCapsuleBounds = null;
        this.aiDiagnosticDismissBounds = null;
        if (aiDiagnosticDismissTask != null) {
            aiDiagnosticDismissTask.cancel(false);
            aiDiagnosticDismissTask = null;
        }
        repaint();
    }

    /**
     * 点击 AI 诊断气泡唤起详细排障交互弹窗
     */
    private void openAiDiagnosticDialog() {
        TerminalErrorMatch match = activeErrorMatch;
        dismissAiDiagnosticCapsule();
        if (match == null) {
            return;
        }
        Window win = SwingUtilities.getWindowAncestor(this);
        AiDiagnosticService aiService;
        try {
            aiService = AppContext.getService(AiDiagnosticService.class);
            if (aiService == null) {
                aiService = new AiDiagnosticService();
            }
        } catch (Exception ignored) {
            aiService = new AiDiagnosticService();
        }
        AiDiagnosticDialog dialog = new AiDiagnosticDialog(win, match, aiService, this::insertDraftCommand);
        dialog.setVisible(true);
    }

    /**
     * 向终端输入行填入建议修复命令草稿（不带回车，供用户确认或微调）
     *
     * @param command 待填入的命令文本
     */
    public void insertDraftCommand(String command) {
        if (ttyConnector != null && command != null && !command.isEmpty()) {
            try {
                ttyConnector.write(command.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                log.error("写入建议命令草稿至终端 TTY 失败: {}", e.getMessage(), e);
            }
        }
    }

    /**
     * 获取终端错误拦截器实例。
     *
     * @return 错误拦截器
     */
    public TerminalErrorInterceptor getErrorInterceptor() {
        return errorInterceptor;
    }

    /**
     * 获取当前处于活跃展示状态的 AI 诊断错误模型。
     *
     * @return 错误模型
     */
    public TerminalErrorMatch getActiveErrorMatch() {
        return activeErrorMatch;
    }

    private void dispatchBroadcastBytes(byte[] bytes) {
        Consumer<byte[]> listener = rawInputBroadcastListener;
        if (listener != null && bytes != null && bytes.length > 0
                && !Boolean.TRUE.equals(BROADCAST_DISPATCHING.get())) {
            BROADCAST_DISPATCHING.set(true);
            try {
                listener.accept(bytes);
            } finally {
                BROADCAST_DISPATCHING.set(false);
            }
        }
    }

    /**
     * 包装底层 TtyConnector，在 EDT 键盘/IME/粘贴写入时无感分流至多终端键盘广播监听器
     */
    private TtyConnector wrapTtyConnector(TtyConnector delegate) {
        if (delegate == null || delegate instanceof BroadcastAwareTtyConnector) {
            return delegate;
        }
        return new BroadcastAwareTtyConnector(delegate);
    }

    private class BroadcastAwareTtyConnector implements TtyConnector {
        private final TtyConnector delegate;

        BroadcastAwareTtyConnector(TtyConnector delegate) {
            this.delegate = delegate;
        }

        @Override
        public int read(char[] buf, int offset, int length) throws IOException {
            int n = delegate.read(buf, offset, length);
            if (n > 0) {
                MmapScrollbackBuffer scrollback = mmapScrollbackBuffer;
                if (scrollback != null && mmapScrollbackEnabled) {
                    scrollback.appendTextChunk(buf, offset, n);
                }
                SessionCastRecorder rec = castRecorder;
                if (rec != null && rec.isRecording()) {
                    rec.recordOutput(buf, offset, n);
                }
                TerminalErrorInterceptor interceptor = errorInterceptor;
                if (interceptor != null && aiErrorInterceptEnabled) {
                    interceptor.feedChunk(buf, offset, n);
                }
            }
            return n;
        }

        @Override
        public void write(byte[] bytes) throws IOException {
            delegate.write(bytes);
            dispatchBroadcastIfNeeded(bytes);
        }

        @Override
        public void write(String string) throws IOException {
            delegate.write(string);
            if (string != null && !string.isEmpty()) {
                dispatchBroadcastIfNeeded(string.getBytes(StandardCharsets.UTF_8));
            }
        }

        private void dispatchBroadcastIfNeeded(byte[] bytes) {
            Consumer<byte[]> listener = rawInputBroadcastListener;
            if (listener != null && bytes != null && bytes.length > 0
                    && SwingUtilities.isEventDispatchThread()
                    && !Boolean.TRUE.equals(BROADCAST_DISPATCHING.get())) {
                BROADCAST_DISPATCHING.set(true);
                try {
                    listener.accept(bytes);
                } finally {
                    BROADCAST_DISPATCHING.set(false);
                }
            }
        }

        @Override
        public boolean isConnected() {
            return delegate.isConnected();
        }

        @Override
        public void resize(TermSize termSize) {
            delegate.resize(termSize);
        }

        @Override
        public int waitFor() throws InterruptedException {
            return delegate.waitFor();
        }

        @Override
        public boolean ready() throws IOException {
            return delegate.ready();
        }

        @Override
        public String getName() {
            return delegate.getName();
        }

        @Override
        public void close() {
            delegate.close();
        }
    }

    /**
     * 关闭终端并释放资源（按正确依赖倒序释放：JediTerm模拟器 -> TTY管道与通道 -> 底层连接/SSH服务）。
     */
    public void close() {
        inputLineTracker.reset();
        dismissInlineAutocomplete();
        // 1. 先优雅停止 JediTerm 运行会话，停止终端调度器，防止后续从流中继续读取或渲染
        if (jediTermWidget != null) {
            try {
                jediTermWidget.stop();
            } catch (Exception e) {
                log.debug("停止 jediTermWidget 异常: {}", e.getMessage());
            }
            try {
                jediTermWidget.close();
            } catch (Exception e) {
                log.debug("关闭 jediTermWidget 异常: {}", e.getMessage());
            }
        }
        // 2. 释放 TTY 管道流与通道，立即打破管道流，解除任何阻塞在 reader.read() 的线程
        if (ttyConnector != null) {
            try {
                ttyConnector.close();
            } catch (Exception e) {
                log.warn("Error closing ttyConnector", e);
            }
        }
        // 3. 断开底层连接与 SSH 服务（内部均为异步安全断开，零阻塞 EDT）
        if (terminalConnection != null) {
            try {
                terminalConnection.disconnect();
            } catch (Exception e) {
                log.warn("Error disconnecting terminalConnection", e);
            }
        }
        if (sshService != null) {
            try {
                sshService.disconnect();
            } catch (Exception e) {
                log.warn("Error disconnecting sshService", e);
            }
        }
        MmapScrollbackBuffer scrollback = this.mmapScrollbackBuffer;
        this.mmapScrollbackBuffer = null;
        if (scrollback != null) {
            try {
                scrollback.close();
            } catch (Exception e) {
                log.debug("关闭堆外 MMAP 回滚缓冲区异常: {}", e.getMessage());
            }
        }
        stopRecording();
        // 4. 注销全局事件总线订阅与壁纸变更监听器，杜绝静态根对象导致的永久内存泄漏
        if (appConfigSubscription != null) {
            appConfigSubscription.unsubscribe();
            appConfigSubscription = null;
        }
        if (wallpaperChangeListener != null) {
            TerminalWallpaperRenderer.getInstance().removeChangeListener(wallpaperChangeListener);
            wallpaperChangeListener = null;
        }
    }

    /**
     * 启动当前会话全景录像（Asciinema v2 .cast 格式）
     *
     * @return 录像生成的目标文件路径
     */
    public synchronized Path startRecording() {
        if (castRecorder != null && castRecorder.isRecording()) {
            return castRecorder.getRecordingFile();
        }
        String tag = (config != null && config.getName() != null && !config.getName().isBlank())
                ? config.getName()
                : "local";
        int cols = getTerminalColumns();
        int rows = getTerminalRows();
        this.castRecorder = SessionCastRecorder.createDefault(tag, cols, rows);
        this.castRecorder.start();
        if (recordingRepaintTask == null || recordingRepaintTask.isDone()) {
            recordingRepaintTask = AppExecutors.scheduler().scheduleAtFixedRate(
                    () -> SwingUtilities.invokeLater(this::repaint), 1, 1, TimeUnit.SECONDS);
        }
        SwingUtilities.invokeLater(this::repaint);
        return castRecorder.getRecordingFile();
    }

    /**
     * 停止当前会话录像并完整落盘
     *
     * @return 录像文件路径（若未在录制则返回 null）
     */
    public synchronized Path stopRecording() {
        if (recordingRepaintTask != null) {
            recordingRepaintTask.cancel(true);
            recordingRepaintTask = null;
        }
        if (castRecorder != null) {
            Path file = castRecorder.getRecordingFile();
            castRecorder.stop();
            castRecorder.close();
            castRecorder = null;
            SwingUtilities.invokeLater(this::repaint);
            return file;
        }
        return null;
    }

    /**
     * 判断当前会话是否正处于录像状态
     */
    public boolean isRecording() {
        return castRecorder != null && castRecorder.isRecording();
    }

    /**
     * 获取当前挂载的会话录制器实例
     */
    public SessionCastRecorder getCastRecorder() {
        return castRecorder;
    }

    /**
     * 获取底层 JediTerm JediTermWidget
     */
    public JediTermWidget getTerminalWidget() {
        return jediTermWidget;
    }

    /**
     * 获取底层 JediTerm TerminalPanel
     */
    public TerminalPanel getTerminalPanel() {
        return jediTermWidget != null ? jediTermWidget.getTerminalPanel() : null;
    }

    /**
     * 获取会话配置
     */
    public SessionConfig getSessionConfig() {
        return config;
    }

    /**
     * 获取统一终端连接
     */
    public TerminalConnection getTerminalConnection() {
        return terminalConnection;
    }

    /**
     * 获取 SSH 服务
     */
    public SshService getSshService() {
        if (sshService != null) {
            return sshService;
        }
        if (terminalConnection != null && terminalConnection.getNativeHandle() instanceof SshService) {
            return (SshService) terminalConnection.getNativeHandle();
        }
        return null;
    }

    /**
     * 请求焦点
     */
    public void requestFocusInTerminal() {
        SwingUtilities.invokeLater(() -> {
            // 若当前终端位于平铺卡片中且该卡片已处于非激活状态，绝不执行延迟抢焦，防止多卡片 invokeLater 相互抢焦引发死循环
            TerminalTileCard parentCard = (TerminalTileCard) SwingUtilities.getAncestorOfClass(TerminalTileCard.class, this);
            if (parentCard != null && !parentCard.isActive()) {
                return;
            }
            if (jediTermWidget != null) {
                TerminalPanel tp = jediTermWidget.getTerminalPanel();
                if (tp != null) {
                    boolean connected = isConnected();
                    tp.setCursorVisible(connected);
                    applyCursorConfig(tp);
                    if (!tp.isFocusOwner()) {
                        tp.requestFocusInWindow();
                    }
                    tp.repaint();
                } else if (!jediTermWidget.isFocusOwner()) {
                    jediTermWidget.requestFocusInWindow();
                }
            }
        });
    }

    /**
     * 判断当前终端是否处于连接状态
     *
     * @return true 若处于已连接状态，否则 false
     */
    public boolean isConnected() {
        if (terminalConnection != null) {
            return terminalConnection.isConnected();
        }
        if (ttyConnector instanceof SshTtyConnector sshTty) {
            return sshTty.isConnected();
        }
        if (sshService != null && sshService.getSession() != null) {
            return sshService.getSession().isOpen();
        }
        if (ttyConnector != null) {
            return ttyConnector.isConnected();
        }
        return false;
    }

    /**
     * 重连前准备：提前释放旧连接与停止终端运行会话，防止多线程竞争死锁与重连闪烁
     */
    public void prepareForReconnect() {
        this.reconnecting = true;
        SwingUtilities.invokeLater(this::repaint);
        if (this.ttyConnector != null) {
            try {
                this.ttyConnector.close();
            } catch (Exception e) {
                log.trace("重连准备关闭 ttyConnector 异常: {}", e.getMessage());
            }
        }
        if (this.jediTermWidget != null) {
            try {
                this.jediTermWidget.stop();
            } catch (Exception e) {
                log.trace("重连准备停止 jediTermWidget 异常: {}", e.getMessage());
            }
        }
        if (this.terminalConnection != null) {
            try {
                this.terminalConnection.disconnect();
            } catch (Exception e) {
                log.trace("重连准备断开 terminalConnection 异常: {}", e.getMessage());
            }
        }
        if (this.sshService != null) {
            try {
                this.sshService.disconnect();
            } catch (Exception e) {
                log.trace("重连准备断开 sshService 异常: {}", e.getMessage());
            }
        }
    }

    /**
     * 原地重新连接统一终端连接
     *
     * @param newConnection 新建立的终端连接策略实例
     */
    public void reconnect(TerminalConnection newConnection) {
        if (this.terminalConnection != null && this.terminalConnection != newConnection) {
            try {
                this.terminalConnection.disconnect();
            } catch (Exception e) {
                log.trace("断开旧 terminalConnection 异常: {}", e.getMessage());
            }
        }
        this.terminalConnection = newConnection;
        SshService newSsh = (newConnection != null && newConnection.getNativeHandle() instanceof SshService)
                ? (SshService) newConnection.getNativeHandle()
                : null;
        TtyConnector newConnector = newConnection != null ? newConnection.getTtyConnector() : null;
        reconnect(newSsh, newConnector);
    }

    /**
     * 原地重新连接（用于 SSH 断线重连与会话复用）
     *
     * @param newSshService 新建立的 SSH 服务实例
     * @param newConnector  新建立的 TTY 连接器
     */
    public void reconnect(SshService newSshService, TtyConnector newConnector) {
        if (this.sshService != null && this.sshService != newSshService) {
            try {
                this.sshService.disconnect();
            } catch (Exception e) {
                log.trace("断开旧 sshService 异常: {}", e.getMessage());
            }
        }
        if (this.ttyConnector != null && this.ttyConnector != newConnector) {
            try {
                this.ttyConnector.close();
            } catch (Exception e) {
                log.trace("关闭旧 ttyConnector 异常: {}", e.getMessage());
            }
        }
        this.sshService = newSshService;
        this.ttyConnector = newConnector;
        this.reconnecting = false;
        this.inputLineTracker.reset();
        dismissInlineAutocomplete();
        SwingUtilities.invokeLater(() -> {
            if (jediTermWidget != null) {
                TerminalPanel tp = jediTermWidget.getTerminalPanel();
                if (tp != null) {
                    // 清理此前注册的自定义 KeyListener，防止每次重连重复叠加按键监听
                    cleanCustomKeyListeners(tp);
                }
                jediTermWidget.setTtyConnector(wrapTtyConnector(newConnector));
                jediTermWidget.start();
                if (tp != null) {
                    tp.setCursorVisible(true);
                    applyCursorConfig(tp);
                    tp.repaint();
                }
                requestFocusInTerminal();
            }
        });
    }

    /**
     * 重新连接（用于 SSH 断线重连）
     */
    public void reconnect(TtyConnector newConnector) {
        reconnect(this.sshService, newConnector);
    }

    /**
     * 清理 TerminalPanel 内部累积的自定义按键监听器，防止每次重连重复叠加
     */
    private void cleanCustomKeyListeners(TerminalPanel panel) {
        if (panel == null) return;
        try {
            Field field = TerminalPanel.class.getDeclaredField("myCustomKeyListeners");
            field.setAccessible(true);
            Object listObj = field.get(panel);
            if (listObj instanceof List<?> list) {
                list.clear();
            }
        } catch (Exception e) {
            log.debug("Failed to clean custom key listeners: {}", e.getMessage());
        }
    }

    /**
     * 绑定点击获得焦点监听器
     */
    private void setupClickToFocus(Component c) {
        if (c == null) return;
        c.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInTerminal();
            }
        });
    }

    /**
     * 根据系统设置应用终端光标形状与闪烁配置
     */
    private void applyCursorConfig(TerminalPanel panel) {
        if (panel == null) return;
        AppConfig appConfig = AppConfigManager.loadConfig();
        boolean blink = appConfig.isTerminalCursorBlink();
        String shapeStr = appConfig.getTerminalCursorShape();
        CursorShape shape;
        if ("UNDERLINE".equalsIgnoreCase(shapeStr)) {
            shape = blink ? CursorShape.BLINK_UNDERLINE : CursorShape.STEADY_UNDERLINE;
        } else if ("VERTICAL_BAR".equalsIgnoreCase(shapeStr)) {
            shape = blink ? CursorShape.BLINK_VERTICAL_BAR : CursorShape.STEADY_VERTICAL_BAR;
        } else {
            shape = blink ? CursorShape.BLINK_BLOCK : CursorShape.STEADY_BLOCK;
        }
        panel.setDefaultCursorShape(shape);
        panel.setCursorShape(shape);
        panel.setBlinkingPeriod(blink ? 505 : 0);
        panel.setCursorVisible(true);
    }

    /**
     * 获取终端当前列数
     */
    public int getTerminalColumns() {
        if (jediTermWidget != null && jediTermWidget.getTerminalPanel() != null) {
            TermSize size = jediTermWidget.getTerminalPanel().getTerminalSizeFromComponent();
            if (size != null && size.getColumns() > 0) {
                return size.getColumns();
            }
        }
        return 120;
    }

    /**
     * 获取终端当前行数
     */
    public int getTerminalRows() {
        if (jediTermWidget != null && jediTermWidget.getTerminalPanel() != null) {
            TermSize size = jediTermWidget.getTerminalPanel().getTerminalSizeFromComponent();
            if (size != null && size.getRows() > 0) {
                return size.getRows();
            }
        }
        return 40;
    }

    /**
     * 在终端文本缓冲区中执行内容搜索并高亮显示所有匹配项
     *
     * @param pattern   搜索关键词
     * @param matchCase 是否区分大小写
     * @return 搜索结果对象
     */
    public SubstringFinder.FindResult search(String pattern, boolean matchCase) {
        if (pattern == null || pattern.isEmpty() || jediTermWidget == null) {
            clearSearch();
            return null;
        }
        TerminalTextBuffer textBuffer = jediTermWidget.getTerminalTextBuffer();
        if (textBuffer == null) {
            clearSearch();
            return null;
        }
        SubstringFinder finder = new SubstringFinder(pattern, !matchCase);
        try {
            textBuffer.processHistoryAndScreenLines(-textBuffer.getHistoryLinesCount(), -1, new StyledTextConsumer() {
                @Override
                public void consume(int x, int y, TextStyle style, CharBuffer characters, int startRow) {
                    int offset = 0;
                    int length = characters.length();
                    CharBuffer cb = characters;
                    if (cb instanceof SubCharBuffer subCharBuffer) {
                        cb = subCharBuffer.getParent();
                        offset = subCharBuffer.getOffset();
                    }
                    for (int i = offset; i < offset + length; i++) {
                        finder.nextChar(x, y - startRow, cb, i);
                    }
                }

                @Override
                public void consumeNul(int x, int y, int nulIndex, TextStyle style, CharBuffer characters, int startRow) {
                    // 忽略空字符
                }

                @Override
                public void consumeQueue(int x, int y, int nulIndex, int startRow) {
                    // 忽略排队
                }
            });
        } catch (Exception e) {
            log.debug("search processHistoryAndScreenLines caught exception: ", e);
        }
        SubstringFinder.FindResult result = finder.getResult();
        TerminalPanel panel = jediTermWidget.getTerminalPanel();
        if (panel != null) {
            panel.setFindResult(result);
            if (result != null && !result.getItems().isEmpty() && result.selectedItem() == null) {
                panel.selectNextFindResultItem();
            }
            panel.repaint();
        }
        return result;
    }

    /**
     * 跳转至下一个匹配项
     *
     * @return 当前选中的匹配项索引（从 1 开始，0 表示无选中）
     */
    public int selectNextFindResultItem() {
        if (jediTermWidget == null) return 0;
        TerminalPanel panel = jediTermWidget.getTerminalPanel();
        if (panel != null) {
            panel.selectNextFindResultItem();
            panel.repaint();
            return getFindResultSelectedIndex();
        }
        return 0;
    }

    /**
     * 跳转至上一个匹配项
     *
     * @return 当前选中的匹配项索引（从 1 开始，0 表示无选中）
     */
    public int selectPrevFindResultItem() {
        if (jediTermWidget == null) return 0;
        TerminalPanel panel = jediTermWidget.getTerminalPanel();
        if (panel != null) {
            panel.selectPrevFindResultItem();
            panel.repaint();
            return getFindResultSelectedIndex();
        }
        return 0;
    }

    /**
     * 清除搜索高亮状态
     */
    public void clearSearch() {
        if (jediTermWidget != null) {
            TerminalPanel panel = jediTermWidget.getTerminalPanel();
            if (panel != null) {
                panel.setFindResult(null);
                panel.repaint();
            }
        }
    }

    /**
     * 获取当前选中匹配项的 1-based 索引
     *
     * @return 选中项序号
     */
    public int getFindResultSelectedIndex() {
        if (jediTermWidget == null) return 0;
        TerminalPanel panel = jediTermWidget.getTerminalPanel();
        if (panel == null) return 0;
        SubstringFinder.FindResult result = panel.getFindResult();
        if (result == null || result.getItems().isEmpty() || result.selectedItem() == null) {
            return 0;
        }
        List<?> items = result.getItems();
        int idx = items.indexOf(result.selectedItem());
        return idx >= 0 ? idx + 1 : 0;
    }

    /**
     * 获取总匹配项数量
     *
     * @return 匹配总数
     */
    public int getFindResultTotalCount() {
        if (jediTermWidget == null) return 0;
        TerminalPanel panel = jediTermWidget.getTerminalPanel();
        if (panel == null) return 0;
        SubstringFinder.FindResult result = panel.getFindResult();
        return (result != null && result.getItems() != null) ? result.getItems().size() : 0;
    }

    /**
     * 判断当前是否启用了有效的终端壁纸
     */
    public boolean hasWallpaper() {
        return TerminalWallpaperRenderer.getInstance().hasWallpaper() ||
                TerminalWallpaperRenderer.getInstance().hasWallpaperConfigured();
    }

    /**
     * 重新从全局配置加载终端背景壁纸
     */
    public void reloadWallpaperConfig() {
        TerminalWallpaperRenderer.getInstance().reloadWallpaperConfig();
        applyTheme();
    }

    public String getWallpaperPath() {
        return TerminalWallpaperRenderer.getInstance().getWallpaperPath();
    }

    public float getWallpaperOpacity() {
        return TerminalWallpaperRenderer.getInstance().getWallpaperOpacity();
    }

    public String getWallpaperStyle() {
        return TerminalWallpaperRenderer.getInstance().getWallpaperStyle();
    }

    public BufferedImage getWallpaperImage() {
        return TerminalWallpaperRenderer.getInstance().getWallpaperImage();
    }

    /**
     * 在终端视口绘制背景壁纸及高对比度半透明遮罩（向后兼容调用）
     */
    public void paintWallpaper(Graphics g, int w, int h) {
        TerminalWallpaperRenderer.getInstance().paintWallpaper(g, w, h, 0, isDarkTheme);
    }
}
