package com.jgl.bovinishell.serial;

import com.fazecast.jSerialComm.SerialPort;
import com.fazecast.jSerialComm.SerialPortDataListener;
import com.fazecast.jSerialComm.SerialPortEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 基于 {@code com.fazecast:jSerialComm} 的跨平台物理串口驱动后端 (JSerialCommBackend)。
 */
public class JSerialCommBackend implements SerialPortBackend {
    private static final Logger log = LoggerFactory.getLogger(JSerialCommBackend.class);
    private static final int READ_SEMI_BLOCKING_TIMEOUT_MS = 120;
    private static final int WRITE_TIMEOUT_MS = 2000;

    @Override
    public List<SerialPortDescriptor> listPorts() {
        List<SerialPortDescriptor> result = new ArrayList<>();
        try {
            SerialPort[] ports = SerialPort.getCommPorts();
            if (ports == null) {
                return result;
            }
            for (SerialPort sp : ports) {
                if (sp == null) {
                    continue;
                }
                String path = safeStr(sp.getSystemPortPath());
                String name = safeStr(sp.getSystemPortName());
                if (path.isEmpty()) {
                    path = name;
                }
                result.add(new SerialPortDescriptor(
                        path,
                        name,
                        safeStr(sp.getDescriptivePortName()),
                        safeStr(sp.getManufacturer()),
                        sp.getVendorID(),
                        sp.getProductID(),
                        sp.isOpen()
                ));
            }
        } catch (Throwable t) {
            log.warn("Failed to enumerate physical serial ports: {}", t.getMessage());
        }
        return result;
    }

    @Override
    public SerialPortChannel openPort(SerialLineConfig config) throws IOException {
        if (config == null || config.portName().isBlank()) {
            throw new IOException("Serial port name cannot be empty");
        }
        String targetPort = normalizeMacCalloutPath(config.portName());

        // Linux / Unix 设备文件权限预检：精准区分权限不足 (dialout/uucp) 与设备占用
        if (targetPort.startsWith("/dev/")) {
            File devFile = new File(targetPort);
            if (devFile.exists() && (!devFile.canRead() || !devFile.canWrite())) {
                throw new SecurityException("Permission denied for serial device: " + targetPort);
            }
        }

        final SerialPort sp;
        try {
            sp = SerialPort.getCommPort(targetPort);
        } catch (Exception ex) {
            throw new IOException("Invalid serial port path [" + targetPort + "]: " + ex.getMessage(), ex);
        }

        int stopBitsCode = mapStopBits(config.stopBits());
        int parityCode = mapParity(config.parity());
        int flowControlMask = mapFlowControl(config.flowControl());

        sp.setComPortParameters(config.baudRate(), config.dataBits(), stopBitsCode, parityCode);
        sp.setFlowControl(flowControlMask);
        sp.setComPortTimeouts(
                SerialPort.TIMEOUT_READ_SEMI_BLOCKING | SerialPort.TIMEOUT_WRITE_BLOCKING,
                READ_SEMI_BLOCKING_TIMEOUT_MS,
                WRITE_TIMEOUT_MS
        );

        boolean opened = sp.openPort();
        if (!opened) {
            int errCode = sp.getLastErrorCode();
            if (errCode == 13 || errCode == 5) {
                throw new SecurityException("Permission denied opening serial port " + targetPort + " (errno=" + errCode + ")");
            }
            throw new IOException("Unable to open serial port " + targetPort + " (busy or disconnected, errno=" + errCode + ")");
        }

        if (config.dtr()) {
            sp.setDTR();
        } else {
            sp.clearDTR();
        }
        if (config.rts()) {
            sp.setRTS();
        } else {
            sp.clearRTS();
        }

        return new JSerialPortChannel(targetPort, sp);
    }

    static String normalizeMacCalloutPath(String rawPath) {
        if (rawPath == null) {
            return "";
        }
        String trimmed = rawPath.strip();
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("mac") && trimmed.startsWith("/dev/tty.")) {
            String cuCandidate = "/dev/cu." + trimmed.substring("/dev/tty.".length());
            if (new File(cuCandidate).exists()) {
                return cuCandidate;
            }
        }
        return trimmed;
    }

    private static int mapStopBits(String stopBits) {
        return switch (stopBits) {
            case "1.5" -> SerialPort.ONE_POINT_FIVE_STOP_BITS;
            case "2" -> SerialPort.TWO_STOP_BITS;
            default -> SerialPort.ONE_STOP_BIT;
        };
    }

    private static int mapParity(String parity) {
        return switch (parity) {
            case "ODD" -> SerialPort.ODD_PARITY;
            case "EVEN" -> SerialPort.EVEN_PARITY;
            case "MARK" -> SerialPort.MARK_PARITY;
            case "SPACE" -> SerialPort.SPACE_PARITY;
            default -> SerialPort.NO_PARITY;
        };
    }

    private static int mapFlowControl(String flow) {
        return switch (flow) {
            case "RTS_CTS" -> SerialPort.FLOW_CONTROL_RTS_ENABLED | SerialPort.FLOW_CONTROL_CTS_ENABLED;
            case "DSR_DTR" -> SerialPort.FLOW_CONTROL_DSR_ENABLED | SerialPort.FLOW_CONTROL_DTR_ENABLED;
            case "XON_XOFF" -> SerialPort.FLOW_CONTROL_XONXOFF_IN_ENABLED | SerialPort.FLOW_CONTROL_XONXOFF_OUT_ENABLED;
            default -> SerialPort.FLOW_CONTROL_DISABLED;
        };
    }

    private static String safeStr(String s) {
        return s != null ? s.strip() : "";
    }

    private static final class JSerialPortChannel implements SerialPortChannel {
        private final String portPath;
        private final SerialPort serialPort;
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private volatile Runnable disconnectCallback;

        JSerialPortChannel(String portPath, SerialPort serialPort) {
            this.portPath = portPath;
            this.serialPort = serialPort;
            this.serialPort.addDataListener(new SerialPortDataListener() {
                @Override
                public int getListeningEvents() {
                    return SerialPort.LISTENING_EVENT_PORT_DISCONNECTED;
                }

                @Override
                public void serialEvent(SerialPortEvent event) {
                    if (event != null && event.getEventType() == SerialPort.LISTENING_EVENT_PORT_DISCONNECTED) {
                        close();
                        Runnable cb = disconnectCallback;
                        if (cb != null) {
                            cb.run();
                        }
                    }
                }
            });
        }

        @Override
        public String getPortPath() {
            return portPath;
        }

        @Override
        public boolean isOpen() {
            return !closed.get() && serialPort.isOpen();
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (!isOpen()) {
                return -1;
            }
            int read = serialPort.readBytes(buffer, length, offset);
            if (read < 0 && !serialPort.isOpen()) {
                return -1;
            }
            return Math.max(0, read);
        }

        @Override
        public int write(byte[] buffer, int offset, int length) throws IOException {
            if (!isOpen()) {
                throw new IOException("Serial port is closed: " + portPath);
            }
            int written = serialPort.writeBytes(buffer, length, offset);
            if (written < 0) {
                throw new IOException("Serial port write failed on " + portPath);
            }
            return written;
        }

        @Override
        public boolean updateBaudRate(int baudRate) {
            return isOpen() && baudRate > 0 && serialPort.setBaudRate(baudRate);
        }

        @Override
        public boolean setDtr(boolean enabled) {
            if (!isOpen()) {
                return false;
            }
            return enabled ? serialPort.setDTR() : serialPort.clearDTR();
        }

        @Override
        public boolean setRts(boolean enabled) {
            if (!isOpen()) {
                return false;
            }
            return enabled ? serialPort.setRTS() : serialPort.clearRTS();
        }

        @Override
        public boolean sendBreak(int durationMs) {
            if (!isOpen()) {
                return false;
            }
            int clampedMs = Math.clamp(durationMs, 50, 2000);
            boolean ok = serialPort.setBreak();
            try {
                Thread.sleep(clampedMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                serialPort.clearBreak();
            }
            return ok;
        }

        @Override
        public SerialPinState readPinState() {
            if (!isOpen()) {
                return SerialPinState.inactive();
            }
            return new SerialPinState(
                    serialPort.getCTS(),
                    serialPort.getDSR(),
                    serialPort.getDCD(),
                    serialPort.getRI(),
                    serialPort.getDTR(),
                    serialPort.getRTS()
            );
        }

        @Override
        public void setOnPortDisconnected(Runnable callback) {
            this.disconnectCallback = callback;
        }

        @Override
        public void close() {
            if (closed.compareAndSet(false, true)) {
                try {
                    serialPort.removeDataListener();
                } catch (Exception e) {
                    log.debug("Ignored error removing serial listener on {}: {}", portPath, e.getMessage());
                }
                try {
                    serialPort.closePort();
                } catch (Exception e) {
                    log.debug("Ignored error closing serial port {}: {}", portPath, e.getMessage());
                }
            }
        }
    }
}
