package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * 1:1 复刻 IntelliJ IDEA 风格的双栏并排差异比对对话框 (GitDiffDialog)。
 * <p>
 * 支持：
 * <ul>
 *   <li>多文件下拉切换与上/下一处差异块跳转（↑ / ↓）；</li>
 *   <li>基于 LCS 的行级对齐算法（将新增、删除、修改块左右对齐并填充空行占位）；</li>
 *   <li>左右双栏同步滚动、行号边栏以及中央差异连接走廊绘制。</li>
 * </ul>
 */
public class GitDiffDialog extends JDialog {

    /**
     * 单个文件的左右版本对比模型。
     */
    public record DiffFileItem(
            String filePath,
            String leftTitle,
            String leftContent,
            String rightTitle,
            String rightContent
    ) {
        @Override
        public String toString() {
            return filePath;
        }
    }

    /**
     * 对齐后的单行差异类型。
     */
    public enum DiffRowType {
        EQUAL,
        INSERT,
        DELETE,
        MODIFY
    }

    /**
     * 左右对齐后的单行视图模型。
     */
    public record AlignedDiffRow(
            Integer leftLineNum,
            String leftText,
            Integer rightLineNum,
            String rightText,
            DiffRowType type
    ) {
    }

    private final List<DiffFileItem> items;
    private int currentFileIndex;
    private List<AlignedDiffRow> currentRows = new ArrayList<>();
    private final List<Integer> chunkStartRows = new ArrayList<>();
    private int currentChunkIndex = -1;

    private DropdownSelectButton<DiffFileItem> fileSelectBtn;
    private JButton prevChunkBtn;
    private JButton nextChunkBtn;
    private JLabel statsBadgeLabel;
    private JLabel leftHeaderLabel;
    private JLabel rightHeaderLabel;
    private DiffSidePanel leftCodePanel;
    private DiffSidePanel rightCodePanel;
    private DiffConnectorGutter connectorGutter;
    private JScrollPane leftScrollPane;
    private JScrollPane rightScrollPane;
    private boolean syncingScroll = false;

    public GitDiffDialog(Window owner, List<DiffFileItem> items, int initialIndex) {
        this(owner, items, initialIndex, -1);
    }

    public GitDiffDialog(Window owner, List<DiffFileItem> items, int initialIndex, int targetRightLine) {
        super(owner, "Diff", ModalityType.MODELESS);
        this.items = (items != null && !items.isEmpty())
                ? new ArrayList<>(items)
                : List.of(new DiffFileItem("empty", "Base", "", "Working Tree", ""));
        this.currentFileIndex = Math.clamp(initialIndex, 0, Math.max(0, this.items.size() - 1));

        initComponents();
        initEvents();
        loadFileItem(this.currentFileIndex, targetRightLine);

        setSize(980, 640);
        setMinimumSize(new Dimension(720, 440));
        setLocationRelativeTo(owner);
    }

    public static void showDiff(Window owner, List<DiffFileItem> items, int initialIndex) {
        showDiff(owner, items, initialIndex, -1);
    }

    public static void showDiff(Window owner, List<DiffFileItem> items, int initialIndex, int targetRightLine) {
        GitDiffDialog dialog = new GitDiffDialog(owner, items, initialIndex, targetRightLine);
        dialog.setVisible(true);
    }

    private void initComponents() {
        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.setOpaque(false);

        // 1. 顶部工具栏（文件选择下拉框 + 差异块跳转 + 行数增删统计）
        JPanel toolbar = new JPanel(new BorderLayout(8, 0));
        toolbar.setOpaque(false);
        toolbar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(6, 12, 6, 12)
        ));

        JPanel leftTools = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        leftTools.setOpaque(false);

        fileSelectBtn = new DropdownSelectButton<>(DiffFileItem::filePath);
        for (DiffFileItem item : items) {
            fileSelectBtn.addItem(item);
        }
        fileSelectBtn.setPreferredSize(new Dimension(280, 28));
        leftTools.add(fileSelectBtn);

        prevChunkBtn = new JButton(AppIcons.ARROW_UP.get(AppIcons.SIZE_SMALL));
        prevChunkBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        prevChunkBtn.setToolTipText(I18nUtils.getString(I18nKeys.GIT_DIFF_TOOLTIP_PREV_CHUNK));
        prevChunkBtn.setFocusable(false);

        nextChunkBtn = new JButton(AppIcons.ARROW_DOWN.get(AppIcons.SIZE_SMALL));
        nextChunkBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        nextChunkBtn.setToolTipText(I18nUtils.getString(I18nKeys.GIT_DIFF_TOOLTIP_NEXT_CHUNK));
        nextChunkBtn.setFocusable(false);

        leftTools.add(prevChunkBtn);
        leftTools.add(nextChunkBtn);
        toolbar.add(leftTools, BorderLayout.WEST);

        statsBadgeLabel = new JLabel("");
        statsBadgeLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        toolbar.add(statsBadgeLabel, BorderLayout.EAST);

        root.add(toolbar, BorderLayout.NORTH);

        // 2. 双栏对比主工作区
        JPanel centerContainer = new JPanel(new BorderLayout());
        centerContainer.setOpaque(false);

        // 2.1 左右版本标题栏
        JPanel titlesRow = new JPanel(new GridLayout(1, 2, 28, 0));
        titlesRow.setOpaque(false);
        titlesRow.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(4, 12, 4, 12)
        ));

        leftHeaderLabel = new JLabel("HEAD");
        leftHeaderLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        leftHeaderLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        rightHeaderLabel = new JLabel("Local Changes");
        rightHeaderLabel.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        rightHeaderLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        titlesRow.add(leftHeaderLabel);
        titlesRow.add(rightHeaderLabel);
        centerContainer.add(titlesRow, BorderLayout.NORTH);

        // 2.2 左右代码画布与中央连接走廊
        leftCodePanel = new DiffSidePanel(true);
        rightCodePanel = new DiffSidePanel(false);
        connectorGutter = new DiffConnectorGutter();

        leftScrollPane = new JScrollPane(leftCodePanel);
        leftScrollPane.setBorder(BorderFactory.createEmptyBorder());
        leftScrollPane.setOpaque(false);
        leftScrollPane.getViewport().setOpaque(false);
        ScrollBarUtils.applyIdeaScrollBar(leftScrollPane);

        rightScrollPane = new JScrollPane(rightCodePanel);
        rightScrollPane.setBorder(BorderFactory.createEmptyBorder());
        rightScrollPane.setOpaque(false);
        rightScrollPane.getViewport().setOpaque(false);
        ScrollBarUtils.applyIdeaScrollBar(rightScrollPane);

        JPanel dualGrid = new JPanel(new GridBagLayout());
        dualGrid.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;

        gbc.gridx = 0;
        gbc.weightx = 0.5;
        dualGrid.add(leftScrollPane, gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.0;
        gbc.fill = GridBagConstraints.VERTICAL;
        dualGrid.add(connectorGutter, gbc);

        gbc.gridx = 2;
        gbc.weightx = 0.5;
        gbc.fill = GridBagConstraints.BOTH;
        dualGrid.add(rightScrollPane, gbc);

        centerContainer.add(dualGrid, BorderLayout.CENTER);
        root.add(centerContainer, BorderLayout.CENTER);

        setContentPane(root);
        DialogWallpaperSupport.install(this);
    }

    private void initEvents() {
        fileSelectBtn.addSelectionListener(item -> {
            if (item != null) {
                int idx = items.indexOf(item);
                if (idx >= 0 && idx != currentFileIndex) {
                    loadFileItem(idx);
                }
            }
        });

        prevChunkBtn.addActionListener(e -> navigateChunk(-1));
        nextChunkBtn.addActionListener(e -> navigateChunk(1));

        // 左右滚动条像素级同步联动
        leftScrollPane.getVerticalScrollBar().addAdjustmentListener(e -> {
            if (!syncingScroll) {
                syncingScroll = true;
                rightScrollPane.getVerticalScrollBar().setValue(e.getValue());
                connectorGutter.repaint();
                syncingScroll = false;
            }
        });
        rightScrollPane.getVerticalScrollBar().addAdjustmentListener(e -> {
            if (!syncingScroll) {
                syncingScroll = true;
                leftScrollPane.getVerticalScrollBar().setValue(e.getValue());
                connectorGutter.repaint();
                syncingScroll = false;
            }
        });

        getRootPane().registerKeyboardAction(
                e -> dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );
    }

    private void loadFileItem(int index) {
        loadFileItem(index, -1);
    }

    private void loadFileItem(int index, int targetRightLine) {
        this.currentFileIndex = index;
        DiffFileItem item = items.get(index);
        setTitle("Diff: " + item.filePath());
        if (fileSelectBtn.getSelectedItem() != item) {
            fileSelectBtn.setSelectedItem(item);
        }
        leftHeaderLabel.setText(item.leftTitle());
        rightHeaderLabel.setText(item.rightTitle());

        this.currentRows = computeAlignedDiff(item.leftContent(), item.rightContent());
        this.chunkStartRows.clear();

        int added = 0;
        int deleted = 0;
        boolean inChunk = false;
        for (int i = 0; i < currentRows.size(); i++) {
            AlignedDiffRow r = currentRows.get(i);
            if (r.type() != DiffRowType.EQUAL) {
                if (!inChunk) {
                    chunkStartRows.add(i);
                    inChunk = true;
                }
                if (r.type() == DiffRowType.INSERT) {
                    added++;
                } else if (r.type() == DiffRowType.DELETE) {
                    deleted++;
                } else if (r.type() == DiffRowType.MODIFY) {
                    added++;
                    deleted++;
                }
            } else {
                inChunk = false;
            }
        }

        statsBadgeLabel.setText("+" + added + "  -" + deleted);
        statsBadgeLabel.setForeground(added > 0 ? new Color(0x49, 0x9C, 0x54) : ThemeUtils.getInfoColor());

        leftCodePanel.updateRows(currentRows);
        rightCodePanel.updateRows(currentRows);
        connectorGutter.repaint();

        currentChunkIndex = chunkStartRows.isEmpty() ? -1 : 0;
        if (targetRightLine > 0) {
            int matchedRow = -1;
            for (int i = 0; i < currentRows.size(); i++) {
                AlignedDiffRow r = currentRows.get(i);
                if (r.rightLineNum() != null && r.rightLineNum() >= targetRightLine) {
                    matchedRow = i;
                    break;
                }
            }
            if (matchedRow >= 0) {
                final int rowToScroll = matchedRow;
                SwingUtilities.invokeLater(() -> scrollToRow(rowToScroll));
            } else if (currentChunkIndex >= 0) {
                SwingUtilities.invokeLater(() -> scrollToRow(chunkStartRows.get(0)));
            }
        } else if (currentChunkIndex >= 0) {
            SwingUtilities.invokeLater(() -> scrollToRow(chunkStartRows.get(0)));
        }
    }

    private void navigateChunk(int delta) {
        if (chunkStartRows.isEmpty()) {
            return;
        }
        if (currentChunkIndex < 0) {
            currentChunkIndex = 0;
        } else {
            currentChunkIndex = (currentChunkIndex + delta + chunkStartRows.size()) % chunkStartRows.size();
        }
        scrollToRow(chunkStartRows.get(currentChunkIndex));
    }

    private void scrollToRow(int rowIdx) {
        int rowHeight = leftCodePanel.getRowHeightPx();
        int targetY = Math.max(0, (rowIdx - 3) * rowHeight);
        leftScrollPane.getVerticalScrollBar().setValue(targetY);
        rightScrollPane.getVerticalScrollBar().setValue(targetY);
        connectorGutter.repaint();
    }

    /**
     * 基于动态规划 LCS 计算左右对齐的差异行序列。
     */
    public static List<AlignedDiffRow> computeAlignedDiff(String leftRaw, String rightRaw) {
        String[] leftLines = (leftRaw == null || leftRaw.isEmpty()) ? new String[0] : leftRaw.split("\r?\n", -1);
        String[] rightLines = (rightRaw == null || rightRaw.isEmpty()) ? new String[0] : rightRaw.split("\r?\n", -1);

        int n = leftLines.length;
        int m = rightLines.length;

        // 针对超大文件采用线性前後缀裁剪加速
        int start = 0;
        while (start < n && start < m && leftLines[start].equals(rightLines[start])) {
            start++;
        }
        int endLeft = n - 1;
        int endRight = m - 1;
        while (endLeft >= start && endRight >= start && leftLines[endLeft].equals(rightLines[endRight])) {
            endLeft--;
            endRight--;
        }

        List<AlignedDiffRow> result = new ArrayList<>(Math.max(n, m));
        for (int i = 0; i < start; i++) {
            result.add(new AlignedDiffRow(i + 1, leftLines[i], i + 1, rightLines[i], DiffRowType.EQUAL));
        }

        int midN = Math.max(0, endLeft - start + 1);
        int midM = Math.max(0, endRight - start + 1);

        if (midN > 0 || midM > 0) {
            int[][] dp = new int[midN + 1][midM + 1];
            for (int i = midN - 1; i >= 0; i--) {
                for (int j = midM - 1; j >= 0; j--) {
                    if (leftLines[start + i].equals(rightLines[start + j])) {
                        dp[i][j] = 1 + dp[i + 1][j + 1];
                    } else {
                        dp[i][j] = Math.max(dp[i + 1][j], dp[i][j + 1]);
                    }
                }
            }

            int i = 0;
            int j = 0;
            List<Integer> delBuf = new ArrayList<>();
            List<Integer> insBuf = new ArrayList<>();

            Runnable flushChunk = () -> {
                int pairs = Math.min(delBuf.size(), insBuf.size());
                for (int k = 0; k < pairs; k++) {
                    int lIdx = delBuf.get(k);
                    int rIdx = insBuf.get(k);
                    result.add(new AlignedDiffRow(lIdx + 1, leftLines[lIdx], rIdx + 1, rightLines[rIdx], DiffRowType.MODIFY));
                }
                for (int k = pairs; k < delBuf.size(); k++) {
                    int lIdx = delBuf.get(k);
                    result.add(new AlignedDiffRow(lIdx + 1, leftLines[lIdx], null, "", DiffRowType.DELETE));
                }
                for (int k = pairs; k < insBuf.size(); k++) {
                    int rIdx = insBuf.get(k);
                    result.add(new AlignedDiffRow(null, "", rIdx + 1, rightLines[rIdx], DiffRowType.INSERT));
                }
                delBuf.clear();
                insBuf.clear();
            };

            while (i < midN || j < midM) {
                if (i < midN && j < midM && leftLines[start + i].equals(rightLines[start + j])) {
                    flushChunk.run();
                    result.add(new AlignedDiffRow(start + i + 1, leftLines[start + i],
                            start + j + 1, rightLines[start + j], DiffRowType.EQUAL));
                    i++;
                    j++;
                } else if (j < midM && (i == midN || dp[i][j + 1] >= dp[i + 1][j])) {
                    insBuf.add(start + j);
                    j++;
                } else {
                    delBuf.add(start + i);
                    i++;
                }
            }
            flushChunk.run();
        }

        int suffixLen = n - 1 - endLeft;
        for (int k = 1; k <= suffixLen; k++) {
            int lIdx = endLeft + k;
            int rIdx = endRight + k;
            result.add(new AlignedDiffRow(lIdx + 1, leftLines[lIdx], rIdx + 1, rightLines[rIdx], DiffRowType.EQUAL));
        }

        return result;
    }

    public List<AlignedDiffRow> getCurrentRows() {
        return currentRows;
    }

    /**
     * 单侧代码差异渲染画布（带左侧行号槽与 IDEA 标准差异配色背景）。
     */
    private static final class DiffSidePanel extends JPanel {
        private static final int GUTTER_WIDTH = 44;
        private static final int ROW_HEIGHT = 20;

        private final boolean isLeft;
        private List<AlignedDiffRow> rows = List.of();
        private int maxLineWidthPx = 400;

        private DiffSidePanel(boolean isLeft) {
            this.isLeft = isLeft;
            setOpaque(false);
            setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        }

        private int getRowHeightPx() {
            return ROW_HEIGHT;
        }

        private void updateRows(List<AlignedDiffRow> newRows) {
            this.rows = newRows != null ? newRows : List.of();
            FontMetrics fm = getFontMetrics(getFont());
            int maxW = 360;
            for (AlignedDiffRow r : this.rows) {
                String txt = isLeft ? r.leftText() : r.rightText();
                if (txt != null) {
                    maxW = Math.max(maxW, fm.stringWidth(txt) + GUTTER_WIDTH + 32);
                }
            }
            this.maxLineWidthPx = maxW;
            setPreferredSize(new Dimension(maxLineWidthPx, Math.max(200, this.rows.size() * ROW_HEIGHT + 16)));
            revalidate();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                boolean isDark = ThemeUtils.isDark();
                int w = getWidth();
                int h = getHeight();

                // 行号栏底色与分隔线
                g2.setColor(isDark ? new Color(255, 255, 255, 8) : new Color(0, 0, 0, 6));
                g2.fillRect(0, 0, GUTTER_WIDTH, h);
                g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                g2.drawLine(GUTTER_WIDTH, 0, GUTTER_WIDTH, h);

                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                int ascent = fm.getAscent();

                Rectangle clip = g2.getClipBounds();
                int startRow = clip != null ? Math.max(0, clip.y / ROW_HEIGHT) : 0;
                int endRow = clip != null
                        ? Math.min(rows.size() - 1, (clip.y + clip.height) / ROW_HEIGHT + 1)
                        : rows.size() - 1;

                Color fgNormal = isDark ? new Color(212, 216, 224) : new Color(32, 35, 42);
                Color fgGutter = UIManager.getColor("Label.disabledForeground");

                for (int i = startRow; i <= endRow; i++) {
                    AlignedDiffRow row = rows.get(i);
                    int y = i * ROW_HEIGHT;
                    Integer lineNum = isLeft ? row.leftLineNum() : row.rightLineNum();
                    String text = isLeft ? row.leftText() : row.rightText();

                    Color rowBg = resolveRowColor(row.type(), lineNum == null, isDark);
                    if (rowBg != null) {
                        g2.setColor(rowBg);
                        g2.fillRect(0, y, w, ROW_HEIGHT);
                    }

                    if (lineNum != null) {
                        g2.setColor(fgGutter);
                        String numStr = String.valueOf(lineNum);
                        g2.drawString(numStr, GUTTER_WIDTH - fm.stringWidth(numStr) - 8, y + (ROW_HEIGHT + ascent) / 2 - 2);
                    }

                    if (text != null && !text.isEmpty()) {
                        g2.setColor(fgNormal);
                        g2.drawString(text.replace("\t", "    "), GUTTER_WIDTH + 10, y + (ROW_HEIGHT + ascent) / 2 - 2);
                    }
                }
            } finally {
                g2.dispose();
            }
        }

        private static Color resolveRowColor(DiffRowType type, boolean isEmptyPlaceholder, boolean isDark) {
            if (type == DiffRowType.EQUAL) {
                return null;
            }
            if (isEmptyPlaceholder) {
                return isDark ? new Color(255, 255, 255, 10) : new Color(0, 0, 0, 10);
            }
            return switch (type) {
                case INSERT -> isDark ? new Color(46, 160, 67, 52) : new Color(46, 160, 67, 36);
                case DELETE -> isDark ? new Color(248, 81, 73, 52) : new Color(248, 81, 73, 36);
                case MODIFY -> isDark ? new Color(56, 139, 253, 52) : new Color(56, 139, 253, 36);
                default -> null;
            };
        }
    }

    /**
     * 中央差异连接走廊（绘制左右差异块对应的色带与边线，1:1 还原 IDEA Diff Splitter）。
     */
    private final class DiffConnectorGutter extends JPanel {
        private DiffConnectorGutter() {
            setOpaque(false);
            setPreferredSize(new Dimension(28, 0));
            setMinimumSize(new Dimension(28, 0));
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                boolean isDark = ThemeUtils.isDark();

                g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                g2.drawLine(0, 0, 0, h);
                g2.drawLine(w - 1, 0, w - 1, h);

                int scrollY = leftScrollPane != null ? leftScrollPane.getVerticalScrollBar().getValue() : 0;
                int rowH = leftCodePanel.getRowHeightPx();

                for (int i = 0; i < currentRows.size(); i++) {
                    AlignedDiffRow r = currentRows.get(i);
                    if (r.type() == DiffRowType.EQUAL) {
                        continue;
                    }
                    int y = i * rowH - scrollY;
                    if (y + rowH < 0 || y > h) {
                        continue;
                    }
                    Color c = switch (r.type()) {
                        case INSERT -> isDark ? new Color(46, 160, 67, 70) : new Color(46, 160, 67, 50);
                        case DELETE -> isDark ? new Color(248, 81, 73, 70) : new Color(248, 81, 73, 50);
                        default -> isDark ? new Color(56, 139, 253, 70) : new Color(56, 139, 253, 50);
                    };
                    g2.setColor(c);
                    g2.fillRect(1, y, w - 2, rowH);
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
