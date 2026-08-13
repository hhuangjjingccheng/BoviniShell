package com.jgl.bovinishell.model;

import com.jgl.bovinishell.config.AppConstants;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 终端模块的核心状态模型（Swing版本）。
 */
public class TerminalModel {
    /** 记录同一会话开启的数量（用于生成标签名称，如 1 myserver, 2 myserver） */
    private final Map<String, Integer> sessionCounts = new HashMap<>();
    
    /** 按照文件夹名称分组存储的所有终端 Tab，实现多项目之间的会话隔离 */
    private final Map<String, List<TerminalTab>> folderTabsMap = new HashMap<>();
    
    /** 当前激活的文件夹 */
    private String currentFolder = AppConstants.DEFAULT_FOLDER;
    
    /** 显式追踪已经打开的项目（文件夹） */
    private final List<String> openedFolders = new ArrayList<>();

    public TerminalModel() {
        openedFolders.add(AppConstants.DEFAULT_FOLDER);
    }

    private boolean switchingFolder = false;

    public List<String> getOpenedFolders() {
        return openedFolders;
    }

    public void openFolder(String folderName) {
        if (!openedFolders.contains(folderName)) {
            openedFolders.add(folderName);
        }
    }

    public void closeFolder(String folderName) {
        openedFolders.remove(folderName);
    }

    public boolean isSwitchingFolder() {
        return switchingFolder;
    }

    public void setSwitchingFolder(boolean switchingFolder) {
        this.switchingFolder = switchingFolder;
    }

    public Map<String, Integer> getSessionCounts() {
        return sessionCounts;
    }

    public Map<String, List<TerminalTab>> getFolderTabsMap() {
        return folderTabsMap;
    }

    public String getCurrentFolder() {
        return currentFolder;
    }

    public void setCurrentFolder(String folder) {
        this.currentFolder = folder;
    }
    
    public void addTabToFolder(String folderName, TerminalTab tab) {
        folderTabsMap.computeIfAbsent(folderName, k -> new ArrayList<>()).add(tab);
    }
    
    public void removeTabFromFolder(String folderName, TerminalTab tab) {
        List<TerminalTab> tabs = folderTabsMap.get(folderName);
        if (tabs != null) {
            tabs.remove(tab);
            if (tabs.isEmpty()) {
                folderTabsMap.remove(folderName);
            }
        }
    }
    
    public TerminalTab getTab(String tabId) {
        for (List<TerminalTab> tabs : folderTabsMap.values()) {
            for (TerminalTab tab : tabs) {
                if (tab.getId().equals(tabId)) {
                    return tab;
                }
            }
        }
        return null;
    }
    
    public TerminalTab getTabByPanel(com.jgl.bovinishell.ui.SwingTerminalPanel panel) {
        for (List<TerminalTab> tabs : folderTabsMap.values()) {
            for (TerminalTab tab : tabs) {
                if (tab.getTerminalPanel() == panel) {
                    return tab;
                }
            }
        }
        return null;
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
