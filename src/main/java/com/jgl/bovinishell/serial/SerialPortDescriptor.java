package com.jgl.bovinishell.serial;

import java.util.Locale;

/**
 * 跨平台串口设备枚举描述载体 (SerialPortDescriptor)。
 * <p>
 * 自动根据 USB Vendor ID 识别常见 USB 转串口桥接芯片（FTDI / CP210x / CH340 / PL2303 / Cisco Console）。
 */
public record SerialPortDescriptor(
        String portPath,
        String portName,
        String description,
        String manufacturer,
        int vendorId,
        int productId,
        boolean busy
) {

    public SerialPortDescriptor {
        portPath = portPath != null ? portPath.strip() : "";
        portName = portName != null ? portName.strip() : "";
        description = description != null ? description.strip() : "";
        manufacturer = manufacturer != null ? manufacturer.strip() : "";
    }

    /**
     * 解析芯片厂商简称徽标。
     */
    public String chipBadge() {
        return switch (vendorId) {
            case 0x0403 -> "FTDI";
            case 0x10C4 -> "CP210x";
            case 0x1A86 -> "CH340";
            case 0x067B -> "PL2303";
            case 0x05A6 -> "Cisco";
            case 0x2341, 0x2A03 -> "Arduino";
            case 0x303A -> "Espressif";
            case 0x2E8A -> "RP2040";
            default -> {
                String lower = (description + " " + manufacturer + " " + portPath).toLowerCase(Locale.ROOT);
                if (lower.contains("ftdi")) yield "FTDI";
                if (lower.contains("cp210") || lower.contains("slab")) yield "CP210x";
                if (lower.contains("ch340") || lower.contains("ch341") || lower.contains("wch")) yield "CH340";
                if (lower.contains("pl2303") || lower.contains("prolific")) yield "PL2303";
                if (lower.contains("cisco")) yield "Cisco";
                if (lower.contains("usbmodem") || lower.contains("ttyacm")) yield "USB-CDC";
                yield "";
            }
        };
    }

    /**
     * 生成供下拉框展示的可读标签。
     */
    public String displayText() {
        String primary = !portPath.isEmpty() ? portPath : portName;
        String badge = chipBadge();
        StringBuilder sb = new StringBuilder(primary);
        if (!badge.isEmpty()) {
            sb.append(" [").append(badge).append("]");
        } else if (!description.isEmpty() && !description.equalsIgnoreCase(primary)) {
            sb.append(" (").append(description).append(")");
        }
        if (busy) {
            sb.append(" · Busy");
        }
        return sb.toString();
    }

    @Override
    public String toString() {
        return displayText();
    }
}
