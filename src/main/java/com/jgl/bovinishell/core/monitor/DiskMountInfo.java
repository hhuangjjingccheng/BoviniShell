package com.jgl.bovinishell.core.monitor;

/**
 * 远程服务器磁盘挂载点信息实体类。
 */
public class DiskMountInfo {
    private String filesystem;
    private String mountPoint;
    private String totalSize;
    private String usedSize;
    private String availSize;
    private int usePercent;

    public DiskMountInfo() {
        this.filesystem = "";
        this.mountPoint = "";
        this.totalSize = "0";
        this.usedSize = "0";
        this.availSize = "0";
        this.usePercent = 0;
    }

    public DiskMountInfo(String filesystem, String mountPoint, String totalSize, String usedSize, String availSize, int usePercent) {
        this.filesystem = filesystem;
        this.mountPoint = mountPoint;
        this.totalSize = totalSize;
        this.usedSize = usedSize;
        this.availSize = availSize;
        this.usePercent = usePercent;
    }

    public String getFilesystem() {
        return filesystem;
    }

    public void setFilesystem(String filesystem) {
        this.filesystem = filesystem;
    }

    public String getMountPoint() {
        return mountPoint;
    }

    public void setMountPoint(String mountPoint) {
        this.mountPoint = mountPoint;
    }

    public String getTotalSize() {
        return totalSize;
    }

    public void setTotalSize(String totalSize) {
        this.totalSize = totalSize;
    }

    public String getUsedSize() {
        return usedSize;
    }

    public void setUsedSize(String usedSize) {
        this.usedSize = usedSize;
    }

    public String getAvailSize() {
        return availSize;
    }

    public void setAvailSize(String availSize) {
        this.availSize = availSize;
    }

    public int getUsePercent() {
        return usePercent;
    }

    public void setUsePercent(int usePercent) {
        this.usePercent = usePercent;
    }
}
