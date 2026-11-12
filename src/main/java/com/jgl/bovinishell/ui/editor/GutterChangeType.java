package com.jgl.bovinishell.ui.editor;

import java.awt.Color;

/**
 * 编辑器行号边栏差异变更类型 (GutterChangeType)
 * <p>
 * 1:1 对标 IntelliJ IDEA VCS 边栏色彩规范：
 * <ul>
 *   <li>INSERT: 新增行（鲜明绿，#59A869）</li>
 *   <li>MODIFY: 修改行（专业蓝，#389FD6）</li>
 *   <li>DELETE: 删除行（折角小三角或灰色条，#808080）</li>
 * </ul>
 */
public enum GutterChangeType {
    INSERT("新增", new Color(0x59, 0xA8, 0x69)),
    MODIFY("修改", new Color(0x38, 0x9F, 0xD6)),
    DELETE("删除", new Color(0x80, 0x80, 0x80));

    private final String displayName;
    private final Color color;

    GutterChangeType(String displayName, Color color) {
        this.displayName = displayName;
        this.color = color;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Color getColor() {
        return color;
    }
}
