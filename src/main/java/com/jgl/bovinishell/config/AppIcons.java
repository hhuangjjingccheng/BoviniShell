package com.jgl.bovinishell.config;

import com.jgl.bovinishell.utils.IconUtils;

import javax.swing.*;
import java.awt.Color;
import java.util.HashMap;
import java.util.Map;

/**
 * 全局 SVG 矢量图标强类型枚举 (AppIcons)。
 * <p>
 * 集中管理应用内所有 SVG 资源文件、语义化命名以及全局统一的图标尺寸标准规范。
 */
public enum AppIcons {
    // 基础操作与功能图标
    ADD_ROUNDED("add-rounded.svg"),
    AI("ai.svg"),
    APP("app.svg"),
    ARRANGE("arrange.svg"),
    ARROW_DOWN("arrow-down.svg"),
    ARROW_UP("arrow-up.svg"),
    ARROW("arrow.svg"),
    COMPUTER("computer.svg"),
    COMPUTER_BOX("boxicons--computer.svg"),
    EDIT("edit.svg"),
    CASE("case.svg"),
    CHEVRON_DOWN("chevron-down.svg"),
    CLOUD_SYNC("git-commit.svg"),
    CLOSE_ROUNDED("close-rounded.svg"),
    CLOSE_SMALL("close-rounded.svg"),
    DOWNLOAD("download.svg"),
    DIFF("diff.svg"),
    ROLLBACK("rollback.svg"),
    EYE("eye.svg"),
    EYE_CLOSE("eye-close.svg"),
    FILE("file.svg"),
    FILE_SHELL("file-type-shell.svg"),
    FLASH("flash.svg"),
    FOLDER("folder.svg"),
    FOLDER_SCRIPT("folder-and-script.svg"),
    FORMAT("format.svg"),
    GIT("git.svg"),
    GIT_COMMIT("git-commit.svg"),
    HOLLOW_CIRCLE("hollow--circle.svg"),
    JAR("jar.svg"),
    KEY("key.svg"),
    TAG_MINUS("mage--tag-minus-fill.svg"),
    FOLDER_OUTLINE("material-symbols--folder-outline.svg"),
    FILE_OUTLINE("mdi--file-outline.svg"),
    MDI_MINIMIZE("mdi--minimize.svg"),
    MDI_LIGHT_FILE("mdi-light--file.svg"),
    MINIMIZE("minimize.svg"),
    MINUS("minus.svg"),
    MORE_VERTICAL("more-vertical.svg"),
    NOTICE("notice.svg"),
    NOTICE_ACTIVE("notice-active.svg"),
    REFRESH("refresh.svg"),
    SEARCH("search.svg"),
    SETTING("setting.svg"),
    SFTP("sftp.svg"),
    SHELL_SOLID("shell-solid.svg"),
    SWITCH_LEFT("switch-left-rounded.svg"),
    SWITCH_RIGHT("switch-right-rounded.svg"),
    TERMINAL("terminal.svg"),
    TRANSMISSION("transmission.svg"),
    TRANSMISSION_UPLOAD("transmission-upload.svg"),
    UBUNTU("ubuntu.svg"),
    UPLOAD("upload.svg"),
    WINDOW("window.svg"),
    YAML("yaml.svg"),
    RECORD("record.svg"),
    PLAY("play.svg"),
    PAUSE("pause.svg"),
    STOP("stop.svg"),
    PLAYBOOK("playbook.svg"),
    SHIELD_KEY("shield-key.svg"),
    CONTAINER("container.svg");

    /**
     * 图标标准尺寸体系规范
     */
    public static final int SIZE_BADGE = 11;   // 选项卡微型关闭按钮
    public static final int SIZE_TINY = 12;    // 小箭头、状态小圆点、紧凑标签关闭按钮
    public static final int SIZE_TAB = 13;     // 终端选项卡主图标
    public static final int SIZE_SMALL = 14;   // 树节点、表格单元格、右键菜单、常规工具栏按钮
    public static final int SIZE_MEDIUM = 16;  // 顶栏功能按钮、卡片操作按钮、空态引导按钮
    public static final int SIZE_LARGE = 20;   // 左右侧边栏核心导航大图标
    public static final int SIZE_XLARGE = 24;  // 弹窗主视觉、欢迎页特性图标

    private final String fileName;
    private static final Map<String, AppIcons> LOOKUP_MAP = new HashMap<>();

    static {
        for (AppIcons icon : values()) {
            LOOKUP_MAP.put(icon.fileName.toLowerCase(), icon);
            String nameWithoutExt = icon.fileName.substring(0, icon.fileName.lastIndexOf('.')).toLowerCase();
            LOOKUP_MAP.put(nameWithoutExt, icon);
        }
    }

    AppIcons(String fileName) {
        this.fileName = fileName;
    }

    /**
     * 获取图标资源文件名（含 .svg 扩展名）
     *
     * @return 图标文件名
     */
    public String getFileName() {
        return fileName;
    }

    /**
     * 获取图标在 classpath 下的完整资源路径
     *
     * @return 如 "icon/terminal.svg"
     */
    public String getResourcePath() {
        return "icon/" + fileName;
    }

    /**
     * 获取默认尺寸（16x16）的纯白矢量图标
     *
     * @return Icon 实例
     */
    public Icon get() {
        return IconUtils.getIcon(this);
    }

    /**
     * 获取指定等宽正方形尺寸的纯白矢量图标
     *
     * @param size 图标宽高
     * @return Icon 实例
     */
    public Icon get(int size) {
        return IconUtils.getIcon(this, size, size);
    }

    /**
     * 获取指定等宽正方形尺寸和指定颜色的矢量图标
     *
     * @param size  图标宽高
     * @param color 目标颜色
     * @return Icon 实例
     */
    public Icon get(int size, Color color) {
        return IconUtils.getColoredIcon(this, size, color);
    }

    /**
     * 获取指定宽高和指定颜色的矢量图标
     *
     * @param width  宽度
     * @param height 高度
     * @param color  目标颜色
     * @return Icon 实例
     */
    public Icon get(int width, int height, Color color) {
        return IconUtils.getColoredIcon(this, width, height, color);
    }

    /**
     * 获取指定宽高的纯白矢量图标
     *
     * @param width  宽度
     * @param height 高度
     * @return Icon 实例
     */
    public Icon get(int width, int height) {
        return IconUtils.getIcon(this, width, height);
    }

    /**
     * 获取按指定角度顺时针旋转后的纯白矢量图标
     *
     * @param angleDegrees 顺时针旋转角度（如 90 度）
     * @param size         图标尺寸
     * @return 旋转后的 Icon 实例
     */
    public Icon getRotated(double angleDegrees, int size) {
        return IconUtils.getRotatedIcon(this, angleDegrees, size);
    }

    /**
     * 获取按指定角度顺时针旋转后的纯白矢量图标
     *
     * @param angleDegrees 顺时针旋转角度
     * @param width        宽度
     * @param height       高度
     * @return 旋转后的 Icon 实例
     */
    public Icon getRotated(double angleDegrees, int width, int height) {
        return IconUtils.getRotatedIcon(this, angleDegrees, width, height);
    }

    /**
     * 根据文件名（包含或不包含 .svg 扩展名）查找对应的强类型图标枚举
     *
     * @param name 文件名或标识符
     * @return 匹配的 AppIcons 枚举，找不到则返回兜底图标 JAR
     */
    public static AppIcons fromFileName(String name) {
        if (name == null || name.trim().isEmpty()) {
            return JAR;
        }
        String clean = name.trim().toLowerCase();
        if (clean.startsWith("icon/")) {
            clean = clean.substring(5);
        }
        AppIcons found = LOOKUP_MAP.get(clean);
        return found != null ? found : JAR;
    }
}
