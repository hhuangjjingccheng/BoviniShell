package com.jgl.bovinishell.ui.icon;

/**
 * SVG 路径数据实体类，用于存储解析后的路径片段和样式属性。
 */
public class SvgPathData {
    /**
     * SVG 路径数据内容 (d属性)
     */
    public String d;
    /**
     * 填充颜色 (fill属性)
     */
    public String fill;
    /**
     * 描边颜色 (stroke属性)
     */
    public String stroke;
    /**
     * 描边宽度 (stroke-width属性)
     */
    public String strokeWidth;

    /**
     * 构造一个新的 SVG 路径数据对象。
     *
     * @param d           SVG 路径数据内容
     * @param fill        填充颜色
     * @param stroke      描边颜色
     * @param strokeWidth 描边宽度
     */
    public SvgPathData(String d, String fill, String stroke, String strokeWidth) {
        this.d = d;
        this.fill = fill;
        this.stroke = stroke;
        this.strokeWidth = strokeWidth;
    }
}
