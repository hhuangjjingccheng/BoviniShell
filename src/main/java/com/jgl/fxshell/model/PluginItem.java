package com.jgl.fxshell.model;

/**
 * 插件数据模型。
 * 统一封装了本地已安装插件与云端市场插件的通用属性，供设置面板中的列表与详情页渲染使用。
 */
public class PluginItem {
    private String id;
    private String name;
    private String version;
    private String vendor;
    private String description;
    private String iconPath; // SVG path
    private boolean installed;
    private boolean enabled;
    private boolean isMock;

    public PluginItem(String id, String name, String version, String vendor, String description, String iconPath, boolean installed, boolean enabled, boolean isMock) {
        this.id = id;
        this.name = name;
        this.version = version;
        this.vendor = vendor;
        this.description = description;
        this.iconPath = iconPath;
        this.installed = installed;
        this.enabled = enabled;
        this.isMock = isMock;
    }

    // Getters and Setters
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    
    public String getVersion() { return version; }
    public void setVersion(String version) { this.version = version; }
    
    public String getVendor() { return vendor; }
    public void setVendor(String vendor) { this.vendor = vendor; }
    
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    
    public String getIconPath() { return iconPath; }
    public void setIconPath(String iconPath) { this.iconPath = iconPath; }
    
    public boolean isInstalled() { return installed; }
    public void setInstalled(boolean installed) { this.installed = installed; }
    
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    
    public boolean isMock() { return isMock; }
    public void setMock(boolean mock) { isMock = mock; }
}
