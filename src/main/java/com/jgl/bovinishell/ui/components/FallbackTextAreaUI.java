package com.jgl.bovinishell.ui.components;

import com.formdev.flatlaf.ui.FlatTextAreaUI;
import com.jgl.bovinishell.ui.syntax.LogSyntaxTheme;
import com.jgl.bovinishell.ui.syntax.LogToken;
import com.jgl.bovinishell.ui.syntax.LogTokenType;
import com.jgl.bovinishell.ui.syntax.McpLogLexer;
import com.jgl.bovinishell.ui.syntax.ShellLexer;
import com.jgl.bovinishell.ui.syntax.ShellSyntaxTheme;
import com.jgl.bovinishell.ui.syntax.ShellToken;
import com.jgl.bovinishell.ui.syntax.ShellTokenType;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.JComponent;
import javax.swing.JTextArea;
import javax.swing.plaf.ComponentUI;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.Element;
import javax.swing.text.JTextComponent;
import javax.swing.text.PlainView;
import javax.swing.text.Segment;
import javax.swing.text.TabExpander;
import javax.swing.text.View;
import javax.swing.text.WrappedPlainView;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.util.Collections;
import java.util.List;

/**
 * 支持中文字符自动回退与 Shell 语法智能高亮的文本编辑区 UI 委托 (FallbackTextAreaUI)
 * <p>
 * 继承 FlatLaf 的 FlatTextAreaUI，具备以下核心能力：
 * <ul>
 *   <li><b>智能中英文字体分段回退 (Font Fallback)</b>：英文字符使用主字体，中文字符平滑回退至内置思源黑体；</li>
 *   <li><b>IntelliJ IDEA 级 Shell 语法高亮</b>：对注释、关键字、内置命令、字符串、变量、函数声明、数字等进行高保真着色；</li>
 *   <li><b>深浅主题自适应</b>：随全局深色/浅色模式无缝切换 IDEA 调色板；</li>
 *   <li><b>高性能低开销</b>：底层保持原生纯文本 Document，视图绘制层毫秒级流式分词与缓存，打字顺滑零卡顿。</li>
 * </ul>
 */
public class FallbackTextAreaUI extends FlatTextAreaUI {

    /**
     * 启用 Shell 语法高亮特性的 ClientProperty Key
     */
    public static final String PROPERTY_SYNTAX_SHELL = "syntax.shell";

    /**
     * 启用 SRE / MCP 日志语义高亮特性的 ClientProperty Key
     */
    public static final String PROPERTY_SYNTAX_LOG = "syntax.log";

    private static final String PROP_TOKENS_CACHE = "bovini.shell.tokens";
    private static final String PROP_TOKENS_HASH = "bovini.shell.tokens.hash";
    private static final String PROP_LOG_TOKENS_CACHE = "bovini.log.tokens";
    private static final String PROP_LOG_TOKENS_HASH = "bovini.log.tokens.hash";

    /**
     * 创建 UI 委托实例。
     *
     * @param c 目标组件
     * @return ComponentUI 实例
     */
    public static ComponentUI createUI(JComponent c) {
        return new FallbackTextAreaUI();
    }

    /**
     * 便捷方法：为指定的 JTextArea 应用带有中文字体回退特性的 UI。
     *
     * @param textArea 目标文本区域
     */
    public static void apply(JTextArea textArea) {
        apply(textArea, false);
    }

    /**
     * 便捷方法：为指定的 JTextArea 应用 Shell 语法高亮与中文字体回退特性。
     *
     * @param textArea 目标文本区域
     */
    public static void applyShellSyntax(JTextArea textArea) {
        apply(textArea, true);
    }

    /**
     * 便捷方法：为指定的 JTextArea 应用 SRE / MCP 日志语义高亮与中文字体回退特性。
     *
     * @param textArea 目标文本区域
     */
    public static void applyLogSyntax(JTextArea textArea) {
        if (textArea != null) {
            textArea.putClientProperty(PROPERTY_SYNTAX_SHELL, Boolean.FALSE);
            textArea.putClientProperty(PROPERTY_SYNTAX_LOG, Boolean.TRUE);
            textArea.setUI(new FallbackTextAreaUI());
        }
    }

    /**
     * 为指定的 JTextArea 应用 UI，并可配置是否开启 Shell 语法高亮。
     *
     * @param textArea          目标文本区域
     * @param enableShellSyntax 是否开启 Shell 语法高亮
     */
    public static void apply(JTextArea textArea, boolean enableShellSyntax) {
        if (textArea != null) {
            textArea.putClientProperty(PROPERTY_SYNTAX_LOG, Boolean.FALSE);
            if (enableShellSyntax) {
                textArea.putClientProperty(PROPERTY_SYNTAX_SHELL, Boolean.TRUE);
            }
            textArea.setUI(new FallbackTextAreaUI());
        }
    }

    @Override
    public View create(Element elem) {
        JTextComponent c = getComponent();
        if (c instanceof JTextArea textArea && textArea.getLineWrap()) {
            return new FallbackWrappedPlainView(elem, textArea.getWrapStyleWord());
        }
        return new FallbackPlainView(elem);
    }

    /**
     * 单行/不折行模式下的平滑回退与语法高亮 PlainView
     */
    private static class FallbackPlainView extends PlainView {
        public FallbackPlainView(Element elem) {
            super(elem);
        }

        @Override
        protected float drawUnselectedText(Graphics2D g, float x, float y, int p0, int p1) throws BadLocationException {
            JTextComponent c = (JTextComponent) getContainer();
            if (isLogSyntaxEnabled(c)) {
                return drawLogHighlightedText(g, x, y, p0, p1, this);
            }
            if (isShellSyntaxEnabled(c)) {
                return drawHighlightedText(g, x, y, p0, p1, this);
            }
            g.setColor(c != null ? c.getForeground() : Color.WHITE);
            return drawCompositeText(g, x, y, p0, p1, this);
        }

        @Override
        protected float drawSelectedText(Graphics2D g, float x, float y, int p0, int p1) throws BadLocationException {
            JTextComponent c = (JTextComponent) getContainer();
            g.setColor(c != null ? c.getSelectedTextColor() : Color.WHITE);
            return drawCompositeText(g, x, y, p0, p1, this);
        }
    }

    /**
     * 自动折行模式下的平滑回退与语法高亮 WrappedPlainView
     */
    private static class FallbackWrappedPlainView extends WrappedPlainView {
        public FallbackWrappedPlainView(Element elem, boolean wordWrap) {
            super(elem, wordWrap);
        }

        @Override
        protected float drawUnselectedText(Graphics2D g, float x, float y, int p0, int p1) throws BadLocationException {
            JTextComponent c = (JTextComponent) getContainer();
            if (isLogSyntaxEnabled(c)) {
                return drawLogHighlightedText(g, x, y, p0, p1, this);
            }
            if (isShellSyntaxEnabled(c)) {
                return drawHighlightedText(g, x, y, p0, p1, this);
            }
            g.setColor(c != null ? c.getForeground() : Color.WHITE);
            return drawCompositeText(g, x, y, p0, p1, this);
        }

        @Override
        protected float drawSelectedText(Graphics2D g, float x, float y, int p0, int p1) throws BadLocationException {
            JTextComponent c = (JTextComponent) getContainer();
            g.setColor(c != null ? c.getSelectedTextColor() : Color.WHITE);
            return drawCompositeText(g, x, y, p0, p1, this);
        }
    }

    /**
     * 判断目标文本组件是否启用了 Shell 语法高亮
     */
    private static boolean isShellSyntaxEnabled(JTextComponent c) {
        if (c == null) return false;
        Object prop = c.getClientProperty(PROPERTY_SYNTAX_SHELL);
        return Boolean.TRUE.equals(prop);
    }

    /**
     * 判断目标文本组件是否启用了 SRE / MCP 日志语义高亮
     */
    private static boolean isLogSyntaxEnabled(JTextComponent c) {
        if (c == null) return false;
        Object prop = c.getClientProperty(PROPERTY_SYNTAX_LOG);
        return Boolean.TRUE.equals(prop);
    }

    /**
     * 获取或缓存 Document 的 Shell 词法分词结果
     */
    @SuppressWarnings("unchecked")
    private static List<ShellToken> getOrComputeTokens(Document doc) {
        try {
            int len = doc.getLength();
            if (len == 0) return Collections.emptyList();
            String text = doc.getText(0, len);
            int currentHash = text.hashCode();

            Object cachedHash = doc.getProperty(PROP_TOKENS_HASH);
            Object cachedTokens = doc.getProperty(PROP_TOKENS_CACHE);

            if (cachedHash instanceof Integer h && h == currentHash && cachedTokens instanceof List<?>) {
                return (List<ShellToken>) cachedTokens;
            }

            List<ShellToken> freshTokens = ShellLexer.tokenize(text);
            doc.putProperty(PROP_TOKENS_HASH, currentHash);
            doc.putProperty(PROP_TOKENS_CACHE, freshTokens);
            return freshTokens;
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    /**
     * 获取或缓存 Document 的 SRE / MCP 日志词法分词结果
     */
    @SuppressWarnings("unchecked")
    private static List<LogToken> getOrComputeLogTokens(Document doc) {
        try {
            int len = doc.getLength();
            if (len == 0) return Collections.emptyList();
            String text = doc.getText(0, len);
            int currentHash = text.hashCode();

            Object cachedHash = doc.getProperty(PROP_LOG_TOKENS_HASH);
            Object cachedTokens = doc.getProperty(PROP_LOG_TOKENS_CACHE);

            if (cachedHash instanceof Integer h && h == currentHash && cachedTokens instanceof List<?>) {
                return (List<LogToken>) cachedTokens;
            }

            List<LogToken> freshTokens = McpLogLexer.tokenize(text);
            doc.putProperty(PROP_LOG_TOKENS_HASH, currentHash);
            doc.putProperty(PROP_LOG_TOKENS_CACHE, freshTokens);
            return freshTokens;
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    private static int findFirstShellTokenIndex(List<ShellToken> tokens, int offset) {
        int low = 0;
        int high = tokens.size() - 1;
        int ans = tokens.size();
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (tokens.get(mid).getEndOffset() > offset) {
                ans = mid;
                high = mid - 1;
            } else {
                low = mid + 1;
            }
        }
        return ans;
    }

    private static int findFirstLogTokenIndex(List<LogToken> tokens, int offset) {
        int low = 0;
        int high = tokens.size() - 1;
        int ans = tokens.size();
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (tokens.get(mid).getEndOffset() > offset) {
                ans = mid;
                high = mid - 1;
            } else {
                low = mid + 1;
            }
        }
        return ans;
    }

    /**
     * SRE / MCP 日志语义高亮渲染引擎（二分定位首 Token，大文件滚动零卡顿）
     */
    private static float drawLogHighlightedText(Graphics2D g, float x, float y, int p0, int p1, TabExpander expander) throws BadLocationException {
        Document doc = ((View) expander).getDocument();
        List<LogToken> tokens = getOrComputeLogTokens(doc);

        Component comp = ((View) expander).getContainer();
        boolean isDark = ThemeUtils.isDark();
        Color defaultColor = comp != null ? comp.getForeground() : LogSyntaxTheme.getColor(LogTokenType.DEFAULT, isDark);

        float curX = x;
        int curOffset = p0;

        for (int i = findFirstLogTokenIndex(tokens, curOffset); i < tokens.size(); i++) {
            LogToken token = tokens.get(i);
            if (token.getStartOffset() >= p1) {
                break;
            }
            if (token.getStartOffset() > curOffset) {
                int gapEnd = Math.min(token.getStartOffset(), p1);
                g.setColor(defaultColor);
                curX = drawCompositeText(g, curX, y, curOffset, gapEnd, expander);
                curOffset = gapEnd;
                if (curOffset >= p1) break;
            }
            int tokStart = Math.max(curOffset, token.getStartOffset());
            int tokEnd = Math.min(p1, token.getEndOffset());
            if (tokEnd > tokStart) {
                Color tokenColor = LogSyntaxTheme.getColor(token.getType(), isDark);
                g.setColor(tokenColor != null ? tokenColor : defaultColor);
                curX = drawCompositeText(g, curX, y, tokStart, tokEnd, expander);
                curOffset = tokEnd;
            }
        }

        if (curOffset < p1) {
            g.setColor(defaultColor);
            curX = drawCompositeText(g, curX, y, curOffset, p1, expander);
        }
        return curX;
    }

    /**
     * 语法高亮多色分段渲染引擎
     */
    private static float drawHighlightedText(Graphics2D g, float x, float y, int p0, int p1, TabExpander expander) throws BadLocationException {
        Document doc = ((View) expander).getDocument();
        List<ShellToken> tokens = getOrComputeTokens(doc);

        Component comp = ((View) expander).getContainer();
        boolean isDark = ThemeUtils.isDark();
        Color defaultColor = comp != null ? comp.getForeground() : ShellSyntaxTheme.getColor(ShellTokenType.DEFAULT, isDark);

        float curX = x;
        int curOffset = p0;

        for (int i = findFirstShellTokenIndex(tokens, curOffset); i < tokens.size(); i++) {
            ShellToken token = tokens.get(i);
            // Token 超出当前绘制区间，结束
            if (token.getStartOffset() >= p1) {
                break;
            }

            // 绘制 Token 前面的默认文本间隙 (如空白、未匹配参数)
            if (token.getStartOffset() > curOffset) {
                int gapEnd = Math.min(token.getStartOffset(), p1);
                g.setColor(defaultColor);
                curX = drawCompositeText(g, curX, y, curOffset, gapEnd, expander);
                curOffset = gapEnd;
                if (curOffset >= p1) break;
            }

            // 绘制 Token 本身在 [p0, p1] 内的部分
            int tokStart = Math.max(curOffset, token.getStartOffset());
            int tokEnd = Math.min(p1, token.getEndOffset());
            if (tokEnd > tokStart) {
                Color tokenColor = ShellSyntaxTheme.getColor(token.getType(), isDark);
                g.setColor(tokenColor != null ? tokenColor : defaultColor);
                curX = drawCompositeText(g, curX, y, tokStart, tokEnd, expander);
                curOffset = tokEnd;
            }
        }

        // 绘制剩余的末尾间隙
        if (curOffset < p1) {
            g.setColor(defaultColor);
            curX = drawCompositeText(g, curX, y, curOffset, p1, expander);
        }

        return curX;
    }

    /**
     * 核心字体回退渲染算法：对文本片段按字体字形支持能力进行分段（Run-level）复合绘制
     */
    private static float drawCompositeText(Graphics2D g, float x, float y, int p0, int p1, TabExpander expander) throws BadLocationException {
        Document doc = ((View) expander).getDocument();
        Segment s = new Segment();
        doc.getText(p0, p1 - p0, s);
        if (s.count == 0) {
            return x;
        }

        Component comp = ((View) expander).getContainer();
        Font primaryFont = comp != null ? comp.getFont() : g.getFont();
        Font fallbackFont = FontUtils.getFallbackFont();
        Font fbFont = (fallbackFont != null && primaryFont != null)
                ? fallbackFont.deriveFont(primaryFont.getStyle(), primaryFont.getSize2D())
                : primaryFont;

        char[] chars = s.array;
        int offset = s.offset;
        int end = offset + s.count;
        int i = offset;
        float curX = x;

        while (i < end) {
            // 制表符 (Tab) 对齐处理
            if (chars[i] == '\t') {
                if (expander != null) {
                    curX = expander.nextTabStop(curX, p0 + (i - offset));
                } else {
                    curX += 32f;
                }
                i++;
                continue;
            }

            boolean can = primaryFont != null && primaryFont.canDisplay(chars[i]);
            int start = i;
            while (i < end && chars[i] != '\t' && (primaryFont != null && primaryFont.canDisplay(chars[i])) == can) {
                i++;
            }
            int runLen = i - start;
            Font f = can ? primaryFont : fbFont;
            g.setFont(f);
            FontMetrics fm = g.getFontMetrics(f);
            g.drawChars(chars, start, runLen, (int) curX, (int) y);
            curX += fm.charsWidth(chars, start, runLen);
        }
        return curX;
    }
}
