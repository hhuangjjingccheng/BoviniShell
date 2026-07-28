package com.jgl.bovinishell.model;

import com.jgl.bovinishell.config.AppConstants;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.scene.control.Tab;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 终端模块的核心状态模型。
 */
public class TerminalModel {
    /** 记录同一会话开启的数量（用于生成标签名称，如 1 myserver, 2 myserver） */
    private final Map<String, Integer> sessionCounts = new HashMap<>();
    
    /** 按照文件夹名称分组存储的所有终端 Tab，实现多项目之间的会话隔离 */
    private final Map<String, List<Tab>> folderTabsMap = new HashMap<>();
    
    /** 当前激活的文件夹 */
    private final StringProperty currentFolder = new SimpleStringProperty(AppConstants.DEFAULT_FOLDER);

    private boolean switchingFolder = false;

    public boolean isSwitchingFolder() {
        return switchingFolder;
    }

    public void setSwitchingFolder(boolean switchingFolder) {
        this.switchingFolder = switchingFolder;
    }

    public Map<String, Integer> getSessionCounts() {
        return sessionCounts;
    }

    public Map<String, List<Tab>> getFolderTabsMap() {
        return folderTabsMap;
    }

    public StringProperty currentFolderProperty() {
        return currentFolder;
    }

    public String getCurrentFolder() {
        return currentFolder.get();
    }

    public void setCurrentFolder(String folder) {
        this.currentFolder.set(folder);
    }
    
    public void addTabToFolder(String folderName, Tab tab) {
        folderTabsMap.computeIfAbsent(folderName, k -> new ArrayList<>()).add(tab);
    }
    
    public void removeTabFromFolder(String folderName, Tab tab) {
        List<Tab> tabs = folderTabsMap.get(folderName);
        if (tabs != null) {
            tabs.remove(tab);
            if (tabs.isEmpty()) {
                folderTabsMap.remove(folderName);
            }
        }
    }
    
    public int incrementAndGetSessionCount(String configName) {
        int count = sessionCounts.getOrDefault(configName, 0) + 1;
        sessionCounts.put(configName, count);
        return count;
    }
    
    public void decrementSessionCount(String configName) {
        if (sessionCounts.containsKey(configName)) {
            int newCount = sessionCounts.get(configName) - 1;
            if (newCount <= 0) {
                sessionCounts.remove(configName);
            } else {
                sessionCounts.put(configName, newCount);
            }
        }
    }
    
    public void clearAll() {
        folderTabsMap.clear();
        sessionCounts.clear();
    }
}
