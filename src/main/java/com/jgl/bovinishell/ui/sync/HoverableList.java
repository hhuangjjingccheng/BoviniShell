package com.jgl.bovinishell.ui.sync;

import javax.swing.JList;
import javax.swing.ListModel;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;

/**
 * 支持悬浮行状态高亮追踪的通用列表组件
 *
 * @param <T> 列表元素类型
 */
public class HoverableList<T> extends JList<T> {
    private int hoveredIndex = -1;

    public HoverableList(ListModel<T> dataModel) {
        super(dataModel);
        addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int idx = locationToIndex(e.getPoint());
                if (idx >= 0) {
                    Rectangle r = getCellBounds(idx, idx);
                    if (r == null || !r.contains(e.getPoint())) {
                        idx = -1;
                    }
                }
                if (idx != hoveredIndex) {
                    hoveredIndex = idx;
                    repaint();
                }
            }
        });
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseExited(MouseEvent e) {
                if (hoveredIndex != -1) {
                    hoveredIndex = -1;
                    repaint();
                }
            }
        });
    }

    /**
     * 获取当前鼠标悬浮所在项的行索引，未悬浮任何项时返回 -1
     */
    public int getHoveredIndex() {
        return hoveredIndex;
    }
}
