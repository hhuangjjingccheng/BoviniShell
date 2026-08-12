package com.jgl.bovinishell.ui.icon;

import java.util.ArrayList;
import java.util.List;

/**
 * 表示 SVG 图标的数据结构模型。
 * 包含图标的路径列表以及原始尺寸信息。
 */
public class SvgIconData {
    // 存储 SVG 图标中所有路径的数据列表
    public final List<SvgPathData> paths = new ArrayList<>();
    // 图标的原始宽度，默认值为 24.0
    public double originalWidth = 24.0;
    // 图标的原始高度，默认值为 24.0
    public double originalHeight = 24.0;
}
