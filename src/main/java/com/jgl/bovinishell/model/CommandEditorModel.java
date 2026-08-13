package com.jgl.bovinishell.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 命令编辑器模型，用于管理命令分类、当前选中的分类/命令、发送目标等状态。
 */
public class CommandEditorModel {
    private final List<CommandCategory> categories = new ArrayList<>();
    private CommandCategory currentCategory;
    private CommandItem currentCommand;
    private boolean manualMode = false;
    private String currentSendTarget = "";
    private boolean clearAfterSend = true;
    private boolean addCR = true;
    private String searchQuery = "";

    public List<CommandCategory> getCategories() {
        return categories;
    }

    public void setCategories(List<CommandCategory> newCategories) {
        categories.clear();
        if (newCategories != null) {
            categories.addAll(newCategories);
        }
    }

    public CommandCategory getCurrentCategory() {
        return currentCategory;
    }

    public void setCurrentCategory(CommandCategory category) {
        this.currentCategory = category;
    }

    public CommandItem getCurrentCommand() {
        return currentCommand;
    }

    public void setCurrentCommand(CommandItem command) {
        this.currentCommand = command;
    }

    public boolean isManualMode() {
        return manualMode;
    }

    public void setManualMode(boolean manualMode) {
        this.manualMode = manualMode;
    }

    public String getCurrentSendTarget() {
        return currentSendTarget;
    }

    public void setCurrentSendTarget(String sendTarget) {
        this.currentSendTarget = sendTarget;
    }

    public boolean isClearAfterSend() {
        return clearAfterSend;
    }

    public void setClearAfterSend(boolean clear) {
        this.clearAfterSend = clear;
    }

    public boolean isAddCR() {
        return addCR;
    }

    public void setAddCR(boolean addCR) {
        this.addCR = addCR;
    }

    public String getSearchQuery() {
        return searchQuery;
    }

    public void setSearchQuery(String searchQuery) {
        this.searchQuery = searchQuery;
    }
}
