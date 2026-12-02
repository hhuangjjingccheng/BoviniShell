package com.jgl.bovinishell.serial;

import java.io.IOException;
import java.util.List;

/**
 * 串口底层硬件驱动抽象接口 (SerialPortBackend)。
 * <p>
 * 生产环境默认采用 {@link JSerialCommBackend}，无头 CI 与单元测试可注入 {@link LoopbackSerialPortBackend}。
 */
public interface SerialPortBackend {

    List<SerialPortDescriptor> listPorts();

    SerialPortChannel openPort(SerialLineConfig config) throws IOException;
}
