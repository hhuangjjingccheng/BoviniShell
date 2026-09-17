package com.jgl.bovinishell.model;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.jgl.bovinishell.ui.SwingTerminalPanel;

/**
 * 终端模块的核心状态模型（Swing版本）。
 */

public class TerminalModel {
    /**
     * 记录同一会话开启的数量（用于生成标签名称，如 1 myserver, 2 myserver）
     */
    private final Map<String, Integer> sessionCounts = new HashMap<>();
    /**
     * 按照文件夹名称分组存储的所有终端 Tab，实现多项目之间的会话隔离
     */
    private final Map<String, List<TerminalTab>> folderTabsMap = new HashMap<>();
    /**
     * 显式追踪已经打开的项目（文件夹）
     */
    private final List<String> openedFolders = new ArrayList<>();
    /**
     * 记录各项目（文件夹）是否处于多终端平铺排版模式
     */
    private final Set<String> tiledFolders = new HashSet<>();
    /**
     * 当前激活的文件夹
     */
    private String currentFolder = AppConstants.DEFAULT_FOLDER;
    private boolean switchingFolder = false;

    public TerminalModel() {
        openedFolders.add(AppConstants.DEFAULT_FOLDER);
    }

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
        tiledFolders.remove(folderName);
    }

    public boolean isFolderTiled(String folderName) {
        if (folderName == null) {
            return false;
        }
        List<TerminalTab> tabs = folderTabsMap.get(folderName);
        if (tabs == null || tabs.size() < 2) {
            return false;
        }
        return tiledFolders.contains(folderName);
    }

    public void setFolderTiled(String folderName, boolean tiled) {
        if (folderName == null) {
            return;
        }
        if (tiled) {
            List<TerminalTab> tabs = folderTabsMap.get(folderName);
            if (tabs != null && tabs.size() >= 2) {
                tiledFolders.add(folderName);
            }
        } else {
            tiledFolders.remove(folderName);
        }
    }

    public boolean isCurrentFolderTiled() {
        return isFolderTiled(currentFolder);
    }

    public void renameFolder(String oldName, String newName) {
        if (oldName == null || newName == null || oldName.equals(newName)) {
            return;
        }
        int idx = openedFolders.indexOf(oldName);
        if (idx >= 0) {
            openedFolders.set(idx, newName);
        }
        if (folderTabsMap.containsKey(oldName)) {
            folderTabsMap.put(newName, folderTabsMap.remove(oldName));
        }
        if (tiledFolders.remove(oldName)) {
            tiledFolders.add(newName);
        }
        if (oldName.equals(currentFolder)) {
            currentFolder = newName;
        }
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

    public void insertTabToFolder(String folderName, TerminalTab tab, int targetIndex) {
        List<TerminalTab> tabs = folderTabsMap.computeIfAbsent(folderName, k -> new ArrayList<>());
        if (targetIndex >= 0 && targetIndex <= tabs.size()) {
            tabs.add(targetIndex, tab);
        } else {
            tabs.add(tab);
        }
    }

    public TerminalTab findFileTab(String folderName, String remotePath, SessionConfig config) {
        List<TerminalTab> tabs = folderTabsMap.get(folderName);
        if (tabs == null || remotePath == null) return null;
        for (TerminalTab tab : tabs) {
            if (tab.isFileTab() && remotePath.equals(tab.getRemoteFilePath())) {
                if (config == null || tab.getConfig() == null ||
                        (config.getHost() != null && config.getHost().equals(tab.getConfig().getHost()))) {
                    return tab;
                }
            }
        }
        return null;
    }

    public void removeTabFromFolder(String folderName, TerminalTab tab) {
        List<TerminalTab> tabs = folderTabsMap.get(folderName);
        if (tabs != null) {
            tabs.remove(tab);
            if (tabs.size() < 2) {
                tiledFolders.remove(folderName);
            }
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

    public TerminalTab getTabByPanel(SwingTerminalPanel panel) {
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
        tiledFolders.clear();
    }
}
