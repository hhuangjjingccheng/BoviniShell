package com.jgl.bovinishell.core.event;

import java.io.File;

/**
 * 在主窗口中央 Terminal 编辑工作区打开本地文件（如 Git 工作区 JSON 配置文件、按天 MCP 日志文件）的事件。
 * 支持携带可选的目标行号与检索锚点，实现打开后自动滚动并高亮定位至指定日志位置。
 */
public class OpenLocalFileEvent {
    private final File localFile;
    private final Runnable onSavedCallback;
    private final int targetLine;
    private final String searchMarker;

    public OpenLocalFileEvent(File localFile) {
        this(localFile, null, 0, null);
    }

    public OpenLocalFileEvent(File localFile, Runnable onSavedCallback) {
        this(localFile, onSavedCallback, 0, null);
    }

    public OpenLocalFileEvent(File localFile, int targetLine, String searchMarker) {
        this(localFile, null, targetLine, searchMarker);
    }

    public OpenLocalFileEvent(File localFile, Runnable onSavedCallback, int targetLine, String searchMarker) {
        this.localFile = localFile;
        this.onSavedCallback = onSavedCallback;
        this.targetLine = targetLine;
        this.searchMarker = searchMarker;
    }

    public File getLocalFile() {
        return localFile;
    }

    public Runnable getOnSavedCallback() {
        return onSavedCallback;
    }

    /**
     * 获取 1-based 目标定位行号（<= 0 表示未指定）。
     */
    public int getTargetLine() {
        return targetLine;
    }

    /**
     * 获取用于在打开/重载文件后精确定位与高亮的特征锚点文本（如 traceId=...）。
     */
    public String getSearchMarker() {
        return searchMarker;
    }

    public boolean hasNavigationTarget() {
        return targetLine > 0 || (searchMarker != null && !searchMarker.isBlank());
    }
}
