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
    private final int endTargetLine;
    private final String searchMarker;
    private final String endSearchMarker;
    private final int stepCount;

    public OpenLocalFileEvent(File localFile) {
        this(localFile, null, 0, 0, null, null, 1);
    }

    public OpenLocalFileEvent(File localFile, Runnable onSavedCallback) {
        this(localFile, onSavedCallback, 0, 0, null, null, 1);
    }

    public OpenLocalFileEvent(File localFile, int targetLine, String searchMarker) {
        this(localFile, null, targetLine, targetLine, searchMarker, searchMarker, 1);
    }

    public OpenLocalFileEvent(File localFile, Runnable onSavedCallback, int targetLine, String searchMarker) {
        this(localFile, onSavedCallback, targetLine, targetLine, searchMarker, searchMarker, 1);
    }

    public OpenLocalFileEvent(File localFile,
                              int targetLine,
                              int endTargetLine,
                              String searchMarker,
                              String endSearchMarker,
                              int stepCount) {
        this(localFile, null, targetLine, endTargetLine, searchMarker, endSearchMarker, stepCount);
    }

    public OpenLocalFileEvent(File localFile,
                              Runnable onSavedCallback,
                              int targetLine,
                              int endTargetLine,
                              String searchMarker,
                              String endSearchMarker,
                              int stepCount) {
        this.localFile = localFile;
        this.onSavedCallback = onSavedCallback;
        this.targetLine = targetLine;
        this.endTargetLine = endTargetLine;
        this.searchMarker = searchMarker;
        this.endSearchMarker = endSearchMarker;
        this.stepCount = Math.max(1, stepCount);
    }

    public File getLocalFile() {
        return localFile;
    }

    public Runnable getOnSavedCallback() {
        return onSavedCallback;
    }

    /**
     * 获取 1-based 目标定位起始行号（<= 0 表示未指定）。
     */
    public int getTargetLine() {
        return targetLine;
    }

    /**
     * 获取 1-based 目标定位结束行号（用于多步聚合日志高亮整个执行区间）。
     */
    public int getEndTargetLine() {
        return endTargetLine;
    }

    /**
     * 获取用于在打开/重载文件后精确定位起始行的特征锚点文本（如 traceId=... 或 turnId=...）。
     */
    public String getSearchMarker() {
        return searchMarker;
    }

    /**
     * 获取用于在打开/重载文件后精确定位结束日志块的特征锚点文本。
     */
    public String getEndSearchMarker() {
        return endSearchMarker;
    }

    /**
     * 获取本次定位关联的执行步骤数。
     */
    public int getStepCount() {
        return stepCount;
    }

    public boolean hasNavigationTarget() {
        return targetLine > 0
                || endTargetLine > 0
                || (searchMarker != null && !searchMarker.isBlank())
                || (endSearchMarker != null && !endSearchMarker.isBlank());
    }
}
