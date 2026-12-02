package com.jgl.bovinishell.serial;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionManager;
import com.jgl.bovinishell.connection.ConnectionStatus;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.connection.impl.SerialConnection;
import com.jgl.bovinishell.connection.impl.SerialConnectionProvider;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.ui.dialog.NewSessionDialog;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.GraphicsEnvironment;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Sprint 1：Serial / COM 硬件与交换机串口驱动子系统全链路测试")
class SerialConnectionAndPacingTest {

    @Test
    @DisplayName("1. 验证 macOS cu/tty 双节点去重、蓝牙噪声过滤与 USB 桥接芯片徽标识别")
    void testPortDiscoveryDeduplicationAndChipBadges() {
        List<SerialPortDescriptor> raw = List.of(
                new SerialPortDescriptor("/dev/tty.Bluetooth-Incoming-Port", "Bluetooth", "BT", "", 0, 0, false),
                new SerialPortDescriptor("/dev/tty.usbserial-1410", "usbserial-1410", "FT232R USB UART", "FTDI", 0x0403, 0x6001, false),
                new SerialPortDescriptor("/dev/cu.usbserial-1410", "cu.usbserial-1410", "FT232R USB UART", "FTDI", 0x0403, 0x6001, false),
                new SerialPortDescriptor("COM3", "COM3", "USB-SERIAL CH340", "wch.cn", 0x1A86, 0x7523, false),
                new SerialPortDescriptor("/dev/ttyUSB0", "ttyUSB0", "Cisco USB Console", "Cisco", 0x05A6, 0x0009, false)
        );

        List<SerialPortDescriptor> deduplicated = SerialPortDiscoveryService.deduplicateAndSortPorts(raw);
        assertEquals(3, deduplicated.size(), "应过滤蓝牙噪声并将 macOS tty/cu 同设备合并为 1 条 cu 主动拨出节点");

        SerialPortDescriptor macPort = deduplicated.stream()
                .filter(p -> p.portPath().contains("usbserial-1410"))
                .findFirst()
                .orElseThrow();
        assertEquals("/dev/cu.usbserial-1410", macPort.portPath(), "macOS 必须优先选择 /dev/cu.* 防止无 DCD 载波挂死");
        assertEquals("FTDI", macPort.chipBadge());

        SerialPortDescriptor ch340 = deduplicated.stream().filter(p -> "COM3".equals(p.portPath())).findFirst().orElseThrow();
        assertEquals("CH340", ch340.chipBadge());

        SerialPortDescriptor cisco = deduplicated.stream().filter(p -> "/dev/ttyUSB0".equals(p.portPath())).findFirst().orElseThrow();
        assertEquals("Cisco", cisco.chipBadge());
    }

    @Test
    @DisplayName("2. 验证串口连接建立、跨帧多字节 UTF-8 无损解码、HEX 报文抓包、Break 信号与热拔插断线")
    void testSerialConnectionUtf8SplitAndHardwareControls() throws Exception {
        LoopbackSerialPortBackend loopback = new LoopbackSerialPortBackend();
        SerialPortDiscoveryService discovery = new SerialPortDiscoveryService();
        discovery.setBackendForTesting(loopback);

        SerialConnectionProvider provider = new SerialConnectionProvider(discovery);
        ConnectionManager manager = new ConnectionManager();
        manager.registerProvider(provider);

        SessionConfig cfg = new SessionConfig();
        cfg.setName("Huawei-Core-Switch");
        cfg.setProtocol(SessionConfig.PROTOCOL_SERIAL);
        cfg.setSerialPortName("/dev/cu.usbserial-FT01");
        cfg.setSerialBaudRate(9600);
        cfg.setSerialLineEnding("CR");

        assertTrue(cfg.validate().isValid());
        assertTrue(cfg.getMaskedSummary().contains("SERIAL: /dev/cu.usbserial-FT01 @9600"));

        TerminalConnection tc = manager.connect(cfg).get(3, TimeUnit.SECONDS);
        assertInstanceOf(SerialConnection.class, tc);
        SerialConnection serialConn = (SerialConnection) tc;
        assertTrue(serialConn.isConnected());

        LoopbackSerialPortBackend.LoopbackChannel channel = loopback.getChannel("/dev/cu.usbserial-FT01");
        assertNotNull(channel);

        // 模拟把 3 字节中文字符 "华" (0xE5 0x8D 0x8E) 拆成两次跨帧到达，验证增量 UTF-8 解码零乱码
        byte[] chineseBytes = "<华为核心交换机>".getBytes(StandardCharsets.UTF_8);
        channel.simulateIncomingBytes(new byte[]{chineseBytes[0], chineseBytes[1]});
        channel.simulateIncomingBytes(java.util.Arrays.copyOfRange(chineseBytes, 2, chineseBytes.length));

        char[] outChars = new char[64];
        StringBuilder received = new StringBuilder();
        while (!received.toString().contains("<华为核心交换机>")) {
            int n = serialConn.getTtyConnector().read(outChars, 0, outChars.length);
            assertTrue(n > 0);
            received.append(outChars, 0, n);
        }
        assertEquals("<华为核心交换机>", received.toString());

        // 验证 Break 中断信号、动态改波特率与 HEX 报文快照
        assertTrue(serialConn.sendBreak(100));
        assertEquals(1, channel.getBreakSignalsSent());
        assertTrue(serialConn.updateBaudRateLive(115200));
        assertEquals(115200, channel.getCurrentBaudRate());

        serialConn.getTtyConnector().write("sys\n");
        assertArrayEquals("sys\r".getBytes(StandardCharsets.UTF_8), channel.getRecordedTxBytes(),
                "CR 换行配置下应自动将 \\n 规范化为 \\r");
        String hexDump = serialConn.getHexTapBuffer().formatHexAsciiDump();
        assertTrue(hexDump.contains("TX >>") && hexDump.contains("RX <<"));

        // 模拟 USB 串口线物理拔出，验证连接状态立即切换至 DISCONNECTED
        channel.simulateUsbUnplug();
        char[] eofCheck = new char[8];
        assertEquals(-1, serialConn.getTtyConnector().read(eofCheck, 0, eofCheck.length));
        assertEquals(ConnectionStatus.DISCONNECTED, serialConn.getStatus());
    }

    @Test
    @DisplayName("3. 验证网络交换机多行粘贴防硬件 FIFO 溢出延时节流与 Linux 权限拒绝错误码分级")
    void testSwitchLinePacingAndPermissionDeniedErrorCode() throws Exception {
        LoopbackSerialPortBackend loopback = new LoopbackSerialPortBackend();
        loopback.setPermissionDenied("/dev/ttyUSB9", true);

        SerialPortDiscoveryService discovery = new SerialPortDiscoveryService();
        discovery.setBackendForTesting(loopback);
        SerialConnectionProvider provider = new SerialConnectionProvider(discovery);

        // 1. 验证 Linux dialout 权限拒绝精准映射为 SERVER_SERIAL_PERMISSION_DENIED
        SessionConfig deniedCfg = new SessionConfig();
        deniedCfg.setProtocol(SessionConfig.PROTOCOL_SERIAL);
        deniedCfg.setSerialPortName("/dev/ttyUSB9");
        ExecutionException ex = assertThrows(ExecutionException.class,
                () -> provider.openConnection(deniedCfg).get(3, TimeUnit.SECONDS));
        assertInstanceOf(ServerException.class, ex.getCause());
        assertEquals(ErrorCode.SERVER_SERIAL_PERMISSION_DENIED, ((ServerException) ex.getCause()).getErrorCode());

        // 2. 验证交换机行间延时 (interLineDelayMs = 35ms) 真实生效
        SessionConfig switchCfg = new SessionConfig();
        switchCfg.setProtocol(SessionConfig.PROTOCOL_SERIAL);
        switchCfg.setSerialPortName("COM8");
        switchCfg.setSerialBaudRate(9600);
        switchCfg.setSerialInterLineDelayMs(35);

        SerialConnection conn = (SerialConnection) provider.openConnection(switchCfg).get(3, TimeUnit.SECONDS);
        try {
            long startNs = System.nanoTime();
            conn.getTtyConnector().write("vlan 10\ndescription prod\nquit\n");
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);
            assertTrue(elapsedMs >= 60, "3 行命令含 2 次行间等待 (2 * 35ms)，总耗时应不低于 60ms，实际=" + elapsedMs + "ms");
        } finally {
            conn.disconnect();
        }
    }

    @Test
    @DisplayName("4. 验证新建会话弹窗切换 Serial / VNC / RDP 协议与硬件预设联动")
    void testNewSessionDialogSerialAndRemoteDesktopSwitch() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        NewSessionDialog dialog = new NewSessionDialog(null, null, "default");
        try {
            // 切换至 Serial / COM (index 4)
            dialog.getProtocolSelectBtn().setSelectedIndex(4);
            assertTrue(dialog.getSerialPortField().isVisible(), "串口模式下串口设备输入框应显示");
            assertFalse(dialog.getHostField().isVisible(), "串口模式下 SSH 主机框应隐藏");
            assertTrue(dialog.getTestBtn().isVisible(), "串口模式下测试连接按钮应可用");
            assertEquals("Serial Console", dialog.getNameField().getText());

            // 选中「网络交换机 Console」预设 (index 1)，验证自动填充 9600 波特率与 35ms 行延时
            dialog.getSerialPresetSelectBtn().setSelectedIndex(1);
            assertEquals(9600, dialog.getSerialBaudSelectBtn().getSelectedItem());
            assertEquals(35, dialog.getSerialLineDelaySpinner().getValue());

            // 切换至 VNC (index 5) 与 RDP (index 6)，验证默认端口自动填充与跳板机可用
            dialog.getProtocolSelectBtn().setSelectedIndex(5);
            assertEquals("5900", dialog.getPortField().getText());
            assertTrue(dialog.getJumpHostSelectBtn().isVisible(), "VNC 模式应支持绑定 SSH 跳板机隧道");

            dialog.getProtocolSelectBtn().setSelectedIndex(6);
            assertEquals("3389", dialog.getPortField().getText());
            assertTrue(dialog.getJumpHostSelectBtn().isVisible(), "RDP 模式应支持绑定 SSH 跳板机隧道");
        } finally {
            dialog.dispose();
        }
    }
}
