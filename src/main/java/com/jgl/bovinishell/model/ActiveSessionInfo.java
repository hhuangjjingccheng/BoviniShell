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
    private boolean activeFolder = false;
    private boolean activeTab = false;
    private int sessionIndex = 1;

    public ActiveSessionInfo() {
    }

    public ActiveSessionInfo(String sessionId, String folderName, String sessionName) {
        this.sessionId = sessionId;
        this.folderName = folderName;
        this.sessionName = sessionName;
    }

    public ActiveSessionInfo(String sessionId, String folderName, String sessionName, boolean activeFolder, boolean activeTab, int sessionIndex) {
        this.sessionId = sessionId;
        this.folderName = folderName;
        this.sessionName = sessionName;
        this.activeFolder = activeFolder;
        this.activeTab = activeTab;
        this.sessionIndex = sessionIndex;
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

    public boolean isActiveFolder() {
        return activeFolder;
    }

    public void setActiveFolder(boolean activeFolder) {
        this.activeFolder = activeFolder;
    }

    public boolean isActiveTab() {
        return activeTab;
    }

    public void setActiveTab(boolean activeTab) {
        this.activeTab = activeTab;
    }

    public int getSessionIndex() {
        return sessionIndex;
    }

    public void setSessionIndex(int sessionIndex) {
        this.sessionIndex = sessionIndex;
    }
}
