package com.jgl.bovinishell.config;

import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.IconUtils;

import javax.swing.*;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 全局 SVG 矢量图标强类型枚举 (AppIcons)。
 * <p>
 * 集中管理应用内所有 SVG 资源文件、语义化分类/名称、标准化着色键以及全局统一的图标尺寸标准规范。
 */
public enum AppIcons {
    // 导航与界面
    APP("app.svg", IconCategory.NAVIGATION, "应用", "App"),
    ARRANGE("arrange.svg", IconCategory.NAVIGATION, "平铺排版", "Arrange"),
    MORE_VERTICAL("more-vertical.svg", IconCategory.NAVIGATION, "更多菜单", "More"),
    NOTICE("notice.svg", IconCategory.NAVIGATION, "通知", "Notice"),
    NOTICE_ACTIVE("notice-active.svg", IconCategory.NAVIGATION, "未读通知", "Notice Active"),
    SETTING("setting.svg", IconCategory.NAVIGATION, "设置", "Settings"),
    WINDOW("window.svg", IconCategory.NAVIGATION, "窗口", "Window"),
    MINIMIZE("minimize.svg", IconCategory.NAVIGATION, "最小化", "Minimize"),
    MDI_MINIMIZE("mdi--minimize.svg", IconCategory.NAVIGATION, "收起窗口", "Collapse"),

    // 终端与运维
    TERMINAL("terminal.svg", IconCategory.TERMINAL_OPS, "终端", "Terminal"),
    SHELL_SOLID("shell-solid.svg", IconCategory.TERMINAL_OPS, "命令编辑器", "Shell Editor"),
    FILE_SHELL("file-type-shell.svg", IconCategory.TERMINAL_OPS, "Shell 脚本", "Shell Script"),
    COMPUTER("computer.svg", IconCategory.TERMINAL_OPS, "服务器/系统信息", "Server / System"),
    COMPUTER_BOX("boxicons--computer.svg", IconCategory.TERMINAL_OPS, "主机(方框)", "Host Box"),
    UBUNTU("ubuntu.svg", IconCategory.TERMINAL_OPS, "Linux 会话", "Linux Session"),
    AI("ai.svg", IconCategory.TERMINAL_OPS, "AI / MCP", "AI / MCP"),
    KEY("key.svg", IconCategory.TERMINAL_OPS, "密钥管理", "SSH Key"),
    SHIELD_KEY("shield-key.svg", IconCategory.TERMINAL_OPS, "安全鉴权", "Shield Key"),
    PLAYBOOK("playbook.svg", IconCategory.TERMINAL_OPS, "运维剧本", "Playbook"),
    CONTAINER("container.svg", IconCategory.TERMINAL_OPS, "容器", "Container"),
    FLASH("flash.svg", IconCategory.TERMINAL_OPS, "快速执行", "Quick Run"),
    QUICK_PING("quickping.svg", IconCategory.TERMINAL_OPS, "Ping Test", "Ping Test"),

    // 文件与传输
    FOLDER("folder.svg", IconCategory.FILE_SFTP, "文件夹", "Folder"),
    FOLDER_OUTLINE("material-symbols--folder-outline.svg", IconCategory.FILE_SFTP, "线框文件夹", "Folder Outline"),
    FOLDER_SCRIPT("folder-and-script.svg", IconCategory.FILE_SFTP, "脚本目录", "Script Folder"),
    FILE("file.svg", IconCategory.FILE_SFTP, "文件", "File"),
    FILE_OUTLINE("mdi--file-outline.svg", IconCategory.FILE_SFTP, "线框文件", "File Outline"),
    MDI_LIGHT_FILE("mdi-light--file.svg", IconCategory.FILE_SFTP, "轻线文件", "Light File"),
    JAR("jar.svg", IconCategory.FILE_SFTP, "归档/默认图标", "Archive / Default"),
    YAML("yaml.svg", IconCategory.FILE_SFTP, "YAML 配置", "YAML"),
    SFTP("sftp.svg", IconCategory.FILE_SFTP, "SFTP 传输", "SFTP"),
    UPLOAD("upload.svg", IconCategory.FILE_SFTP, "上传", "Upload"),
    DOWNLOAD("download.svg", IconCategory.FILE_SFTP, "下载", "Download"),
    TRANSMISSION("transmission.svg", IconCategory.FILE_SFTP, "下载状态", "Download Status"),
    TRANSMISSION_UPLOAD("transmission-upload.svg", IconCategory.FILE_SFTP, "上传状态", "Upload Status"),

    // 编辑与操作
    ADD_ROUNDED("add-rounded.svg", IconCategory.ACTION_EDIT, "新建/添加", "Add"),
    CHECK_ROUNDED("check-rounded.svg", IconCategory.ACTION_EDIT, "完成/确认", "Check"),
    MINUS("minus.svg", IconCategory.ACTION_EDIT, "删除/折叠", "Minus / Remove"),
    CLOSE_ROUNDED("close-rounded.svg", IconCategory.ACTION_EDIT, "关闭", "Close"),
    CLOSE_SMALL("close-rounded.svg", IconCategory.ACTION_EDIT, "关闭(小)", "Close Small"),
    EDIT("edit.svg", IconCategory.ACTION_EDIT, "编辑/重命名", "Edit"),
    FORMAT("format.svg", IconCategory.ACTION_EDIT, "代码格式化", "Format"),
    SEARCH("search.svg", IconCategory.ACTION_EDIT, "搜索", "Search"),
    CASE("case.svg", IconCategory.ACTION_EDIT, "区分大小写", "Match Case"),
    REFRESH("refresh.svg", IconCategory.ACTION_EDIT, "刷新", "Refresh"),
    EYE("eye.svg", IconCategory.ACTION_EDIT, "显示", "Show"),
    EYE_CLOSE("eye-close.svg", IconCategory.ACTION_EDIT, "隐藏", "Hide"),
    LOCK("lock.svg", IconCategory.ACTION_EDIT, "锁定不换行", "Lock No-Wrap"),
    UNLOCK("unlock.svg", IconCategory.ACTION_EDIT, "自动换行", "Auto-Wrap"),
    TAG_MINUS("mage--tag-minus-fill.svg", IconCategory.ACTION_EDIT, "清除标签", "Clear Tag"),

    // Git 与云同步
    GIT("git.svg", IconCategory.GIT_SYNC, "Git 历史", "Git Log"),
    CLOUD_SYNC("git-commit.svg", IconCategory.GIT_SYNC, "提交 / 云同步", "Commit / Sync"),
    GIT_COMMIT("git-commit.svg", IconCategory.GIT_SYNC, "Git 提交", "Git Commit"),
    DIFF("diff.svg", IconCategory.GIT_SYNC, "差异对比", "Diff"),
    ROLLBACK("rollback.svg", IconCategory.GIT_SYNC, "回滚", "Rollback"),

    // 控制与方向
    ARROW("arrow.svg", IconCategory.MEDIA_ARROW, "方向箭头", "Arrow"),
    ARROW_UP("arrow-up.svg", IconCategory.MEDIA_ARROW, "向上箭头", "Arrow Up"),
    ARROW_DOWN("arrow-down.svg", IconCategory.MEDIA_ARROW, "向下箭头", "Arrow Down"),
    CHEVRON_DOWN("chevron-down.svg", IconCategory.MEDIA_ARROW, "下拉尖角", "Chevron Down"),
    SWITCH_LEFT("switch-left-rounded.svg", IconCategory.MEDIA_ARROW, "向左切换", "Switch Left"),
    SWITCH_RIGHT("switch-right-rounded.svg", IconCategory.MEDIA_ARROW, "向右切换", "Switch Right"),
    RECORD("record.svg", IconCategory.MEDIA_ARROW, "录制", "Record"),
    PLAY("play.svg", IconCategory.MEDIA_ARROW, "播放/运行", "Play"),
    PAUSE("pause.svg", IconCategory.MEDIA_ARROW, "暂停", "Pause"),
    STOP("stop.svg", IconCategory.MEDIA_ARROW, "停止", "Stop"),
    HOLLOW_CIRCLE("hollow--circle.svg", IconCategory.MEDIA_ARROW, "空心圆点", "Circle");

    /**
     * SVG 图标语义分类
     */
    public enum IconCategory {
        NAVIGATION("导航与界面", "Navigation & UI"),
        TERMINAL_OPS("终端与运维", "Terminal & Ops"),
        FILE_SFTP("文件与传输", "Files & SFTP"),
        ACTION_EDIT("编辑与操作", "Actions & Edit"),
        GIT_SYNC("Git 与云同步", "Git & Sync"),
        MEDIA_ARROW("控制与方向", "Controls & Arrows");

        private final String labelZh;
        private final String labelEn;

        IconCategory(String labelZh, String labelEn) {
            this.labelZh = labelZh;
            this.labelEn = labelEn;
        }

        public String getLabel() {
            return I18nUtils.isEnglish() ? labelEn : labelZh;
        }

        public String getLabel(boolean english) {
            return english ? labelEn : labelZh;
        }
    }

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
    private final IconCategory category;
    private final String labelZh;
    private final String labelEn;
    private static final Map<String, AppIcons> LOOKUP_MAP = new HashMap<>();
    private static final List<AppIcons> DISTINCT_SVG_ICONS;

    static {
        Map<String, AppIcons> distinctByFile = new LinkedHashMap<>();
        for (AppIcons icon : values()) {
            String lower = icon.fileName.toLowerCase(Locale.ROOT);
            LOOKUP_MAP.put(lower, icon);
            String nameWithoutExt = lower.substring(0, lower.lastIndexOf('.'));
            LOOKUP_MAP.put(nameWithoutExt, icon);
            LOOKUP_MAP.put(icon.name().toLowerCase(Locale.ROOT), icon);
            distinctByFile.putIfAbsent(lower, icon);
        }
        DISTINCT_SVG_ICONS = Collections.unmodifiableList(new ArrayList<>(distinctByFile.values()));
    }

    AppIcons(String fileName, IconCategory category, String labelZh, String labelEn) {
        this.fileName = fileName;
        this.category = category;
        this.labelZh = labelZh;
        this.labelEn = labelEn;
    }

    /**
     * 获取去重后的所有独立 SVG 图标枚举列表（按底层 SVG 文件名去重，共 60 个独立矢量图标）。
     */
    public static List<AppIcons> getDistinctSvgIcons() {
        return DISTINCT_SVG_ICONS;
    }

    /**
     * 获取图标用于配置持久化的规范键名（统一使用小写 SVG 文件名，保证同文件别名如 CLOUD_SYNC/GIT_COMMIT 共享配色）。
     */
    public String getColorKey() {
        return fileName.toLowerCase(Locale.ROOT);
    }

    public IconCategory getCategory() {
        return category;
    }

    public String getDisplayLabel() {
        return I18nUtils.isEnglish() ? labelEn : labelZh;
    }

    public String getDisplayLabel(boolean english) {
        return english ? labelEn : labelZh;
    }

    /**
     * 将外部传入的图标键（枚举名或文件名）规范化为统一的着色键。
     */
    public static String normalizeColorKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return "";
        }
        String clean = rawKey.trim().toLowerCase(Locale.ROOT);
        if (clean.startsWith("icon/")) {
            clean = clean.substring(5);
        }
        AppIcons matched = LOOKUP_MAP.get(clean);
        if (matched != null) {
            return matched.getColorKey();
        }
        return clean.endsWith(".svg") ? clean : clean + ".svg";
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
     * 获取按指定角度顺时针旋转后的矢量图标（支持自定义着色；color 为 null 时保持默认纯白）
     *
     * @param angleDegrees 顺时针旋转角度（如 90 度）
     * @param size         图标尺寸
     * @param color        目标颜色
     * @return 旋转后的 Icon 实例
     */
    public Icon getRotated(double angleDegrees, int size, Color color) {
        return IconUtils.getRotatedIcon(this, angleDegrees, size, color);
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
     * 获取按指定角度顺时针旋转后的矢量图标（支持自定义着色；color 为 null 时保持默认纯白）
     *
     * @param angleDegrees 顺时针旋转角度
     * @param width        宽度
     * @param height       高度
     * @param color        目标颜色
     * @return 旋转后的 Icon 实例
     */
    public Icon getRotated(double angleDegrees, int width, int height, Color color) {
        return IconUtils.getRotatedIcon(this, angleDegrees, width, height, color);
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
