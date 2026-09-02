package com.jgl.bovinishell.exception;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

/**
 * 异常分类枚举。
 * <p>
 * 将系统中的所有异常明确归为三类：程序异常、服务器异常、其他异常。
 */
public enum ExceptionCategory {
    /**
     * 程序异常：应用程序自身逻辑、配置、文件读写、UI渲染等错误
     */
    PROGRAM(I18nKeys.EXCEPTION_CATEGORY_PROGRAM, "Program Error", "PROGRAM_ERROR", "#D9534F", "Program Internal Error"),
    SERVER(I18nKeys.EXCEPTION_CATEGORY_SERVER, "Server Error", "SERVER_ERROR", "#F0AD4E", "Remote Server Error"),
    OTHER(I18nKeys.EXCEPTION_CATEGORY_OTHER, "System Error", "OTHER_ERROR", "#5BC0DE", "Other System Error");

    private final String i18nKey;
    private final String defaultDisplayName;
    private final String categoryCode;
    private final String badgeColor;
    private final String englishName;

    ExceptionCategory(String i18nKey, String defaultDisplayName, String categoryCode, String badgeColor, String englishName) {
        this.i18nKey = i18nKey;
        this.defaultDisplayName = defaultDisplayName;
        this.categoryCode = categoryCode;
        this.badgeColor = badgeColor;
        this.englishName = englishName;
    }

    public String getDisplayName() {
        return I18nUtils.getString(i18nKey, defaultDisplayName);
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
