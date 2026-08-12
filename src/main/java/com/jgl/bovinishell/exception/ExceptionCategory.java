package com.jgl.bovinishell.exception;

/**
 * 异常分类枚举。
 * 将系统中的所有异常明确归为三类：程序异常、服务器异常、其他异常。
 */
public enum ExceptionCategory {
    /** 程序异常：应用程序自身逻辑、配置、文件读写、UI渲染等错误 */
    PROGRAM("程序异常", "PROGRAM_ERROR", "#FF0000", "Program Internal Error"),

    /** 服务器异常：SSH连接、认证、SFTP文件传输、网络超时、远程主机操作等错误 */
    SERVER("服务器异常", "SERVER_ERROR", "#F0AD4E", "Remote Server Error"),

    /** 其他异常：未捕获的运行时异常、系统级错误、插件异常以及架构预留的扩展处理 */
    OTHER("其他异常", "OTHER_ERROR", "#5BC0DE", "Other System Error");

    /**
     * 分类显示名称。
     */
    private final String displayName;

    /**
     * 分类代码。
     */
    private final String categoryCode;

    /**
     * 徽标颜色。
     */
    private final String badgeColor;

    /**
     * 分类的英文名称。
     */
    private final String englishName;

    /**
     * 构造一个新的 ExceptionCategory 枚举。
     *
     * @param displayName  分类显示名称
     * @param categoryCode 分类代码
     * @param badgeColor   徽标颜色（如 "#FF0000"）
     * @param englishName  分类的英文名称
     */
    ExceptionCategory(String displayName, String categoryCode, String badgeColor, String englishName) {
        this.displayName = displayName;
        this.categoryCode = categoryCode;
        this.badgeColor = badgeColor;
        this.englishName = englishName;
    }

    /**
     * 获取分类显示名称。
     *
     * @return 分类显示名称
     */
    public String getDisplayName() {
        return displayName;
    }

    /**
     * 获取分类代码。
     *
     * @return 分类代码字符串
     */
    public String getCategoryCode() {
        return categoryCode;
    }

    /**
     * 获取徽标颜色。
     *
     * @return 颜色值的字符串
     */
    public String getBadgeColor() {
        return badgeColor;
    }

    /**
     * 获取分类的英文名称。
     *
     * @return 英文名称字符串
     */
    public String getEnglishName() {
        return englishName;
    }
}
