package com.jgl.bovinishell.ui.terminal;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.ui.terminal.TerminalInlineCompletionProvider.CompletionCandidate;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 终端内联智能补全浮窗控制器 (TerminalAutocompleteController)。
 * <p>
 * 独立管理终端输入行跟踪、候选词匹配检索、上下导航、快捷键消费、
 * 半透明水晶玻璃卡片渲染 (WindTerm 同款) 以及采纳后向底层 TTY 的精确写入。
 */
public class TerminalAutocompleteController {

    private static final Logger log = LoggerFactory.getLogger(TerminalAutocompleteController.class);

    public static final int MAX_INLINE_CANDIDATES = 6;

    /**
     * 宿主终端回调契约
     */
    public interface Host {
        boolean isConnected();
        boolean isReconnecting();
        boolean isUsingAlternateBuffer();
        void sendPayload(String payload);
        void dispatchBroadcastBytes(byte[] rawBytes);
        void repaint();
        void setCursor(Cursor cursor);
        void requestFocus();
        void recordExecutedCommand(String rawCmd);
    }

    private final Host host;
    private final TerminalInputLineTracker inputLineTracker = new TerminalInputLineTracker();
    private List<CompletionCandidate> inlineCandidates = Collections.emptyList();
    private int selectedCandidateIndex = 0;
    private boolean inlineSelectionTouched = false;
    private Rectangle inlinePopupBounds = null;
    private final List<Rectangle> inlineCandidateRowBounds = new ArrayList<>();
    private volatile boolean enabled = true;
    private int lastCursorCol = 1;
    private int lastCursorRow = 1;

    public TerminalAutocompleteController(Host host) {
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

    public boolean isVisible() {
        return inlineCandidates != null && !inlineCandidates.isEmpty();
    }

    public List<CompletionCandidate> getCandidates() {
        return inlineCandidates != null ? Collections.unmodifiableList(inlineCandidates) : List.of();
    }

    public int getSelectedIndex() {
        return selectedCandidateIndex;
    }

    public String getTrackedCurrentInput() {
        return inputLineTracker.getCurrentInput();
    }

    public Rectangle getInlinePopupBounds() {
        return inlinePopupBounds;
    }

    public void updateCursor(int col, int row) {
        this.lastCursorCol = col;
        this.lastCursorRow = row;
    }

    /**
     * 隐藏内联自动补全浮窗并清空包围盒
     */
    public void dismiss() {
        boolean hadPopup = isVisible();
        this.inlineCandidates = Collections.emptyList();
        this.selectedCandidateIndex = 0;
        this.inlineSelectionTouched = false;
        this.inlinePopupBounds = null;
        this.inlineCandidateRowBounds.clear();
        if (hadPopup) {
            host.repaint();
        }
    }

    /**
     * 重置输入行跟踪状态并收起补全浮窗
     */
    public void reset() {
        inputLineTracker.reset();
        dismiss();
    }

    /**
     * 清理弹窗布局包围盒（在断线或重连时不绘制但保留状态）
     */
    public void clearPopupBounds() {
        this.inlinePopupBounds = null;
        this.inlineCandidateRowBounds.clear();
    }

    /**
     * 上下移动内联自动补全选中项
     *
     * @param delta 偏移量 (+1 或 -1)
     */
    public void moveSelection(int delta) {
        if (!isVisible()) {
            return;
        }
        int count = Math.min(MAX_INLINE_CANDIDATES, inlineCandidates.size());
        selectedCandidateIndex = (selectedCandidateIndex + delta + count) % count;
        inlineSelectionTouched = true;
        host.repaint();
    }

    /**
     * 采纳当前高亮的补全候选项并写入 TTY
     *
     * @return true 表示成功采纳
     */
    public boolean acceptSelected() {
        return accept(selectedCandidateIndex);
    }

    /**
     * 采纳指定索引的补全候选项并写入 TTY
     *
     * @param index 候选条目索引
     * @return true 表示成功采纳
     */
    public boolean accept(int index) {
        List<CompletionCandidate> candidates = inlineCandidates;
        if (candidates == null || index < 0 || index >= candidates.size()) {
            return false;
        }
        CompletionCandidate chosen = candidates.get(index);
        String currentInput = inputLineTracker.getCurrentInput();
        String payload = TerminalInlineCompletionProvider.computeCompletionWriteString(currentInput, chosen);

        dismiss();
        inputLineTracker.reset();
        inputLineTracker.feed(chosen.getCommand());

        if (payload != null && !payload.isEmpty()) {
            host.sendPayload(payload);
        }
        host.requestFocus();
        return true;
    }

    /**
     * 处理用户键入字符输入流
     *
     * @param text     文本内容
     * @param rawBytes 原始字节流
     */
    public void onUserTerminalInput(String text, byte[] rawBytes) {
        if (rawBytes != null && rawBytes.length > 0) {
            host.dispatchBroadcastBytes(rawBytes);
        }
        if (text == null || text.isEmpty()) {
            return;
        }
        Runnable uiUpdate = () -> {
            if (text.indexOf('\r') >= 0 || text.indexOf('\n') >= 0) {
                String pendingCmd = inputLineTracker.getCurrentInput();
                host.recordExecutedCommand(pendingCmd);
            }
            inputLineTracker.feed(text);
            refreshCandidates();
        };
        if (SwingUtilities.isEventDispatchThread()) {
            uiUpdate.run();
        } else {
            SwingUtilities.invokeLater(uiUpdate);
        }
    }

    /**
     * 刷新候选词补全推荐列表
     */
    public void refreshCandidates() {
        if (!enabled || !host.isConnected() || host.isReconnecting() || host.isUsingAlternateBuffer()) {
            dismiss();
            return;
        }
        String currentInput = inputLineTracker.getCurrentInput();
        if (currentInput == null || currentInput.isBlank()) {
            dismiss();
            return;
        }
        List<CompletionCandidate> suggestions =
                TerminalInlineCompletionProvider.suggest(currentInput, MAX_INLINE_CANDIDATES);
        if (suggestions.isEmpty()) {
            dismiss();
            return;
        }
        this.inlineCandidates = suggestions;
        this.selectedCandidateIndex = 0;
        this.inlineSelectionTouched = false;
        host.repaint();
    }

    /**
     * 模拟用户键入（供测试或自动化脚本使用）
     *
     * @param text 文本
     */
    public void simulateUserInput(String text) {
        if (text != null && !text.isEmpty()) {
            onUserTerminalInput(text, null);
        }
    }

    /**
     * 处理键盘事件拦截：ESC/上下箭头/Tab/回车
     *
     * @param e 键盘事件
     * @return true 表示已消费事件
     */
    public boolean handleKeyEvent(KeyEvent e) {
        if (e == null || !isVisible() || e.getID() != KeyEvent.KEY_PRESSED) {
            return false;
        }
        boolean hasModifier = e.isControlDown() || e.isMetaDown() || e.isAltDown();
        if (!hasModifier) {
            switch (e.getKeyCode()) {
                case KeyEvent.VK_ESCAPE -> {
                    e.consume();
                    dismiss();
                    return true;
                }
                case KeyEvent.VK_DOWN -> {
                    e.consume();
                    moveSelection(1);
                    return true;
                }
                case KeyEvent.VK_UP -> {
                    e.consume();
                    moveSelection(-1);
                    return true;
                }
                case KeyEvent.VK_TAB -> {
                    e.consume();
                    acceptSelected();
                    return true;
                }
                case KeyEvent.VK_ENTER -> {
                    if (inlineSelectionTouched) {
                        e.consume();
                        acceptSelected();
                        return true;
                    }
                }
                default -> {
                }
            }
        }
        return false;
    }

    /**
     * 处理鼠标点击事件：点击候选项直接采纳，点击外部区域收起
     *
     * @param e 鼠标事件
     * @return true 表示已拦截消费事件
     */
    public boolean handleMousePressed(MouseEvent e) {
        if (!isVisible()) {
            return false;
        }
        if (inlinePopupBounds != null && inlinePopupBounds.contains(e.getPoint())) {
            for (int i = 0; i < inlineCandidateRowBounds.size(); i++) {
                if (inlineCandidateRowBounds.get(i).contains(e.getPoint())) {
                    e.consume();
                    accept(i);
                    return true;
                }
            }
            e.consume();
            return true;
        } else {
            dismiss();
            return false;
        }
    }

    /**
     * 处理鼠标移动悬停事件：更新高亮选中项并切换手型光标
     *
     * @param e 鼠标事件
     * @return true 表示处于补全浮窗区域
     */
    public boolean handleMouseMoved(MouseEvent e) {
        if (!isVisible() || inlinePopupBounds == null || !inlinePopupBounds.contains(e.getPoint())) {
            return false;
        }
        for (int i = 0; i < inlineCandidateRowBounds.size(); i++) {
            if (inlineCandidateRowBounds.get(i).contains(e.getPoint())) {
                if (selectedCandidateIndex != i) {
                    selectedCandidateIndex = i;
                    inlineSelectionTouched = true;
                    host.repaint();
                }
                host.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                return true;
            }
        }
        return false;
    }

    /**
     * 在光标正下方（靠近底部时自动翻转至光标上方）绘制半透明水晶玻璃内联自动补全浮窗（WindTerm 同款）
     *
     * @param g2          画笔
     * @param panelW      终端主面板宽度
     * @param panelH      终端主面板高度
     * @param charSize    单个字符宽高尺寸
     * @param insetX      终端左内边距
     * @param isDarkTheme 是否为深色模式
     */
    public void paintPopup(Graphics2D g2, int panelW, int panelH, Dimension charSize, int insetX, boolean isDarkTheme) {
        paintPopup(g2, 0, panelW, panelH, charSize, insetX, isDarkTheme);
    }

    /**
     * 在指定可见视口区域内绘制光标跟随式自动补全浮窗（兼容水平滚动偏移场景）
     */
    public void paintPopup(Graphics2D g2, int visibleX, int visibleW, int visibleH,
                           Dimension charSize, int insetX, boolean isDarkTheme) {
        List<CompletionCandidate> candidates = inlineCandidates;
        if (candidates == null || candidates.isEmpty() || visibleW < 160 || visibleH < 80) {
            clearPopupBounds();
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
            int maxPopupW = Math.clamp(visibleW - 16, 160, 520);
            int popupW = Math.min(desiredW, maxPopupW);
            int popupH = padY * 2 + count * rowH + footerH;

            int charW = (charSize != null && charSize.width > 0) ? charSize.width : 8;
            int charH = (charSize != null && charSize.height > 0) ? charSize.height : 16;
            int col = Math.max(1, lastCursorCol);
            int row = Math.max(1, lastCursorRow);

            int anchorX = insetX + (col - 1) * charW;
            int belowY = row * charH + 4;
            int aboveY = (row - 1) * charH - popupH - 4;

            int minPopupX = visibleX + 6;
            int maxPopupX = Math.max(minPopupX, visibleX + visibleW - popupW - 6);
            int popupX = Math.clamp(anchorX, minPopupX, maxPopupX);
            int popupY;
            if (belowY + popupH <= visibleH - 6 || aboveY < 4) {
                popupY = Math.clamp(belowY, 4, Math.max(4, visibleH - popupH - 6));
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

            int selIdx = Math.clamp(selectedCandidateIndex, 0, Math.max(0, count - 1));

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

    private static String ellipsizeCommand(String cmd, FontMetrics fm, int maxWidth) {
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
}
