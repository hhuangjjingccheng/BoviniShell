package com.jgl.bovinishell.ui.components;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableColumnModel;
import javax.swing.table.TableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * 双栏文件浏览器（本地 {@code LocalFileBrowserWidget} 与远程 {@code SftpBrowserWidget}）统一表格与工具栏构件支撑类。
 * <p>
 * 抽离两侧共用的全视口延伸竖向分割线表格、通透玻璃表头、大小/居中对齐单元格渲染器与悬停工具栏按钮，消除大量重复 UI 模板代码。
 */
public final class FileBrowserTableSupport {

    private FileBrowserTableSupport() {
    }

    /**
     * 创建支持竖向列线延伸至视口底部、且具备完全通透玻璃表头的文件列表表格。
     */
    public static JTable createFileBrowserTable(TableModel model) {
        JTable table = new JTable(model) {
            @Override
            public void paint(Graphics g) {
                super.paint(g);
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setColor(getGridColor());
                    TableColumnModel cm = getColumnModel();
                    int totalHeight = getHeight();
                    int rowsHeight = getRowCount() * getRowHeight();
                    if (totalHeight > rowsHeight) {
                        int x = 0;
                        for (int i = 0; i < cm.getColumnCount() - 1; i++) {
                            x += cm.getColumn(i).getWidth();
                            g2.drawLine(x - 1, rowsHeight, x - 1, totalHeight);
                        }
                    }
                } finally {
                    g2.dispose();
                }
            }
        };

        table.setBackground(ThemeUtils.getCardBackgroundColor());
        table.setOpaque(false);
        table.setFillsViewportHeight(true);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.setRowHeight(28);
        table.setShowGrid(false);
        table.setShowVerticalLines(true);
        table.setGridColor(ThemeUtils.getHeaderSeparatorColor());
        table.setIntercellSpacing(new Dimension(1, 0));
        table.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
        table.setBorder(new EmptyBorder(0, 0, 0, 0));

        JTableHeader tableHeader = table.getTableHeader();
        tableHeader.setReorderingAllowed(false);
        tableHeader.setResizingAllowed(true);
        tableHeader.setPreferredSize(new Dimension(-1, 24));
        tableHeader.setBackground(new Color(0, 0, 0, 0));
        tableHeader.setOpaque(false);
        tableHeader.setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable tbl, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(tbl, value, isSelected, hasFocus, row, column);
                setOpaque(false);
                setBackground(new Color(0, 0, 0, 0));
                setFont(tbl.getFont().deriveFont(Font.BOLD, 11f));
                setForeground(UIManager.getColor("Label.disabledForeground"));
                setHorizontalAlignment(column == 0 ? SwingConstants.LEFT : SwingConstants.CENTER);
                setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1,
                                column < tbl.getColumnCount() - 1 ? 1 : 0,
                                ThemeUtils.getHeaderSeparatorColor()),
                        new EmptyBorder(0, 6, 0, 6)
                ));
                return this;
            }
        });
        return table;
    }

    /**
     * 创建表头完全通透的滚动视口容器。
     */
    public static JScrollPane createTransparentTableScrollPane(JTable table) {
        return new JScrollPane(table) {
            @Override
            public void setColumnHeaderView(Component view) {
                super.setColumnHeaderView(view);
                if (getColumnHeader() != null) {
                    getColumnHeader().setOpaque(false);
                    getColumnHeader().setBackground(new Color(0, 0, 0, 0));
                }
            }
        };
    }

    /**
     * 创建右对齐的文件大小列渲染器。
     */
    public static DefaultTableCellRenderer createSizeCellRenderer(int rightPadding) {
        return new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                applySelectionColors(this, isSelected);
                setHorizontalAlignment(SwingConstants.RIGHT);
                setBorder(new EmptyBorder(0, 4, 0, rightPadding));
                setFont(table.getFont().deriveFont(11f));
                return this;
            }
        };
    }

    /**
     * 创建居中对齐的次要元数据列（类型、时间、权限、属主）渲染器。
     */
    public static DefaultTableCellRenderer createCenteredMetaCellRenderer() {
        return new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                applySelectionColors(this, isSelected);
                setHorizontalAlignment(SwingConstants.CENTER);
                setBorder(new EmptyBorder(0, 4, 0, 4));
                setFont(table.getFont().deriveFont(11.5f));
                return this;
            }
        };
    }

    /**
     * 创建带悬停/按下微透底色的 26x26 导航工具栏矢量图标按钮。
     */
    public static JButton createToolbarIconButton(AppIcons icon, String tooltip) {
        JButton btn = new JButton() {
            private boolean hovered = false;
            {
                addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseEntered(MouseEvent e) {
                        hovered = true;
                        repaint();
                    }

                    @Override
                    public void mouseExited(MouseEvent e) {
                        hovered = false;
                        repaint();
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    if (getModel().isPressed()) {
                        g2.setColor(ThemeUtils.getToolButtonPressedBackground());
                        g2.fillRect(0, 0, getWidth(), getHeight());
                    } else if (hovered || getModel().isRollover()) {
                        g2.setColor(ThemeUtils.getToolButtonHoverBackground());
                        g2.fillRect(0, 0, getWidth(), getHeight());
                    }
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        btn.setContentAreaFilled(false);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setOpaque(false);
        if (icon != null) {
            btn.setIcon(icon.get(AppIcons.SIZE_SMALL));
        }
        btn.setToolTipText(tooltip);
        Dimension size = new Dimension(26, 26);
        btn.setPreferredSize(size);
        btn.setMinimumSize(size);
        btn.setMaximumSize(size);
        btn.setMargin(new Insets(0, 0, 0, 0));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private static void applySelectionColors(JLabel label, boolean isSelected) {
        if (isSelected) {
            label.setOpaque(true);
            label.setBackground(UIManager.getColor("Tree.selectionBackground"));
            label.setForeground(UIManager.getColor("Tree.selectionForeground"));
        } else {
            label.setOpaque(false);
            label.setForeground(UIManager.getColor("Label.disabledForeground"));
        }
    }
}
