package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.mcp.security.McpApprovalDecision;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * MCP 安全审批专用对话框 (McpApprovalDialog)。
 * <p>
 * 替代传统纯文本 {@code JOptionPane}，提供：
 * <ul>
 *     <li>目标会话、风险等级徽标（生产红标 / 高敏橙标 / 变更蓝标）与最小授权作用域提示</li>
 *     <li>命令预览或 SFTP 写文件 Unified Diff 预览（拒绝“盲审”）</li>
 *     <li>四档审批决策：放行本次、本会话限时同类放行（临时租约）、仅填入草稿、拒绝</li>
 *     <li>倒计时自动拒绝熔断（防止无人值守时永久挂死 MCP 工作线程）</li>
 * </ul>
 */
public class McpApprovalDialog extends JDialog {

    /**
     * 审批上下文数据模型。
     *
     * @param sessionLabel     目标会话展示名
     * @param toolName         MCP 工具名
     * @param actionDetail     待执行的命令或操作摘要
     * @param diffPreview      可选的文件变更 Diff 预览（SFTP 写文件时传入）
     * @param scopeKey         最小权限临时租约作用域标识（如 {@code cmd:systemctl/reload}）
     * @param production       是否命中生产环境
     * @param sensitiveReason  可选的高敏路径/凭据原因说明
     * @param allowDraftOption 是否展示「仅填入草稿」按钮
     * @param allowLeaseOption 是否展示「限时同类放行」按钮
     * @param leaseMinutes     临时租约时长（分钟）
     * @param timeoutSeconds   无人操作自动拒绝倒计时（秒，<=0 表示禁用倒计时）
     */
    public record ApprovalRequest(
            String sessionLabel,
            String toolName,
            String actionDetail,
            String diffPreview,
            String scopeKey,
            boolean production,
            String sensitiveReason,
            boolean allowDraftOption,
            boolean allowLeaseOption,
            int leaseMinutes,
            int timeoutSeconds
    ) {
    }

    private final ApprovalRequest request;
    private McpApprovalDecision decision = McpApprovalDecision.REJECT;
    private Timer countdownTimer;
    private int remainingSeconds;
    private JLabel countdownLabel;
    private JButton allowBtn;
    private JButton leaseBtn;
    private JButton draftBtn;
    private JButton rejectBtn;

    public McpApprovalDialog(Window owner, ApprovalRequest request) {
        super(WindowUtils.resolveDialogOwner(owner),
                I18nUtils.getString(I18nKeys.MCP_APPROVAL_DIALOG_TITLE),
                ModalityType.APPLICATION_MODAL);
        this.request = request;
        this.remainingSeconds = Math.max(0, request.timeoutSeconds());
        initComponents();
        startCountdownIfNeeded();
    }

    private void initComponents() {
        boolean hasDiff = request.diffPreview() != null && !request.diffPreview().isBlank();
        setSize(hasDiff ? 720 : 620, hasDiff ? 520 : 360);
        setMinimumSize(new Dimension(520, 300));
        setResizable(true);
        setLocationRelativeTo(getOwner());
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        WindowUtils.installEscapeCloseOperation(this);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                stopCountdown();
            }

            @Override
            public void windowClosing(WindowEvent e) {
                stopCountdown();
            }
        });

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setLayout(new BorderLayout());
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        JPanel rootPanel = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.DIALOG);
                if (renderer.hasWallpaper()) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        renderer.paintWallpaper(g2, getWidth(), getHeight(), 0, ThemeUtils.isDark());
                    } finally {
                        g2.dispose();
                    }
                } else {
                    super.paintComponent(g);
                }
            }
        };
        rootPanel.setOpaque(true);
        rootPanel.setBackground(cardBg);

        // 1. 中部内容区
        JPanel contentPanel = new JPanel(new BorderLayout(0, 10));
        contentPanel.setOpaque(false);
        contentPanel.setBorder(new EmptyBorder(16, 20, 12, 20));

        // 1.1 顶部元信息与风险徽标
        JPanel metaPanel = new JPanel();
        metaPanel.setLayout(new BoxLayout(metaPanel, BoxLayout.Y_AXIS));
        metaPanel.setOpaque(false);

        JPanel badgeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        badgeRow.setOpaque(false);
        badgeRow.setAlignmentX(LEFT_ALIGNMENT);

        Color riskColor;
        String riskText;
        if (request.production()) {
            riskColor = ThemeUtils.getDangerColor();
            riskText = I18nUtils.getString(I18nKeys.MCP_APPROVAL_BADGE_PROD);
        } else if (request.sensitiveReason() != null && !request.sensitiveReason().isBlank()) {
            riskColor = ThemeUtils.getWarningColor();
            riskText = I18nUtils.getString(I18nKeys.MCP_APPROVAL_BADGE_SENSITIVE);
        } else {
            riskColor = ThemeUtils.getInfoColor();
            riskText = I18nUtils.getString(I18nKeys.MCP_APPROVAL_BADGE_MUTATING);
        }
        badgeRow.add(createPillBadge(riskText, riskColor));

        JLabel targetLabel = new JLabel(
                I18nUtils.getString(I18nKeys.MCP_APPROVAL_TARGET_INFO, request.sessionLabel(), request.toolName()));
        targetLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        targetLabel.setForeground(UIManager.getColor("Label.foreground"));
        badgeRow.add(targetLabel);
        metaPanel.add(badgeRow);

        if (request.sensitiveReason() != null && !request.sensitiveReason().isBlank()) {
            metaPanel.add(Box.createVerticalStrut(6));
            JLabel reasonLabel = new JLabel("⚠ " + request.sensitiveReason());
            reasonLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
            reasonLabel.setForeground(ThemeUtils.getWarningColor());
            reasonLabel.setAlignmentX(LEFT_ALIGNMENT);
            metaPanel.add(reasonLabel);
        }

        if (request.scopeKey() != null && !request.scopeKey().isBlank() && request.allowLeaseOption()) {
            metaPanel.add(Box.createVerticalStrut(4));
            JLabel scopeLabel = new JLabel(
                    I18nUtils.getString(I18nKeys.MCP_APPROVAL_SCOPE_HINT, request.scopeKey(), request.leaseMinutes()));
            scopeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
            scopeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
            scopeLabel.setAlignmentX(LEFT_ALIGNMENT);
            metaPanel.add(scopeLabel);
        }

        contentPanel.add(metaPanel, BorderLayout.NORTH);

        // 1.2 命令或文件 Diff 预览区
        JPanel previewContainer = new JPanel(new BorderLayout(0, 8));
        previewContainer.setOpaque(false);

        JTextArea actionArea = createCodePreviewArea(request.actionDetail());
        JScrollPane actionScroll = wrapCodeScroll(actionArea, hasDiff ? 76 : 160);
        previewContainer.add(actionScroll, hasDiff ? BorderLayout.NORTH : BorderLayout.CENTER);

        if (hasDiff) {
            JPanel diffBlock = new JPanel(new BorderLayout(0, 4));
            diffBlock.setOpaque(false);
            JLabel diffTitle = new JLabel(I18nUtils.getString(I18nKeys.MCP_APPROVAL_DIFF_TITLE));
            diffTitle.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
            diffTitle.setForeground(UIManager.getColor("Label.disabledForeground"));
            diffBlock.add(diffTitle, BorderLayout.NORTH);

            JTextArea diffArea = createCodePreviewArea(request.diffPreview());
            diffBlock.add(wrapCodeScroll(diffArea, 220), BorderLayout.CENTER);
            previewContainer.add(diffBlock, BorderLayout.CENTER);
        }

        contentPanel.add(previewContainer, BorderLayout.CENTER);
        rootPanel.add(contentPanel, BorderLayout.CENTER);

        // 2. 底部全宽分割线与操作栏（严格对齐 SettingsDialog 规范）
        JPanel bottomBar = new JPanel(new BorderLayout(8, 0));
        bottomBar.setOpaque(false);
        bottomBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(10, 16, 10, 16)
        ));

        countdownLabel = new JLabel();
        countdownLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        countdownLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        updateCountdownLabel();
        bottomBar.add(countdownLabel, BorderLayout.WEST);

        JPanel buttonsPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttonsPanel.setOpaque(false);

        rejectBtn = createActionButton(I18nUtils.getString(I18nKeys.MCP_APPROVAL_BTN_REJECT), false);
        rejectBtn.setForeground(ThemeUtils.getDangerColor());
        rejectBtn.addActionListener(e -> finishWith(McpApprovalDecision.REJECT));
        buttonsPanel.add(rejectBtn);

        if (request.allowDraftOption()) {
            draftBtn = createActionButton(I18nUtils.getString(I18nKeys.MCP_APPROVAL_BTN_DRAFT), false);
            draftBtn.addActionListener(e -> finishWith(McpApprovalDecision.DRAFT_ONLY));
            buttonsPanel.add(draftBtn);
        }

        if (request.allowLeaseOption() && !request.production()) {
            leaseBtn = createActionButton(
                    I18nUtils.getString(I18nKeys.MCP_APPROVAL_BTN_ALLOW_LEASE, request.leaseMinutes()), false);
            leaseBtn.setForeground(ThemeUtils.getInfoColor());
            leaseBtn.addActionListener(e -> finishWith(McpApprovalDecision.ALLOW_SESSION_LEASE));
            buttonsPanel.add(leaseBtn);
        }

        allowBtn = createActionButton(I18nUtils.getString(I18nKeys.MCP_APPROVAL_BTN_ALLOW), true);
        allowBtn.addActionListener(e -> finishWith(McpApprovalDecision.ALLOW));
        buttonsPanel.add(allowBtn);

        bottomBar.add(buttonsPanel, BorderLayout.EAST);
        rootPanel.add(bottomBar, BorderLayout.SOUTH);
        getContentPane().add(rootPanel, BorderLayout.CENTER);
    }

    private void startCountdownIfNeeded() {
        if (remainingSeconds <= 0) {
            return;
        }
        countdownTimer = new Timer(1000, e -> {
            remainingSeconds--;
            updateCountdownLabel();
            if (remainingSeconds <= 0) {
                finishWith(McpApprovalDecision.REJECT);
            }
        });
        countdownTimer.start();
    }

    private void stopCountdown() {
        if (countdownTimer != null) {
            countdownTimer.stop();
            countdownTimer = null;
        }
    }

    private void updateCountdownLabel() {
        if (countdownLabel == null) {
            return;
        }
        if (remainingSeconds > 0) {
            countdownLabel.setText(I18nUtils.getString(I18nKeys.MCP_APPROVAL_COUNTDOWN, remainingSeconds));
        } else {
            countdownLabel.setText("");
        }
    }

    private void finishWith(McpApprovalDecision selected) {
        this.decision = selected != null ? selected : McpApprovalDecision.REJECT;
        stopCountdown();
        dispose();
    }

    /**
     * 由外部取消信号（如 {@code notifications/cancelled}、客户端断开或服务端关停）触发安全关闭弹窗并拒绝放行。
     */
    public void cancelExternally() {
        finishWith(McpApprovalDecision.REJECT);
    }

    public McpApprovalDecision getDecision() {
        return decision;
    }

    public JButton getAllowBtn() {
        return allowBtn;
    }

    public JButton getLeaseBtn() {
        return leaseBtn;
    }

    public JButton getDraftBtn() {
        return draftBtn;
    }

    public JButton getRejectBtn() {
        return rejectBtn;
    }

    /**
     * 为 SFTP 写文件生成简洁的 Unified Diff 变更预览，避免盲审覆写。
     *
     * @param oldContent 原文件内容（新文件时为 {@code null}）
     * @param newContent 待写入的新文件内容
     * @param maxLines   最大预览行数
     * @return Diff 文本
     */
    public static String buildUnifiedDiff(String oldContent, String newContent, int maxLines) {
        int limit = Math.max(10, maxLines);
        String safeNew = newContent != null ? newContent : "";
        String[] newLines = safeNew.split("\\r?\\n", -1);
        List<String> out = new ArrayList<>();
        if (oldContent == null) {
            out.add("+++ [NEW FILE] (" + newLines.length + " lines)");
            for (int i = 0; i < Math.min(newLines.length, limit); i++) {
                out.add("+ " + newLines[i]);
            }
            if (newLines.length > limit) {
                out.add("... (" + (newLines.length - limit) + " more lines)");
            }
            return String.join("\n", out);
        }
        String[] oldLines = oldContent.split("\\r?\\n", -1);
        int maxLen = Math.max(oldLines.length, newLines.length);
        int changed = 0;
        for (int i = 0; i < maxLen && out.size() < limit; i++) {
            String o = i < oldLines.length ? oldLines[i] : null;
            String n = i < newLines.length ? newLines[i] : null;
            if (o != null && o.equals(n)) {
                continue;
            }
            changed++;
            out.add(String.format("@@ line %d @@", i + 1));
            if (o != null && out.size() < limit) {
                out.add("- " + o);
            }
            if (n != null && out.size() < limit) {
                out.add("+ " + n);
            }
        }
        if (changed == 0) {
            return "(No content changes detected)";
        }
        if (out.size() >= limit) {
            out.add("... (diff truncated)");
        }
        return String.join("\n", out);
    }

    private static JLabel createPillBadge(String text, Color accent) {
        JLabel badge = new JLabel(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 34));
                    g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 8, 8));
                    g2.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 140));
                    g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, 8, 8));
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        badge.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        badge.setForeground(accent);
        badge.setBorder(new EmptyBorder(3, 8, 3, 8));
        badge.setOpaque(false);
        return badge;
    }

    private static JTextArea createCodePreviewArea(String text) {
        JTextArea area = new JTextArea(text != null ? text : "");
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        area.setForeground(UIManager.getColor("Label.foreground"));
        area.setBackground(ThemeUtils.isDark() ? new Color(0x18, 0x1A, 0x1E) : new Color(0xF6, 0xF7, 0xF9));
        area.setBorder(new EmptyBorder(8, 10, 8, 10));
        area.setMargin(new Insets(0, 0, 0, 0));
        area.setCaretPosition(0);
        return area;
    }

    private static JScrollPane wrapCodeScroll(JTextArea area, int prefHeight) {
        JScrollPane scroll = new JScrollPane(area);
        scroll.setPreferredSize(new Dimension(560, prefHeight));
        ScrollBarUtils.applyIdeaScrollBar(scroll);
        scroll.setBorder(BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true));
        return scroll;
    }

    private static JButton createActionButton(String text, boolean bold) {
        JButton btn = new JButton(text);
        btn.setFont(FontUtils.getUIFont(bold ? Font.BOLD : Font.PLAIN, 12.5f));
        btn.putClientProperty(FlatClientProperties.STYLE, "borderWidth: 1; default.borderWidth: 1; arc: 8; margin: 2,14,2,14;");
        btn.setOpaque(false);
        btn.setFocusable(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }
}
