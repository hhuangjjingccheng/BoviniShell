package com.jgl.bovinishell.config;

import java.util.ArrayList;
import java.util.List;

/**
 * 包装整个 sessions.json 顶层数据结构（即包含 folders 数组）。
 */
public class SessionContainer {
    private List<SessionFolder> folders = new ArrayList<>();

    public SessionContainer() {
    }

    public SessionContainer(List<SessionFolder> folders) {
        this.folders = folders != null ? folders : new ArrayList<>();
    }

    public List<SessionFolder> getFolders() {
        if (folders == null) {
            folders = new ArrayList<>();
        }
        return folders;
    }

    public void setFolders(List<SessionFolder> folders) {
        this.folders = folders;
    }
}
