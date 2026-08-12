package com.jgl.bovinishell.model;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;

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
    private String iconPath; // SVG 路径
    private String downloadUrl; // 插件下载链接
    private boolean installed;
    private BooleanProperty enabledProperty = new SimpleBooleanProperty();
    private boolean isMock;
    private boolean uninstallPending;
    private boolean requiresRestart;
    private boolean disablePending;
    
    // 方案A标识：是否支持热插拔 (如果为false，则在停用/卸载时需要强制重启)
    private boolean hotPlugSupport = true;
    
    // 方案B标识：是否与 SSH 终端 Tab 生命周期绑定 (如果为true，则关闭SSH Tab时会通知插件清理资源)
    private boolean sessionBound = false;
    public PluginItem(String id, String name, String version, String vendor, String description, String iconPath, boolean installed, boolean enabled, boolean isMock) {
        this.id = id;
        this.name = name;
        this.version = version;
        this.vendor = vendor;
        this.description = description;
        this.iconPath = iconPath;
        this.downloadUrl = "";
        this.installed = installed;
        this.enabledProperty.set(enabled);
        this.isMock = isMock;
        this.uninstallPending = false;
    }

    // Getter 和 Setter
    public String getDownloadUrl() { return downloadUrl; }
    public void setDownloadUrl(String downloadUrl) { this.downloadUrl = downloadUrl; }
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
    
    public boolean isEnabled() { return enabledProperty.get(); }
    public void setEnabled(boolean enabled) { this.enabledProperty.set(enabled); }
    public BooleanProperty enabledProperty() { return enabledProperty; }
    
    public boolean isMock() { return isMock; }
    public void setMock(boolean mock) { isMock = mock; }
    
    public boolean isUninstallPending() { return uninstallPending; }
    public void setUninstallPending(boolean pending) { this.uninstallPending = pending; }
    
    public boolean isRequiresRestart() { return requiresRestart; }
    public void setRequiresRestart(boolean requiresRestart) { this.requiresRestart = requiresRestart; }
    
    public boolean isDisablePending() { return disablePending; }
    public void setDisablePending(boolean pending) { this.disablePending = pending; }
    
    public boolean isHotPlugSupport() { return hotPlugSupport; }
    public void setHotPlugSupport(boolean hotPlugSupport) { this.hotPlugSupport = hotPlugSupport; }
    
    public boolean isSessionBound() { return sessionBound; }
    public void setSessionBound(boolean sessionBound) { this.sessionBound = sessionBound; }
}
