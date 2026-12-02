package com.jgl.bovinishell.connection.impl;

import com.jediterm.terminal.TtyConnector;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionStateListener;
import com.jgl.bovinishell.connection.ConnectionStatus;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.connection.TerminalStateMachine;
import com.jgl.bovinishell.serial.SerialHexTapBuffer;
import com.jgl.bovinishell.serial.SerialLineConfig;
import com.jgl.bovinishell.serial.SerialPinState;
import com.jgl.bovinishell.serial.SerialPortChannel;

import java.util.Objects;
import java.util.UUID;

/**
 * 活跃串口调试终端连接实例 (SerialConnection)。
 * <p>
 * 封装底层 {@link SerialPortChannel}、{@link SerialTtyConnector} 与 {@link SerialHexTapBuffer}，
 * 支持运行期动态调整波特率、切换 DTR/RTS 电平、发送硬件 Break 中断信号以及 USB 热拔插断线广播。
 */
public class SerialConnection implements TerminalConnection {

    private final String id = UUID.randomUUID().toString();
    private final SessionConfig config;
    private final SerialPortChannel channel;
    private final SerialHexTapBuffer hexTapBuffer;
    private final SerialTtyConnector ttyConnector;
    private final TerminalStateMachine stateMachine;
    private volatile SerialLineConfig activeLineConfig;

    public SerialConnection(SessionConfig config, SerialPortChannel channel, SerialLineConfig lineConfig) {
        this.config = Objects.requireNonNull(config, "SessionConfig must not be null");
        this.channel = Objects.requireNonNull(channel, "SerialPortChannel must not be null");
        this.activeLineConfig = lineConfig != null ? lineConfig : SerialLineConfig.fromSessionConfig(config);
        this.hexTapBuffer = new SerialHexTapBuffer();
        this.stateMachine = new TerminalStateMachine(id, config);
        this.ttyConnector = new SerialTtyConnector(config.getDisplayName(), channel, activeLineConfig, hexTapBuffer);

        this.stateMachine.transitionTo(ConnectionStatus.CONNECTING, "Opening serial port");
        this.stateMachine.transitionTo(ConnectionStatus.CONNECTED, "Serial port connected: " + channel.getPortPath());

        this.ttyConnector.setOnDisconnectCallback(() ->
                stateMachine.transitionTo(ConnectionStatus.DISCONNECTED, "Serial port disconnected"));
    }

    public SerialPortChannel getChannel() {
        return channel;
    }

    public SerialHexTapBuffer getHexTapBuffer() {
        return hexTapBuffer;
    }

    public SerialLineConfig getActiveLineConfig() {
        return activeLineConfig;
    }

    /**
     * 发送硬件 Break 中断信号（如思科交换机进入 ROMMON 或 Linux Magic SysRq）。
     */
    public boolean sendBreak() {
        return sendBreak(AppConstants.DEFAULT_SERIAL_BREAK_DURATION_MS);
    }

    public boolean sendBreak(int durationMs) {
        return channel.sendBreak(durationMs);
    }

    public boolean updateBaudRateLive(int baudRate) {
        if (channel.updateBaudRate(baudRate)) {
            SerialLineConfig prev = this.activeLineConfig;
            SerialLineConfig next = new SerialLineConfig(
                    prev.portName(), baudRate, prev.dataBits(), prev.stopBits(),
                    prev.parity(), prev.flowControl(), prev.dtr(), prev.rts(),
                    prev.localEcho(), prev.lineEnding(), prev.interCharDelayMs(), prev.interLineDelayMs()
            );
            this.activeLineConfig = next;
            this.ttyConnector.updateLineConfig(next);
            this.config.setSerialBaudRate(baudRate);
            return true;
        }
        return false;
    }

    public boolean setDtr(boolean enabled) {
        if (channel.setDtr(enabled)) {
            this.config.setSerialDtr(enabled);
            return true;
        }
        return false;
    }

    public boolean setRts(boolean enabled) {
        if (channel.setRts(enabled)) {
            this.config.setSerialRts(enabled);
            return true;
        }
        return false;
    }

    public SerialPinState readPinState() {
        return channel.readPinState();
    }

    @Override
    public String getId() {
        return id;
    }

    @Override
    public SessionConfig getConfig() {
        return config;
    }

    @Override
    public ConnectionStatus getStatus() {
        return stateMachine.getStatus();
    }

    @Override
    public TtyConnector getTtyConnector() {
        return ttyConnector;
    }

    @Override
    public boolean isConnected() {
        return channel.isOpen() && stateMachine.isConnected();
    }

    @Override
    public void disconnect() {
        ttyConnector.close();
        stateMachine.transitionTo(ConnectionStatus.DISCONNECTED, "Disconnected by user");
    }

    @Override
    public void addStateListener(ConnectionStateListener listener) {
        stateMachine.addListener(listener);
    }

    @Override
    public void removeStateListener(ConnectionStateListener listener) {
        stateMachine.removeListener(listener);
    }

    @Override
    public Object getNativeHandle() {
        return this;
    }
}
