package com.jgl.bovinishell.core.monitor;

/**
 * POJO class holding parsed system metrics from target SSH host.
 */
public class SystemMetrics {
    private String systemInfo; // e.g. "Linux web01 ..."
    private String uptime;     // e.g. "up 2 days, 3 hours"
    private String load;       // e.g. "0.05 0.10 0.15"
    private int cpuUsage;      // 0-100
    private int memUsage;      // 0-100
    private String memDetail;  // "1024M / 2048M"
    private int swapUsage;     // 0-100
    private String swapDetail; // "512M / 1024M"
    private int diskUsage;     // 0-100
    private String diskDetail; // "10G / 50G"
    private long netRxSpeed;   // Bytes per second
    private long netTxSpeed;   // Bytes per second

    public SystemMetrics() {
        this.systemInfo = "";
        this.uptime = "";
        this.load = "";
        this.cpuUsage = 0;
        this.memUsage = 0;
        this.memDetail = "";
        this.swapUsage = 0;
        this.swapDetail = "";
        this.diskUsage = 0;
        this.diskDetail = "";
        this.netRxSpeed = 0L;
        this.netTxSpeed = 0L;
    }

    public SystemMetrics(String systemInfo, String uptime, String load, int cpuUsage,
                         int memUsage, String memDetail, int swapUsage, String swapDetail,
                         int diskUsage, String diskDetail, long netRxSpeed, long netTxSpeed) {
        this.systemInfo = systemInfo;
        this.uptime = uptime;
        this.load = load;
        this.cpuUsage = cpuUsage;
        this.memUsage = memUsage;
        this.memDetail = memDetail;
        this.swapUsage = swapUsage;
        this.swapDetail = swapDetail;
        this.diskUsage = diskUsage;
        this.diskDetail = diskDetail;
        this.netRxSpeed = netRxSpeed;
        this.netTxSpeed = netTxSpeed;
    }

    public String getSystemInfo() {
        return systemInfo;
    }

    public void setSystemInfo(String systemInfo) {
        this.systemInfo = systemInfo;
    }

    public String getUptime() {
        return uptime;
    }

    public void setUptime(String uptime) {
        this.uptime = uptime;
    }

    public String getLoad() {
        return load;
    }

    public void setLoad(String load) {
        this.load = load;
    }

    public int getCpuUsage() {
        return cpuUsage;
    }

    public void setCpuUsage(int cpuUsage) {
        this.cpuUsage = cpuUsage;
    }

    public int getMemUsage() {
        return memUsage;
    }

    public void setMemUsage(int memUsage) {
        this.memUsage = memUsage;
    }

    public String getMemDetail() {
        return memDetail;
    }

    public void setMemDetail(String memDetail) {
        this.memDetail = memDetail;
    }

    public int getSwapUsage() {
        return swapUsage;
    }

    public void setSwapUsage(int swapUsage) {
        this.swapUsage = swapUsage;
    }

    public String getSwapDetail() {
        return swapDetail;
    }

    public void setSwapDetail(String swapDetail) {
        this.swapDetail = swapDetail;
    }

    public int getDiskUsage() {
        return diskUsage;
    }

    public void setDiskUsage(int diskUsage) {
        this.diskUsage = diskUsage;
    }

    public String getDiskDetail() {
        return diskDetail;
    }

    public void setDiskDetail(String diskDetail) {
        this.diskDetail = diskDetail;
    }

    public long getNetRxSpeed() {
        return netRxSpeed;
    }

    public void setNetRxSpeed(long netRxSpeed) {
        this.netRxSpeed = netRxSpeed;
    }

    public long getNetTxSpeed() {
        return netTxSpeed;
    }

    public void setNetTxSpeed(long netTxSpeed) {
        this.netTxSpeed = netTxSpeed;
    }

    @Override
    public String toString() {
        return "SystemMetrics{" +
                "systemInfo='" + systemInfo + "'" +
                ", uptime='" + uptime + "'" +
                ", load='" + load + "'" +
                ", cpuUsage=" + cpuUsage +
                ", memUsage=" + memUsage +
                ", memDetail='" + memDetail + "'" +
                ", swapUsage=" + swapUsage +
                ", swapDetail='" + swapDetail + "'" +
                ", diskUsage=" + diskUsage +
                ", diskDetail='" + diskDetail + "'" +
                ", netRxSpeed=" + netRxSpeed +
                ", netTxSpeed=" + netTxSpeed +
                "}" ;
    }
}
