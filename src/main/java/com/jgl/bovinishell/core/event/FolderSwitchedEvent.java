package com.jgl.bovinishell.core.event;

public class FolderSwitchedEvent {
    private final String folderName;

    public FolderSwitchedEvent(String folderName) {
        this.folderName = folderName;
    }

    public String getFolderName() {
        return folderName;
    }
}
