package com.jgl.mobaxtermfx.model;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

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

    public void setCommands(ObservableList<CommandItem> commands) {
        this.commands = commands;
    }
}
