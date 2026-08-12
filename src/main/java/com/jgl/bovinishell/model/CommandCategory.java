package com.jgl.bovinishell.model;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.util.List;

/**
 * 命令分类实体，用于在命令面板中归类和管理一组快速命令。
 */
public class CommandCategory {
    /**
     * 命令分类的名称。
     */
    private String name;
    /**
     * 该分类下的命令项列表。
     */
    private List<CommandItem> commands;

    /**
     * 构造一个新的 CommandCategory 实例。
     */
    public CommandCategory() {
        this.commands = FXCollections.observableArrayList();
    }

    /**
     * 构造一个新的 CommandCategory 实例。
     *
     * @param name 命令分类的名称
     */
    public CommandCategory(String name) {
        this.name = name;
        this.commands = FXCollections.observableArrayList();
    }

    /**
     * 获取命令分类的名称。
     *
     * @return 命令分类的名称
     */
    public String getName() {
        return name;
    }

    /**
     * 设置命令分类的名称。
     *
     * @param name 命令分类的名称
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 获取该分类下的命令项列表。
     *
     * @return 包含命令项的可观察列表
     */
    public ObservableList<CommandItem> getCommands() {
        if (commands == null) {
            commands = FXCollections.observableArrayList();
        } else if (!(commands instanceof ObservableList)) {
            commands = FXCollections.observableArrayList(commands);
        }
        return (ObservableList<CommandItem>) commands;
    }

    /**
     * 设置该分类下的命令项列表。
     *
     * @param commands 命令项列表
     */
    public void setCommands(List<CommandItem> commands) {
        if (commands instanceof ObservableList) {
            this.commands = commands;
        } else {
            this.commands = FXCollections.observableArrayList(commands);
        }
    }
}
