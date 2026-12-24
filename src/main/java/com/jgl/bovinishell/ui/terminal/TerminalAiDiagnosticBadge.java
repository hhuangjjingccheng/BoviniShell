package com.jgl.bovinishell.ui.terminal;

import com.jgl.bovinishell.ai.AiDiagnosticService;
import com.jgl.bovinishell.ai.TerminalErrorMatch;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.ui.dialog.AiDiagnosticDialog;
import com.jgl.bovinishell.utils.FontUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.MouseEvent;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 终端 AI 智能排障诊断浮窗胶囊 (TerminalAiDiagnosticBadge)。
 * <p>
 * 负责终端高危/语法错误特征捕获后的悬浮胶囊绘制、15秒自动倒计时收起、
 * 鼠标悬停高亮交互以及点击唤起排障诊断交互弹窗 {@link AiDiagnosticDialog}。
 */
public class TerminalAiDiagnosticBadge {

    private static final Logger log = LoggerFactory.getLogger(TerminalAiDiagnosticBadge.class);

    /**
     * 宿主终端回调契约
     */
    public interface Host {
        Window getWindowAncestor();
        void insertDraftCommand(String command);
        void repaint();
        void setCursor(Cursor cursor);
    }

    private final Host host;
    private volatile boolean enabled = true;
    private volatile TerminalErrorMatch activeErrorMatch = null;
    private Rectangle capsuleBounds = null;
    private Rectangle dismissBounds = null;
    private ScheduledFuture<?> dismissTask = null;

    public TerminalAiDiagnosticBadge(Host host) {
        this.host = host;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) {
            dismiss();
        }
    }

    public TerminalErrorMatch getActiveErrorMatch() {
        return activeErrorMatch;
    }

    /**
     * 弹出显示终端 AI 智能诊断浮窗胶囊（防抖并启动 15 秒自动收起定时器）
     *
     * @param match 终端捕获的错误特征模型
     */
    public void show(TerminalErrorMatch match) {
        if (!enabled || match == null) {
            return;
        }
        this.activeErrorMatch = match;
        if (dismissTask != null) {
            dismissTask.cancel(false);
        }
        dismissTask = AppExecutors.scheduler().schedule(() -> {
            SwingUtilities.invokeLater(() -> {
                this.activeErrorMatch = null;
                this.capsuleBounds = null;
                this.dismissBounds = null;
                host.repaint();
            });
        }, 15, TimeUnit.SECONDS);
        host.repaint();
    }

    /**
     * 主动关闭收起 AI 诊断气泡
     */
    public void dismiss() {
        this.activeErrorMatch = null;
        this.capsuleBounds = null;
        this.dismissBounds = null;
        if (dismissTask != null) {
            dismissTask.cancel(false);
            dismissTask = null;
        }
        host.repaint();
    }

    /**
     * 清除碰撞检测矩形包围盒
     */
    public void clearBounds() {
        this.capsuleBounds = null;
        this.dismissBounds = null;
    }

    /**
     * 处理鼠标点击事件：判断是否击中胶囊主区域或右侧关闭按钮
     *
     * @param e 鼠标事件
     * @return true 表示已消费事件
     */
    public boolean handleMousePressed(MouseEvent e) {
        if (capsuleBounds != null && capsuleBounds.contains(e.getPoint())) {
            e.consume();
            if (dismissBounds != null && dismissBounds.contains(e.getPoint())) {
                dismiss();
            } else {
                openDialog();
            }
            return true;
        }
        return false;
    }

    /**
     * 处理鼠标移动悬停事件：置换指针光标为手型
     *
     * @param e 鼠标事件
     * @return true 表示处于胶囊区域
     */
    public boolean handleMouseMoved(MouseEvent e) {
        if (capsuleBounds != null && capsuleBounds.contains(e.getPoint())) {
            host.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            return true;
        }
        return false;
    }

    /**
     * 点击 AI 诊断气泡唤起详细排障交互弹窗
     */
    public void openDialog() {
        TerminalErrorMatch match = activeErrorMatch;
        dismiss();
        if (match == null) {
            return;
        }
        Window win = host.getWindowAncestor();
        AiDiagnosticService aiService;
        try {
            aiService = AppContext.getService(AiDiagnosticService.class);
            if (aiService == null) {
                aiService = new AiDiagnosticService();
            }
        } catch (Exception ignored) {
            aiService = new AiDiagnosticService();
        }
        try {
            AiDiagnosticDialog dialog = new AiDiagnosticDialog(win, match, aiService, host::insertDraftCommand);
            dialog.setVisible(true);
        } catch (Exception e) {
            log.warn("打开 AI 诊断对话框异常: {}", e.getMessage(), e);
        }
    }

    /**
     * 绘制悬浮 AI 诊断小徽标胶囊
     *
     * @param g2     画笔
     * @param panelW 视口宽度
     * @param panelH 视口高度
     */
    public void paint(Graphics2D g2, int panelW, int panelH) {
        paint(g2, 0, panelW, panelH);
    }

    /**
     * 在指定可见视口区域内绘制悬浮 AI 诊断小徽标胶囊（兼容水平滚动偏移场景）
     *
     * @param g2       画笔
     * @param visibleX 可见视口左边界 X（相对终端面板坐标）
     * @param visibleW 可见视口宽度
     * @param visibleH 可见视口高度
     */
    public void paint(Graphics2D g2, int visibleX, int visibleW, int visibleH) {
        TerminalErrorMatch match = activeErrorMatch;
        if (match == null) {
            capsuleBounds = null;
            dismissBounds = null;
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
            int maxTextW = Math.clamp(visibleW - 80, 160, 360);
            if (fm.stringWidth(displayText) > maxTextW) {
                while (displayText.length() > 6 && fm.stringWidth(displayText + "...") > maxTextW) {
                    displayText = displayText.substring(0, displayText.length() - 1);
                }
                displayText = displayText + "...";
            }

            int textW = fm.stringWidth(displayText);
            int capsuleW = textW + 50;
            int capsuleH = 28;
            int capsuleX = visibleX + Math.max(12, visibleW - capsuleW - 16);
            int capsuleY = Math.max(12, visibleH - capsuleH - 14);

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

            capsuleBounds = new Rectangle(capsuleX, capsuleY, capsuleW, capsuleH);
            dismissBounds = new Rectangle(closeX - 2, capsuleY, 20, capsuleH);
        } finally {
            cg.dispose();
        }
    }
}
