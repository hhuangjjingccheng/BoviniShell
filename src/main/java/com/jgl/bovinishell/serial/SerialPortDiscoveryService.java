package com.jgl.bovinishell.serial;

import com.google.inject.Singleton;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 跨平台串口设备枚举与平台规范化发现服务 (SerialPortDiscoveryService)。
 * <p>
 * 针对 macOS 自动合并同一物理芯片派生的 {@code /dev/tty.*} 与 {@code /dev/cu.*} 双设备节点，
 * 优先保留主动拨出设备 {@code /dev/cu.*}，彻底规避无载波检测信号时 {@code open()} 线程永久挂死问题。
 */
@Singleton
public class SerialPortDiscoveryService {

    private volatile SerialPortBackend backend = new JSerialCommBackend();

    public void setBackendForTesting(SerialPortBackend customBackend) {
        this.backend = customBackend != null ? customBackend : new JSerialCommBackend();
    }

    public SerialPortBackend getBackend() {
        return backend;
    }

    /**
     * 发现并规范化当前宿主机所有可用串口设备。
     */
    public List<SerialPortDescriptor> discoverPorts() {
        List<SerialPortDescriptor> raw = backend.listPorts();
        return deduplicateAndSortPorts(raw);
    }

    /**
     * 打开串口通道。
     */
    public SerialPortChannel openChannel(SerialLineConfig config) throws IOException {
        return backend.openPort(config);
    }

    public static List<SerialPortDescriptor> deduplicateAndSortPorts(List<SerialPortDescriptor> rawPorts) {
        if (rawPorts == null || rawPorts.isEmpty()) {
            return List.of();
        }
        Map<String, SerialPortDescriptor> canonicalMap = new LinkedHashMap<>();
        for (SerialPortDescriptor desc : rawPorts) {
            if (desc == null || desc.portPath().isEmpty()) {
                continue;
            }
            String path = desc.portPath();
            // 过滤 macOS 蓝牙虚拟噪声端口（保留真实 USB/UART 串口）
            String lower = path.toLowerCase(Locale.ROOT);
            if (lower.contains("bluetooth-incoming-port") || lower.contains("debug-console")) {
                continue;
            }
            String deviceSuffix = extractMacDeviceKey(path);
            if (deviceSuffix != null) {
                SerialPortDescriptor existing = canonicalMap.get(deviceSuffix);
                if (existing == null || path.startsWith("/dev/cu.")) {
                    canonicalMap.put(deviceSuffix, desc);
                }
            } else {
                canonicalMap.put(path, desc);
            }
        }
        List<SerialPortDescriptor> sorted = new ArrayList<>(canonicalMap.values());
        sorted.sort((a, b) -> {
            boolean aUsb = !a.chipBadge().isEmpty() || a.portPath().toLowerCase(Locale.ROOT).contains("usb");
            boolean bUsb = !b.chipBadge().isEmpty() || b.portPath().toLowerCase(Locale.ROOT).contains("usb");
            if (aUsb != bUsb) {
                return aUsb ? -1 : 1;
            }
            return a.portPath().compareToIgnoreCase(b.portPath());
        });
        return sorted;
    }

    private static String extractMacDeviceKey(String path) {
        if (path.startsWith("/dev/cu.")) {
            return "mac:" + path.substring("/dev/cu.".length());
        }
        if (path.startsWith("/dev/tty.")) {
            return "mac:" + path.substring("/dev/tty.".length());
        }
        return null;
    }
}
