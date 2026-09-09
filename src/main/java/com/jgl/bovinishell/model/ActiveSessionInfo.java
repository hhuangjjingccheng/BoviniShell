package com.jgl.bovinishell.model;

/**
 * 活跃会话快照实体 (ActiveSessionInfo)
 * <p>
 * 用于在应用退出时序列化记录打开的会话信息，并在下次启动时自动恢复。
 */
public class ActiveSessionInfo {
    private String sessionId;
    private String folderName;
    private String sessionName;

    public ActiveSessionInfo() {
    }

    public ActiveSessionInfo(String sessionId, String folderName, String sessionName) {
        this.sessionId = sessionId;
        this.folderName = folderName;
        this.sessionName = sessionName;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getFolderName() {
        return folderName;
    }

    public void setFolderName(String folderName) {
        this.folderName = folderName;
    }

    public String getSessionName() {
        return sessionName;
    }

    public void setSessionName(String sessionName) {
        this.sessionName = sessionName;
    }
}
