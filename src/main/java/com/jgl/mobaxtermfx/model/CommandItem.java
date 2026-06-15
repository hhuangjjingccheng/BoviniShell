package com.jgl.mobaxtermfx.model;

/**
 * 代表一个可快速执行的自定义 SSH 命令项。
 */
public class CommandItem {
    /** name 属性 */
    private String name;
    /** commandText 属性 */
    private String commandText;
    /** appendCr 属性 */
    private boolean appendCr;

    /**
     * CommandItem 方法
     */
    public CommandItem() {
    }

    /**
     * CommandItem 方法
     */
    public CommandItem(String name, String commandText, boolean appendCr) {
        this.name = name;
        this.commandText = commandText;
        this.appendCr = appendCr;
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
     * getCommandText 方法
     */
    public String getCommandText() {
        return commandText;
    }

    /**
     * setCommandText 方法
     */
    public void setCommandText(String commandText) {
        this.commandText = commandText;
    }

    /**
     * isAppendCr 方法
     */
    public boolean isAppendCr() {
        return appendCr;
    }

    /**
     * setAppendCr 方法
     */
    public void setAppendCr(boolean appendCr) {
        this.appendCr = appendCr;
    }
}
