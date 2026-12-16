package com.jgl.bovinishell.ui.components;

import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableModel;
import java.awt.*;

/**
 * 现代圆角高亮行无网格表格组件 (RoundedSelectionTable)。
 * <p>
 * 统一封装抗锯齿圆角选中条、无生硬网格线与简约分割表头，避免各业务面板重复实现相同绘制模板。
 */
public class RoundedSelectionTable extends JTable {

    public RoundedSelectionTable(TableModel model) {
        super(model);
        setRowHeight(26);
        setShowGrid(false);
        setShowHorizontalLines(false);
        setShowVerticalLines(false);
        setIntercellSpacing(new Dimension(0, 0));
        setOpaque(false);
        setFillsViewportHeight(true);
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        installModernHeader(this);
    }

    @Override
    protected void paintComponent(Graphics g) {
        int[] selectedRows = getSelectedRows();
        int width = getWidth() - 4;
        if (width > 0 && selectedRows != null && selectedRows.length > 0) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ThemeUtils.getSelectionBackground());
                int rowCount = getRowCount();
                for (int rowIndex : selectedRows) {
                    if (rowIndex >= 0 && rowIndex < rowCount) {
                        Rectangle cellRect = getCellRect(rowIndex, 0, true);
                        int selHeight = getShowHorizontalLines()
                                ? Math.max(1, cellRect.height - 3)
                                : Math.max(1, cellRect.height - 2);
                        g2.fillRoundRect(2, cellRect.y + 1, width, selHeight, 6, 6);
                    }
                }
            } finally {
                g2.dispose();
            }
        }
        super.paintComponent(g);
    }

    /**
     * 为目标表格安装统一样式的半透明无底色表头与极细列分割线。
     */
    public static void installModernHeader(JTable table) {
        JTableHeader header = table.getTableHeader();
        if (header == null) {
            return;
        }
        header.setOpaque(false);
        header.setReorderingAllowed(false);
        header.setDefaultRenderer(new ModernHeaderRenderer());
    }

    private static final class ModernHeaderRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int col) {
            JLabel cell = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, col);
            cell.setOpaque(false);
            cell.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
            cell.setForeground(UIManager.getColor("Label.disabledForeground"));
            boolean isLast = col >= table.getColumnCount() - 1;
            cell.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, isLast ? 0 : 1, ThemeUtils.getTableHeaderSeparatorColor()),
                    new EmptyBorder(4, 6, 4, 6)
            ));
            return cell;
        }
    }
}
