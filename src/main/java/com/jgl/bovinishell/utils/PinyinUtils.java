package com.jgl.bovinishell.utils;

import net.sourceforge.pinyin4j.PinyinHelper;

/**
 * 拼音与文本首字母提取工具类 (PinyinUtils)
 * <p>
 * 规则：
 * 1. 汉字：提取汉字拼音的首字母并大写。最多取前两个汉字；若只有一个汉字则取一个。
 * 2. 英文：取前两个英文字母大写；若只有一个英文字母则取一个。
 * 3. 混合或特殊字符：按顺序截取前两个有效字符的首字母/大写字符。
 */
public final class PinyinUtils {

    private PinyinUtils() {
    }

    /**
     * 提取文本的前两个字符首字母大写：
     * - "默认" -> "MR"
     * - "测试" -> "CS"
     * - "生产环境" -> "SC"
     * - "牛" -> "N"
     * - "Prod" -> "PR"
     * - "A" -> "A"
     *
     * @param text 输入文本
     * @return 1~2 个大写字母/字符；若为空则返回 "?"
     */
    public static String getInitialLetters(String text) {
        if (text == null) {
            return "?";
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return "?";
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < trimmed.length() && sb.length() < 2; i++) {
            char c = trimmed.charAt(i);
            if (Character.isWhitespace(c)) {
                continue;
            }
            if (isChinese(c)) {
                char pinyinInitial = getChinesePinyinInitial(c);
                sb.append(pinyinInitial);
            } else if (Character.isLetterOrDigit(c)) {
                sb.append(Character.toUpperCase(c));
            } else {
                sb.append(c);
            }
        }

        return sb.length() > 0 ? sb.toString() : "?";
    }

    /**
     * 判断是否为中文字符 (CJK 统一表意文字)
     */
    public static boolean isChinese(char c) {
        Character.UnicodeScript script = Character.UnicodeScript.of(c);
        return script == Character.UnicodeScript.HAN || (c >= '\u4e00' && c <= '\u9fa5');
    }

    /**
     * 获取单个汉字的拼音首字母（大写）
     */
    public static char getChinesePinyinInitial(char c) {
        try {
            String[] pinyinArray = PinyinHelper.toHanyuPinyinStringArray(c);
            if (pinyinArray != null && pinyinArray.length > 0 && !pinyinArray[0].isEmpty()) {
                return Character.toUpperCase(pinyinArray[0].charAt(0));
            }
        } catch (Exception ignored) {
        }
        return Character.toUpperCase(c);
    }
}
