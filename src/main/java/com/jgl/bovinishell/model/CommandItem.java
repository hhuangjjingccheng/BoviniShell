package com.jgl.bovinishell.model;

import java.util.Objects;

/**
 * 代表一个可快速执行的自定义 SSH 命令项。
 */

public class CommandItem {
    /**
     * 表示 name 的字段。
     */
    private String name;
    /**
     * 表示 commandText 的字段。
     */
    private String commandText;
    /**
     * 表示 appendCr 的字段。
     */
    private boolean appendCr;

    /**
     * 构造一个新的 CommandItem 实例。
     */
    public CommandItem() {
    }

    /**
     * 构造一个新的 CommandItem 实例。
     */
    public CommandItem(String name, String commandText, boolean appendCr) {
        this.name = name;
        this.commandText = commandText;
        this.appendCr = appendCr;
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
     * 获取 CommandText 的值。
     */
    public String getCommandText() {
        return commandText;
    }

    /**
     * 设置 CommandText 的值。
     */
    public void setCommandText(String commandText) {
        this.commandText = commandText;
    }

    /**
     * 执行 isAppendCr 相关的操作逻辑。
     */
    public boolean isAppendCr() {
        return appendCr;
    }

    /**
     * 设置 AppendCr 的值。
     */
    public void setAppendCr(boolean appendCr) {
        this.appendCr = appendCr;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        CommandItem that = (CommandItem) o;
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
