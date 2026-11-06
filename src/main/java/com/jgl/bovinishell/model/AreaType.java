package com.jgl.bovinishell.model;

/**
 * 软件界面支持自定义背景壁纸的区域类型枚举。
 */
public enum AreaType {
    /**
     * 终端工作区（包含终端标签栏、终端视口、滚动条及快捷命令行区域）
     */
    TERMINAL("terminal"),

    /**
     * 左侧资源管理器区域（会话树形结构面板）
     */
    EXPLORER("explorer"),

    /**
     * 右侧系统信息与通知区域（系统信息面板与通知中心共用）
     */
    SYSTEM_INFO("system_info"),

    /**
     * 底部 SFTP 与命令编辑器区域（SFTP 双栏文件浏览器与命令编辑器共用）
     */
    SFTP("sftp"),

    /**
     * 独立对话框区域（涵盖模态对话框 JDialog、确认提示框 JOptionPane 及文件选择器 JFileChooser）
     */
    DIALOG("dialog"),

    /**
     * 右键与下拉操作菜单区域（涵盖全局 JPopupMenu 右键上下文菜单、顶栏主菜单、上传菜单及下拉选择浮窗）
     */
    POPUP_MENU("popup_menu"),

    /**
     * 传输记录悬浮卡片区域（涵盖 TransferProgressPopup 上传/下载进度悬浮窗 JWindow）
     */
    FLOATING_POPOVER("floating_popover");

    private final String code;

    AreaType(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
