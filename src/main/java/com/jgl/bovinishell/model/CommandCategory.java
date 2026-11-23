package com.jgl.bovinishell.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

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
    private List<CommandItem> commands = new ArrayList<>();

    /**
     * 构造一个新的 CommandCategory 实例。
     */
    public CommandCategory() {
    }

    /**
     * 构造一个新的 CommandCategory 实例。
     */
    public CommandCategory(String name) {
        this.name = name;
    }

    /**
     * 构造一个新的 CommandCategory 实例。
     */
    public CommandCategory(String name, List<CommandItem> commands) {
        this.name = name;
        this.commands = commands != null ? new ArrayList<>(commands) : new ArrayList<>();
    }

    /**
     * 获取 Name 的值。
     */
    public String getName() {
        return name;
    }

    /**
     * 设置 Name 的值。
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 获取 Commands 的值。
     */
    public List<CommandItem> getCommands() {
        if (commands == null) {
            commands = new ArrayList<>();
        }
        return commands;
    }

    /**
     * 设置 Commands 的值。
     */
    public void setCommands(List<CommandItem> commands) {
        this.commands = commands != null ? new ArrayList<>(commands) : new ArrayList<>();
    }

    /**
     * 添加或更新命令项。
     */
    public void addOrUpdateCommand(CommandItem item) {
        if (item == null || item.getName() == null) return;
        if (commands == null) commands = new ArrayList<>();
        for (int i = 0; i < commands.size(); i++) {
            if (item.getName().equalsIgnoreCase(commands.get(i).getName())) {
                commands.set(i, item);
                return;
            }
        }
        commands.add(item);
    }

    /**
     * 移除指定名称的命令项。
     */
    public boolean removeCommand(String commandName) {
        if (commands == null || commandName == null) return false;
        return commands.removeIf(c -> commandName.equalsIgnoreCase(c.getName()));
    }

    /**
     * 根据名称查找命令项。
     */
    public CommandItem findCommand(String commandName) {
        if (commands == null || commandName == null) return null;
        for (CommandItem c : commands) {
            if (commandName.equalsIgnoreCase(c.getName())) {
                return c;
            }
        }
        return null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        CommandCategory that = (CommandCategory) o;
        return Objects.equals(name, that.name);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name);
    }

    @Override
    public String toString() {
        return name != null ? name : "";
    }
}
