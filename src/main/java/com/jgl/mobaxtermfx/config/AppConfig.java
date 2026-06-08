package com.jgl.mobaxtermfx.config;

public class AppConfig {
    // 语言设置，默认为 "zh_CN"
    private String language = "zh_CN";

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    private java.util.List<String> folders = new java.util.ArrayList<>();
    public java.util.List<String> getFolders() {
        if (folders.isEmpty()) {
            folders.add("default");
        }
        return folders;
    }
    public void setFolders(java.util.List<String> folders) {
        this.folders = folders;
    }
}
