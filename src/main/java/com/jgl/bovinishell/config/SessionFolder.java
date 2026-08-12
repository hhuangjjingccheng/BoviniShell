package com.jgl.bovinishell.config;

import java.util.ArrayList;
import java.util.List;

/**
 * 包含文件夹名称及其关联会话列表的实体类。
 */
public class SessionFolder {
    private String name;
    private List<SessionConfig> sessions = new ArrayList<>();

    /**
     * 无参构造函数。
     */
    public SessionFolder() {
    }

    /**
     * 带有文件夹名称和会话列表的构造函数。
     *
     * @param name 文件夹名称
     * @param sessions 关联的会话列表
     */
    public SessionFolder(String name, List<SessionConfig> sessions) {
        this.name = name;
        this.sessions = sessions != null ? sessions : new ArrayList<>();
    }

    /**
     * 获取文件夹名称。
     *
     * @return 文件夹名称字符串
     */
    public String getName() {
        return name;
    }

    /**
     * 设置文件夹名称。
     *
     * @param name 文件夹名称
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 获取关联的会话列表。如果列表为空，则初始化为一个空列表。
     *
     * @return 会话配置列表
     */
    public List<SessionConfig> getSessions() {
        if (sessions == null) {
            sessions = new ArrayList<>();
        }
        return sessions;
    }

    /**
     * 设置关联的会话列表。
     *
     * @param sessions 会话配置列表
     */
    public void setSessions(List<SessionConfig> sessions) {
        this.sessions = sessions;
    }
}
