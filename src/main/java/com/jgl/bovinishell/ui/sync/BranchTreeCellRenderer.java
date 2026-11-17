package com.jgl.bovinishell.ui.sync;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.JTree;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * Git 分支与 Tag 树形视图的高保真单元格渲染器，
 * 支持当前活跃分支星号加粗、文件夹层级图标与圆角选中态渲染。
 */
public class BranchTreeCellRenderer extends DefaultTreeCellRenderer {
    private boolean isSelected;

    public BranchTreeCellRenderer() {
        setOpaque(false);
        setBorderSelectionColor(null);
        setBackgroundSelectionColor(new Color(0, 0, 0, 0));
        setBackgroundNonSelectionColor(new Color(0, 0, 0, 0));
        setBorder(new EmptyBorder(1, 4, 1, 6));
    }

    @Override
    public Component getTreeCellRendererComponent(JTree tree, Object value, boolean sel,
                                                  boolean expanded, boolean leaf, int row, boolean hasFocus) {
        super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus);
        this.isSelected = sel;
        setOpaque(false);
        setBackgroundSelectionColor(new Color(0, 0, 0, 0));
        setBackgroundNonSelectionColor(new Color(0, 0, 0, 0));
        setBorderSelectionColor(null);
        setIcon(null);
        String text = String.valueOf(value);
        if ("origin".equals(text) || (value instanceof DefaultMutableTreeNode node
                && node.getParent() instanceof DefaultMutableTreeNode pNode
                && "Remote".equals(String.valueOf(pNode.getUserObject())))) {
            setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_TINY));
        }
        boolean isBold = "Local".equals(text) || "Remote".equals(text)
                || "HEAD (Current Branch)".equals(text) || "Tags".equals(text) || text.startsWith("★");
        setFont(FontUtils.getUIFont(isBold ? Font.BOLD : Font.PLAIN, 12f));
        setForeground(isSelected
                ? (ThemeUtils.isDark() ? Color.WHITE : new Color(0x1E, 0x29, 0x3B))
                : UIManager.getColor("Label.foreground"));
        return this;
    }

    @Override
    protected void paintComponent(Graphics g) {
        if (isSelected) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ThemeUtils.isDark() ? new Color(45, 90, 150, 95) : new Color(53, 116, 240, 45));
                g2.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 6, 6);
            } finally {
                g2.dispose();
            }
        }
        super.paintComponent(g);
    }
}
