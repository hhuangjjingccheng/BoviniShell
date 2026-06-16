package com.jgl.fxshell.config;
import java.io.File;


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
    
    /** 暗色主题标识 */
    public static final String THEME_DARK = "dark";
    
    /** 应用数据存放的根目录：~/.fxshell */
    public static final String APP_DATA_DIR = System.getProperty("user.home") + File.separator + ".fxshell";
    
    // 私有化构造方法，防止被实例化
    /**
     * 构造一个新的 AppConstants 实例。*/
    private AppConstants() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }
}
