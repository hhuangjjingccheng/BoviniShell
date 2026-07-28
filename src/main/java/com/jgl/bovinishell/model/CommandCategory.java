package com.jgl.bovinishell.model;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.util.List;

/**
 * 命令分类实体，用于在命令面板中归类和管理一组快速命令。
 */
public class CommandCategory {
    /**
     * 表示 name 的字段。
     */
    private String name;
    /**
     * 表示 commands 的字段。
     */
    private List<CommandItem> commands;

    /**
     * 构造一个新的 CommandCategory 实例。*/
    public CommandCategory() {
        this.commands = FXCollections.observableArrayList();
    }

    /**
     * 构造一个新的 CommandCategory 实例。*/
    public CommandCategory(String name) {
        this.name = name;
        this.commands = FXCollections.observableArrayList();
    }

    /**
     * 获取 Name 的值。*/
    public String getName() {
        return name;
    }

    /**
     * 设置 Name 的值。*/
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 获取 Commands 的值。*/
    public ObservableList<CommandItem> getCommands() {
        if (commands == null) {
            commands = FXCollections.observableArrayList();
        } else if (!(commands instanceof ObservableList)) {
            commands = FXCollections.observableArrayList(commands);
        }
        return (ObservableList<CommandItem>) commands;
    }

    /**
     * 设置 Commands 的值。*/
    public void setCommands(List<CommandItem> commands) {
        if (commands instanceof ObservableList) {
            this.commands = commands;
        } else {
            this.commands = FXCollections.observableArrayList(commands);
        }
    }
}
