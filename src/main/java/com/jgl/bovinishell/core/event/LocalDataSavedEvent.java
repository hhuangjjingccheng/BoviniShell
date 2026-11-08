package com.jgl.bovinishell.core.event;

/**
 * 本地可同步业务数据文件落盘完成事件。
 * <p>
 * 当会话、密钥、项目分类、快捷指令或历史记录文件保存成功时广播，
 * 供无服务器云同步服务在启用后台防抖同步时自动触发静默推送。
 */
public class LocalDataSavedEvent {
    private final String fileName;

    /**
     * 构造本地业务数据保存事件。
     *
     * @param fileName 保存完成的数据文件名（如 sessions.json）
     */
    public LocalDataSavedEvent(String fileName) {
        this.fileName = fileName;
    }

    /**
     * 获取已保存的数据文件名。
     *
     * @return 数据文件名
     */
    public String getFileName() {
        return fileName;
    }
}
