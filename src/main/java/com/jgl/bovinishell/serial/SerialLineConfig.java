package com.jgl.bovinishell.serial;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;

import java.util.Locale;

/**
 * 不可变串口链路参数载体 (SerialLineConfig)。
 * <p>
 * 封装波特率、数据位、停止位、奇偶校验、软硬件流控、DTR/RTS 控制电平、换行符模式以及面向华为/思科交换机的防 FIFO 溢出发送节流延时。
 */
public record SerialLineConfig(
        String portName,
        int baudRate,
        int dataBits,
        String stopBits,
        String parity,
        String flowControl,
        boolean dtr,
        boolean rts,
        boolean localEcho,
        String lineEnding,
        int interCharDelayMs,
        int interLineDelayMs
) {

    public static final int[] STANDARD_BAUD_RATES = {
            9600, 19200, 38400, 57600, 115200, 230400, 460800, 921600, 1500000
    };

    public SerialLineConfig {
        portName = portName != null ? portName.strip() : "";
        baudRate = baudRate > 0 ? baudRate : AppConstants.DEFAULT_SERIAL_BAUD_RATE;
        dataBits = Math.clamp(dataBits, 5, 8);
        stopBits = normalizeStopBits(stopBits);
        parity = normalizeParity(parity);
        flowControl = normalizeFlowControl(flowControl);
        lineEnding = normalizeLineEnding(lineEnding);
        interCharDelayMs = Math.clamp(interCharDelayMs, 0, 1000);
        interLineDelayMs = Math.clamp(interLineDelayMs, 0, 5000);
    }

    public static SerialLineConfig fromSessionConfig(SessionConfig config) {
        if (config == null) {
            return embeddedLinuxPreset("");
        }
        return new SerialLineConfig(
                config.getSerialPortName(),
                config.getSerialBaudRate(),
                config.getSerialDataBits(),
                config.getSerialStopBits(),
                config.getSerialParity(),
                config.getSerialFlowControl(),
                config.isSerialDtr(),
                config.isSerialRts(),
                config.isSerialLocalEcho(),
                config.getSerialLineEnding(),
                config.getSerialInterCharDelayMs(),
                config.getSerialInterLineDelayMs()
        );
    }

    public static SerialLineConfig embeddedLinuxPreset(String portName) {
        return new SerialLineConfig(portName, AppConstants.DEFAULT_SERIAL_BAUD_RATE, 8, "1",
                "NONE", "NONE", true, true, false, "CR", 0, 0);
    }

    public static SerialLineConfig switchConsolePreset(String portName) {
        return new SerialLineConfig(portName, AppConstants.SWITCH_SERIAL_BAUD_RATE, 8, "1",
                "NONE", "NONE", true, true, false, "CR", 2, AppConstants.DEFAULT_SWITCH_LINE_DELAY_MS);
    }

    public static SerialLineConfig modbusPreset(String portName) {
        return new SerialLineConfig(portName, AppConstants.SWITCH_SERIAL_BAUD_RATE, 8, "1",
                "EVEN", "NONE", true, true, true, "CRLF", 0, 10);
    }

    public byte[] lineEndingBytes() {
        return switch (lineEnding) {
            case "CRLF" -> new byte[]{'\r', '\n'};
            case "LF" -> new byte[]{'\n'};
            default -> new byte[]{'\r'};
        };
    }

    public String framingSummary() {
        char parityChar = switch (parity) {
            case "ODD" -> 'O';
            case "EVEN" -> 'E';
            case "MARK" -> 'M';
            case "SPACE" -> 'S';
            default -> 'N';
        };
        return dataBits + String.valueOf(parityChar) + stopBits;
    }

    private static String normalizeStopBits(String raw) {
        if (raw == null || raw.isBlank()) {
            return "1";
        }
        String s = raw.strip();
        return ("1.5".equals(s) || "2".equals(s)) ? s : "1";
    }

    private static String normalizeParity(String raw) {
        if (raw == null || raw.isBlank()) {
            return "NONE";
        }
        String s = raw.strip().toUpperCase(Locale.ROOT);
        return switch (s) {
            case "ODD", "EVEN", "MARK", "SPACE" -> s;
            default -> "NONE";
        };
    }

    private static String normalizeFlowControl(String raw) {
        if (raw == null || raw.isBlank()) {
            return "NONE";
        }
        String s = raw.strip().toUpperCase(Locale.ROOT);
        return switch (s) {
            case "RTS_CTS", "XON_XOFF", "DSR_DTR" -> s;
            default -> "NONE";
        };
    }

    private static String normalizeLineEnding(String raw) {
        if (raw == null || raw.isBlank()) {
            return "CR";
        }
        String s = raw.strip().toUpperCase(Locale.ROOT);
        return switch (s) {
            case "CRLF", "LF" -> s;
            default -> "CR";
        };
    }
}
