package com.jgl.bovinishell.config;

import java.util.ArrayList;
import java.util.List;

/**
 * 包含文件夹名称及其关联会话列表的实体类。
 */
public class SessionFolder {
    private String name;
    private List<SessionConfig> sessions = new ArrayList<>();

    public SessionFolder() {
    }

    public SessionFolder(String name, List<SessionConfig> sessions) {
        this.name = name;
        this.sessions = sessions != null ? sessions : new ArrayList<>();
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public List<SessionConfig> getSessions() {
        if (sessions == null) {
            sessions = new ArrayList<>();
        }
        return sessions;
    }

    public void setSessions(List<SessionConfig> sessions) {
        this.sessions = sessions;
    }
}
