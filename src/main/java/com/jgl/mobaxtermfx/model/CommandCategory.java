package com.jgl.mobaxtermfx.model;
import java.util.List;


import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/**
 * 命令分类实体，用于在命令面板中归类和管理一组快速命令。
 */
public class CommandCategory {
    /** name 属性 */
    private String name;
    /** commands 属性 */
    private ObservableList<CommandItem> commands;

    /**
     * CommandCategory 方法
     */
    public CommandCategory() {
        this.commands = FXCollections.observableArrayList();
    }

    /**
     * CommandCategory 方法
     */
    public CommandCategory(String name) {
        this.name = name;
        this.commands = FXCollections.observableArrayList();
    }

    /**
     * getName 方法
     */
    public String getName() {
        return name;
    }

    /**
     * setName 方法
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * getCommands 方法
     */
    public ObservableList<CommandItem> getCommands() {
        return commands;
    }

    /**
     * setCommands 方法
     */
    public void setCommands(List<CommandItem> commands) {
        if (commands instanceof ObservableList) {
            this.commands = (ObservableList<CommandItem>) commands;
        } else {
            this.commands = FXCollections.observableArrayList(commands);
        }
    }
}
