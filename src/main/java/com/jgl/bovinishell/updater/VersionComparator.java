package com.jgl.bovinishell.updater;

import java.util.Locale;

/**
 * 语义化版本号 (SemVer) 规范化与比较工具类。
 * <p>
 * 支持格式示例：
 * <ul>
 *   <li>{@code v1.2.0} vs {@code 1.0.0}</li>
 *   <li>{@code 1.10.0} vs {@code 1.2.9}</li>
 *   <li>{@code 1.1.0} vs {@code 1.1.0-beta.1}（正式版高于同版本号的预发布版）</li>
 * </ul>
 */
public final class VersionComparator {

    private VersionComparator() {
    }

    /**
     * 规范化版本号字符串，剥离前导 v/V 及构建元数据 (+build)。
     */
    public static String normalize(String version) {
        if (version == null) {
            return "0.0.0";
        }
        String v = version.trim();
        if (v.startsWith("v") || v.startsWith("V")) {
            v = v.substring(1).trim();
        }
        int plusIdx = v.indexOf('+');
        if (plusIdx >= 0) {
            v = v.substring(0, plusIdx).trim();
        }
        return v.isEmpty() ? "0.0.0" : v;
    }

    /**
     * 判断远程版本是否比本地当前版本更新。
     */
    public static boolean isNewer(String remoteVersion, String currentVersion) {
        return compare(remoteVersion, currentVersion) > 0;
    }

    /**
     * 比较两个版本号大小。
     *
     * @return 正数表示 v1 > v2，0 表示相等，负数表示 v1 < v2
     */
    public static int compare(String v1, String v2) {
        String n1 = normalize(v1);
        String n2 = normalize(v2);
        if (n1.equals(n2)) {
            return 0;
        }

        String[] parts1 = n1.split("-", 2);
        String[] parts2 = n2.split("-", 2);

        String[] nums1 = parts1[0].split("\\.");
        String[] nums2 = parts2[0].split("\\.");

        int maxLen = Math.max(nums1.length, nums2.length);
        for (int i = 0; i < maxLen; i++) {
            int a = i < nums1.length ? parseNumericSegment(nums1[i]) : 0;
            int b = i < nums2.length ? parseNumericSegment(nums2[i]) : 0;
            if (a != b) {
                return Integer.compare(a, b);
            }
        }

        boolean hasPre1 = parts1.length > 1 && !parts1[1].isBlank();
        boolean hasPre2 = parts2.length > 1 && !parts2[1].isBlank();
        if (!hasPre1 && !hasPre2) {
            return 0;
        }
        // 正式版 > 预发布版 (例如 1.1.0 > 1.1.0-beta.1)
        if (!hasPre1) {
            return 1;
        }
        if (!hasPre2) {
            return -1;
        }
        return parts1[1].toLowerCase(Locale.ROOT).compareTo(parts2[1].toLowerCase(Locale.ROOT));
    }

    private static int parseNumericSegment(String seg) {
        if (seg == null || seg.isBlank()) {
            return 0;
        }
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < seg.length(); i++) {
            char c = seg.charAt(i);
            if (Character.isDigit(c)) {
                digits.append(c);
            } else {
                break;
            }
        }
        if (digits.isEmpty()) {
            return 0;
        }
        try {
            return Integer.parseInt(digits.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
