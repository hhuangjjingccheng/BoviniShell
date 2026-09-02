package com.jgl.bovinishell.ui.syntax;

import com.jgl.bovinishell.utils.ThemeUtils;

import java.awt.Color;
import java.util.EnumMap;
import java.util.Map;

/**
 * IntelliJ IDEA 风格 Shell 脚本语法高亮主题配色方案 (ShellSyntaxTheme)
 */
public final class ShellSyntaxTheme {
    private static final Map<ShellTokenType, Color> DARK_COLORS = new EnumMap<>(ShellTokenType.class);
    private static final Map<ShellTokenType, Color> LIGHT_COLORS = new EnumMap<>(ShellTokenType.class);

    static {
        // ==================== IntelliJ IDEA Dark (New UI / Darcula) ====================
        // 注释：浅灰绿 / 中灰色 #7A7E85
        DARK_COLORS.put(ShellTokenType.COMMENT, new Color(0x7A, 0x7E, 0x85));
        // 关键字：经典橙黄色 #CF8E6D
        DARK_COLORS.put(ShellTokenType.KEYWORD, new Color(0xCF, 0x8E, 0x6D));
        // 内置命令与常见系统命令：浅青蓝 #56A8F5
        DARK_COLORS.put(ShellTokenType.BUILTIN, new Color(0x56, 0xA8, 0xF5));
        // 字符串字面量：清爽橄榄绿 #6A, 0xAB, 0x73 (#6AAB73)
        DARK_COLORS.put(ShellTokenType.STRING, new Color(0x6A, 0xAB, 0x73));
        // 变量与特殊参数：浅紫红 #C77DBB
        DARK_COLORS.put(ShellTokenType.VARIABLE, new Color(0xC7, 0x7D, 0xBB));
        // 函数声明：亮金黄 #FFC66D
        DARK_COLORS.put(ShellTokenType.FUNCTION_DECL, new Color(0xFF, 0xC6, 0x6D));
        // 数字字面量：青蓝 #2AACB8
        DARK_COLORS.put(ShellTokenType.NUMBER, new Color(0x2A, 0xAC, 0xB8));
        // 操作符与标点符号：浅灰白 #BCBEC4
        DARK_COLORS.put(ShellTokenType.OPERATOR, new Color(0xBC, 0xBE, 0xC4));
        // 默认文本：明亮浅白灰 #DFE1E5
        DARK_COLORS.put(ShellTokenType.DEFAULT, new Color(0xDF, 0xE1, 0xE5));

        // ==================== IntelliJ IDEA Light ====================
        // 注释：中灰 #8C8C8C
        LIGHT_COLORS.put(ShellTokenType.COMMENT, new Color(0x8C, 0x8C, 0x8C));
        // 关键字：深蓝 #0033B3
        LIGHT_COLORS.put(ShellTokenType.KEYWORD, new Color(0x00, 0x33, 0xB3));
        // 内置命令与系统工具：亮青蓝 #174AD4
        LIGHT_COLORS.put(ShellTokenType.BUILTIN, new Color(0x17, 0x4A, 0xD4));
        // 字符串字面量：森林深绿 #067D17
        LIGHT_COLORS.put(ShellTokenType.STRING, new Color(0x06, 0x7D, 0x17));
        // 变量与特殊参数：深紫 #871094
        LIGHT_COLORS.put(ShellTokenType.VARIABLE, new Color(0x87, 0x10, 0x94));
        // 函数声明：青黑金 #00627A
        LIGHT_COLORS.put(ShellTokenType.FUNCTION_DECL, new Color(0x00, 0x62, 0x7A));
        // 数字字面量：明亮蓝 #1750EB
        LIGHT_COLORS.put(ShellTokenType.NUMBER, new Color(0x17, 0x50, 0xEB));
        // 操作符与标点符号：深灰黑 #080808
        LIGHT_COLORS.put(ShellTokenType.OPERATOR, new Color(0x08, 0x08, 0x08));
        // 默认文本：黑色 #080808
        LIGHT_COLORS.put(ShellTokenType.DEFAULT, new Color(0x08, 0x08, 0x08));
    }

    private ShellSyntaxTheme() {
    }

    /**
     * 获取当前主题下指定 Token 类型的颜色
     *
     * @param type Token 类型
     * @return 渲染颜色
     */
    public static Color getColor(ShellTokenType type) {
        return getColor(type, ThemeUtils.isDark());
    }

    /**
     * 获取指定深浅模式下的 Token 颜色
     *
     * @param type Token 类型
     * @param isDark 是否为深色模式
     * @return 渲染颜色
     */
    public static Color getColor(ShellTokenType type, boolean isDark) {
        if (type == null) return null;
        Map<ShellTokenType, Color> map = isDark ? DARK_COLORS : LIGHT_COLORS;
        return map.get(type);
    }
}
