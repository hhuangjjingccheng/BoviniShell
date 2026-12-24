package com.jgl.bovinishell.ui;

import com.jediterm.core.util.TermSize;
import com.jediterm.terminal.CursorShape;
import com.pty4j.PtyProcess;
import com.pty4j.PtyProcessBuilder;
import com.jgl.bovinishell.connection.impl.LocalConnectionProvider;
import com.jgl.bovinishell.connection.impl.PtyProcessTtyConnector;
import com.jgl.bovinishell.connection.impl.SerialConnection;
import com.jgl.bovinishell.ui.serial.SerialControlStripPanel;
import com.jediterm.terminal.RequestOrigin;
import com.jediterm.terminal.StyledTextConsumer;
import com.jediterm.terminal.SubstringFinder;
import com.jediterm.terminal.TerminalColor;
import com.jediterm.terminal.TerminalDataStream;
import com.jediterm.terminal.TerminalStarter;
import com.jediterm.terminal.TextStyle;
import com.jediterm.terminal.TtyBasedArrayDataStream;
import com.jediterm.terminal.TtyConnector;
import com.jediterm.terminal.util.CharUtils;
import com.jediterm.terminal.model.CharBuffer;
import com.jediterm.terminal.model.JediTerminal;
import com.jediterm.terminal.model.StyleState;
import com.jediterm.terminal.model.SubCharBuffer;
import com.jediterm.terminal.model.TerminalLine;
import com.jediterm.terminal.model.TerminalTextBuffer;
import com.jediterm.terminal.ui.JediTermWidget;
import com.jediterm.terminal.ui.TerminalAction;
import com.jediterm.terminal.ui.TerminalActionPresentation;
import com.jediterm.terminal.ui.TerminalPanel;
import com.jediterm.terminal.ui.settings.DefaultSettingsProvider;
import com.jediterm.terminal.ui.settings.SettingsProvider;
import com.jgl.bovinishell.ai.TerminalErrorInterceptor;
import com.jgl.bovinishell.ai.TerminalErrorMatch;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.config.TerminalConfig;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.ui.terminal.TerminalAiDiagnosticBadge;
import com.jgl.bovinishell.ui.terminal.TerminalAutocompleteController;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.HistoryRepository;
import com.jgl.bovinishell.recording.SessionCastRecorder;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ssh.SshTtyConnector;
import com.jgl.bovinishell.terminal.buffer.MmapScrollbackBuffer;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.core.event.TerminalWrapModeChangedEvent;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.components.TerminalTileCard;
import com.jgl.bovinishell.ui.terminal.TerminalInlineCompletionProvider.CompletionCandidate;
import com.jgl.bovinishell.ui.terminal.TerminalKeywordHighlighter;
import com.jgl.bovinishell.ui.terminal.TerminalSelectionColorResolver;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.formdev.flatlaf.util.Graphics2DProxy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
import java.awt.Shape;
import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.InputEvent;
import java.awt.event.InputMethodEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

/**
 * Swing 原生终端面板，直接使用 JediTerm 的 JediTermWidget，
 * <p>
 * 不再通过 JavaFX SwingNode 桥接。
 */

public class SwingTerminalPanel extends JPanel implements ThemeRefreshable {
    private static final Logger log = LoggerFactory.getLogger(SwingTerminalPanel.class);
    public static final int MIN_TERMINAL_FONT_SIZE = 8;
    public static final int MAX_TERMINAL_FONT_SIZE = 36;
    static final int NO_WRAP_VIRTUAL_COLUMNS = 512;
    private static final int TERMINAL_BASE_INSET_X = 4;
    private static volatile Integer runtimeFontSizeOverride = null;
    private static volatile boolean globalNoWrapLocked = false;
    private static final ThreadLocal<Boolean> BROADCAST_DISPATCHING = ThreadLocal.withInitial(() -> false);

    private static final int MAX_INLINE_CANDIDATES = 6;

    private final JediTermWidget jediTermWidget;
    private TerminalHorizontalViewport horizontalViewport;
    private final JScrollBar horizontalScrollBar;
    private volatile boolean noWrapLocked = globalNoWrapLocked;
    private volatile int horizontalScrollOffsetPx = 0;
    private int lastHScrollMax = -1;
    private int lastHScrollExtent = -1;
    private final AtomicBoolean hScrollSyncScheduled = new AtomicBoolean(false);
    private SettingsProvider terminalSettingsProvider;
    private final SessionConfig config;
    private SshService sshService;
    private TtyConnector ttyConnector;
    private TerminalConnection terminalConnection;
    private volatile boolean isDarkTheme;
    private final TerminalColor dynamicDefaultForeground = new TerminalColor(() ->
            ThemeUtils.isDark()
                    ? new com.jediterm.core.Color(223, 225, 229)
                    : new com.jediterm.core.Color(30, 30, 30));
    private final TerminalColor dynamicDefaultBackground = new TerminalColor(() -> {
        if (hasWallpaper() || isAncestorCardPanel()) {
            return new com.jediterm.core.Color(0, 0, 0, 0);
        }
        Color panelBg = ThemeUtils.isDark() ? ThemeUtils.getCardBackgroundColor() : Color.WHITE;
        return new com.jediterm.core.Color(panelBg.getRed(), panelBg.getGreen(), panelBg.getBlue());
    });
    private final TextStyle dynamicDefaultStyle = new TextStyle(dynamicDefaultForeground, dynamicDefaultBackground);
    private Consumer<byte[]> rawInputBroadcastListener;
    private Runnable onReconnectRequested;
    private Runnable onFindRequested;
    private volatile boolean reconnecting = false;
    private Rectangle reconnectBannerBounds = null;

    // 终端内联自动补全控制器与 AI 排障诊断徽标组件
    private final TerminalAutocompleteController autocompleteController;
    private final TerminalAiDiagnosticBadge aiDiagnosticBadge;
    private volatile boolean keywordHighlightEnabled = true;
    private volatile boolean mmapScrollbackEnabled = true;
    private volatile MmapScrollbackBuffer mmapScrollbackBuffer;
    private volatile SessionCastRecorder castRecorder;
    private final ReentrantLock recordingLock = new ReentrantLock();
    private ScheduledFuture<?> recordingRepaintTask;
    private final TerminalErrorInterceptor errorInterceptor = new TerminalErrorInterceptor();
    private SerialControlStripPanel serialControlStrip;
    private EventBusManager.Subscription appConfigSubscription = null;
    private EventBusManager.Subscription wrapModeSubscription = null;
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
        if (connection != null && connection.getNativeHandle() instanceof SerialConnection serialConn) {
            this.serialControlStrip = new SerialControlStripPanel(serialConn);
            add(this.serialControlStrip, BorderLayout.NORTH);
        }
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

        this.autocompleteController = new TerminalAutocompleteController(new TerminalAutocompleteController.Host() {
            @Override
            public boolean isConnected() {
                return SwingTerminalPanel.this.isConnected();
            }

            @Override
            public boolean isReconnecting() {
                return SwingTerminalPanel.this.reconnecting;
            }

            @Override
            public boolean isUsingAlternateBuffer() {
                if (jediTermWidget == null || jediTermWidget.getTerminalTextBuffer() == null) {
                    return false;
                }
                TerminalTextBuffer buffer = jediTermWidget.getTerminalTextBuffer();
                buffer.lock();
                try {
                    return buffer.isUsingAlternateBuffer();
                } finally {
                    buffer.unlock();
                }
            }

            @Override
            public void sendPayload(String payload) {
                SwingTerminalPanel.this.sendTerminalPayload(payload);
            }

            @Override
            public void dispatchBroadcastBytes(byte[] rawBytes) {
                SwingTerminalPanel.this.dispatchBroadcastBytes(rawBytes);
            }

            @Override
            public void repaint() {
                SwingTerminalPanel.this.repaint();
            }

            @Override
            public void setCursor(Cursor cursor) {
                TerminalPanel tp = jediTermWidget != null ? jediTermWidget.getTerminalPanel() : null;
                if (tp != null) {
                    tp.setCursor(cursor);
                }
            }

            @Override
            public void requestFocus() {
                SwingTerminalPanel.this.requestFocusInTerminal();
            }

            @Override
            public void recordExecutedCommand(String rawCmd) {
                SwingTerminalPanel.this.recordExecutedCommandIfEligible(rawCmd);
            }
        });

        this.aiDiagnosticBadge = new TerminalAiDiagnosticBadge(new TerminalAiDiagnosticBadge.Host() {
            @Override
            public Window getWindowAncestor() {
                return SwingUtilities.getWindowAncestor(SwingTerminalPanel.this);
            }

            @Override
            public void insertDraftCommand(String command) {
                SwingTerminalPanel.this.insertDraftCommand(command);
            }

            @Override
            public void repaint() {
                SwingTerminalPanel.this.repaint();
            }

            @Override
            public void setCursor(Cursor cursor) {
                TerminalPanel tp = jediTermWidget != null ? jediTermWidget.getTerminalPanel() : null;
                if (tp != null) {
                    tp.setCursor(cursor);
                }
            }
        });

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

        // 底部横向滚动条：仅在右侧锁图标处于「关锁（不自动换行）」状态时显示，支持鼠标拖动与 Shift/双指横向滑动
        horizontalScrollBar = new JScrollBar(JScrollBar.HORIZONTAL);
        ScrollBarUtils.applyIdeaScrollBar(horizontalScrollBar);
        horizontalScrollBar.setUnitIncrement(24);
        horizontalScrollBar.setBlockIncrement(160);
        horizontalScrollBar.setVisible(noWrapLocked);
        horizontalScrollBar.addAdjustmentListener(e -> {
            int newOffset = Math.max(0, e.getValue());
            if (newOffset != horizontalScrollOffsetPx) {
                horizontalScrollOffsetPx = newOffset;
                updateTerminalPanelBounds();
                if (horizontalViewport != null) {
                    horizontalViewport.repaint();
                }
                TerminalPanel tp = getTerminalPanel();
                if (tp != null) {
                    tp.repaint();
                }
            }
        });
        add(horizontalScrollBar, BorderLayout.SOUTH);

        // 绑定点击聚焦监听，确保用户点击终端任意区域立即激活光标闪烁与焦点
        setupClickToFocus(this);
        setupClickToFocus(jediTermWidget);
        if (horizontalViewport != null) {
            setupClickToFocus(horizontalViewport);
        }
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
            if (!aiDiagnosticBadge.isEnabled()) {
                return;
            }
            SwingUtilities.invokeLater(() -> aiDiagnosticBadge.show(match));
        });
        this.wallpaperChangeListener = this::applyTheme;
        AreaWallpaperRenderer.forArea(AreaType.TERMINAL).addWeakChangeListener(this, wallpaperChangeListener);
        this.appConfigSubscription = EventBusManager.subscribeWeak(this, AppConfigChangedEvent.class, event -> {
            runtimeFontSizeOverride = null;
            SwingUtilities.invokeLater(() -> {
                reloadAssistConfig();
                reloadWallpaperConfig();
                refreshFontAndCursor();
                applyTheme();
            });
        });
        this.wrapModeSubscription = EventBusManager.subscribeWeak(this, TerminalWrapModeChangedEvent.class, event -> {
            if (event != null) {
                boolean locked = event.isNoWrapLocked();
                if (SwingUtilities.isEventDispatchThread()) {
                    setNoWrapLocked(locked);
                } else {
                    SwingUtilities.invokeLater(() -> setNoWrapLocked(locked));
                }
            }
        });
    }

    /**
     * 获取全局终端「不自动换行（关锁）」状态（默认 false = 开锁自动换行）。
     */
    public static boolean isGlobalNoWrapLocked() {
        return globalNoWrapLocked;
    }

    /**
     * 设置全局终端「不自动换行（关锁）」状态，新创建的终端实例将自动继承该状态。
     */
    public static void setGlobalNoWrapLocked(boolean locked) {
        globalNoWrapLocked = locked;
    }

    /**
     * 返回当前终端面板是否处于关锁（不自动换行 + 底部横向滚动条）模式。
     */
    public boolean isNoWrapLocked() {
        return noWrapLocked;
    }

    /**
     * 切换当前终端面板的换行锁定模式：
     * <ul>
     *   <li>{@code false}（开锁）：终端字符按视口宽度自动换行，隐藏底部横向滚动条；</li>
     *   <li>{@code true}（关锁）：终端列宽扩展至 {@value #NO_WRAP_VIRTUAL_COLUMNS} 列禁止自动折行，显示底部横向滚动条支持左右滑动。</li>
     * </ul>
     */
    public void setNoWrapLocked(boolean locked) {
        boolean changed = (this.noWrapLocked != locked);
        this.noWrapLocked = locked;
        if (!locked) {
            this.horizontalScrollOffsetPx = 0;
            this.lastHScrollMax = -1;
            this.lastHScrollExtent = -1;
            if (horizontalScrollBar != null) {
                horizontalScrollBar.setValues(0, 1, 0, 1);
                horizontalScrollBar.setVisible(false);
            }
        } else if (horizontalScrollBar != null) {
            horizontalScrollBar.setVisible(true);
        }
        updateTerminalPanelBounds();
        if (changed) {
            refreshFontAndCursor();
        }
        if (locked) {
            syncHorizontalScrollBarRange();
        }
        revalidate();
        repaint();
    }

    private void updateTerminalPanelBounds() {
        if (horizontalViewport != null) {
            horizontalViewport.updateChildBounds();
        }
    }

    /**
     * 水平滚动裁剪视口容器：
     * <ul>
     *   <li>开锁时将 {@link BoviniTerminalPanel} 精确贴合视口 {@code (0, 0, viewportW, viewportH)}；</li>
     *   <li>关锁时赋予 {@link BoviniTerminalPanel} 完整虚拟列宽并按 {@code -horizontalScrollOffsetPx} 平移，
     *   使 JediTerm {@code TerminalPanel.drawCharacters} 内部 {@code xCoord >= 0 && xCoord <= getWidth()} 与
     *   鼠标点击/选区/超链接坐标全部保持原生正向无损，彻底根除负 inset 导致左侧整段文字被截断丢失的问题。</li>
     * </ul>
     */
    private class TerminalHorizontalViewport extends JPanel {
        private final TerminalPanel terminalPanel;

        TerminalHorizontalViewport(TerminalPanel terminalPanel) {
            super(null);
            this.terminalPanel = terminalPanel;
            setOpaque(false);
            setBackground(new Color(0, 0, 0, 0));
            setFocusable(false);
            setBorder(BorderFactory.createEmptyBorder());
            add(terminalPanel);
            addComponentListener(new ComponentAdapter() {
                @Override
                public void componentResized(ComponentEvent e) {
                    updateChildBounds();
                    if (noWrapLocked) {
                        syncHorizontalScrollBarRange();
                    }
                }
            });
        }

        void updateChildBounds() {
            int viewportW = Math.max(0, getWidth());
            int viewportH = Math.max(0, getHeight());
            if (!noWrapLocked) {
                terminalPanel.setBounds(0, 0, viewportW, viewportH);
            } else {
                int charW = (terminalPanel instanceof BoviniTerminalPanel btp) ? btp.getCharPixelWidth() : 8;
                int virtualW = Math.max(Math.max(viewportW, lastHScrollMax),
                        TERMINAL_BASE_INSET_X + NO_WRAP_VIRTUAL_COLUMNS * charW + 16);
                int offset = Math.max(0, horizontalScrollOffsetPx);
                terminalPanel.setBounds(-offset, 0, virtualW, viewportH);
            }
        }

        @Override
        public void doLayout() {
            updateChildBounds();
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(0, 0);
        }

        @Override
        public Dimension getPreferredSize() {
            if (noWrapLocked) {
                return new Dimension(800, 600);
            }
            Dimension pref = terminalPanel.getPreferredSize();
            if (pref == null) {
                return new Dimension(800, 600);
            }
            return new Dimension(Math.min(pref.width, 800), Math.min(pref.height, 600));
        }
    }

    public JScrollBar getHorizontalScrollBar() {
        return horizontalScrollBar;
    }

    public int getHorizontalScrollOffsetPx() {
        return horizontalScrollOffsetPx;
    }

    /**
     * 供单元测试与鼠标滚轮横向滑动调用：安全设置当前横向滚动像素偏移。
     */
    void scrollHorizontallyBy(int deltaPx) {
        if (!noWrapLocked || horizontalScrollBar == null || !horizontalScrollBar.isVisible()) {
            return;
        }
        int maxVal = Math.max(0, horizontalScrollBar.getMaximum() - horizontalScrollBar.getVisibleAmount());
        int next = Math.clamp(horizontalScrollBar.getValue() + deltaPx, 0, maxVal);
        if (next != horizontalScrollBar.getValue()) {
            horizontalScrollBar.setValue(next);
        }
    }

    /**
     * 依据当前缓冲区最长行宽与视口宽度实时更新底部横向滚动条范围（严格在 buffer.lock() 保护下读取）。
     */
    void syncHorizontalScrollBarRange() {
        if (!noWrapLocked || horizontalScrollBar == null || jediTermWidget == null) {
            return;
        }
        TerminalPanel tp = jediTermWidget.getTerminalPanel();
        if (tp == null) {
            return;
        }
        int viewportW = Math.max(1, (tp instanceof BoviniTerminalPanel btp)
                ? btp.getVisibleViewportWidth()
                : tp.getWidth());
        int charW = (tp instanceof BoviniTerminalPanel btp) ? btp.getCharPixelWidth() : 8;
        int maxCols = computeMaxContentColumns(tp);
        int contentPx = Math.max(viewportW, TERMINAL_BASE_INSET_X + maxCols * charW + 16);
        int clampedOffset = Math.clamp(horizontalScrollOffsetPx, 0, Math.max(0, contentPx - viewportW));

        if (contentPx != lastHScrollMax || viewportW != lastHScrollExtent || clampedOffset != horizontalScrollBar.getValue()) {
            lastHScrollMax = contentPx;
            lastHScrollExtent = viewportW;
            horizontalScrollOffsetPx = clampedOffset;
            horizontalScrollBar.setValues(clampedOffset, viewportW, 0, contentPx);
            horizontalScrollBar.setUnitIncrement(Math.max(12, charW * 3));
            horizontalScrollBar.setBlockIncrement(Math.max(48, viewportW / 2));
            updateTerminalPanelBounds();
        }
    }

    private int computeMaxContentColumns(TerminalPanel tp) {
        TerminalTextBuffer buffer = tp.getTerminalTextBuffer();
        if (buffer == null) {
            return 0;
        }
        int maxCols = 0;
        buffer.lock();
        try {
            int screenRows = buffer.getHeight();
            int historyCount = buffer.getHistoryLinesCount();
            int scrollOrigin = (tp instanceof BoviniTerminalPanel btp) ? btp.getCurrentScrollOrigin() : 0;
            int startLine = Math.clamp(scrollOrigin, -historyCount, 0);
            int endLine = Math.max(screenRows, scrollOrigin + screenRows);
            for (int row = startLine; row < endLine; row++) {
                if (row < -historyCount || row >= screenRows) {
                    continue;
                }
                TerminalLine line = buffer.getLine(row);
                if (line != null) {
                    int cols = measureDisplayColumns(line.getText());
                    if (cols > maxCols) {
                        maxCols = cols;
                    }
                }
            }
            if (jediTermWidget != null && jediTermWidget.getTerminal() != null) {
                maxCols = Math.max(maxCols, jediTermWidget.getTerminal().getCursorX() + 2);
            }
        } catch (Exception e) {
            log.trace("扫描终端最大行宽异常: {}", e.getMessage());
        } finally {
            buffer.unlock();
        }
        return maxCols;
    }

    static int measureDisplayColumns(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) <= ' ') {
            end--;
        }
        int cols = 0;
        for (int i = 0; i < end; ) {
            int cp = text.codePointAt(i);
            if (cp != CharUtils.DWC) {
                cols += isWideDisplayCodePoint(cp) ? 2 : 1;
            }
            i += Character.charCount(cp);
        }
        return cols;
    }

    private static boolean isWideDisplayCodePoint(int cp) {
        Character.UnicodeBlock block = Character.UnicodeBlock.of(cp);
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A
                || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_B
                || block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS
                || block == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION
                || block == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS
                || block == Character.UnicodeBlock.HIRAGANA
                || block == Character.UnicodeBlock.KATAKANA
                || block == Character.UnicodeBlock.HANGUL_SYLLABLES;
    }

    private static AppConfig getAppConfig() {
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            if (repo != null) {
                return repo.loadConfig();
            }
        } catch (Throwable t) {
            log.trace("读取 ConfigRepository 异常: {}", t.getMessage());
        }
        return new AppConfig();
    }

    /**
     * 获取配置文件中的基准终端字号
     */
    public static int getConfiguredBaseFontSize() {
        int size = getAppConfig().getTerminalFontSize();
        return size > 0 ? size : 13;
    }

    /**
     * 获取当前全局生效的终端字号（优先使用快捷键实时缩放覆盖值）
     */
    public static int getEffectiveTerminalFontSize() {
        Integer override = runtimeFontSizeOverride;
        int size = (override != null) ? override : getConfiguredBaseFontSize();
        return Math.clamp(size, MIN_TERMINAL_FONT_SIZE, MAX_TERMINAL_FONT_SIZE);
    }

    /**
     * 全局缩放终端字体大小（范围 8pt ~ 36pt）
     *
     * @param delta 字号增量（正数放大，负数缩小）
     * @return 缩放后生效的字号
     */
    public static int zoomGlobalTerminalFontSize(int delta) {
        int current = getEffectiveTerminalFontSize();
        int next = Math.clamp(current + delta, MIN_TERMINAL_FONT_SIZE, MAX_TERMINAL_FONT_SIZE);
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
            runtimeFontSizeOverride = Math.clamp(overrideSize, MIN_TERMINAL_FONT_SIZE, MAX_TERMINAL_FONT_SIZE);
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
                boolean blink = getAppConfig().isTerminalCursorBlink();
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
            public TerminalColor getDefaultForeground() {
                return dynamicDefaultForeground;
            }

            @Override
            public TerminalColor getDefaultBackground() {
                return dynamicDefaultBackground;
            }

            @Override
            public TextStyle getDefaultStyle() {
                return dynamicDefaultStyle;
            }

            @Override
            public boolean useInverseSelectionColor() {
                // 彻底关闭 JediTerm 默认反色选区模式，消除将前景色直接反转填充所导致的实心大灰白块（#DFE1E5）
                return false;
            }

            @Override
            public TextStyle getSelectionColor() {
                TerminalConfig cfg = getAppConfig().getTerminal();
                boolean hasWp = hasWallpaper();
                TerminalSelectionColorResolver.ResolvedSelectionStyle resolved =
                        TerminalSelectionColorResolver.resolve(cfg, hasWp, ThemeUtils.isDark());
                TerminalColor fg = new TerminalColor(resolved.getForeground());
                TerminalColor bg = new TerminalColor(resolved.getBackground());
                return new TextStyle(fg, bg);
            }
        };
        this.terminalSettingsProvider = settingsProvider;
        return new JediTermWidget(settingsProvider) {
            {
                Container parent = myTerminalPanel != null ? myTerminalPanel.getParent() : null;
                if (parent != null) {
                    parent.remove(myTerminalPanel);
                    horizontalViewport = new TerminalHorizontalViewport(myTerminalPanel);
                    parent.add(horizontalViewport, "TERMINAL");
                }
            }

            @Override
            public List<TerminalAction> getActions() {
                // 彻底接管 JediTerm 原生右键 Find 动作，统一路由至 BoviniShell 悬浮搜索栏，避免唤出重复的原生搜索条
                return List.of(new TerminalAction(mySettingsProvider.getFindActionPresentation(),
                        keyEvent -> {
                            requestFind();
                            return true;
                        }).withMnemonicKey(KeyEvent.VK_F));
            }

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
                        if (aiDiagnosticBadge.handleMousePressed(e)) {
                            return;
                        }
                        if (!isConnected() && !reconnecting
                                && reconnectBannerBounds != null && reconnectBannerBounds.contains(e.getPoint())) {
                            e.consume();
                            requestInPlaceReconnect();
                            return;
                        }
                        if (autocompleteController.handleMousePressed(e)) {
                            return;
                        }
                    }
                }

                @Override
                public void mouseMoved(MouseEvent e) {
                    if (aiDiagnosticBadge.handleMouseMoved(e)) {
                        return;
                    }
                    if (!isConnected() && !reconnecting && reconnectBannerBounds != null
                            && reconnectBannerBounds.contains(e.getPoint())) {
                        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                        return;
                    }
                    if (autocompleteController.handleMouseMoved(e)) {
                        return;
                    }
                    setCursor(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
                }
            };
            addMouseListener(reconnectBannerMouseAdapter);
            addMouseMotionListener(reconnectBannerMouseAdapter);
            addMouseWheelListener(this::handleHorizontalWheelScroll);
            addComponentListener(new ComponentAdapter() {
                @Override
                public void componentResized(ComponentEvent e) {
                    if (noWrapLocked) {
                        syncHorizontalScrollBarRange();
                    }
                }
            });
        }

        private void handleHorizontalWheelScroll(MouseWheelEvent e) {
            if (!noWrapLocked || horizontalScrollBar == null || !horizontalScrollBar.isVisible()) {
                return;
            }
            if (!e.isShiftDown()) {
                return;
            }
            double rotation = e.getPreciseWheelRotation();
            if (rotation == 0.0) {
                return;
            }
            int charW = getCharPixelWidth();
            int deltaPx = (int) Math.round(rotation * Math.max(16, charW * 4));
            if (deltaPx != 0) {
                e.consume();
                scrollHorizontallyBy(deltaPx);
            }
        }

        int getCharPixelWidth() {
            return myCharSize != null && myCharSize.width > 0 ? myCharSize.width : 8;
        }

        int getCurrentScrollOrigin() {
            return myClientScrollOrigin;
        }

        int getVisibleViewportWidth() {
            if (horizontalViewport != null && horizontalViewport.getWidth() > 0) {
                return horizontalViewport.getWidth();
            }
            return getWidth();
        }

        int getVisibleViewportHeight() {
            if (horizontalViewport != null && horizontalViewport.getHeight() > 0) {
                return horizontalViewport.getHeight();
            }
            return getHeight();
        }

        @Override
        public TermSize getTerminalSizeFromComponent() {
            int charW = getCharPixelWidth();
            int charH = myCharSize != null && myCharSize.height > 0 ? myCharSize.height : 16;
            int visibleCols = (getVisibleViewportWidth() - TERMINAL_BASE_INSET_X) / charW;
            int rows = getVisibleViewportHeight() / charH;
            if (rows <= 0 || visibleCols <= 0) {
                return null;
            }
            int targetCols = noWrapLocked
                    ? Math.max(visibleCols, NO_WRAP_VIRTUAL_COLUMNS)
                    : visibleCols;
            return new TermSize(targetCols, rows);
        }

        @Override
        public void onResize(TermSize newTermSize, RequestOrigin origin) {
            super.onResize(newTermSize, origin);
            SwingUtilities.invokeLater(() -> {
                updateTerminalPanelBounds();
                if (noWrapLocked) {
                    syncHorizontalScrollBarRange();
                }
            });
        }

        @Override
        public void setCursor(int x, int y) {
            super.setCursor(x, y);
            autocompleteController.updateCursor(x, y);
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
            if (autocompleteController.handleKeyEvent(e)) {
                return;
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
            return ThemeUtils.isDark() ? new Color(223, 225, 229) : new Color(30, 30, 30);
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
                isDarkTheme = ThemeUtils.isDark();
                boolean transparent = hasWallpaper() || isAncestorCardPanel();
                Graphics2D g2 = (Graphics2D) g;
                int visibleX = noWrapLocked ? Math.max(0, horizontalScrollOffsetPx) : 0;
                int visibleW = Math.max(1, getVisibleViewportWidth());
                int visibleH = Math.max(1, getVisibleViewportHeight());
                Rectangle visibleRect = new Rectangle(visibleX, 0, visibleW, visibleH);
                Rectangle existingClip = g2.getClipBounds();
                Rectangle viewportClip = existingClip != null ? existingClip.intersection(visibleRect) : visibleRect;
                Graphics2D proxyG2 = wrapTerminalGraphics(g2, transparent, viewportClip);
                super.paintComponent(proxyG2);
                g2.setClip(viewportClip);
                if (noWrapLocked && hScrollSyncScheduled.compareAndSet(false, true)) {
                    SwingUtilities.invokeLater(() -> {
                        hScrollSyncScheduled.set(false);
                        syncHorizontalScrollBarRange();
                    });
                }
                if (isRecording()) {
                    paintRecordingBadge(g2, visibleX, visibleW);
                }
                aiDiagnosticBadge.paint(g2, visibleX, visibleW, visibleH);
                if (!isConnected() || reconnecting) {
                    autocompleteController.clearPopupBounds();
                    paintReconnectBanner(g2, visibleX, visibleW, visibleH);
                } else {
                    reconnectBannerBounds = null;
                    if (autocompleteController.isVisible()) {
                        autocompleteController.paintPopup(g2, visibleX, visibleW, visibleH, myCharSize, getInsetX(), isDarkTheme);
                    } else {
                        autocompleteController.clearPopupBounds();
                    }
                }
            } catch (Exception e) {
                // 捕获 JediTerm 在多线程数据流接收与行缓冲区初始化/滚动竞态下的偶发渲染异常，防止全局异常弹窗干扰
                log.debug("JediTerm paintComponent caught transient buffer exception: {}", e.getMessage());
            }
        }

        /**
         * 在终端断线或重连中时，于视口底部居中绘制轻量半透明悬浮重连胶囊条（不遮挡历史输出，支持点击或按 Enter/空格原地重连）
         */
        private void paintReconnectBanner(Graphics2D g2, int visibleX, int w, int h) {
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
                int pillX = visibleX + (w - pillW) / 2;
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
        private void paintRecordingBadge(Graphics2D g2, int visibleX, int visibleW) {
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
                int badgeX = visibleX + visibleW - badgeW - 14;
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

        private Graphics2D wrapTerminalGraphics(Graphics2D g2, boolean transparent, Rectangle viewportClip) {
            final Rectangle clipGuard = viewportClip != null
                    ? new Rectangle(viewportClip)
                    : new Rectangle(0, 0, Math.max(1, getWidth()), Math.max(1, getHeight()));
            return new Graphics2DProxy(g2) {
                private char[] cachedHighlightBuf;
                private Color[] cachedHighlightColors;

                @Override
                public void setClip(int x, int y, int width, int height) {
                    Rectangle inter = clipGuard.intersection(new Rectangle(x, y, Math.max(0, width), Math.max(0, height)));
                    super.setClip(inter.x, inter.y, Math.max(0, inter.width), Math.max(0, inter.height));
                }

                @Override
                public void setClip(Shape clip) {
                    if (clip == null) {
                        // JediTerm TerminalPanel.drawChars() 末尾会调用 gfx.setClip(null)，必须回退到视口边界以防越界绘制到侧栏或滚动条
                        super.setClip(clipGuard.x, clipGuard.y, Math.max(0, clipGuard.width), Math.max(0, clipGuard.height));
                    } else {
                        Rectangle inter = clipGuard.intersection(clip.getBounds());
                        super.setClip(inter.x, inter.y, Math.max(0, inter.width), Math.max(0, inter.height));
                    }
                }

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

                private Color resolveOpaqueInverseTextColor() {
                    if (isDarkTheme) {
                        Color cardBg = ThemeUtils.getCardBackgroundColor();
                        return cardBg != null
                                ? new Color(cardBg.getRed(), cardBg.getGreen(), cardBg.getBlue(), 255)
                                : new Color(0x1E, 0x1F, 0x22, 255);
                    }
                    return Color.WHITE;
                }

                @Override
                public void drawChars(char[] data, int offset, int length, int x, int y) {
                    Color currentColor = getColor();
                    // 当透明默认背景 (Alpha=0) 因反色渲染 (SGR 7 / Bash Bracketed Paste / 块状光标) 被交换为前景色时，
                    // 若不恢复不透明反色文字色，会导致整段粘贴命令呈现“实心灰白条 + 文字全透明不可见”。
                    if (currentColor == null || currentColor.getAlpha() == 0) {
                        super.setColor(resolveOpaqueInverseTextColor());
                        try {
                            super.drawChars(data, offset, length, x, y);
                        } finally {
                            super.setColor(currentColor);
                        }
                        return;
                    }
                    if (keywordHighlightEnabled && !currentRunHasCustomStyle
                            && data != null && length > 0 && offset >= 0
                            && TerminalKeywordHighlighter.isDefaultTerminalForeground(currentColor, isDarkTheme)) {
                        if (data != cachedHighlightBuf) {
                            cachedHighlightBuf = data;
                            cachedHighlightColors = TerminalKeywordHighlighter.highlightLine(data, isDarkTheme);
                        }
                        if (cachedHighlightColors != null && offset < cachedHighlightColors.length) {
                            Color hlColor = cachedHighlightColors[offset];
                            if (hlColor != null) {
                                super.setColor(hlColor);
                                try {
                                    super.drawChars(data, offset, length, x, y);
                                } finally {
                                    super.setColor(currentColor);
                                }
                                return;
                            }
                        }
                    }
                    super.drawChars(data, offset, length, x, y);
                }

                @Override
                public void drawString(String str, int x, int y) {
                    Color currentColor = getColor();
                    boolean replacedTransparentFg = (currentColor == null || currentColor.getAlpha() == 0);
                    if (replacedTransparentFg) {
                        super.setColor(resolveOpaqueInverseTextColor());
                    }
                    try {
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
                    } finally {
                        if (replacedTransparentFg) {
                            super.setColor(currentColor);
                        }
                    }
                }

                @Override
                public Graphics create() {
                    return wrapTerminalGraphics((Graphics2D) super.create(), transparent, clipGuard);
                }

                @Override
                public Graphics create(int x, int y, int width, int height) {
                    Rectangle subClip = clipGuard.intersection(new Rectangle(x, y, Math.max(0, width), Math.max(0, height)));
                    subClip.translate(-x, -y);
                    return wrapTerminalGraphics((Graphics2D) super.create(x, y, width, height), transparent, subClip);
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
                    Component clampTarget = (horizontalViewport != null && horizontalViewport.isShowing())
                            ? horizontalViewport
                            : BoviniTerminalPanel.this;
                    Point screenLoc = clampTarget.getLocationOnScreen();
                    int minX = screenLoc.x;
                    int maxX = screenLoc.x + Math.max(0, clampTarget.getWidth() - 1);
                    int minY = screenLoc.y;
                    int maxY = screenLoc.y + Math.max(0, clampTarget.getHeight());
                    r.x = Math.clamp(r.x, minX, maxX);
                    // 向下微调 4px，使系统输入法候选弹窗紧贴当前终端光标正下方，不遮挡内联预编辑文本
                    r.y = Math.clamp(r.y + 4, minY, maxY);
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
            Font baseFont = super.getFontToDisplay(text, start, end, style != null ? style : TextStyle.EMPTY);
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

    @Override
    public void refreshTheme() {
        applyTheme();
        if (serialControlStrip != null) {
            serialControlStrip.refreshTheme();
        }
        if (horizontalScrollBar != null) {
            horizontalScrollBar.repaint();
        }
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
                String safeCommand = command != null ? command : "";
                boolean isWindowsLocalPty = ttyConnector instanceof PtyProcessTtyConnector
                        && System.getProperty("os.name", "").toLowerCase().contains("win");
                String payload = isWindowsLocalPty
                        ? safeCommand.replace("\r\n", "\r").replace("\n", "\r") + "\r\n"
                        : safeCommand + "\n";
                ttyConnector.write(payload.getBytes(StandardCharsets.UTF_8));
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
     * 设置终端内触发查找（如右键 Find）时的外部回调，统一唤起顶部悬浮搜索栏
     */
    public void setOnFindRequested(Runnable onFindRequested) {
        this.onFindRequested = onFindRequested;
    }

    /**
     * 触发当前终端的统一悬浮查找（替代 JediTerm 原生内置搜索条）
     */
    public void requestFind() {
        Runnable handler = onFindRequested;
        if (handler != null) {
            if (SwingUtilities.isEventDispatchThread()) {
                handler.run();
            } else {
                SwingUtilities.invokeLater(handler);
            }
        }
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
        AppConfig appCfg = getAppConfig();
        this.autocompleteController.setEnabled(appCfg.isTerminalInlineAutocomplete());
        this.keywordHighlightEnabled = appCfg.isTerminalKeywordHighlight();
        this.mmapScrollbackEnabled = appCfg.isTerminalMmapScrollbackEnabled();
        boolean aiEnabled = appCfg.getTerminal() != null && appCfg.getTerminal().isAiErrorInterceptEnabled();
        this.aiDiagnosticBadge.setEnabled(aiEnabled);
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
        return autocompleteController != null && autocompleteController.isEnabled();
    }

    public void setInlineAutocompleteEnabled(boolean enabled) {
        if (autocompleteController != null) {
            autocompleteController.setEnabled(enabled);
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
        return autocompleteController.isVisible();
    }

    public List<CompletionCandidate> getInlineCandidates() {
        return autocompleteController.getCandidates();
    }

    public int getSelectedCandidateIndex() {
        return autocompleteController.getSelectedIndex();
    }

    public String getTrackedCurrentInput() {
        return autocompleteController.getTrackedCurrentInput();
    }

    /**
     * 隐藏内联自动补全浮窗
     */
    public void dismissInlineAutocomplete() {
        autocompleteController.dismiss();
    }

    /**
     * 上下移动内联自动补全选中项
     */
    public void moveInlineSelection(int delta) {
        autocompleteController.moveSelection(delta);
    }

    /**
     * 采纳当前高亮的补全候选项并写入 TTY
     */
    public boolean acceptSelectedInlineCompletion() {
        return autocompleteController.acceptSelected();
    }

    /**
     * 采纳指定索引的补全候选项并写入 TTY
     */
    public boolean acceptInlineCompletion(int index) {
        return autocompleteController.accept(index);
    }

    /**
     * 供单元测试模拟用户在终端中输入字符序列以验证内联补全浮窗状态
     */
    public void simulateUserInputForAutocomplete(String text) {
        autocompleteController.simulateUserInput(text);
    }

    private void onUserTerminalInput(String text, byte[] rawBytes) {
        autocompleteController.onUserTerminalInput(text, rawBytes);
    }

    private void sendTerminalPayload(String payload) {
        if (payload == null || payload.isEmpty()) return;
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
                log.debug("写入自动补全至 TTY 异常: {}", e.getMessage());
            }
        }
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
        aiDiagnosticBadge.show(match);
    }

    /**
     * 主动关闭收起 AI 诊断气泡
     */
    public void dismissAiDiagnosticCapsule() {
        aiDiagnosticBadge.dismiss();
    }

    public TerminalErrorMatch getActiveErrorMatch() {
        return aiDiagnosticBadge.getActiveErrorMatch();
    }

    public TerminalAutocompleteController getAutocompleteController() {
        return autocompleteController;
    }

    public TerminalAiDiagnosticBadge getAiDiagnosticBadge() {
        return aiDiagnosticBadge;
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
                if (interceptor != null && aiDiagnosticBadge.isEnabled()) {
                    interceptor.feedChunk(buf, offset, n);
                }
            }
            return n;
        }

        @Override
        public void write(byte[] bytes) throws IOException {
            delegate.write(bytes);
            SessionCastRecorder rec = castRecorder;
            if (rec != null && rec.isRecording()) {
                rec.recordInput(bytes);
            }
            dispatchBroadcastIfNeeded(bytes);
        }

        @Override
        public void write(String string) throws IOException {
            delegate.write(string);
            if (string != null && !string.isEmpty()) {
                SessionCastRecorder rec = castRecorder;
                if (rec != null && rec.isRecording()) {
                    rec.recordInput(string);
                }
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
        if (autocompleteController != null) {
            autocompleteController.reset();
            autocompleteController.dismiss();
        }
        if (aiDiagnosticBadge != null) {
            aiDiagnosticBadge.dismiss();
        }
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
        if (wrapModeSubscription != null) {
            wrapModeSubscription.unsubscribe();
            wrapModeSubscription = null;
        }
        if (wallpaperChangeListener != null) {
            AreaWallpaperRenderer.forArea(AreaType.TERMINAL).removeChangeListener(wallpaperChangeListener);
            wallpaperChangeListener = null;
        }
    }

    /**
     * 获取终端当前屏幕的文本全景快照（包含当前可见行与历史回滚行），用于全景录制启动时的初始基准画面
     *
     * @return 屏幕文本快照字符串
     */
    public String captureTerminalScreenSnapshot() {
        if (jediTermWidget == null) {
            return "";
        }
        TerminalTextBuffer buffer = jediTermWidget.getTerminalTextBuffer();
        if (buffer == null) {
            return "";
        }
        List<String> lines = new ArrayList<>();
        buffer.lock();
        try {
            int historyCount = buffer.getHistoryLinesCount();
            int screenCount = buffer.getScreenLinesCount();
            for (int r = -historyCount; r < screenCount; r++) {
                try {
                    TerminalLine line = buffer.getLine(r);
                    if (line != null) {
                        lines.add(line.getText().stripTrailing());
                    }
                } catch (Exception e) {
                    log.debug("读取终端第 {} 行缓冲区异常: {}", r, e.getMessage());
                }
            }
        } finally {
            buffer.unlock();
        }
        while (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) {
            lines.remove(lines.size() - 1);
        }
        if (lines.isEmpty()) {
            return "";
        }
        return String.join("\r\n", lines) + "\r\n";
    }

    /**
     * 启动当前会话全景录像（Asciinema v2 .cast 格式）
     *
     * @return 录像生成的目标文件路径
     */
    public Path startRecording() {
        recordingLock.lock();
        try {
            if (castRecorder != null && castRecorder.isRecording()) {
                return castRecorder.getRecordingFile();
            }
            // 防御性保障：确认当前 jediTermWidget 挂载的 connector 必然为 BroadcastAwareTtyConnector
            if (jediTermWidget != null) {
                TtyConnector currentConn = jediTermWidget.getTtyConnector();
                if (currentConn != null && !(currentConn instanceof BroadcastAwareTtyConnector)) {
                    jediTermWidget.setTtyConnector(wrapTtyConnector(currentConn));
                }
            }
            String tag = (config != null && config.getName() != null && !config.getName().isBlank())
                    ? config.getName()
                    : "local";
            int cols = getTerminalColumns();
            int rows = getTerminalRows();
            this.castRecorder = SessionCastRecorder.createDefault(tag, cols, rows);
            this.castRecorder.start();

            // 抓取当前终端屏幕的已有基准全景画面作为初始帧注入，彻底消除录制中途开启时前面输出丢失及 0 帧问题
            String initialSnapshot = captureTerminalScreenSnapshot();
            if (!initialSnapshot.isBlank()) {
                this.castRecorder.recordSnapshot(initialSnapshot);
            }

            if (recordingRepaintTask == null || recordingRepaintTask.isDone()) {
                recordingRepaintTask = AppExecutors.scheduler().scheduleAtFixedRate(
                        () -> SwingUtilities.invokeLater(this::repaint), 1, 1, TimeUnit.SECONDS);
            }
            SwingUtilities.invokeLater(this::repaint);
            return castRecorder.getRecordingFile();
        } finally {
            recordingLock.unlock();
        }
    }

    /**
     * 停止当前会话录像并完整落盘
     *
     * @return 录像文件路径（若未在录制则返回 null）
     */
    public Path stopRecording() {
        recordingLock.lock();
        try {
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
        } finally {
            recordingLock.unlock();
        }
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
     * 重连前准备：在 EDT 上仅做状态切换与模拟器中断，将旧连接/管道释放全部卸载至虚拟线程异步执行，
     * 彻底杜绝点击重连闪电图标时在 EDT 上发生流关闭阻塞或死锁。
     */
    public void prepareForReconnect() {
        this.reconnecting = true;
        SwingUtilities.invokeLater(this::repaint);
        TtyConnector oldConnector = this.ttyConnector;
        TerminalConnection oldConnection = this.terminalConnection;
        SshService oldSshService = this.sshService;
        this.ttyConnector = null;
        this.terminalConnection = null;
        this.sshService = null;

        if (this.jediTermWidget != null) {
            try {
                this.jediTermWidget.stop();
            } catch (Exception e) {
                log.trace("重连准备停止 jediTermWidget 异常: {}", e.getMessage());
            }
        }
        teardownPreviousResourcesAsync(oldConnector, oldConnection, oldSshService);
    }

    private void teardownPreviousResourcesAsync(TtyConnector oldConnector,
                                                TerminalConnection oldConnection,
                                                SshService oldSshService) {
        if (oldConnector == null && oldConnection == null && oldSshService == null) {
            return;
        }
        Runnable teardownTask = () -> {
            if (oldConnector != null) {
                try {
                    oldConnector.close();
                } catch (Exception e) {
                    log.trace("异步关闭旧 ttyConnector 异常: {}", e.getMessage());
                }
            }
            if (oldConnection != null) {
                try {
                    oldConnection.disconnect();
                } catch (Exception e) {
                    log.trace("异步断开旧 terminalConnection 异常: {}", e.getMessage());
                }
            }
            if (oldSshService != null) {
                try {
                    oldSshService.disconnect();
                } catch (Exception e) {
                    log.trace("异步断开旧 sshService 异常: {}", e.getMessage());
                }
            }
        };
        if (AppExecutors.isShuttingDown()) {
            teardownTask.run();
        } else {
            try {
                AppExecutors.virtualExecutor().execute(teardownTask);
            } catch (RuntimeException ignored) {
                teardownTask.run();
            }
        }
    }

    /**
     * 原地重新连接统一终端连接
     *
     * @param newConnection 新建立的终端连接策略实例
     */
    public void reconnect(TerminalConnection newConnection) {
        TerminalConnection oldConnection = (this.terminalConnection != null && this.terminalConnection != newConnection)
                ? this.terminalConnection
                : null;
        this.terminalConnection = newConnection;
        if (oldConnection != null) {
            teardownPreviousResourcesAsync(null, oldConnection, null);
        }
        if (newConnection != null && newConnection.getNativeHandle() instanceof SerialConnection serialConn) {
            if (this.serialControlStrip == null) {
                this.serialControlStrip = new SerialControlStripPanel(serialConn);
                add(this.serialControlStrip, BorderLayout.NORTH);
            } else {
                this.serialControlStrip.bindConnection(serialConn);
            }
        }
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
        SshService oldSsh = (this.sshService != null && this.sshService != newSshService)
                ? this.sshService
                : null;
        TtyConnector oldConnector = (this.ttyConnector != null && this.ttyConnector != newConnector)
                ? this.ttyConnector
                : null;
        this.sshService = newSshService;
        this.ttyConnector = newConnector;
        this.reconnecting = false;
        if (oldConnector != null || oldSsh != null) {
            teardownPreviousResourcesAsync(oldConnector, null, oldSsh);
        }
        if (autocompleteController != null) {
            autocompleteController.reset();
            autocompleteController.dismiss();
        }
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
        AppConfig appConfig = getAppConfig();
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
        textBuffer.lock();
        try {
            int historyCount = textBuffer.getHistoryLinesCount();
            textBuffer.processHistoryAndScreenLines(-historyCount, -1, new StyledTextConsumer() {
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
        } finally {
            textBuffer.unlock();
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
        return AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper() ||
                AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaperConfigured();
    }

    /**
     * 重新从全局配置加载终端背景壁纸
     */
    public void reloadWallpaperConfig() {
        AreaWallpaperRenderer.forArea(AreaType.TERMINAL).reloadWallpaperConfig();
        applyTheme();
    }

    public String getWallpaperPath() {
        return AreaWallpaperRenderer.forArea(AreaType.TERMINAL).getWallpaperPath();
    }

    public float getWallpaperOpacity() {
        return AreaWallpaperRenderer.forArea(AreaType.TERMINAL).getWallpaperOpacity();
    }

    public String getWallpaperStyle() {
        return AreaWallpaperRenderer.forArea(AreaType.TERMINAL).getWallpaperStyle();
    }

    public BufferedImage getWallpaperImage() {
        return AreaWallpaperRenderer.forArea(AreaType.TERMINAL).getWallpaperImage();
    }

    /**
     * 在终端视口绘制背景壁纸及高对比度半透明遮罩（向后兼容调用）
     */
    public void paintWallpaper(Graphics g, int w, int h) {
        AreaWallpaperRenderer.forArea(AreaType.TERMINAL).paintWallpaper(g, w, h, 0, isDarkTheme);
    }
}
