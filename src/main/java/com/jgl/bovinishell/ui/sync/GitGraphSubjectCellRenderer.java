package com.jgl.bovinishell.ui.sync;

import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitCommitRecord;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.UIManager;
import javax.swing.table.TableCellRenderer;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

/**
 * 1:1 复刻 IntelliJ IDEA Git Log 第一列的自定义拓扑渲染器：
 * 绘制彩色拓扑分支泳道连线、提交节点圆点、分支/Tag胶囊徽标与提交说明文本。
 */
public class GitGraphSubjectCellRenderer extends JPanel implements TableCellRenderer {
    public static final Color[] GRAPH_LANE_COLORS = {
            new Color(0x35, 0x74, 0xF0), // IDEA Blue
            new Color(0x59, 0xA8, 0x69), // IDEA Green
            new Color(0x98, 0x76, 0xAA), // IDEA Purple
            new Color(0xE0, 0x88, 0x55), // IDEA Orange
            new Color(0x29, 0x99, 0x99)  // IDEA Cyan
    };

    private final CommitLogTableModel commitTableModel;
    private GitCommitRecord commit;
    private int rowIndex;
    private int laneIndex;
    private boolean selected;

    public GitGraphSubjectCellRenderer(CommitLogTableModel commitTableModel) {
        this.commitTableModel = commitTableModel;
        setOpaque(false);
    }

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value,
                                                   boolean isSelected, boolean hasFocus, int row, int column) {
        this.commit = (value instanceof GitCommitRecord c) ? c : null;
        this.rowIndex = row;
        this.laneIndex = commitTableModel != null ? commitTableModel.getLaneAt(row) : 0;
        this.selected = isSelected;
        setOpaque(false);
        return this;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (commit == null) return;

        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            int h = getHeight();
            int laneSpacing = 14;
            int baseX = 12 + (laneIndex % 4) * laneSpacing;
            int centerY = h / 2;

            Color laneColor = GRAPH_LANE_COLORS[laneIndex % GRAPH_LANE_COLORS.length];
            g2.setStroke(new BasicStroke(1.8f));
            g2.setColor(laneColor);

            // 绘制上下拓扑连接线
            if (rowIndex > 0) {
                g2.drawLine(baseX, 0, baseX, centerY);
            }
            if (commitTableModel != null && rowIndex < commitTableModel.getRowCount() - 1) {
                int nextLane = commitTableModel.getLaneAt(rowIndex + 1);
                int nextX = 12 + (nextLane % 4) * laneSpacing;
                g2.drawLine(baseX, centerY, nextX, h);
            }

            // 绘制当前 Commit 圆点
            g2.fillOval(baseX - 4, centerY - 4, 8, 8);

            int cursorX = 32 + Math.min(laneIndex, 3) * laneSpacing;

            Color textColor = selected
                    ? (ThemeUtils.isDark() ? Color.WHITE : new Color(0x1E, 0x29, 0x3B))
                    : UIManager.getColor("Label.foreground");

            // 绘制分支与 Tag 引用胶囊徽标（如 main, origin/main）
            g2.setFont(FontUtils.getUIFont(Font.BOLD, 10.5f));
            FontMetrics badgeFm = g2.getFontMetrics();
            for (String ref : commit.refs()) {
                int textW = badgeFm.stringWidth(ref);
                int pillW = textW + 12;
                int pillH = 16;
                int pillY = (h - pillH) / 2;

                boolean isRemote = ref.contains("/");
                Color pillBg = isRemote
                        ? new Color(0x98, 0x76, 0xAA, 55)
                        : new Color(0x35, 0x74, 0xF0, 55);
                Color pillBorder = isRemote
                        ? new Color(0x98, 0x76, 0xAA, 160)
                        : new Color(0x35, 0x74, 0xF0, 160);

                g2.setColor(pillBg);
                g2.fill(new RoundRectangle2D.Float(cursorX, pillY, pillW, pillH, 6, 6));
                g2.setColor(pillBorder);
                g2.setStroke(new BasicStroke(1f));
                g2.draw(new RoundRectangle2D.Float(cursorX, pillY, pillW, pillH, 6, 6));

                g2.setColor(textColor);
                g2.drawString(ref, cursorX + 6, pillY + badgeFm.getAscent() + 1);
                cursorX += pillW + 6;
            }

            // 绘制提交标题 Subject
            g2.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(textColor);
            g2.drawString(commit.subject(), cursorX, (h + fm.getAscent() - fm.getDescent()) / 2);
        } finally {
            g2.dispose();
        }
    }
}
