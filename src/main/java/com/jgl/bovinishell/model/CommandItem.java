package com.jgl.bovinishell.model;

/**
 * 代表一个可快速执行的自定义 SSH 命令项。
 */
public class CommandItem {
    /**
     * 命令项的名称。
     */
    private String name;
    /**
     * 命令的具体内容。
     */
    private String commandText;
    /**
     * 是否在末尾追加回车符。
     */
    private boolean appendCr;

    /**
     * 构造一个新的 CommandItem 实例。
     */
    public CommandItem() {
    }

    /**
     * 构造一个新的 CommandItem 实例。
     *
     * @param name        命令项的名称
     * @param commandText 命令的具体内容
     * @param appendCr    是否在末尾追加回车符
     */
    public CommandItem(String name, String commandText, boolean appendCr) {
        this.name = name;
        this.commandText = commandText;
        this.appendCr = appendCr;
    }

    /**
     * 获取命令项名称。
     *
     * @return 命令项的名称
     */
    public String getName() {
        return name;
    }

    /**
     * 设置命令项名称。
     *
     * @param name 命令项的名称
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 获取命令的具体内容。
     *
     * @return 命令的具体内容
     */
    public String getCommandText() {
        return commandText;
    }

    /**
     * 设置命令的具体内容。
     *
     * @param commandText 命令的具体内容
     */
    public void setCommandText(String commandText) {
        this.commandText = commandText;
    }

    /**
     * 获取是否在末尾追加回车符。
     *
     * @return 如果追加回车符则返回 true，否则返回 false
     */
    public boolean isAppendCr() {
        return appendCr;
    }

    /**
     * 设置是否在末尾追加回车符。
     *
     * @param appendCr 是否在末尾追加回车符
     */
    public void setAppendCr(boolean appendCr) {
        this.appendCr = appendCr;
    }
}
