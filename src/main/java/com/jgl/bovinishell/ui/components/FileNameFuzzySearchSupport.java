package com.jgl.bovinishell.ui.components;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.ui.ShortcutManager;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.event.ChangeEvent;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.TableColumnModelEvent;
import javax.swing.event.TableColumnModelListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * 双栏文件浏览器（本机 {@code LocalFileBrowserWidget} 与远程 {@code SftpBrowserWidget}）
 * 统一「名称」表头双击原位模糊搜索与高亮引擎。
 * <p>
 * 架构特性：
 * <ul>
 *     <li><b>零高度偏移原位嵌入</b>：双击列 0「名称」表头后，搜索输入框直接贴合覆盖在列 0 表头区域内，
 *     严格保持表头 {@code 24px} 基准高度，确保双栏中央分割线 {@code y=25 / y=49} 像素级对齐不漂移。</li>
 *     <li><b>多维模糊匹配与相关性排序</b>：支持大小写不敏感的精确匹配、前缀/隐藏文件前缀匹配（如 {@code cod} 命中 {@code .codex}）、
 *     子串匹配、空格分隔多关键词 AND 匹配以及有序字符子序列模糊匹配（如 {@code agv} 命中 {@code .antigravity}），并按相关性优先排序。</li>
 *     <li><b>失焦保活与状态可见</b>：失焦时若关键词为空则自动恢复表头；若关键词非空则收起输入框并在「名称」表头显示高亮过滤态与命中数
 *     （如 {@code 名称 · "cod" (3/22)}），便于直接双击/拖拽/右键操作筛选结果，按 {@code Esc} 或再次双击即可清空或继续编辑。</li>
 * </ul>
 */
public final class FileNameFuzzySearchSupport {

    private FileNameFuzzySearchSupport() {
    }

    /**
     * 单条文件名的模糊匹配结果。
     *
     * @param matched        是否命中
     * @param score          相关性得分（越高越靠前）
     * @param matchedIndices 命中字符在原始文件名中的下标集合（升序、无重复）
     */
    public record MatchResult(boolean matched, int score, int[] matchedIndices) {
        public static final MatchResult NO_MATCH = new MatchResult(false, -1, new int[0]);
    }

    /**
     * 对单个文件名执行模糊匹配与相关性打分。
     * <p>
     * 支持：
     * 1. 空格分隔的多关键词 AND 匹配（例如 {@code "ng conf"} 命中 {@code nginx.conf}）；
     * 2. 精确匹配 > 前缀/点文件前缀匹配（{@code "cod"} 命中 {@code ".codex"}）> 边界/子串匹配 > 字符子序列模糊匹配（{@code "agv"} 命中 {@code ".antigravity"}）。
     *
     * @param filename 待匹配的文件或文件夹名称
     * @param query    用户输入的模糊搜索词
     * @return 匹配结果与命中下标
     */
    public static MatchResult match(String filename, String query) {
        if (query == null || query.isBlank()) {
            return new MatchResult(true, 0, new int[0]);
        }
        if (filename == null || filename.isEmpty()) {
            return MatchResult.NO_MATCH;
        }
        String trimmed = query.trim();
        String[] tokens = trimmed.split("\\s+");
        String lowerName = filename.toLowerCase(Locale.ROOT);
        BitSet hitMask = new BitSet(filename.length());
        int totalScore = 0;

        for (String rawToken : tokens) {
            if (rawToken.isEmpty()) {
                continue;
            }
            String token = rawToken.toLowerCase(Locale.ROOT);
            TokenScore ts = matchSingleToken(lowerName, token, hitMask);
            if (!ts.matched) {
                return MatchResult.NO_MATCH;
            }
            totalScore += ts.score;
        }

        // 更短的文件名在同等匹配等级下优先展示，提升精确定位体验
        totalScore -= Math.min(filename.length(), 60);

        int[] indices = new int[hitMask.cardinality()];
        int pos = 0;
        for (int i = hitMask.nextSetBit(0); i >= 0; i = hitMask.nextSetBit(i + 1)) {
            indices[pos++] = i;
        }
        return new MatchResult(true, totalScore, indices);
    }

    private record TokenScore(boolean matched, int score) {
    }

    private static TokenScore matchSingleToken(String lowerName, String token, BitSet hitMask) {
        int nameLen = lowerName.length();
        int tokLen = token.length();
        if (tokLen > nameLen) {
            return new TokenScore(false, -1);
        }

        // 1. 精确匹配
        if (lowerName.equals(token)) {
            hitMask.set(0, nameLen);
            return new TokenScore(true, 1000);
        }

        // 2. 前缀匹配（含隐藏文件跳过前导 '.' 的前缀匹配，如 cod -> .codex）
        if (lowerName.startsWith(token)) {
            hitMask.set(0, tokLen);
            return new TokenScore(true, 850);
        }
        if (lowerName.startsWith(".") && nameLen > 1 && lowerName.startsWith(token, 1)) {
            hitMask.set(1, 1 + tokLen);
            return new TokenScore(true, 820);
        }

        // 3. 连续子串匹配（位于分隔符后的词边界子串额外加分）
        int subIdx = lowerName.indexOf(token);
        if (subIdx >= 0) {
            hitMask.set(subIdx, subIdx + tokLen);
            int boundaryBonus = (subIdx > 0 && isBoundarySeparator(lowerName.charAt(subIdx - 1))) ? 80 : 0;
            return new TokenScore(true, 620 + boundaryBonus - Math.min(subIdx * 2, 60));
        }

        // 4. 有序子序列模糊匹配（如 agv -> .antigravity, cb -> .codebuddy, dkc -> docker-compose.yml）
        int[] seqHits = new int[tokLen];
        int searchFrom = 0;
        int consecutiveBonus = 0;
        int boundaryBonus = 0;
        int gapPenalty = 0;
        for (int i = 0; i < tokLen; i++) {
            char target = token.charAt(i);
            int found = findBestCharIndex(lowerName, target, searchFrom, i > 0 ? seqHits[i - 1] : -1);
            if (found < 0) {
                return new TokenScore(false, -1);
            }
            seqHits[i] = found;
            if (i > 0) {
                int gap = found - seqHits[i - 1] - 1;
                if (gap == 0) {
                    consecutiveBonus += 25;
                } else {
                    gapPenalty += Math.min(gap * 4, 24);
                }
            }
            if (found == 0 || isBoundarySeparator(lowerName.charAt(found - 1))) {
                boundaryBonus += 30;
            }
            searchFrom = found + 1;
        }
        for (int idx : seqHits) {
            hitMask.set(idx);
        }
        int score = Math.max(100, 320 + consecutiveBonus + boundaryBonus - gapPenalty);
        return new TokenScore(true, score);
    }

    /**
     * 在 {@code searchFrom} 之后查找目标字符：优先选择紧邻前一个命中字符或位于分隔符边界的位置，提高模糊命中直觉度。
     */
    private static int findBestCharIndex(String lowerName, char target, int searchFrom, int prevIndex) {
        int first = lowerName.indexOf(target, searchFrom);
        if (first < 0) {
            return -1;
        }
        if (prevIndex >= 0 && first == prevIndex + 1) {
            return first;
        }
        if (first == 0 || isBoundarySeparator(lowerName.charAt(first - 1))) {
            return first;
        }
        // 在后续位置中优先找边界字符，同时确保剩余长度足够
        int cursor = lowerName.indexOf(target, first + 1);
        while (cursor >= 0) {
            if (isBoundarySeparator(lowerName.charAt(cursor - 1))) {
                return cursor;
            }
            cursor = lowerName.indexOf(target, cursor + 1);
        }
        return first;
    }

    private static boolean isBoundarySeparator(char ch) {
        return ch == '.' || ch == '-' || ch == '_' || ch == '/' || ch == ' ';
    }

    /**
     * 对目录项列表执行模糊过滤并按相关性 + 文件夹优先 + 名称字典序排序。
     * 搜索词为空时原样返回全量列表（含 {@code ".."}）；搜索词非空时自动隐藏 {@code ".."} 让首个命中项置顶。
     */
    public static <T> List<T> filterAndRank(List<T> allItems,
                                            Function<T, String> nameExtractor,
                                            Predicate<T> isDirectoryPredicate,
                                            Predicate<T> isUpFolderPredicate,
                                            String query) {
        if (allItems == null || allItems.isEmpty()) {
            return List.of();
        }
        if (query == null || query.isBlank()) {
            return new ArrayList<>(allItems);
        }

        record ScoredItem<E>(E item, int score, boolean directory, String name) {
        }

        List<ScoredItem<T>> matched = new ArrayList<>();
        for (T item : allItems) {
            if (item == null || (isUpFolderPredicate != null && isUpFolderPredicate.test(item))) {
                continue;
            }
            String name = nameExtractor.apply(item);
            MatchResult res = match(name, query);
            if (res.matched()) {
                boolean isDir = isDirectoryPredicate != null && isDirectoryPredicate.test(item);
                matched.add(new ScoredItem<>(item, res.score(), isDir, name != null ? name : ""));
            }
        }

        matched.sort(Comparator
                .<ScoredItem<T>>comparingInt(ScoredItem::score).reversed()
                .thenComparing(ScoredItem::directory, Comparator.reverseOrder())
                .thenComparing(ScoredItem::name, String.CASE_INSENSITIVE_ORDER));

        List<T> result = new ArrayList<>(matched.size());
        for (ScoredItem<T> si : matched) {
            result.add(si.item());
        }
        return result;
    }

    /**
     * 将命中模糊搜索的文件名格式化为带高亮的 Swing HTML 文本；未启用搜索时返回纯文本以保持零额外开销。
     */
    public static String formatHighlightedText(String filename, String query, boolean isSelected) {
        if (filename == null) {
            return "";
        }
        if (query == null || query.isBlank()) {
            return filename;
        }
        MatchResult res = match(filename, query);
        if (!res.matched() || res.matchedIndices().length == 0) {
            return filename;
        }
        boolean[] hit = new boolean[filename.length()];
        for (int idx : res.matchedIndices()) {
            if (idx >= 0 && idx < hit.length) {
                hit[idx] = true;
            }
        }
        String accentHex = isSelected
                ? "#FFFFFF"
                : (ThemeUtils.isDark() ? "#58A6FF" : "#1D63ED");
        String extraStyle = isSelected ? "text-decoration:underline;font-weight:bold;" : "font-weight:bold;";

        StringBuilder sb = new StringBuilder(filename.length() + 64);
        sb.append("<html><nobr>");
        int i = 0;
        while (i < filename.length()) {
            if (hit[i]) {
                sb.append("<span style='color:").append(accentHex).append(';').append(extraStyle).append("'>");
                while (i < filename.length() && hit[i]) {
                    appendHtmlEscaped(sb, filename.charAt(i++));
                }
                sb.append("</span>");
            } else {
                appendHtmlEscaped(sb, filename.charAt(i++));
            }
        }
        sb.append("</nobr></html>");
        return sb.toString();
    }

    private static void appendHtmlEscaped(StringBuilder sb, char c) {
        switch (c) {
            case '&' -> sb.append("&amp;");
            case '<' -> sb.append("&lt;");
            case '>' -> sb.append("&gt;");
            case '"' -> sb.append("&quot;");
            default -> sb.append(c);
        }
    }

    /**
     * 列 0「名称」表头双击原位模糊搜索控制器。
     * <p>
     * 挂载于任意文件浏览表格，同时供本机与远程 SFTP 双栏独立使用。
     */
    public static final class InlineHeaderSearchController {
        private static final int RESIZE_EDGE_GUARD_PX = 4;

        private final JComponent ownerPanel;
        private final JTable table;
        private final JTableHeader tableHeader;
        private final Consumer<String> onQueryChanged;

        private final JPanel searchOverlay;
        private final JTextField searchField;
        private final JLabel countLabel;
        private final JButton clearBtn;

        private String activeQuery = "";
        private int matchedCount = 0;
        private int totalCount = 0;
        private boolean suppressDocEvents = false;
        private boolean editing = false;

        /**
         * 为指定文件列表表格安装列 0「名称」表头双击模糊搜索能力。
         *
         * @param ownerPanel     所属文件浏览面板（用于注册 Cmd/Ctrl+F 快捷键）
         * @param table          目标文件列表 JTable（列 0 为名称列）
         * @param onQueryChanged 搜索关键词变更回调（在 EDT 上触发）
         */
        public InlineHeaderSearchController(JComponent ownerPanel, JTable table, Consumer<String> onQueryChanged) {
            this.ownerPanel = ownerPanel;
            this.table = table;
            this.tableHeader = table.getTableHeader();
            this.onQueryChanged = onQueryChanged != null ? onQueryChanged : q -> {};

            // 1. 构建原位覆盖在列 0 表头内的紧凑搜索条（高 23px，保留表头 1px 底线与右列线）
            this.searchOverlay = new JPanel(new BorderLayout(2, 0)) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    try {
                        Color bg = ThemeUtils.isDark()
                                ? new Color(0x25, 0x28, 0x30)
                                : new Color(0xF3, 0xF5, 0xF9);
                        g2.setColor(bg);
                        g2.fillRect(0, 0, getWidth(), getHeight());
                        // 底部 2px 蓝色聚焦指示条
                        g2.setColor(ThemeUtils.getInfoColor());
                        g2.fillRect(0, getHeight() - 2, getWidth(), 2);
                    } finally {
                        g2.dispose();
                    }
                    super.paintComponent(g);
                }
            };
            searchOverlay.setOpaque(false);
            searchOverlay.setBorder(new EmptyBorder(0, 5, 1, 3));
            searchOverlay.setVisible(false);

            JLabel iconLabel = new JLabel(AppIcons.SEARCH.get(12));
            iconLabel.setBorder(new EmptyBorder(0, 0, 0, 2));
            searchOverlay.add(iconLabel, BorderLayout.WEST);

            this.searchField = new JTextField();
            searchField.setOpaque(false);
            searchField.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
            searchField.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
            searchField.setForeground(UIManager.getColor("Label.foreground"));
            searchField.setCaretColor(UIManager.getColor("Label.foreground"));
            searchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                    I18nUtils.getString(I18nKeys.SFTP_SEARCH_PLACEHOLDER));
            searchOverlay.add(searchField, BorderLayout.CENTER);

            JPanel rightControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
            rightControls.setOpaque(false);

            this.countLabel = new JLabel("");
            countLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 10.5f));
            countLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
            rightControls.add(countLabel);

            this.clearBtn = new JButton(AppIcons.CLOSE_ROUNDED.get(11));
            clearBtn.setContentAreaFilled(false);
            clearBtn.setBorderPainted(false);
            clearBtn.setFocusPainted(false);
            clearBtn.setOpaque(false);
            clearBtn.setMargin(new Insets(0, 0, 0, 0));
            clearBtn.setPreferredSize(new Dimension(18, 20));
            clearBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            clearBtn.setToolTipText(I18nUtils.getString(I18nKeys.SFTP_SEARCH_CLEAR_TOOLTIP));
            clearBtn.addActionListener(e -> clearAndClose(true));
            rightControls.add(clearBtn);

            searchOverlay.add(rightControls, BorderLayout.EAST);

            tableHeader.setLayout(null);
            tableHeader.add(searchOverlay);

            installColumnZeroHeaderRenderer();
            installHeaderInteractions();
            installFieldListeners();
            installShortcuts();
        }

        private void installColumnZeroHeaderRenderer() {
            if (table.getColumnModel().getColumnCount() <= 0) {
                return;
            }
            table.getColumnModel().getColumn(0).setHeaderRenderer(new DefaultTableCellRenderer() {
                @Override
                public Component getTableCellRendererComponent(JTable tbl, Object value, boolean isSelected,
                                                               boolean hasFocus, int row, int column) {
                    super.getTableCellRendererComponent(tbl, value, isSelected, hasFocus, row, column);
                    setOpaque(false);
                    setBackground(new Color(0, 0, 0, 0));
                    setFont(tbl.getFont().deriveFont(Font.BOLD, 11f));
                    setHorizontalAlignment(SwingConstants.LEFT);
                    setBorder(BorderFactory.createCompoundBorder(
                            BorderFactory.createMatteBorder(0, 0, 1,
                                    column < tbl.getColumnCount() - 1 ? 1 : 0,
                                    ThemeUtils.getHeaderSeparatorColor()),
                            new EmptyBorder(0, 6, 0, 6)
                    ));
                    String baseTitle = value != null ? value.toString() : I18nUtils.getString(I18nKeys.SFTP_TABLE_NAME);
                    if (!activeQuery.isEmpty() && !editing) {
                        setText(baseTitle + "  · \"" + activeQuery + "\" (" + matchedCount + "/" + totalCount + ")");
                        setForeground(matchedCount == 0 ? ThemeUtils.getDangerColor() : ThemeUtils.getInfoColor());
                    } else {
                        setText(baseTitle);
                        setForeground(UIManager.getColor("Label.disabledForeground"));
                    }
                    return this;
                }
            });
        }

        private void installHeaderInteractions() {
            tableHeader.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                        int col = tableHeader.columnAtPoint(e.getPoint());
                        if (col == 0) {
                            Rectangle rect = tableHeader.getHeaderRect(0);
                            // 避开列宽拖拽最右 4px 边缘区域，避免与调整列宽手势冲突
                            if (e.getX() < rect.x + rect.width - RESIZE_EDGE_GUARD_PX) {
                                openSearch();
                                e.consume();
                            }
                        }
                    }
                }
            });

            tableHeader.addMouseMotionListener(new MouseMotionAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    int col = tableHeader.columnAtPoint(e.getPoint());
                    if (col == 0 && !editing) {
                        tableHeader.setToolTipText(I18nUtils.getString(I18nKeys.SFTP_SEARCH_HEADER_TOOLTIP));
                    } else {
                        tableHeader.setToolTipText(null);
                    }
                }
            });

            tableHeader.addComponentListener(new ComponentAdapter() {
                @Override
                public void componentResized(ComponentEvent e) {
                    syncOverlayBounds();
                }
            });

            table.getColumnModel().addColumnModelListener(new TableColumnModelListener() {
                @Override
                public void columnAdded(TableColumnModelEvent e) {
                    syncOverlayBounds();
                }

                @Override
                public void columnRemoved(TableColumnModelEvent e) {
                    syncOverlayBounds();
                }

                @Override
                public void columnMoved(TableColumnModelEvent e) {
                    syncOverlayBounds();
                }

                @Override
                public void columnMarginChanged(ChangeEvent e) {
                    syncOverlayBounds();
                }

                @Override
                public void columnSelectionChanged(ListSelectionEvent e) {
                }
            });
        }

        private void installFieldListeners() {
            searchField.getDocument().addDocumentListener(new DocumentListener() {
                @Override
                public void insertUpdate(DocumentEvent e) {
                    handleDocumentChange();
                }

                @Override
                public void removeUpdate(DocumentEvent e) {
                    handleDocumentChange();
                }

                @Override
                public void changedUpdate(DocumentEvent e) {
                    handleDocumentChange();
                }
            });

            searchField.addKeyListener(new KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                        clearAndClose(true);
                        e.consume();
                    } else if (e.getKeyCode() == KeyEvent.VK_ENTER || e.getKeyCode() == KeyEvent.VK_DOWN) {
                        commitAndFocusTable();
                        e.consume();
                    }
                }
            });

            searchField.addFocusListener(new FocusAdapter() {
                @Override
                public void focusLost(FocusEvent e) {
                    Component opposite = e.getOppositeComponent();
                    if (opposite == clearBtn || (opposite != null && SwingUtilities.isDescendingFrom(opposite, searchOverlay))) {
                        return;
                    }
                    // 失焦时收起输入框：若关键词为空自动恢复纯表头；若非空保留过滤态与表头蓝色徽标
                    collapseOverlayKeepingFilter();
                }
            });
        }

        private void installShortcuts() {
            AbstractAction openSearchAction = new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    openSearch();
                }
            };
            AbstractAction clearSearchAction = new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    if (isFilterActive() || editing) {
                        clearAndClose(true);
                    }
                }
            };

            KeyStroke findPrimary = KeyStroke.getKeyStroke(KeyEvent.VK_F, ShortcutManager.getMenuShortcutMask());
            KeyStroke findMeta = KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.META_DOWN_MASK);
            KeyStroke findCtrl = KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK);
            KeyStroke escKey = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);

            for (JComponent target : Arrays.asList(ownerPanel, table)) {
                if (target == null) continue;
                target.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(findPrimary, "sftpInlineFuzzySearch");
                target.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(findMeta, "sftpInlineFuzzySearch");
                target.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(findCtrl, "sftpInlineFuzzySearch");
                target.getActionMap().put("sftpInlineFuzzySearch", openSearchAction);
            }
            table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(escKey, "sftpClearFuzzySearch");
            table.getActionMap().put("sftpClearFuzzySearch", clearSearchAction);
        }

        private void handleDocumentChange() {
            if (suppressDocEvents) {
                return;
            }
            String next = searchField.getText() != null ? searchField.getText().trim() : "";
            if (!next.equals(activeQuery)) {
                activeQuery = next;
                onQueryChanged.accept(activeQuery);
                tableHeader.repaint();
            }
        }

        /**
         * 打开列 0「名称」原位模糊搜索框并自动聚焦全选。
         */
        public void openSearch() {
            editing = true;
            syncOverlayBounds();
            searchOverlay.setVisible(true);
            searchOverlay.revalidate();
            searchOverlay.repaint();
            tableHeader.repaint();
            SwingUtilities.invokeLater(() -> {
                searchField.requestFocusInWindow();
                searchField.selectAll();
            });
        }

        /**
         * 以编程方式设置搜索关键词（不强制弹出焦点，供快捷键与单元测试使用）。
         */
        public void setQuery(String query) {
            String normalized = query != null ? query.trim() : "";
            suppressDocEvents = true;
            try {
                searchField.setText(normalized);
            } finally {
                suppressDocEvents = false;
            }
            if (!normalized.equals(activeQuery)) {
                activeQuery = normalized;
                onQueryChanged.accept(activeQuery);
            }
            updateCountDisplay();
            tableHeader.repaint();
        }

        /**
         * 清空搜索条件并关闭原位搜索框，恢复完整目录列表。
         */
        public void clearAndClose(boolean focusTable) {
            boolean hadQuery = !activeQuery.isEmpty();
            editing = false;
            activeQuery = "";
            suppressDocEvents = true;
            try {
                searchField.setText("");
            } finally {
                suppressDocEvents = false;
            }
            searchOverlay.setVisible(false);
            updateCountDisplay();
            if (hadQuery) {
                onQueryChanged.accept("");
            }
            tableHeader.repaint();
            if (focusTable) {
                table.requestFocusInWindow();
            }
        }

        /**
         * 切换至新目录时静默重置搜索条件，避免新目录因沿用旧关键词而显示为空。
         */
        public void clearSilentlyOnDirectoryChange() {
            editing = false;
            activeQuery = "";
            suppressDocEvents = true;
            try {
                searchField.setText("");
            } finally {
                suppressDocEvents = false;
            }
            searchOverlay.setVisible(false);
            updateCountDisplay();
            tableHeader.repaint();
        }

        /**
         * 回车或向下键确认当前搜索结果：收起输入框（保留过滤态）并聚焦定位到表格首条匹配项。
         */
        public void commitAndFocusTable() {
            collapseOverlayKeepingFilter();
            if (table.getRowCount() > 0) {
                table.setRowSelectionInterval(0, 0);
                table.scrollRectToVisible(table.getCellRect(0, 0, true));
            }
            table.requestFocusInWindow();
        }

        private void collapseOverlayKeepingFilter() {
            editing = false;
            searchOverlay.setVisible(false);
            tableHeader.repaint();
        }

        /**
         * 更新当前命中条数与总条数（由宿主面板在刷新过滤结果后调用）。
         */
        public void updateMatchStats(int matched, int total) {
            this.matchedCount = Math.max(0, matched);
            this.totalCount = Math.max(0, total);
            updateCountDisplay();
            tableHeader.repaint();
        }

        private void updateCountDisplay() {
            if (activeQuery.isEmpty()) {
                countLabel.setText("");
            } else {
                countLabel.setText(matchedCount + "/" + totalCount);
                countLabel.setForeground(matchedCount == 0
                        ? ThemeUtils.getDangerColor()
                        : UIManager.getColor("Label.disabledForeground"));
            }
        }

        /**
         * 同步搜索输入框几何位置使其严格贴合列 0「名称」表头区域。
         */
        public void syncOverlayBounds() {
            if (table.getColumnModel().getColumnCount() <= 0) {
                return;
            }
            Rectangle rect = tableHeader.getHeaderRect(0);
            int w = Math.max(80, rect.width - 1);
            int h = Math.max(18, rect.height - 1);
            searchOverlay.setBounds(rect.x, rect.y, w, h);
            searchOverlay.doLayout();
        }

        public String getActiveQuery() {
            return activeQuery;
        }

        public boolean isFilterActive() {
            return !activeQuery.isEmpty();
        }

        public boolean isEditing() {
            return editing;
        }

        public JTextField getSearchField() {
            return searchField;
        }

        public JPanel getSearchOverlay() {
            return searchOverlay;
        }
    }
}
