package com.jgl.bovinishell.config;

import java.util.ArrayList;
import java.util.List;

/**
 * 包装整个 sessions.json 顶层数据结构（即包含 folders 数组）。
 */
public class SessionContainer {
    private List<SessionFolder> folders = new ArrayList<>();

    /**
     * 默认构造函数。
     */
    public SessionContainer() {
    }

    /**
     * 带有文件夹列表的构造函数。
     *
     * @param folders 文件夹列表
     */
    public SessionContainer(List<SessionFolder> folders) {
        this.folders = folders != null ? folders : new ArrayList<>();
    }

    /**
     * 获取文件夹列表。
     *
     * @return 文件夹列表
     */
    public List<SessionFolder> getFolders() {
        if (folders == null) {
            folders = new ArrayList<>();
        }
        return folders;
    }

    /**
     * 设置文件夹列表。
     *
     * @param folders 文件夹列表
     */
    public void setFolders(List<SessionFolder> folders) {
        this.folders = folders;
    }
}
