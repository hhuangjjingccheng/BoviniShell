package com.jgl.fxshell.utils;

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
            // 按钮样式 (-fx-background-insets: 0 4 0 4) 有 4px 的不可见边距。
            // 为了让 Tooltip 与可见的灰色背景保持 1px 的缝隙，
            // offset = -4 (抵消内边距) + 1 (目标间隙) = -3
            double offset = -3; 
            
            if (position == Pos.CENTER_RIGHT) {
                // 显示在右侧
                x = bounds.getMaxX() + offset;
            } else if (position == Pos.CENTER_LEFT) {
                // 显示在左侧（大概估算宽度，OnShown 中修正精确定位）
                x = bounds.getMinX() - 80 - offset; 
            } else if (position == Pos.BOTTOM_CENTER) {
                x = bounds.getMinX() + (bounds.getWidth() / 2);
                y = bounds.getMaxY() + offset;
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
            
            double offset = -3; // 与按钮的间距 (修正 background-insets)
            
            if (position == Pos.CENTER_RIGHT) {
                double x = bounds.getMaxX() + offset;
                double y = bounds.getMinY() + (bounds.getHeight() / 2) - (tooltip.getHeight() / 2);
                tooltip.setX(x);
                tooltip.setY(y);
            } else if (position == Pos.CENTER_LEFT) {
                double x = bounds.getMinX() - tooltip.getWidth() - offset;
                double y = bounds.getMinY() + (bounds.getHeight() / 2) - (tooltip.getHeight() / 2);
                tooltip.setX(x);
                tooltip.setY(y);
            } else if (position == Pos.BOTTOM_CENTER) {
                double x = bounds.getMinX() + (bounds.getWidth() / 2) - (tooltip.getWidth() / 2);
                double y = bounds.getMaxY() + offset;
                tooltip.setX(x);
                tooltip.setY(y);
            }
        });
    }
}
