package com.jgl.mobaxtermfx.model;

/**
 * 代表一个可快速执行的自定义 SSH 命令项。
 */
public class CommandItem {
    private String name;
    private String commandText;
    private boolean appendCr;

    public CommandItem() {
    }

    public CommandItem(String name, String commandText, boolean appendCr) {
        this.name = name;
        this.commandText = commandText;
        this.appendCr = appendCr;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCommandText() {
        return commandText;
    }

    public void setCommandText(String commandText) {
        this.commandText = commandText;
    }

    public boolean isAppendCr() {
        return appendCr;
    }

    public void setAppendCr(boolean appendCr) {
        this.appendCr = appendCr;
    }
}
