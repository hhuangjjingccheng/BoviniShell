package com.jgl.bovinishell.core.event;

import java.io.File;

/**
 * 在主窗口中央 Terminal 编辑工作区打开本地文件（如 Git 工作区内的 JSON 配置文件）的事件。
 */
public class OpenLocalFileEvent {
    private final File localFile;
    private final Runnable onSavedCallback;

    public OpenLocalFileEvent(File localFile) {
        this(localFile, null);
    }

    public OpenLocalFileEvent(File localFile, Runnable onSavedCallback) {
        this.localFile = localFile;
        this.onSavedCallback = onSavedCallback;
    }

    public File getLocalFile() {
        return localFile;
    }

    public Runnable getOnSavedCallback() {
        return onSavedCallback;
    }
}
