package com.jgl.bovinishell.utils;

import net.sourceforge.pinyin4j.PinyinHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 拼音与文本首字母提取工具类 (PinyinUtils)
 * <p>
 * 规则：
 * 1. 汉字：提取汉字拼音的首字母并大写。最多取前两个汉字；若只有一个汉字则取一个。
 * 2. 英文：取前两个英文字母大写；若只有一个英文字母则取一个。
 * 3. 混合或特殊字符：按顺序截取前两个有效字符的首字母/大写字符。
 */
public final class PinyinUtils {
    private static final Logger log = LoggerFactory.getLogger(PinyinUtils.class);

    private static final int MAX_CACHE_SIZE = 2048;
    private static final int MAX_CACHEABLE_KEY_LENGTH = 128;
    private static final Map<String, String> INITIAL_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > MAX_CACHE_SIZE;
                }
            }
    );
    private static final AtomicBoolean WARMUP_STARTED = new AtomicBoolean(false);

    private PinyinUtils() {
    }

    /**
     * 后台异步预热 pinyin4j 汉字拼音字典资源（约 2.1 万条 Unicode 映射），
     * 避免首次在 Swing EDT 线程解析中文项目名称时因同步解析字典文件而造成下拉菜单卡顿。
     */
    public static void warmupAsync() {
        if (WARMUP_STARTED.compareAndSet(false, true)) {
            Thread warmupThread = new Thread(() -> {
                try {
                    getChinesePinyinInitial('测');
                } catch (Throwable t) {
                    log.trace("预热拼音字典异常: {}", t.getMessage());
                }
            }, "bovini-pinyin-warmup");
            warmupThread.setDaemon(true);
            warmupThread.setPriority(Thread.NORM_PRIORITY - 1);
            warmupThread.start();
        }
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
        if (trimmed.length() > MAX_CACHEABLE_KEY_LENGTH) {
            return computeInitialLetters(trimmed);
        }
        String cached = INITIAL_CACHE.get(trimmed);
        if (cached != null) {
            return cached;
        }
        String computed = computeInitialLetters(trimmed);
        INITIAL_CACHE.put(trimmed, computed);
        return computed;
    }

    private static String computeInitialLetters(String trimmed) {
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
        } catch (Exception e) {
            log.trace("提取汉字拼音首字母异常: {}", e.getMessage());
        }
        return Character.toUpperCase(c);
    }
}
