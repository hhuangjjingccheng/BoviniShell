package com.jgl.bovinishell.utils;

import javafx.geometry.Bounds;
import javafx.geometry.Pos;
import javafx.scene.control.Control;
import javafx.scene.control.Tooltip;
import javafx.util.Duration;

public class TooltipUtils {

    /**
     * 配置侧边栏的 Tooltip，使其呈现类似 IDE 的瞬间弹出、固定位置的效果。
     * @param control 触发 Tooltip 的控件
     * @param tooltip 对应的 Tooltip
     * @param position 对齐位置（例如 Pos.CENTER_RIGHT 表示显示在控件右侧）
     */
    public static void setupSidebarTooltip(Control control, Tooltip tooltip, Pos position) {
        setupSidebarTooltip(control, tooltip, position, 0);
    }

    public static void setupSidebarTooltip(Control control, Tooltip tooltip, Pos position, double xOffset) {
        if (tooltip == null || control == null) return;
        
        // 消除延迟，实现类似 IDE 的瞬间响应
        tooltip.setShowDelay(Duration.ZERO);
        tooltip.setHideDelay(Duration.ZERO);
        tooltip.setShowDuration(Duration.seconds(30)); // 保持较长的显示时间

        // 拦截显示事件，重新计算位置，使其依附于按钮侧边
        tooltip.setOnShowing(event -> {
            Bounds bounds = control.localToScreen(control.getBoundsInLocal());
            if (bounds == null) return;
            
            double x = 0;
            double y = bounds.getMinY() + (bounds.getHeight() / 2);
            // JavaFX Tooltip 的 width 包含了 dropshadow 产生的透明边界。
            // 之前的负间距会导致 Tooltip 透明窗口与按钮物理重叠，当鼠标在边缘移动时会引发事件劫持导致闪烁。
            // 现设为正间距 5，确保 Window 边缘在按钮边界之外。
            double gap = 5;
            
            if (position == Pos.CENTER_RIGHT) {
                // 可见右边缘 = getMaxX() - 4
                x = bounds.getMaxX() - 4 + gap + xOffset;
            } else if (position == Pos.CENTER_LEFT) {
                // 可见左边缘 = getMinX() + 4。因为是在 showing 阶段无法准确获取宽度，这里进行粗略估算。
                x = bounds.getMinX() + 4 - 80 - gap + xOffset; 
            } else if (position == Pos.BOTTOM_CENTER) {
                x = bounds.getMinX() + (bounds.getWidth() / 2) + xOffset;
                y = bounds.getMaxY() + gap;
            }
            
            tooltip.setX(x);
            // 粗略垂直居中对齐 (Tooltip 默认高度大概 24-30)
            if (position == Pos.CENTER_RIGHT || position == Pos.CENTER_LEFT) {
                tooltip.setY(y - 14); 
            } else {
                tooltip.setY(y);
            }
        });
        
        // 当真正显示后，可以获取准确宽高，进行精确定位
        tooltip.setOnShown(event -> {
            Bounds bounds = control.localToScreen(control.getBoundsInLocal());
            if (bounds == null) return;
            
            double gap = 5; // 确保透明边界不重叠，防止闪烁
            
            if (position == Pos.CENTER_RIGHT) {
                double x = bounds.getMaxX() - 4 + gap + xOffset;
                double y = bounds.getMinY() + (bounds.getHeight() / 2) - (tooltip.getHeight() / 2);
                tooltip.setX(x);
                tooltip.setY(y);
            } else if (position == Pos.CENTER_LEFT) {
                // 可见左边缘 = getMinX() + 4
                double x = bounds.getMinX() + 4 - tooltip.getWidth() - gap + xOffset;
                double y = bounds.getMinY() + (bounds.getHeight() / 2) - (tooltip.getHeight() / 2);
                tooltip.setX(x);
                tooltip.setY(y);
            } else if (position == Pos.BOTTOM_CENTER) {
                double x = bounds.getMinX() + (bounds.getWidth() / 2) - (tooltip.getWidth() / 2) + xOffset;
                double y = bounds.getMaxY() + gap;
                tooltip.setX(x);
                tooltip.setY(y);
            }
        });
    }
}
