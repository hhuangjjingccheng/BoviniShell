package com.jgl.bovinishell.ui.editor;

import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 现代极简代码编辑器行号边栏组件 (LineNumberGutter)
 * <p>
 * 遵循 IntelliJ IDEA 行号设计规范：
 * <ul>
 *   <li>等宽右对齐排版、自适应宽度拓展、当前行高亮与微细分割线；</li>
 *   <li>左边缘高保真 VCS 差异变更条绘制 (INSERT 鲜绿 / MODIFY 专注蓝 / DELETE 楔形折角)；</li>
 *   <li>悬停高亮指针与点击交互弹出差异对比。</li>
 * </ul>
 */
public class LineNumberGutter extends JComponent implements DocumentListener, CaretListener {
    private static final Logger log = LoggerFactory.getLogger(LineNumberGutter.class);
    public static final int MARKER_WIDTH = 4;
    private static final int LEFT_PADDING = 10;
    private static final int RIGHT_PADDING = 8;

    private final JTextArea textArea;
    private int lastDigits = 0;
    private int lastHeight = 0;

    private List<GutterChangeChunk> chunks = Collections.emptyList();
    private BiConsumer<GutterChangeChunk, Point> onChunkClicked;
    private Consumer<GutterChangeChunk> onChunkDoubleClicked;

    public LineNumberGutter(JTextArea textArea) {
        this.textArea = textArea;
        setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        setBackground(ThemeUtils.getCardBackgroundColor());
        setOpaque(false);

        Border lineBorder = new MatteBorder(0, 0, 0, 1, ThemeUtils.getHeaderSeparatorColor());
        Border emptyBorder = new EmptyBorder(textArea.getInsets().top, LEFT_PADDING, textArea.getInsets().bottom, RIGHT_PADDING);
        setBorder(new CompoundBorder(lineBorder, emptyBorder));

        textArea.getDocument().addDocumentListener(this);
        textArea.addCaretListener(this);
        initMouseInteractions();
        updatePreferredSize();
    }

    private void initMouseInteractions() {
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                GutterChangeChunk chunk = findChunkAtPoint(e.getPoint());
                if (chunk != null) {
                    if (e.getClickCount() == 2) {
                        if (onChunkDoubleClicked != null) {
                            onChunkDoubleClicked.accept(chunk);
                        }
                    } else if (e.getClickCount() == 1) {
                        if (onChunkClicked != null) {
                            onChunkClicked.accept(chunk, e.getPoint());
                        }
                    }
                }
            }
        });

        addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                GutterChangeChunk chunk = findChunkAtPoint(e.getPoint());
                if (chunk != null) {
                    setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                    String tip = chunk.type().getDisplayName() + ": 第 " + chunk.startLine()
                            + (chunk.getLineCount() > 1 ? ("-" + chunk.endLine()) : "")
                            + " 行 (点击跳转对比 / 回滚)";
                    setToolTipText(tip);
                } else {
                    setCursor(Cursor.getDefaultCursor());
                    setToolTipText(null);
                }
            }
        });
    }

    public void setChangeChunks(List<GutterChangeChunk> newChunks) {
        this.chunks = (newChunks != null) ? new ArrayList<>(newChunks) : Collections.emptyList();
        repaint();
    }

    public List<GutterChangeChunk> getChangeChunks() {
        return Collections.unmodifiableList(chunks);
    }

    public void setOnChunkClicked(BiConsumer<GutterChangeChunk, Point> onChunkClicked) {
        this.onChunkClicked = onChunkClicked;
    }

    public void setOnChunkDoubleClicked(Consumer<GutterChangeChunk> onChunkDoubleClicked) {
        this.onChunkDoubleClicked = onChunkDoubleClicked;
    }

    public GutterChangeChunk findChunkAtPoint(Point p) {
        if (chunks.isEmpty() || p == null) return null;
        for (GutterChangeChunk chunk : chunks) {
            Rectangle r = getChunkBounds(chunk);
            if (r != null && r.contains(p)) {
                return chunk;
            }
        }
        return null;
    }

    public Rectangle getChunkBounds(GutterChangeChunk chunk) {
        if (chunk == null) return null;
        try {
            Element root = textArea.getDocument().getDefaultRootElement();
            int total = root.getElementCount();
            if (chunk.type() == GutterChangeType.DELETE) {
                int lineIdx = Math.clamp(chunk.startLine() - 1, 0, Math.max(0, total - 1));
                Rectangle r = textArea.modelToView2D(root.getElement(lineIdx).getStartOffset()).getBounds();
                return new Rectangle(0, r.y + r.height - 4, getWidth(), 8);
            } else {
                int startIdx = Math.clamp(chunk.startLine() - 1, 0, Math.max(0, total - 1));
                int endIdx = Math.clamp(chunk.endLine() - 1, 0, Math.max(0, total - 1));
                Rectangle r1 = textArea.modelToView2D(root.getElement(startIdx).getStartOffset()).getBounds();
                Rectangle r2 = textArea.modelToView2D(root.getElement(endIdx).getStartOffset()).getBounds();
                int y1 = r1.y;
                int y2 = r2.y + r2.height;
                return new Rectangle(0, y1, getWidth(), Math.max(r1.height, y2 - y1));
            }
        } catch (Exception e) {
            return null;
        }
    }

    private void updatePreferredSize() {
        Element root = textArea.getDocument().getDefaultRootElement();
        int lines = root.getElementCount();
        int digits = Math.max(3, String.valueOf(lines).length());

        if (digits != lastDigits || textArea.getHeight() != lastHeight) {
            lastDigits = digits;
            lastHeight = textArea.getHeight();
            FontMetrics fm = getFontMetrics(getFont());
            int width = fm.charWidth('0') * digits + LEFT_PADDING + RIGHT_PADDING + 1;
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
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (!AreaWallpaperRenderer.forArea(AreaType.TERMINAL).hasWallpaper()) {
                g2.setColor(ThemeUtils.getCardBackgroundColor());
                g2.fillRect(0, 0, getWidth(), getHeight());
            }

            Rectangle clip = g2.getClipBounds();
            if (clip == null) {
                clip = new Rectangle(0, 0, getWidth(), getHeight());
            }

            // 1. 绘制左侧边缘差异标记 (VCS Gutter Markers)
            if (!chunks.isEmpty()) {
                for (GutterChangeChunk chunk : chunks) {
                    Rectangle r = getChunkBounds(chunk);
                    if (r == null || !clip.intersects(r)) continue;

                    g2.setColor(chunk.type().getColor());
                    if (chunk.type() == GutterChangeType.DELETE) {
                        int triY = r.y + r.height / 2;
                        int[] xPoints = {1, 6, 1};
                        int[] yPoints = {triY - 3, triY, triY + 3};
                        g2.fillPolygon(xPoints, yPoints, 3);
                    } else {
                        g2.fillRoundRect(2, r.y, MARKER_WIDTH, r.height, 2, 2);
                    }
                }
            }

            // 2. 绘制行号文本
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            int fontAscent = fm.getAscent();

            Element root = textArea.getDocument().getDefaultRootElement();
            int totalLines = root.getElementCount();

            int caretLine = 0;
            try {
                caretLine = root.getElementIndex(textArea.getCaretPosition());
            } catch (Exception e) {
                log.trace("获取光标行号异常: {}", e.getMessage());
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
                    int x = getWidth() - RIGHT_PADDING - strWidth - 1;

                    if (line == caretLine) {
                        g2.setColor(activeColor);
                    } else {
                        g2.setColor(normalColor);
                    }
                    g2.drawString(lineStr, x, y);
                } catch (BadLocationException e) {
                    log.trace("行号模型转换坐标异常 [line={}]: {}", line, e.getMessage());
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
