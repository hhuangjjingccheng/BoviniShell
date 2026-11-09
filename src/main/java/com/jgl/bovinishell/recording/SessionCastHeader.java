package com.jgl.bovinishell.recording;

import java.util.Collections;
import java.util.Map;

/**
 * Asciinema v2 标准录像文件头部元数据模型。
 */
public class SessionCastHeader {
    private int version = 2;
    private int width = 120;
    private int height = 40;
    private long timestamp = System.currentTimeMillis() / 1000L;
    private String title = "";
    private Map<String, String> env = Collections.emptyMap();

    public SessionCastHeader() {
    }

    public SessionCastHeader(int width, int height, String title, Map<String, String> env) {
        this.version = 2;
        this.width = Math.max(10, width);
        this.height = Math.max(5, height);
        this.timestamp = System.currentTimeMillis() / 1000L;
        this.title = title != null ? title : "";
        this.env = env != null ? env : Collections.emptyMap();
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public int getWidth() {
        return width;
    }

    public void setWidth(int width) {
        this.width = Math.max(10, width);
    }

    public int getHeight() {
        return height;
    }

    public void setHeight(int height) {
        this.height = Math.max(5, height);
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title != null ? title : "";
    }

    public Map<String, String> getEnv() {
        return env;
    }

    public void setEnv(Map<String, String> env) {
        this.env = env != null ? env : Collections.emptyMap();
    }
}
