package com.jgl.bovinishell.controller;

import java.util.List;

/**
 * 封装从远程服务器获取到的系统监控数据模型。
 */
public class SystemMonitorData {
    private String osName;
    private double uptimeSec;
    private String load;
    
    private long memTotal;
    private long memUsed;
    
    private long swapTotal;
    private long swapUsed;
    
    private long diskTotal;
    private long diskUsed;
    
    private double cpuPct;
    
    private long rxSpeed;
    private long txSpeed;
    
    private List<SystemInfoPanelController.ProcessInfo> processes;

    // Getters and Setters
    public String getOsName() { return osName; }
    public void setOsName(String osName) { this.osName = osName; }

    public double getUptimeSec() { return uptimeSec; }
    public void setUptimeSec(double uptimeSec) { this.uptimeSec = uptimeSec; }

    public String getLoad() { return load; }
    public void setLoad(String load) { this.load = load; }

    public long getMemTotal() { return memTotal; }
    public void setMemTotal(long memTotal) { this.memTotal = memTotal; }

    public long getMemUsed() { return memUsed; }
    public void setMemUsed(long memUsed) { this.memUsed = memUsed; }

    public long getSwapTotal() { return swapTotal; }
    public void setSwapTotal(long swapTotal) { this.swapTotal = swapTotal; }

    public long getSwapUsed() { return swapUsed; }
    public void setSwapUsed(long swapUsed) { this.swapUsed = swapUsed; }

    public long getDiskTotal() { return diskTotal; }
    public void setDiskTotal(long diskTotal) { this.diskTotal = diskTotal; }

    public long getDiskUsed() { return diskUsed; }
    public void setDiskUsed(long diskUsed) { this.diskUsed = diskUsed; }

    public double getCpuPct() { return cpuPct; }
    public void setCpuPct(double cpuPct) { this.cpuPct = cpuPct; }

    public long getRxSpeed() { return rxSpeed; }
    public void setRxSpeed(long rxSpeed) { this.rxSpeed = rxSpeed; }

    public long getTxSpeed() { return txSpeed; }
    public void setTxSpeed(long txSpeed) { this.txSpeed = txSpeed; }

    public List<SystemInfoPanelController.ProcessInfo> getProcesses() { return processes; }
    public void setProcesses(List<SystemInfoPanelController.ProcessInfo> processes) { this.processes = processes; }
}
