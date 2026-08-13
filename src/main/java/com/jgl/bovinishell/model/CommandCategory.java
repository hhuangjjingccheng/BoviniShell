package com.jgl.bovinishell.model;

import java.util.ArrayList;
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
    private List<CommandItem> commands = new ArrayList<>();

    /**
     * 构造一个新的 CommandCategory 实例。*/
    public CommandCategory() {}

    /**
     * 构造一个新的 CommandCategory 实例。*/
    public CommandCategory(String name) {
        this.name = name;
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
    public List<CommandItem> getCommands() {
        return commands;
    }

    /**
     * 设置 Commands 的值。*/
    public void setCommands(List<CommandItem> commands) {
        this.commands = commands != null ? new ArrayList<>(commands) : new ArrayList<>();
    }
}
