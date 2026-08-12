package com.jgl.bovinishell.core.event;

/**
 * 文件夹切换事件。
 * 当用户在资源管理器中切换不同的文件夹时发布。
 */
public class FolderSwitchedEvent {
    private final String folderName;

    /**
     * 构造文件夹切换事件。
     *
     * @param folderName 切换到的文件夹名称
     */
    public FolderSwitchedEvent(String folderName) {
        this.folderName = folderName;
    }

    /**
     * 获取切换到的文件夹名称。
     *
     * @return 文件夹名称
     */
    public String getFolderName() {
        return folderName;
    }
}
