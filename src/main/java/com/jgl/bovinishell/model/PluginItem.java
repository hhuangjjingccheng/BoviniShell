package com.jgl.bovinishell.model;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;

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
    private boolean installed;
    private boolean enabled;
    private boolean isMock;
    private boolean uninstallPending;
    private transient final PropertyChangeSupport pcs = new PropertyChangeSupport(this);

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
        this.uninstallPending = false;
    }

    // Getter 和 Setter
    public String getId() { return id; }
    public void setId(String id) { 
        String old = this.id;
        this.id = id;
        pcs.firePropertyChange("id", old, id);
    }
    
    public String getName() { return name; }
    public void setName(String name) { 
        String old = this.name;
        this.name = name;
        pcs.firePropertyChange("name", old, name);
    }
    
    public String getVersion() { return version; }
    public void setVersion(String version) { 
        String old = this.version;
        this.version = version;
        pcs.firePropertyChange("version", old, version);
    }
    
    public String getVendor() { return vendor; }
    public void setVendor(String vendor) { 
        String old = this.vendor;
        this.vendor = vendor;
        pcs.firePropertyChange("vendor", old, vendor);
    }
    
    public String getDescription() { return description; }
    public void setDescription(String description) { 
        String old = this.description;
        this.description = description;
        pcs.firePropertyChange("description", old, description);
    }
    
    public String getIconPath() { return iconPath; }
    public void setIconPath(String iconPath) { 
        String old = this.iconPath;
        this.iconPath = iconPath;
        pcs.firePropertyChange("iconPath", old, iconPath);
    }
    
    public boolean isInstalled() { return installed; }
    public void setInstalled(boolean installed) { 
        boolean old = this.installed;
        this.installed = installed;
        pcs.firePropertyChange("installed", old, installed);
    }
    
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { 
        boolean old = this.enabled;
        this.enabled = enabled;
        pcs.firePropertyChange("enabled", old, enabled);
    }
    
    public boolean isMock() { return isMock; }
    public void setMock(boolean mock) { 
        boolean old = this.isMock;
        this.isMock = mock;
        pcs.firePropertyChange("isMock", old, mock);
    }
    
    public boolean isUninstallPending() { return uninstallPending; }
    public void setUninstallPending(boolean pending) { 
        boolean old = this.uninstallPending;
        this.uninstallPending = pending;
        pcs.firePropertyChange("uninstallPending", old, pending);
    }
    
    public void addPropertyChangeListener(PropertyChangeListener listener) {
        pcs.addPropertyChangeListener(listener);
    }
    
    public void removePropertyChangeListener(PropertyChangeListener listener) {
        pcs.removePropertyChangeListener(listener);
    }
}
