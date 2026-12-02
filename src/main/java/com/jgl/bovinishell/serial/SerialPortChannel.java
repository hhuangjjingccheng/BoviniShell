package com.jgl.bovinishell.serial;

import java.io.IOException;

/**
 * 已打开的串口底层双向通信通道契约 (SerialPortChannel)。
 */
public interface SerialPortChannel extends AutoCloseable {

    String getPortPath();

    boolean isOpen();

    int read(byte[] buffer, int offset, int length) throws IOException;

    int write(byte[] buffer, int offset, int length) throws IOException;

    boolean updateBaudRate(int baudRate);

    boolean setDtr(boolean enabled);

    boolean setRts(boolean enabled);

    boolean sendBreak(int durationMs);

    SerialPinState readPinState();

    void setOnPortDisconnected(Runnable callback);

    @Override
    void close();
}
