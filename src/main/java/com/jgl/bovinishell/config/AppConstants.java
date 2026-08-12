package com.jgl.bovinishell.config;
import java.io.File;
import java.nio.file.Paths;


/**
 * 全局应用常量类
 * 集中管理项目中使用的所有硬编码字符串和魔法值，提升代码的可维护性。
 */
public class AppConstants {
    
    /** 默认的中文 (简体) 语言标识 */
    public static final String LANG_ZH_CN = "zh_CN";
    
    /** 默认的英文 (美国) 语言标识 */
    public static final String LANG_EN_US = "en_US";
    
    /** resources 目录下的 properties 文件 */
    public static final String RESOURCE_BUNDLE_NAME = "messages";
    
    /** 默认的文件夹名称，作为应用的根目录分类 */
    public static final String DEFAULT_FOLDER = "default";
    
    /** SSH 协议默认的连接端口 */
    public static final int DEFAULT_SSH_PORT = 22;
    
    /** 浅色主题标识 */
    public static final String THEME_LIGHT = "light";
    
    /** 深色主题标识 */
    public static final String THEME_DARK = "dark";
    
    /** 默认的 SVG 图标常规颜色 */
    public static final String COLOR_ICON_NORMAL = "#7a7a7a";
    
    /** 成功/连接状态（绿色） */
    public static final String COLOR_SUCCESS = "#00FF00";
    
    /** 危险/断开状态（正红色） */
    public static final String COLOR_DANGER = "#FF0000";
    
    /** 错误/警告提示（柔和红） */
    public static final String COLOR_ERROR = "#FF0000";
    
    /** 次要文本/辅助图标（灰色） */
    public static final String COLOR_MUTED = "#999999";
    
    /** 深灰色辅助图标 */
    public static final String COLOR_ICON_DARK = "#555555";
    
    /** 较暗的灰色辅助图标 */
    public static final String COLOR_ICON_DARKER = "#333333";
    
    /** 边框/底色/分隔线 */
    public static final String COLOR_BORDER = "#CCCCCC";
    
    /** 激活状态的主题蓝 */
    public static final String COLOR_ACTIVE = "#0000FF";
    
    /** 默认的 SVG 图标尺寸 */

    /** 终端标签页标识 */
    public static final String TAB_TYPE_TERMINAL = "terminal";
    
    /** 编辑器标签页标识 */
    public static final String TAB_TYPE_EDITOR = "editor";

    /** 应用数据存放的根目录 */
    public static final String APP_DATA_DIR = determineAppDataDir();

    /** SSH 配置相关 */
    public static final String SSH_CONFIG_DIR = Paths.get(System.getProperty("user.home"), ".ssh").toString();
    
    /** 插件存放目录 */
    public static final String PLUGINS_DIR = APP_DATA_DIR + File.separator + "plugins";
    
    /** 设备激活接口地址 */
    public static final String API_ACTIVATION_URL = "http://47.116.42.175:9000/licenses/activate";
    
    /** SSH Client 延迟关闭时间，避免 Windows 平台下的异常 (ms) */
    public static final int SSH_CLIENT_CLOSE_DELAY_MS = 500;
    
    /** SSH 终端分配延迟等待时间 (ms) */
    public static final int SSH_TTY_CONNECT_DELAY_MS = 100;
    
    /**
     * 根据不同的操作系统，决定合适的数据存储目录。
     * Mac 路径: ~/Library/Application Support/BoviniShell
     * Windows/Linux 路径: ~/.bovinishell
     * 
     * @return 应用程序数据存储目录的路径字符串
     */
    private static String determineAppDataDir() {
        String os = System.getProperty("os.name").toLowerCase();
        String userHome = System.getProperty("user.home");
        if (os.contains("mac")) {
            return Paths.get(userHome, "Library", "Application Support", "BoviniShell").toString();
        } else {
            return Paths.get(userHome, ".bovinishell").toString();
        }
    }
    
    /**
     * 构造一个新的 AppConstants 实例。
     * 这是一个工具类，不能被实例化。
     */
    private AppConstants() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }
}
