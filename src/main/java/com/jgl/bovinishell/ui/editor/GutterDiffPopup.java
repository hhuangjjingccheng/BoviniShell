package com.jgl.bovinishell.ui.editor;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.List;

/**
 * 1:1 复刻 IntelliJ IDEA 风格的行号边栏差异悬浮预览与快速操作气泡 (GutterDiffPopup)。
 * <p>
 * 提供快捷操作栏：
 * <ul>
 *   <li>[↑] 上一处差异 (Previous Change)</li>
 *   <li>[↓] 下一处差异 (Next Change)</li>
 *   <li>[↶] 回滚此行/块修改 (Rollback Lines)</li>
 *   <li>[⎘] 跳转完整对比 (Show Diff Dialog)</li>
 * </ul>
 * 以及原始基准代码差异对照区，支持一键跳转至 {@code GitDiffDialog} 像素级对齐视图。
 */
public class GutterDiffPopup extends JPopupMenu {

    public interface PopupCallback {
        void onShowDiff(GutterChangeChunk chunk);
        void onRollback(GutterChangeChunk chunk);
        void onNavigatePrev(GutterChangeChunk chunk);
        void onNavigateNext(GutterChangeChunk chunk);
    }

    private final GutterChangeChunk chunk;
    private final PopupCallback callback;

    public GutterDiffPopup(GutterChangeChunk chunk, PopupCallback callback) {
        this.chunk = chunk;
        this.callback = callback;

        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));

        initComponents();
        setupKeyBindings();
    }

    private void initComponents() {
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        Color borderColor = ThemeUtils.getHeaderSeparatorColor();

        JPanel rootPanel = new JPanel(new BorderLayout(0, 0));
        rootPanel.setBackground(cardBg);
        rootPanel.setBorder(new CompoundBorder(
                new LineBorder(borderColor, 1, true),
                new EmptyBorder(6, 8, 8, 8)
        ));
        rootPanel.putClientProperty(FlatClientProperties.STYLE, "arc: 8;");

        // 1. 顶栏操作工具条：[↑] [↓] [↶] [⎘] | 行信息 | [✕]
        JPanel headerPanel = new JPanel(new BorderLayout(8, 0));
        headerPanel.setOpaque(false);
        headerPanel.setBorder(new EmptyBorder(0, 0, 6, 0));

        JPanel leftTools = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        leftTools.setOpaque(false);

        JButton prevBtn = createToolBtn(AppIcons.ARROW_UP, "上一处差异 (Previous Change)");
        prevBtn.addActionListener(e -> {
            setVisible(false);
            if (callback != null) callback.onNavigatePrev(chunk);
        });

        JButton nextBtn = createToolBtn(AppIcons.ARROW_DOWN, "下一处差异 (Next Change)");
        nextBtn.addActionListener(e -> {
            setVisible(false);
            if (callback != null) callback.onNavigateNext(chunk);
        });

        JButton rollbackBtn = createToolBtn(AppIcons.ROLLBACK, "回滚此行修改 (Rollback Lines)");
        rollbackBtn.addActionListener(e -> {
            setVisible(false);
            if (callback != null) callback.onRollback(chunk);
        });

        JButton diffBtn = createToolBtn(AppIcons.DIFF, "跳转出完整对比 (Show Diff ⌥D)");
        diffBtn.addActionListener(e -> {
            setVisible(false);
            if (callback != null) callback.onShowDiff(chunk);
        });

        leftTools.add(prevBtn);
        leftTools.add(nextBtn);
        leftTools.add(rollbackBtn);
        leftTools.add(diffBtn);

        // 变更描述标签
        String desc;
        Color badgeColor;
        if (chunk.type() == GutterChangeType.INSERT) {
            desc = "第 " + chunk.startLine() + (chunk.getLineCount() > 1 ? ("-" + chunk.endLine()) : "") + " 行 (新增 " + chunk.getLineCount() + " 行)";
            badgeColor = new Color(0x59, 0xA8, 0x69);
        } else if (chunk.type() == GutterChangeType.MODIFY) {
            desc = "第 " + chunk.startLine() + (chunk.getLineCount() > 1 ? ("-" + chunk.endLine()) : "") + " 行 (已修改)";
            badgeColor = new Color(0x38, 0x9F, 0xD6);
        } else {
            desc = "第 " + chunk.startLine() + " 行处 (已删除 " + chunk.baseLines().size() + " 行)";
            badgeColor = new Color(0x80, 0x80, 0x80);
        }

        JLabel titleLabel = new JLabel(desc);
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        titleLabel.setForeground(badgeColor);
        leftTools.add(titleLabel);

        headerPanel.add(leftTools, BorderLayout.WEST);

        JButton closeBtn = createToolBtn(AppIcons.CLOSE_SMALL, "关闭 (ESC)");
        closeBtn.addActionListener(e -> setVisible(false));
        headerPanel.add(closeBtn, BorderLayout.EAST);

        rootPanel.add(headerPanel, BorderLayout.NORTH);

        // 2. 差异预览内容区
        JPanel previewPanel = buildDiffPreview();
        rootPanel.add(previewPanel, BorderLayout.CENTER);

        // 3. 底栏操作提示与直达按钮
        JPanel bottomBar = new JPanel(new BorderLayout(8, 0));
        bottomBar.setOpaque(false);
        bottomBar.setBorder(new EmptyBorder(6, 0, 0, 0));

        JButton fullDiffActionBtn = new JButton(I18nUtils.getString(I18nKeys.GUTTER_DIFF_UI_BTN_FULL_DIFF), AppIcons.DIFF.get(AppIcons.SIZE_SMALL));
        fullDiffActionBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        fullDiffActionBtn.putClientProperty("JButton.buttonType", "roundRect");
        fullDiffActionBtn.setFocusable(false);
        fullDiffActionBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        fullDiffActionBtn.addActionListener(e -> {
            setVisible(false);
            if (callback != null) callback.onShowDiff(chunk);
        });

        bottomBar.add(fullDiffActionBtn, BorderLayout.EAST);
        rootPanel.add(bottomBar, BorderLayout.SOUTH);

        add(rootPanel);
    }

    private JPanel buildDiffPreview() {
        JPanel container = new JPanel(new BorderLayout(0, 4));
        container.setOpaque(false);

        List<String> baseLines = chunk.baseLines();
        List<String> curLines = chunk.currentLines();

        if (chunk.type() == GutterChangeType.INSERT) {
            JLabel hint = new JLabel(I18nUtils.getString(I18nKeys.GUTTER_DIFF_UI_ADDED_HINT));
            hint.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
            hint.setForeground(new Color(0x59, 0xA8, 0x69));
            container.add(hint, BorderLayout.NORTH);

            JComponent codeBox = createCodeBlock(curLines, new Color(0x59, 0xA8, 0x69, 30));
            container.add(codeBox, BorderLayout.CENTER);
        } else if (chunk.type() == GutterChangeType.DELETE) {
            JLabel hint = new JLabel(I18nUtils.getString(I18nKeys.GUTTER_DIFF_UI_DELETED_HINT));
            hint.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
            hint.setForeground(new Color(0xCC, 0x55, 0x55));
            container.add(hint, BorderLayout.NORTH);

            JComponent codeBox = createCodeBlock(baseLines, new Color(0xCC, 0x55, 0x55, 30));
            container.add(codeBox, BorderLayout.CENTER);
        } else {
            // MODIFY: 上方展示原代码，下方展示新代码
            JPanel split = new JPanel(new GridLayout(2, 1, 0, 4));
            split.setOpaque(false);

            JPanel topBox = new JPanel(new BorderLayout(0, 2));
            topBox.setOpaque(false);
            JLabel oldLabel = new JLabel(I18nUtils.getString(I18nKeys.GUTTER_DIFF_UI_BASELINE_HINT));
            oldLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 10.5f));
            oldLabel.setForeground(new Color(0xCC, 0x55, 0x55));
            topBox.add(oldLabel, BorderLayout.NORTH);
            topBox.add(createCodeBlock(baseLines, new Color(0xCC, 0x55, 0x55, 25)), BorderLayout.CENTER);

            JPanel botBox = new JPanel(new BorderLayout(0, 2));
            botBox.setOpaque(false);
            JLabel newLabel = new JLabel(I18nUtils.getString(I18nKeys.GUTTER_DIFF_UI_MODIFIED_HINT));
            newLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 10.5f));
            newLabel.setForeground(new Color(0x38, 0x9F, 0xD6));
            botBox.add(newLabel, BorderLayout.NORTH);
            botBox.add(createCodeBlock(curLines, new Color(0x38, 0x9F, 0xD6, 25)), BorderLayout.CENTER);

            split.add(topBox);
            split.add(botBox);
            container.add(split, BorderLayout.CENTER);
        }

        return container;
    }

    private JComponent createCodeBlock(List<String> lines, Color bgTint) {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        area.setOpaque(false);
        area.setForeground(UIManager.getColor("Label.foreground"));
        area.setBorder(new EmptyBorder(4, 6, 4, 6));

        String text = (lines != null && !lines.isEmpty()) ? String.join("\n", lines) : "(空)";
        area.setText(text);

        int lineCount = Math.clamp(lines != null ? lines.size() : 1, 1, 6);
        area.setRows(lineCount);

        JScrollPane sp = new JScrollPane(area) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(bgTint);
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.setBorder(new LineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true));
        sp.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        sp.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        sp.setPreferredSize(new Dimension(380, Math.min(120, lineCount * 20 + 16)));
        return sp;
    }

    private JButton createToolBtn(AppIcons icon, String tooltip) {
        JButton btn = new JButton(icon.get(AppIcons.SIZE_SMALL));
        btn.putClientProperty("JButton.buttonType", "toolBarButton");
        btn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,2,2,2;");
        btn.setFocusable(false);
        btn.setToolTipText(tooltip);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setPreferredSize(new Dimension(24, 24));
        btn.setMaximumSize(new Dimension(24, 24));
        return btn;
    }

    private void setupKeyBindings() {
        InputMap im = getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap am = getActionMap();

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closePopup");
        am.put("closePopup", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                setVisible(false);
            }
        });

        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_D, KeyEvent.ALT_DOWN_MASK), "showDiff");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_D, KeyEvent.META_DOWN_MASK), "showDiff");
        am.put("showDiff", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                setVisible(false);
                if (callback != null) callback.onShowDiff(chunk);
            }
        });
    }
}
