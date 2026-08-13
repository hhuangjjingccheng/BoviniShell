package com.jgl.bovinishell.exception;

/**
 * 异常分类枚举。
 * 将系统中的所有异常明确归为三类：程序异常、服务器异常、其他异常。
 */
public enum ExceptionCategory {
    /** 程序异常：应用程序自身逻辑、配置、文件读写、UI渲染等错误 */
    PROGRAM("程序异常", "PROGRAM_ERROR", "#D9534F", "Program Internal Error"),

    /** 服务器异常：SSH连接、认证、SFTP文件传输、网络超时、远程主机操作等错误 */
    SERVER("服务器异常", "SERVER_ERROR", "#F0AD4E", "Remote Server Error"),

    /** 其他异常：未捕获的运行时异常、系统级错误、插件异常以及架构预留的扩展处理 */
    OTHER("其他异常", "OTHER_ERROR", "#5BC0DE", "Other System Error");

    private final String displayName;
    private final String categoryCode;
    private final String badgeColor;
    private final String englishName;

    ExceptionCategory(String displayName, String categoryCode, String badgeColor, String englishName) {
        this.displayName = displayName;
        this.categoryCode = categoryCode;
        this.badgeColor = badgeColor;
        this.englishName = englishName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getCategoryCode() {
        return categoryCode;
    }

    public String getBadgeColor() {
        return badgeColor;
    }

    public String getEnglishName() {
        return englishName;
    }
}
