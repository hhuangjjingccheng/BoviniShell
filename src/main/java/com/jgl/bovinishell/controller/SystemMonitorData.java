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
    
    private String diskOutput;

    // Getter 和 Setter 方法
    
    /**
     * 获取操作系统名称。
     * @return 操作系统名称
     */
    public String getOsName() { return osName; }

    /**
     * 设置操作系统名称。
     * @param osName 操作系统名称
     */
    public void setOsName(String osName) { this.osName = osName; }

    /**
     * 获取系统运行时间（秒）。
     * @return 运行时间（秒）
     */
    public double getUptimeSec() { return uptimeSec; }

    /**
     * 设置系统运行时间（秒）。
     * @param uptimeSec 运行时间（秒）
     */
    public void setUptimeSec(double uptimeSec) { this.uptimeSec = uptimeSec; }

    /**
     * 获取系统负载信息。
     * @return 负载信息字符串
     */
    public String getLoad() { return load; }

    /**
     * 设置系统负载信息。
     * @param load 负载信息字符串
     */
    public void setLoad(String load) { this.load = load; }

    /**
     * 获取总内存大小（字节）。
     * @return 总内存大小
     */
    public long getMemTotal() { return memTotal; }

    /**
     * 设置总内存大小（字节）。
     * @param memTotal 总内存大小
     */
    public void setMemTotal(long memTotal) { this.memTotal = memTotal; }

    /**
     * 获取已使用的内存大小（字节）。
     * @return 已使用的内存大小
     */
    public long getMemUsed() { return memUsed; }

    /**
     * 设置已使用的内存大小（字节）。
     * @param memUsed 已使用的内存大小
     */
    public void setMemUsed(long memUsed) { this.memUsed = memUsed; }

    /**
     * 获取总交换区大小（字节）。
     * @return 总交换区大小
     */
    public long getSwapTotal() { return swapTotal; }

    /**
     * 设置总交换区大小（字节）。
     * @param swapTotal 总交换区大小
     */
    public void setSwapTotal(long swapTotal) { this.swapTotal = swapTotal; }

    /**
     * 获取已使用的交换区大小（字节）。
     * @return 已使用的交换区大小
     */
    public long getSwapUsed() { return swapUsed; }

    /**
     * 设置已使用的交换区大小（字节）。
     * @param swapUsed 已使用的交换区大小
     */
    public void setSwapUsed(long swapUsed) { this.swapUsed = swapUsed; }

    /**
     * 获取总磁盘大小（字节）。
     * @return 总磁盘大小
     */
    public long getDiskTotal() { return diskTotal; }

    /**
     * 设置总磁盘大小（字节）。
     * @param diskTotal 总磁盘大小
     */
    public void setDiskTotal(long diskTotal) { this.diskTotal = diskTotal; }

    /**
     * 获取已使用的磁盘大小（字节）。
     * @return 已使用的磁盘大小
     */
    public long getDiskUsed() { return diskUsed; }

    /**
     * 设置已使用的磁盘大小（字节）。
     * @param diskUsed 已使用的磁盘大小
     */
    public void setDiskUsed(long diskUsed) { this.diskUsed = diskUsed; }

    /**
     * 获取 CPU 使用率百分比。
     * @return CPU 使用率百分比
     */
    public double getCpuPct() { return cpuPct; }

    /**
     * 设置 CPU 使用率百分比。
     * @param cpuPct CPU 使用率百分比
     */
    public void setCpuPct(double cpuPct) { this.cpuPct = cpuPct; }

    /**
     * 获取网络接收速度（字节/秒）。
     * @return 网络接收速度
     */
    public long getRxSpeed() { return rxSpeed; }

    /**
     * 设置网络接收速度（字节/秒）。
     * @param rxSpeed 网络接收速度
     */
    public void setRxSpeed(long rxSpeed) { this.rxSpeed = rxSpeed; }

    /**
     * 获取网络发送速度（字节/秒）。
     * @return 网络发送速度
     */
    public long getTxSpeed() { return txSpeed; }

    /**
     * 设置网络发送速度（字节/秒）。
     * @param txSpeed 网络发送速度
     */
    public void setTxSpeed(long txSpeed) { this.txSpeed = txSpeed; }

    /**
     * 获取磁盘详细输出信息。
     * @return 磁盘详细输出信息
     */
    public String getDiskOutput() { return diskOutput; }

    /**
     * 设置磁盘详细输出信息。
     * @param diskOutput 磁盘详细输出信息
     */
    public void setDiskOutput(String diskOutput) { this.diskOutput = diskOutput; }
}
