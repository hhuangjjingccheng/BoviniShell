package com.jgl.bovinishell.ui.components;

import com.formdev.flatlaf.ui.FlatTextAreaUI;
import com.jgl.bovinishell.utils.FontUtils;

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

/**
 * 支持中文字符自动回退的文本编辑区 UI 委托 (FallbackTextAreaUI)
 * <p>
 * 继承 FlatLaf 的 FlatTextAreaUI，保留 FlatLaf 的圆角、边框、光标和主题样式，
 * 同时在文本渲染阶段提供智能字体分段回退（Font Fallback）：
 * <ul>
 *   <li><b>英文字符、数字、代码符号与 Nerd 开发者图标</b>：使用主字体（JetBrains Mono Nerd Font）高效渲染；</li>
 *   <li><b>中文字符（CJK 统一汉字）、全角符号与 Emoji</b>：自动平滑回退至内置思源黑体（Source Han Sans CN）渲染；</li>
 *   <li>彻底解决等宽编程字体因缺少 CJK 字形而导致的“豆腐块”乱码与方框缺失问题。</li>
 * </ul>
 */
public class FallbackTextAreaUI extends FlatTextAreaUI {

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
        if (textArea != null) {
            textArea.setUI(new FallbackTextAreaUI());
        }
    }

    @Override
    public View create(Element elem) {
        Document doc = elem.getDocument();
        Object i18nFlag = doc.getProperty("i18n");
        if (Boolean.TRUE.equals(i18nFlag)) {
            return super.create(elem);
        }
        JTextComponent c = getComponent();
        if (c instanceof JTextArea textArea && textArea.getLineWrap()) {
            return new FallbackWrappedPlainView(elem, textArea.getWrapStyleWord());
        }
        return new FallbackPlainView(elem);
    }

    /**
     * 单行/不折行模式下的平滑回退 PlainView
     */
    private static class FallbackPlainView extends PlainView {
        public FallbackPlainView(Element elem) {
            super(elem);
        }

        @Override
        protected float drawUnselectedText(Graphics2D g, float x, float y, int p0, int p1) throws BadLocationException {
            JTextComponent c = (JTextComponent) getContainer();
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
     * 自动折行模式下的平滑回退 WrappedPlainView
     */
    private static class FallbackWrappedPlainView extends WrappedPlainView {
        public FallbackWrappedPlainView(Element elem, boolean wordWrap) {
            super(elem, wordWrap);
        }

        @Override
        protected float drawUnselectedText(Graphics2D g, float x, float y, int p0, int p1) throws BadLocationException {
            JTextComponent c = (JTextComponent) getContainer();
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
     * 核心渲染算法：对文本片段按字体字形支持能力进行分段（Run-level）复合绘制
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
