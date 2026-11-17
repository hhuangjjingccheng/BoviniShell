package com.jgl.bovinishell.ui.sync;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitChangeStatus;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitFileChange;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.ListCellRenderer;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * Commit 变更文件列表项的高保真单元格渲染器，
 * 支持 Git 变更类型状态色彩、行号增删统计徽标以及平滑悬浮与选中视觉反馈。
 */
public class CommitFileListCellRenderer extends JPanel implements ListCellRenderer<GitFileChange> {
    private final JLabel nameLabel = new JLabel();
    private final JLabel statsLabel = new JLabel();
    private boolean isSelected;
    private boolean isHovered;

    public CommitFileListCellRenderer() {
        super(new BorderLayout(6, 0));
        setOpaque(false);
        setBorder(new EmptyBorder(2, 8, 2, 8));
        nameLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        statsLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        add(nameLabel, BorderLayout.CENTER);
        add(statsLabel, BorderLayout.EAST);
    }

    @Override
    public Component getListCellRendererComponent(JList<? extends GitFileChange> list, GitFileChange value,
                                                  int index, boolean isSelected, boolean cellHasFocus) {
        this.isSelected = isSelected;
        this.isHovered = (list instanceof HoverableList<?> hl) && (index == hl.getHoveredIndex()) && !isSelected;
        setOpaque(false);
        if (value != null) {
            nameLabel.setIcon(AppIcons.FILE.get(AppIcons.SIZE_TINY, resolveGitStatusColor(value.status())));
            nameLabel.setText(value.getFileName());
            if (isSelected) {
                nameLabel.setForeground(ThemeUtils.isDark() ? Color.WHITE : resolveGitStatusColor(value.status()));
                statsLabel.setForeground(ThemeUtils.isDark() ? new Color(0xDF, 0xE1, 0xE5) : UIManager.getColor("Label.disabledForeground"));
            } else {
                nameLabel.setForeground(resolveGitStatusColor(value.status()));
                statsLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
            }
            statsLabel.setText("+" + value.addedLines() + " -" + value.deletedLines());
        }
        return this;
    }

    @Override
    protected void paintComponent(Graphics g) {
        if (isSelected || isHovered) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (isSelected) {
                    g2.setColor(ThemeUtils.isDark() ? new Color(45, 90, 150, 95) : new Color(53, 116, 240, 45));
                } else {
                    g2.setColor(ThemeUtils.isDark() ? new Color(255, 255, 255, 14) : new Color(0, 0, 0, 12));
                }
                g2.fillRoundRect(2, 1, getWidth() - 4, getHeight() - 2, 6, 6);
            } finally {
                g2.dispose();
            }
        }
        super.paintComponent(g);
    }

    public static Color resolveGitStatusColor(GitChangeStatus status) {
        boolean isDark = ThemeUtils.isDark();
        return switch (status) {
            case ADDED, UNTRACKED -> isDark ? new Color(0x62, 0x97, 0x55) : new Color(0x06, 0x7D, 0x17);
            case DELETED -> isDark ? new Color(0x80, 0x80, 0x80) : new Color(0x6C, 0x70, 0x7E);
            default -> isDark ? new Color(0x68, 0x97, 0xBB) : new Color(0x00, 0x33, 0xB3);
        };
    }
}
