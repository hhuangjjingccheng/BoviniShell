package com.jgl.bovinishell.ui.editor;

import com.jgl.bovinishell.ui.TerminalWallpaperRenderer;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.event.CaretEvent;
import javax.swing.event.CaretListener;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.Element;
import java.awt.*;

/**
 * 现代极简代码编辑器行号边栏组件 (LineNumberGutter)
 * <p>
 * 遵循 IntelliJ IDEA 行号设计规范：等宽右对齐排版、自适应宽度拓展、当前行高亮与微细分割线。
 */
public class LineNumberGutter extends JComponent implements DocumentListener, CaretListener {
    private static final int HORIZONTAL_PADDING = 8;
    private final JTextArea textArea;
    private int lastDigits = 0;
    private int lastHeight = 0;

    public LineNumberGutter(JTextArea textArea) {
        this.textArea = textArea;
        setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        setBackground(ThemeUtils.getCardBackgroundColor());
        setOpaque(false);

        Border lineBorder = new MatteBorder(0, 0, 0, 1, ThemeUtils.getHeaderSeparatorColor());
        Border emptyBorder = new EmptyBorder(textArea.getInsets().top, HORIZONTAL_PADDING, textArea.getInsets().bottom, HORIZONTAL_PADDING);
        setBorder(new CompoundBorder(lineBorder, emptyBorder));

        textArea.getDocument().addDocumentListener(this);
        textArea.addCaretListener(this);
        updatePreferredSize();
    }

    private void updatePreferredSize() {
        Element root = textArea.getDocument().getDefaultRootElement();
        int lines = root.getElementCount();
        int digits = Math.max(3, String.valueOf(lines).length());

        if (digits != lastDigits || textArea.getHeight() != lastHeight) {
            lastDigits = digits;
            lastHeight = textArea.getHeight();
            FontMetrics fm = getFontMetrics(getFont());
            int width = fm.charWidth('0') * digits + HORIZONTAL_PADDING * 2 + 1;
            Dimension d = new Dimension(width, Math.max(textArea.getHeight(), 100));
            setPreferredSize(d);
            setSize(d);
            revalidate();
            repaint();
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            if (!TerminalWallpaperRenderer.getInstance().hasWallpaper()) {
                g2.setColor(ThemeUtils.getCardBackgroundColor());
                g2.fillRect(0, 0, getWidth(), getHeight());
            }

            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            int fontAscent = fm.getAscent();

            Rectangle clip = g2.getClipBounds();
            Element root = textArea.getDocument().getDefaultRootElement();
            int totalLines = root.getElementCount();

            int caretLine = 0;
            try {
                caretLine = root.getElementIndex(textArea.getCaretPosition());
            } catch (Exception ignored) {
            }

            Color normalColor = ThemeUtils.isDark() ? new Color(0x6C, 0x70, 0x7E) : new Color(0x9E, 0xA0, 0xA6);
            Color activeColor = ThemeUtils.isDark() ? new Color(0xDF, 0xE1, 0xE5) : new Color(0x2E, 0x31, 0x38);

            int startOffset = textArea.viewToModel2D(new Point(0, clip.y));
            int endOffset = textArea.viewToModel2D(new Point(0, clip.y + clip.height));

            int startLine = root.getElementIndex(startOffset);
            int endLine = root.getElementIndex(endOffset);

            for (int line = startLine; line <= endLine && line < totalLines; line++) {
                Element lineElem = root.getElement(line);
                try {
                    Rectangle lineRect = textArea.modelToView2D(lineElem.getStartOffset()).getBounds();
                    int y = lineRect.y + fontAscent;
                    String lineStr = String.valueOf(line + 1);
                    int strWidth = fm.stringWidth(lineStr);
                    int x = getWidth() - HORIZONTAL_PADDING - strWidth - 1;

                    if (line == caretLine) {
                        g2.setColor(activeColor);
                    } else {
                        g2.setColor(normalColor);
                    }
                    g2.drawString(lineStr, x, y);
                } catch (BadLocationException ignored) {
                }
            }

            // 右侧分割线
            g2.setColor(ThemeUtils.getHeaderSeparatorColor());
            g2.drawLine(getWidth() - 1, 0, getWidth() - 1, getHeight());
        } finally {
            g2.dispose();
        }
    }

    @Override
    public void insertUpdate(DocumentEvent e) {
        SwingUtilities.invokeLater(this::updatePreferredSize);
    }

    @Override
    public void removeUpdate(DocumentEvent e) {
        SwingUtilities.invokeLater(this::updatePreferredSize);
    }

    @Override
    public void changedUpdate(DocumentEvent e) {
        SwingUtilities.invokeLater(this::updatePreferredSize);
    }

    @Override
    public void caretUpdate(CaretEvent e) {
        repaint();
    }
}
