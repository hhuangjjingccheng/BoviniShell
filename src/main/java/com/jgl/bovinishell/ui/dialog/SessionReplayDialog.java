package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.recording.SessionCastPlayer;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.beans.Beans;
import java.io.File;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Pattern;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * 会话全景录像回放播放器对话框 (SessionReplayDialog)。
 * <p>
 * 完全基于标准 Asciinema v2 规范与 WindowBuilder 3-stage 设计模式实现。
 */
public class SessionReplayDialog extends JDialog {
    private static final Logger log = LoggerFactory.getLogger(SessionReplayDialog.class);

    private static final int DEFAULT_WIDTH = 880;
    private static final int DEFAULT_HEIGHT = 620;

    private JLabel titleLabel;
    private JButton openFileBtn;
    private JTextArea terminalDisplayArea;
    private JScrollPane terminalScrollPane;

    private JButton playPauseBtn;
    private JButton stopBtn;
    private JSlider progressSlider;
    private JLabel timeProgressLabel;
    private DropdownSelectButton<String> speedSelectBtn;
    private JCheckBox compressIdleCheck;
    private JPanel bottomPanel;

    private Path currentCastFile;
    private SessionCastPlayer player;
    private boolean userDraggingSlider = false;

    /**
     * @wbp.parser.constructor
     */
    public SessionReplayDialog() {
        this(null, null);
    }

    public SessionReplayDialog(Window owner, Path castFile) {
        super(WindowUtils.resolveDialogOwner(owner), I18nUtils.getString(I18nKeys.RECORDING_REPLAY_TITLE), ModalityType.MODELESS);
        this.currentCastFile = castFile;
        initComponents();
        if (!Beans.isDesignTime()) {
            initData();
            initEvents();
        }
    }

    private void initComponents() {
        setSize(DEFAULT_WIDTH, DEFAULT_HEIGHT);
        setMinimumSize(new Dimension(640, 420));
        setLocationRelativeTo(getOwner());
        WindowUtils.installEscapeCloseOperation(this);

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setLayout(new BorderLayout());
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        JPanel rootPanel = new JPanel(new BorderLayout(0, 8));
        rootPanel.setOpaque(false);
        rootPanel.setBorder(new EmptyBorder(12, 16, 12, 16));

        // 1. 顶部栏（标题与打开文件）
        JPanel topBar = new JPanel(new BorderLayout(12, 0));
        topBar.setOpaque(false);

        titleLabel = new JLabel(I18nUtils.getString(I18nKeys.RECORDING_REPLAY_TITLE));
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 14f));
        titleLabel.setIcon(AppIcons.RECORD.get(AppIcons.SIZE_MEDIUM));
        topBar.add(titleLabel, BorderLayout.CENTER);

        openFileBtn = new JButton(I18nUtils.getString(I18nKeys.RECORDING_REPLAY_BTN_OPEN), AppIcons.FILE.get(AppIcons.SIZE_SMALL));
        openFileBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        openFileBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        topBar.add(openFileBtn, BorderLayout.EAST);
        rootPanel.add(topBar, BorderLayout.NORTH);

        // 2. 终端回显监视区（支持壁纸半透明玻璃拟态透出）
        terminalDisplayArea = new JTextArea();
        terminalDisplayArea.setUI(new FallbackTextAreaUI());
        terminalDisplayArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        terminalDisplayArea.setEditable(false);
        terminalDisplayArea.setOpaque(false);
        terminalDisplayArea.setForeground(ThemeUtils.isDark() ? new Color(223, 225, 229) : new Color(30, 30, 30));
        terminalDisplayArea.setCaretColor(terminalDisplayArea.getForeground());
        terminalDisplayArea.setBorder(new EmptyBorder(8, 10, 8, 10));

        terminalScrollPane = new JScrollPane(terminalDisplayArea) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    if (hasWp) {
                        g2.setColor(ThemeUtils.getGlassCardBackground());
                    } else {
                        g2.setColor(ThemeUtils.isDark() ? new Color(18, 20, 24) : new Color(245, 247, 250));
                    }
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        terminalScrollPane.setOpaque(false);
        terminalScrollPane.getViewport().setOpaque(false);
        terminalScrollPane.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true),
                new EmptyBorder(2, 2, 2, 2)
        ));
        ScrollBarUtils.applyIdeaScrollBar(terminalScrollPane);
        rootPanel.add(terminalScrollPane, BorderLayout.CENTER);

        // 3. 进度滑动条面板（放置在分割线上方，作为回放监视区的底部时间轴）
        JPanel sliderPanel = new JPanel(new BorderLayout(8, 0));
        sliderPanel.setOpaque(false);
        progressSlider = new JSlider(0, 1000, 0);
        progressSlider.setOpaque(false);
        progressSlider.setFocusable(false);
        progressSlider.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        timeProgressLabel = new JLabel("00:00 / 00:00");
        timeProgressLabel.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11f));
        timeProgressLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        sliderPanel.add(progressSlider, BorderLayout.CENTER);
        sliderPanel.add(timeProgressLabel, BorderLayout.EAST);
        rootPanel.add(sliderPanel, BorderLayout.SOUTH);

        // 4. 底部播放控制面板（参考 Settings 对话框底栏规范，添加全宽水平顶部分割线，高度与设置底栏保持一致 50px）
        bottomPanel = new JPanel(new BorderLayout());
        bottomPanel.setOpaque(false);
        bottomPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(10, 16, 10, 16)
        ));
        bottomPanel.setPreferredSize(new Dimension(0, 50));

        // 播放控制按钮行
        JPanel controlsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        controlsRow.setOpaque(false);

        playPauseBtn = new JButton(I18nUtils.getString(I18nKeys.RECORDING_REPLAY_BTN_PLAY), AppIcons.PLAY.get(AppIcons.SIZE_SMALL));
        playPauseBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        playPauseBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        stopBtn = new JButton(AppIcons.STOP.get(AppIcons.SIZE_SMALL));
        stopBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        stopBtn.setToolTipText("Stop");
        stopBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        speedSelectBtn = new DropdownSelectButton<>(new String[]{"0.5x", "1.0x", "2.0x", "4.0x"});
        speedSelectBtn.setSelectedItem("1.0x");
        speedSelectBtn.setPreferredSize(new Dimension(80, 28));
        speedSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.UP);

        controlsRow.add(playPauseBtn);
        controlsRow.add(stopBtn);
        controlsRow.add(new JSeparator(SwingConstants.VERTICAL));
        controlsRow.add(new JLabel(I18nUtils.getString(I18nKeys.RECORDING_REPLAY_SPEED_LABEL)));
        controlsRow.add(speedSelectBtn);
        controlsRow.add(new JSeparator(SwingConstants.VERTICAL));

        compressIdleCheck = new JCheckBox(I18nUtils.getString(I18nKeys.RECORDING_REPLAY_COMPRESS_IDLE));
        compressIdleCheck.setSelected(false);
        compressIdleCheck.setOpaque(false);
        compressIdleCheck.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        compressIdleCheck.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        controlsRow.add(compressIdleCheck);

        bottomPanel.add(controlsRow, BorderLayout.WEST);

        getContentPane().add(rootPanel, BorderLayout.CENTER);
        getContentPane().add(bottomPanel, BorderLayout.SOUTH);
        DialogWallpaperSupport.install(this);
    }

    private void initData() {
        if (currentCastFile != null) {
            loadFile(currentCastFile);
        } else {
            terminalDisplayArea.setText(I18nUtils.getString(I18nKeys.RECORDING_REPLAY_EMPTY_HINT));
            updateControlsState(false);
        }
    }

    private void initEvents() {
        openFileBtn.addActionListener(e -> chooseAndOpenFile());
        playPauseBtn.addActionListener(e -> togglePlayPause());
        stopBtn.addActionListener(e -> {
            if (player != null) {
                player.stop();
            }
        });

        progressSlider.addChangeListener(e -> {
            if (progressSlider.getValueIsAdjusting()) {
                userDraggingSlider = true;
            } else if (userDraggingSlider) {
                userDraggingSlider = false;
                if (player != null && player.getTotalDurationSeconds() > 0) {
                    double targetSec = (progressSlider.getValue() / 1000.0) * player.getTotalDurationSeconds();
                    player.seekToSeconds(targetSec);
                }
            }
        });

        speedSelectBtn.addSelectionListener(item -> {
            if (player != null && item != null) {
                double speed = switch (item) {
                    case "0.5x" -> 0.5;
                    case "2.0x" -> 2.0;
                    case "4.0x" -> 4.0;
                    default -> 1.0;
                };
                player.setPlaybackSpeed(speed);
            }
        });

        compressIdleCheck.addActionListener(e -> {
            if (player != null) {
                player.setMaxIdleSeconds(compressIdleCheck.isSelected() ? 2.0 : 0.0);
            }
        });

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                closePlayerSafely();
            }
        });
    }

    private static final Pattern ANSI_PATTERN = Pattern.compile(
            "\\u001B(?:\\[[0-?]*[ -/]*[@-~]|\\][^\u0007\\u001B]*(?:\\u0007|\\u001B\\\\)|[PX^_][^\\u001B]*\\u001B\\\\|[@-Z\\\\-_])");

    public void loadFile(Path castPath) {
        closePlayerSafely();
        this.currentCastFile = castPath;
        if (castPath == null) {
            return;
        }
        try {
            this.player = new SessionCastPlayer(castPath);
            if (compressIdleCheck != null) {
                player.setMaxIdleSeconds(compressIdleCheck.isSelected() ? 2.0 : 0.0);
            }
            titleLabel.setText(castPath.getFileName().toString());

            // 若录像文件为 0 帧空数据，友好提示用户并禁用控制
            if (player.getEvents().isEmpty()) {
                terminalDisplayArea.setText(I18nUtils.getString(I18nKeys.RECORDING_REPLAY_NO_FRAMES));
                timeProgressLabel.setText("00:00 / 00:00");
                progressSlider.setValue(0);
                updateControlsState(false);
                return;
            }

            terminalDisplayArea.setText("");
            updateControlsState(true);

            player.addOutputListener(text -> SwingUtilities.invokeLater(() -> {
                if (text.startsWith("\u001B[2J\u001B[H")) {
                    terminalDisplayArea.setText(cleanAnsiForDisplay(text.substring(7)));
                } else {
                    terminalDisplayArea.append(cleanAnsiForDisplay(text));
                }
                terminalDisplayArea.setCaretPosition(terminalDisplayArea.getDocument().getLength());
            }));

            player.addProgressListener((cur, total) -> SwingUtilities.invokeLater(() -> {
                if (!userDraggingSlider && total > 0) {
                    int sliderVal = (int) Math.round((cur / total) * 1000.0);
                    progressSlider.setValue(sliderVal);
                }
                timeProgressLabel.setText(formatTime(cur) + " / " + formatTime(total));
            }));

            player.addStateListener(st -> SwingUtilities.invokeLater(() -> {
                if (st == SessionCastPlayer.PlayerState.PLAYING) {
                    playPauseBtn.setText(I18nUtils.getString(I18nKeys.RECORDING_REPLAY_BTN_PAUSE));
                    playPauseBtn.setIcon(AppIcons.PAUSE.get(AppIcons.SIZE_SMALL));
                } else {
                    playPauseBtn.setText(I18nUtils.getString(I18nKeys.RECORDING_REPLAY_BTN_PLAY));
                    playPauseBtn.setIcon(AppIcons.PLAY.get(AppIcons.SIZE_SMALL));
                }
            }));

            timeProgressLabel.setText("00:00 / " + formatTime(player.getTotalDurationSeconds()));
            player.play();
        } catch (Exception e) {
            log.error("加载录像文件失败: {}", castPath, e);
            JOptionPane.showMessageDialog(this,
                    I18nUtils.getString(I18nKeys.REPLAY_UI_LOAD_FAILED, e.getMessage()),
                    I18nUtils.getString(I18nKeys.COMMON_ERROR),
                    JOptionPane.ERROR_MESSAGE);
            updateControlsState(false);
        }
    }

    /**
     * 将包含 ANSI 颜色、样式及光标控制序列的终端原始流清洗为 JTextArea 可读文本
     *
     * @param raw 原始终端流
     * @return 纯净文本字符串
     */
    static String cleanAnsiForDisplay(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String cleaned = ANSI_PATTERN.matcher(raw).replaceAll("");
        return cleaned.replace("\r\n", "\n").replace("\r", "\n");
    }

    private void chooseAndOpenFile() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle(I18nUtils.getString(I18nKeys.RECORDING_REPLAY_BTN_OPEN));
        File defDir = new File(AppConstants.RECORDINGS_DIR);
        if (defDir.exists()) {
            fc.setCurrentDirectory(defDir);
        }
        fc.setFileFilter(new FileNameExtensionFilter("Asciinema Cast (*.cast)", "cast"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            loadFile(fc.getSelectedFile().toPath());
        }
    }

    private void togglePlayPause() {
        if (player == null) return;
        if (player.getState() == SessionCastPlayer.PlayerState.PLAYING) {
            player.pause();
        } else {
            player.play();
        }
    }

    private void updateControlsState(boolean enabled) {
        playPauseBtn.setEnabled(enabled);
        stopBtn.setEnabled(enabled);
        progressSlider.setEnabled(enabled);
        speedSelectBtn.setEnabled(enabled);
        if (compressIdleCheck != null) {
            compressIdleCheck.setEnabled(enabled);
        }
    }

    private static String formatTime(double seconds) {
        int sec = (int) Math.max(0, Math.round(seconds));
        int mm = sec / 60;
        int ss = sec % 60;
        return String.format(Locale.ROOT, "%02d:%02d", mm, ss);
    }

    private void closePlayerSafely() {
        if (player != null) {
            try {
                player.close();
            } catch (Exception e) {
                log.trace("关闭 SessionCastPlayer 异常: {}", e.getMessage());
            }
            player = null;
        }
    }

    public JPanel getBottomPanel() {
        return bottomPanel;
    }

    @Override
    public void dispose() {
        closePlayerSafely();
        super.dispose();
    }
}
