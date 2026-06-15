package com.jgl.mobaxtermfx.model;
import java.util.List;


import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/**
 * 命令分类实体，用于在命令面板中归类和管理一组快速命令。
 */
public class CommandCategory {
    private String name;
    private ObservableList<CommandItem> commands;

    public CommandCategory() {
        this.commands = FXCollections.observableArrayList();
    }

    public CommandCategory(String name) {
        this.name = name;
        this.commands = FXCollections.observableArrayList();
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public ObservableList<CommandItem> getCommands() {
        return commands;
    }

    public void setCommands(List<CommandItem> commands) {
        if (commands instanceof ObservableList) {
            this.commands = (ObservableList<CommandItem>) commands;
        } else {
            this.commands = FXCollections.observableArrayList(commands);
        }
    }
}
