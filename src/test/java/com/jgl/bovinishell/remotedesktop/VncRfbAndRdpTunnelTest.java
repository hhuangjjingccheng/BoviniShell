package com.jgl.bovinishell.remotedesktop;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.remotedesktop.SshTunnelEndpointResolver.ResolvedEndpoint;
import com.jgl.bovinishell.remotedesktop.rdp.LocalTcpLoopbackRelay;
import com.jgl.bovinishell.remotedesktop.rdp.NativeRdpSessionLauncher;
import com.jgl.bovinishell.remotedesktop.rdp.NativeRdpSessionLauncher.LaunchSpec;
import com.jgl.bovinishell.remotedesktop.rdp.NativeRdpSessionLauncher.ManagedRdpSession;
import com.jgl.bovinishell.remotedesktop.vnc.RfbVncClient;
import com.jgl.bovinishell.remotedesktop.vnc.VncKeysymMapper;
import com.jgl.bovinishell.remotedesktop.vnc.VncPixelFormat;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.ui.ShortcutManager;
import com.jgl.bovinishell.ui.TerminalAreaController;
import com.jgl.bovinishell.ui.remotedesktop.RemoteDesktopPanel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JPanel;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.Deflater;

import static org.junit.jupiter.api.Assertions.*;

class VncRfbAndRdpTunnelTest {

    @Test
    @DisplayName("1. 验证纯 Java RFB 3.8 握手、DES 位翻转挑战鉴权、Raw/CopyRect/ZRLE 解码与零重分配帧缓冲")
    void testRfb38DesAuthMultiEncodingsAndZeroReallocationFramebuffer() throws Exception {
        byte[] fixedChallenge = "0123456789ABCDEF".getBytes(StandardCharsets.US_ASCII);
        String vncPassword = "VncPass8!";
        byte[] expectedDesResp = RfbVncClient.encryptVncDesChallenge(vncPassword, fixedChallenge);

        CountDownLatch threeFramesRendered = new CountDownLatch(3);
        CountDownLatch clientInputReceived = new CountDownLatch(1);
        List<Integer> receivedKeysyms = new ArrayList<>();
        AtomicReference<Point> receivedPointer = new AtomicReference<>();

        try (ServerSocket serverSocket = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))) {
            int port = serverSocket.getLocalPort();

            Thread mockRfbServer = Thread.ofVirtual().start(() -> {
                try (Socket clientSock = serverSocket.accept();
                     DataInputStream dis = new DataInputStream(clientSock.getInputStream());
                     DataOutputStream dos = new DataOutputStream(clientSock.getOutputStream())) {

                    // 1) RFB 003.008 版本协商
                    dos.write("RFB 003.008\n".getBytes(StandardCharsets.US_ASCII));
                    dos.flush();
                    byte[] cliVer = new byte[12];
                    dis.readFully(cliVer);
                    assertEquals("RFB 003.008\n", new String(cliVer, StandardCharsets.US_ASCII));

                    // 2) 安全类型协商: 提供 VNC Auth (2)
                    dos.writeByte(1);
                    dos.writeByte(RfbVncClient.SEC_VNC_AUTH);
                    dos.flush();
                    int chosenSec = dis.readUnsignedByte();
                    assertEquals(RfbVncClient.SEC_VNC_AUTH, chosenSec);

                    dos.write(fixedChallenge);
                    dos.flush();
                    byte[] actualResp = new byte[16];
                    dis.readFully(actualResp);
                    boolean authOk = Arrays.equals(expectedDesResp, actualResp);
                    dos.writeInt(authOk ? 0 : 1);
                    dos.flush();
                    assertTrue(authOk, "VNC DES 位翻转响应必须匹配");

                    // 3) ClientInit & ServerInit (64x48)
                    int shared = dis.readUnsignedByte();
                    assertEquals(1, shared);
                    dos.writeShort(64);
                    dos.writeShort(48);
                    VncPixelFormat.rgb888().writeTo(dos);
                    byte[] title = "Mock-BMC-KVM".getBytes(StandardCharsets.UTF_8);
                    dos.writeInt(title.length);
                    dos.write(title);
                    dos.flush();

                    // 读取 SetPixelFormat (0), SetEncodings (2), 首次 FramebufferUpdateRequest (3)
                    readExpectedClientHandshakeMessages(dis);

                    // Frame 1: Raw 矩形 (0, 0, 16, 16) 填充绯红 0x00E11D48 (小端序 B=0x48, G=0x1D, R=0xE1, A=0x00)
                    dos.writeByte(0); // FramebufferUpdate
                    dos.writeByte(0);
                    dos.writeShort(1); // 1 rect
                    dos.writeShort(0);
                    dos.writeShort(0);
                    dos.writeShort(16);
                    dos.writeShort(16);
                    dos.writeInt(RfbVncClient.ENCODING_RAW);
                    for (int i = 0; i < 16 * 16; i++) {
                        dos.writeByte(0x48);
                        dos.writeByte(0x1D);
                        dos.writeByte(0xE1);
                        dos.writeByte(0x00);
                    }
                    dos.flush();

                    // Frame 2: CopyRect 将 (0, 0, 16, 16) 拷贝至 (20, 10, 16, 16)
                    dos.writeByte(0);
                    dos.writeByte(0);
                    dos.writeShort(1);
                    dos.writeShort(20);
                    dos.writeShort(10);
                    dos.writeShort(16);
                    dos.writeShort(16);
                    dos.writeInt(RfbVncClient.ENCODING_COPYRECT);
                    dos.writeShort(0);
                    dos.writeShort(0);
                    dos.flush();

                    // Frame 3: ZRLE 单色瓦片 (subenc=1, CPIXEL 3字节小端 B=0x81, G=0xB9, R=0x10 -> #10B981) 在 (40, 20, 12, 12)
                    ByteArrayOutputStream rawTile = new ByteArrayOutputStream();
                    rawTile.write(1); // Solid tile
                    rawTile.write(0x81);
                    rawTile.write(0xB9);
                    rawTile.write(0x10);
                    Deflater deflater = new Deflater();
                    deflater.setInput(rawTile.toByteArray());
                    byte[] zBuf = new byte[128];
                    int zLen = deflater.deflate(zBuf, 0, zBuf.length, Deflater.SYNC_FLUSH);
                    deflater.end();

                    dos.writeByte(0);
                    dos.writeByte(0);
                    dos.writeShort(1);
                    dos.writeShort(40);
                    dos.writeShort(20);
                    dos.writeShort(12);
                    dos.writeShort(12);
                    dos.writeInt(RfbVncClient.ENCODING_ZRLE);
                    dos.writeInt(zLen);
                    dos.write(zBuf, 0, zLen);
                    dos.flush();

                    // 循环消费后续客户端请求，直到收到 Ctrl+Alt+Del (6 个 KeyEvent) 与 PointerEvent
                    while (!clientSock.isClosed()) {
                        int msg = dis.readUnsignedByte();
                        if (msg == 3) {
                            dis.skipBytes(9); // FramebufferUpdateRequest
                        } else if (msg == 4) {
                            int down = dis.readUnsignedByte();
                            dis.readUnsignedShort();
                            int keysym = dis.readInt();
                            if (down == 1) {
                                receivedKeysyms.add(keysym);
                            }
                        } else if (msg == 5) {
                            dis.readUnsignedByte();
                            int px = dis.readUnsignedShort();
                            int py = dis.readUnsignedShort();
                            receivedPointer.set(new Point(px, py));
                            clientInputReceived.countDown();
                            break;
                        }
                    }
                } catch (Exception ignored) {
                    // 测试结束关闭连接
                }
            });

            SessionConfig vncCfg = new SessionConfig();
            vncCfg.setName("BMC KVM");
            vncCfg.setProtocol(SessionConfig.PROTOCOL_VNC);
            vncCfg.setHost("127.0.0.1");
            vncCfg.setPort(port);
            vncCfg.setPassword(vncPassword);
            vncCfg.setRemoteDesktopColorDepth(24);

            try (RfbVncClient client = new RfbVncClient(vncCfg)) {
                BufferedImage initialRef;
                client.setDirtyRectListener((x, y, w, h) -> threeFramesRendered.countDown());
                client.connect();

                initialRef = client.getFramebuffer();
                assertNotNull(initialRef);
                assertEquals(64, client.getFramebufferWidth());
                assertEquals(48, client.getFramebufferHeight());
                assertEquals("Mock-BMC-KVM", client.getDesktopName());

                assertTrue(threeFramesRendered.await(5, TimeUnit.SECONDS), "应在 5 秒内完成 Raw/CopyRect/ZRLE 三帧解码");

                // 验证单张 BufferedImage 零重分配与精确像素值
                assertSame(initialRef, client.getFramebuffer(), "多帧增量更新期间绝不允许重新分配 BufferedImage");
                assertEquals(1, client.getFramebufferAllocationCount(), "整个会话只应分配 1 次帧缓冲");
                assertEquals(0xFFE11D48, initialRef.getRGB(5, 5), "Raw 矩形区域像素应为绯红 #E11D48");
                assertEquals(0xFFE11D48, initialRef.getRGB(25, 15), "CopyRect 目标区域像素应为绯红 #E11D48");
                assertEquals(0xFF10B981, initialRef.getRGB(45, 25), "ZRLE 瓦片区域像素应为翠绿 #10B981");

                // 验证发送 Ctrl+Alt+Del 与鼠标坐标事件
                client.sendCtrlAltDelete();
                client.sendPointerEvent(1, 33, 22);
                assertTrue(clientInputReceived.await(3, TimeUnit.SECONDS));
                assertEquals(
                        List.of(VncKeysymMapper.XK_CONTROL_L, VncKeysymMapper.XK_ALT_L, VncKeysymMapper.XK_DELETE),
                        receivedKeysyms
                );
                assertEquals(new Point(33, 22), receivedPointer.get());
            }

            mockRfbServer.join(2000);
        }
    }

    @Test
    @DisplayName("2. 验证 HiDPI 等比黑边视口逆映射、X11 Keysym 转换及 16/8-bit 弱网像素格式解码")
    void testViewportLetterboxKeysymAndLowBandwidthPixelFormats() {
        // 1920x1080 远端桌面渲染在 1920x1200 本地画布上，上下各留 60px 黑边
        Rectangle vp = VncKeysymMapper.computeViewportRect(1920, 1200, 1920, 1080, true);
        assertEquals(new Rectangle(0, 60, 1920, 1080), vp);

        // 画布正中心 (960, 600) 应精确映射到远端 (960, 540)
        assertEquals(new Point(960, 540), VncKeysymMapper.mapCanvasToRemotePoint(960, 600, vp, 1920, 1080));
        // 点击顶部黑边 (15, 10) 应安全钳位到远端顶边 (15, 0)
        assertEquals(new Point(15, 0), VncKeysymMapper.mapCanvasToRemotePoint(15, 10, vp, 1920, 1080));

        // 验证按键映射
        JPanel dummySrc = new JPanel();
        KeyEvent f5Event = new KeyEvent(dummySrc, KeyEvent.KEY_PRESSED, 0L, 0, KeyEvent.VK_F5, KeyEvent.CHAR_UNDEFINED);
        assertEquals(VncKeysymMapper.XK_F1 + 4, VncKeysymMapper.toX11Keysym(f5Event));

        KeyEvent enterEvent = new KeyEvent(dummySrc, KeyEvent.KEY_PRESSED, 0L, 0, KeyEvent.VK_ENTER, '\n');
        assertEquals(VncKeysymMapper.XK_RETURN, VncKeysymMapper.toX11Keysym(enterEvent));

        // 验证 RGB565 与 BGR233 纯红像素转换
        VncPixelFormat pf16 = VncPixelFormat.rgb565();
        int pureRed565 = 31 << 11;
        assertEquals(0xFFFF0000, pf16.toArgbPre(pureRed565));

        VncPixelFormat pf8 = VncPixelFormat.bgr233();
        int pureBlue233 = 3 << 6;
        assertEquals(0xFF0000FF, pf8.toArgbPre(pureBlue233));
    }

    @Test
    @DisplayName("3. 验证受管原生 RDP 启动器：SSH 隧道注入、0600 零明文密码 .rdp 配置与标签页关闭确定性销毁")
    void testNativeRdpLauncherTunnelAndCleanupLifecycle() throws Exception {
        SessionConfig rdpCfg = new SessionConfig();
        rdpCfg.setName("Prod Windows Jump");
        rdpCfg.setProtocol(SessionConfig.PROTOCOL_RDP);
        rdpCfg.setHost("10.80.1.50");
        rdpCfg.setPort(3389);
        rdpCfg.setUsername("Administrator");
        rdpCfg.setRdpDomain("BOVINI");
        rdpCfg.setPassword("SuperSecretDomainPass#2026");
        rdpCfg.setRdpResolution("1920x1080");
        rdpCfg.setRemoteDesktopColorDepth(24);
        rdpCfg.setRemoteDesktopClipboardSync(true);

        ResolvedEndpoint mockTunneledEndpoint = new ResolvedEndpoint(
                "127.0.0.1", 53389, "10.80.1.50", 3389, true, "Bastion-HK", null, null
        );
        SshTunnelEndpointResolver stubResolver = new SshTunnelEndpointResolver() {
            @Override
            public ResolvedEndpoint resolve(SessionConfig targetConfig) {
                return mockTunneledEndpoint;
            }
        };

        AtomicReference<String> capturedRdpContent = new AtomicReference<>();
        AtomicReference<Set<PosixFilePermission>> capturedPosixPerms = new AtomicReference<>();

        NativeRdpSessionLauncher launcher = new NativeRdpSessionLauncher(stubResolver, (cmd, rdpPath) -> {
            capturedRdpContent.set(Files.readString(rdpPath, StandardCharsets.UTF_8));
            if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                capturedPosixPerms.set(Files.getPosixFilePermissions(rdpPath));
            }
            return null;
        });

        ManagedRdpSession session = launcher.launch(rdpCfg);
        Path rdpFile = session.getRdpFile();
        assertTrue(Files.exists(rdpFile), "活动会话期间临时 .rdp 文件应存在");

        String content = capturedRdpContent.get();
        assertNotNull(content);
        assertTrue(content.contains("full address:s:127.0.0.1:53389"), "应自动指向本地 SSH 隧道回环端口");
        assertTrue(content.contains("username:s:Administrator"));
        assertTrue(content.contains("domain:s:BOVINI"));
        assertTrue(content.contains("desktopwidth:i:1920"));
        assertTrue(content.contains("desktopheight:i:1080"));
        assertFalse(content.contains("SuperSecretDomainPass#2026"), ".rdp 临时文件严禁落盘任何明文口令");

        if (capturedPosixPerms.get() != null) {
            assertEquals(
                    Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                    capturedPosixPerms.get(),
                    "POSIX 系统下临时 .rdp 文件权限必须严格限制为 0600"
            );
        }

        // 验证通过 TerminalTab.close() 自动触发 AutoCloseable 清理临时 .rdp 文件与 SSH 隧道
        JPanel CloseableWrapper = new CloseableDesktopStub(session);
        TerminalTab tab = new TerminalTab("Prod Windows Jump", rdpCfg, CloseableWrapper, false);
        tab.close();

        assertFalse(Files.exists(rdpFile), "关闭标签页后临时 .rdp 文件必须被覆写并彻底删除");
        assertTrue(mockTunneledEndpoint.isClosed(), "关闭标签页后底层 SSH 跳板隧道端点必须确定性关闭");
    }

    @Test
    @DisplayName("4. 验证 VNC / RDP 标签页自动隐藏底部命令输入栏，而 SSH / 串口标签页正常显示")
    void testBottomCommandBarHiddenForRemoteDesktopTabs() {
        SessionConfig vncCfg = new SessionConfig();
        vncCfg.setProtocol(SessionConfig.PROTOCOL_VNC);
        vncCfg.setHost("192.168.1.10");

        SessionConfig rdpCfg = new SessionConfig();
        rdpCfg.setProtocol(SessionConfig.PROTOCOL_RDP);
        rdpCfg.setHost("192.168.1.20");

        SessionConfig sshCfg = new SessionConfig();
        sshCfg.setProtocol(SessionConfig.PROTOCOL_SSH);
        sshCfg.setHost("192.168.1.30");

        SessionConfig serialCfg = new SessionConfig();
        serialCfg.setProtocol(SessionConfig.PROTOCOL_SERIAL);
        serialCfg.setSerialPortName("/dev/cu.usbserial-01");

        assertFalse(TerminalAreaController.supportsCommandBottomBar(new TerminalTab("VNC", vncCfg)),
                "VNC 远程桌面标签页应自动隐藏底部命令输入栏");
        assertFalse(TerminalAreaController.supportsCommandBottomBar(new TerminalTab("RDP", rdpCfg)),
                "RDP 远程桌面标签页应自动隐藏底部命令输入栏");
        assertTrue(TerminalAreaController.supportsCommandBottomBar(new TerminalTab("SSH", sshCfg)),
                "SSH 终端标签页应保留底部命令输入栏");
        assertTrue(TerminalAreaController.supportsCommandBottomBar(new TerminalTab("Serial", serialCfg)),
                "串口调试标签页应保留底部命令输入栏");
    }

    @Test
    @DisplayName("5. 验证 DesktopSize 变更触发非增量全量刷新、enqueueTypeText Shift 序列与触控板点击保持间隔")
    void testDesktopSizeFullRefreshTypeTextAndTapHoldSpacing() throws Exception {
        CountDownLatch resizedLatch = new CountDownLatch(1);
        CountDownLatch fullRefreshAfterResizeLatch = new CountDownLatch(1);
        CountDownLatch inputSequenceDoneLatch = new CountDownLatch(1);

        List<String> keyEvents = new ArrayList<>();
        List<int[]> pointerEvents = new ArrayList<>();
        List<Long> pointerNanos = new ArrayList<>();

        try (ServerSocket serverSocket = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))) {
            int port = serverSocket.getLocalPort();

            Thread mockServer = Thread.ofVirtual().start(() -> {
                try (Socket sock = serverSocket.accept();
                     DataInputStream dis = new DataInputStream(sock.getInputStream());
                     DataOutputStream dos = new DataOutputStream(sock.getOutputStream())) {

                    dos.write("RFB 003.008\n".getBytes(StandardCharsets.US_ASCII));
                    dos.flush();
                    dis.readFully(new byte[12]);

                    // Security: None (1)
                    dos.writeByte(1);
                    dos.writeByte(RfbVncClient.SEC_NONE);
                    dos.flush();
                    dis.readUnsignedByte();
                    dos.writeInt(0);
                    dos.flush();

                    // ClientInit & ServerInit (64x48)
                    dis.readUnsignedByte();
                    dos.writeShort(64);
                    dos.writeShort(48);
                    VncPixelFormat.rgb888().writeTo(dos);
                    byte[] title = "Ubuntu-GNOME".getBytes(StandardCharsets.UTF_8);
                    dos.writeInt(title.length);
                    dos.write(title);
                    dos.flush();

                    readExpectedClientHandshakeMessages(dis);

                    // 下发 DesktopSize (-223) 变更到 128x96
                    dos.writeByte(0);
                    dos.writeByte(0);
                    dos.writeShort(1);
                    dos.writeShort(0);
                    dos.writeShort(0);
                    dos.writeShort(128);
                    dos.writeShort(96);
                    dos.writeInt(RfbVncClient.ENCODING_DESKTOP_SIZE);
                    dos.flush();

                    while (!sock.isClosed()) {
                        int msg = dis.readUnsignedByte();
                        if (msg == 3) {
                            int incremental = dis.readUnsignedByte();
                            dis.readUnsignedShort();
                            dis.readUnsignedShort();
                            int w = dis.readUnsignedShort();
                            int h = dis.readUnsignedShort();
                            if (incremental == 0 && w == 128 && h == 96) {
                                fullRefreshAfterResizeLatch.countDown();
                            }
                        } else if (msg == 4) {
                            int down = dis.readUnsignedByte();
                            dis.readUnsignedShort();
                            int ks = dis.readInt();
                            keyEvents.add((down == 1 ? "D:" : "U:") + Integer.toHexString(ks));
                            if (keyEvents.size() == 12) {
                                inputSequenceDoneLatch.countDown();
                                break;
                            }
                        } else if (msg == 5) {
                            int mask = dis.readUnsignedByte();
                            int px = dis.readUnsignedShort();
                            int py = dis.readUnsignedShort();
                            pointerEvents.add(new int[]{mask, px, py});
                            pointerNanos.add(System.nanoTime());
                        }
                    }
                } catch (Exception ignored) {
                    // 测试结束关闭连接
                }
            });

            SessionConfig vncCfg = new SessionConfig();
            vncCfg.setName("Ubuntu VNC");
            vncCfg.setProtocol(SessionConfig.PROTOCOL_VNC);
            vncCfg.setHost("127.0.0.1");
            vncCfg.setPort(port);

            try (RfbVncClient client = new RfbVncClient(vncCfg)) {
                client.setDirtyRectListener(new RfbVncClient.DirtyRectListener() {
                    @Override
                    public void onDirtyRect(int x, int y, int width, int height) {
                    }

                    @Override
                    public void onDesktopResized(int newWidth, int newHeight) {
                        if (newWidth == 128 && newHeight == 96) {
                            resizedLatch.countDown();
                        }
                    }
                });
                client.connect();

                assertTrue(resizedLatch.await(3, TimeUnit.SECONDS), "应收到 DesktopSize 变更通知");
                assertTrue(fullRefreshAfterResizeLatch.await(3, TimeUnit.SECONDS),
                        "DesktopSize 变更后必须请求非增量 (incremental=0) 全量帧缓冲刷新");

                // 连续高频悬停后立刻点击并松开，验证点击精准送达且 Press->Release 具备最小保持间隔
                for (int i = 0; i < 20; i++) {
                    client.enqueuePointerMove(10 + i, 20 + i);
                }
                client.enqueuePointerEvent(1, 64, 48);
                client.enqueuePointerEvent(0, 64, 48);

                // 模拟锁屏密码逐字键入 "Ab!\n"（含大写 Shift、小写、符号 Shift、回车）
                client.enqueueTypeText("Ab!\n");

                assertTrue(inputSequenceDoneLatch.await(5, TimeUnit.SECONDS), "应按 FIFO 顺序完整送达逐字键入事件");
                assertEquals(
                        List.of(
                                "D:ffe1", "D:41", "U:41", "U:ffe1",
                                "D:62", "U:62",
                                "D:ffe1", "D:21", "U:21", "U:ffe1",
                                "D:ff0d", "U:ff0d"
                        ),
                        keyEvents,
                        "enqueueTypeText 必须按精确 Shift 包裹顺序发送 X11 Keysym"
                );
                assertTrue(pointerEvents.size() >= 2, "至少应收到按下与抬起两个离散指针事件");
                int pressIdx = -1;
                int releaseIdx = -1;
                for (int i = 0; i < pointerEvents.size(); i++) {
                    int[] pe = pointerEvents.get(i);
                    if (pe[0] == 1 && pe[1] == 64 && pe[2] == 48 && pressIdx < 0) {
                        pressIdx = i;
                    } else if (pressIdx >= 0 && pe[0] == 0 && pe[1] == 64 && pe[2] == 48) {
                        releaseIdx = i;
                        break;
                    }
                }
                assertTrue(pressIdx >= 0 && releaseIdx > pressIdx, "Press(1,64,48) 必须严格先于 Release(0,64,48)");
                long holdMs = TimeUnit.NANOSECONDS.toMillis(pointerNanos.get(releaseIdx) - pointerNanos.get(pressIdx));
                assertTrue(holdMs >= 8L, "快速触控板轻点应具备最小按压保持间隔，实际=" + holdMs + "ms");
            }
            mockServer.join(2000);
        }

        // 验证 ShortcutManager 远程桌面焦点隔离识别
        SessionConfig cfg = new SessionConfig();
        cfg.setProtocol(SessionConfig.PROTOCOL_VNC);
        cfg.setHost("127.0.0.1");
        RemoteDesktopPanel desktopPanel = new RemoteDesktopPanel(cfg);
        JPanel child = new JPanel();
        desktopPanel.add(child);
        assertTrue(ShortcutManager.isRemoteDesktopComponent(child), "RemoteDesktopPanel 子组件应被 ShortcutManager 识别为远程桌面焦点");
        desktopPanel.close();
    }

    @Test
    @DisplayName("6. 验证 RDP 托管卡片正确渲染端点/隧道参数（无 {0}/{1} 占位符）且缺失原生客户端时准确报错并回收资源")
    void testRdpCardPlaceholderFormattingAndFailedLauncherDetection() {
        SessionConfig rdpCfg = new SessionConfig();
        rdpCfg.setName("RDP Desktop");
        rdpCfg.setProtocol(SessionConfig.PROTOCOL_RDP);
        rdpCfg.setHost("192.168.31.193");
        rdpCfg.setPort(3389);

        RemoteDesktopPanel rdpPanel = new RemoteDesktopPanel(rdpCfg);
        String desc = rdpPanel.getRdpDescriptionText();
        assertFalse(desc.contains("{0}"), "RDP 说明文案不得残留原始 {0} 占位符: " + desc);
        assertFalse(desc.contains("{1}"), "RDP 说明文案不得残留原始 {1} 占位符: " + desc);
        assertTrue(desc.contains("192.168.31.193:3389"), "RDP 说明文案必须包含目标端点: " + desc);
        rdpPanel.close();

        // 模拟 macOS 未安装 Windows App / FreeRDP 时 open 命令返回非零退出码，必须抛错并清理临时文件与隧道
        ResolvedEndpoint stubEndpoint = new ResolvedEndpoint(
                "192.168.31.193", 3389, "192.168.31.193", 3389, false, null, null, null
        );
        SshTunnelEndpointResolver stubResolver = new SshTunnelEndpointResolver() {
            @Override
            public ResolvedEndpoint resolve(SessionConfig targetConfig) {
                return stubEndpoint;
            }
        };
        AtomicReference<Path> createdRdpFile = new AtomicReference<>();
        NativeRdpSessionLauncher failingLauncher = new NativeRdpSessionLauncher(stubResolver, (cmd, rdpPath) -> {
            createdRdpFile.set(rdpPath);
            ProcessBuilder pb = new ProcessBuilder("/bin/sh", "-c", "echo 'No application knows how to open URL' >&2; exit 1");
            pb.redirectErrorStream(true);
            return pb.start();
        });

        ServerException ex = assertThrows(ServerException.class, () -> failingLauncher.launch(rdpCfg));
        assertNotNull(ex.getMessage());
        assertTrue(stubEndpoint.isClosed(), "拉起原生 RDP 失败后底层端点/隧道必须立即回收");
        assertNotNull(createdRdpFile.get());
        assertFalse(Files.exists(createdRdpFile.get()), "拉起原生 RDP 失败后临时 .rdp 文件必须立即粉碎清理");
    }

    @Test
    @DisplayName("7. 验证 FreeRDP 3 (sdl-freerdp) 采用 /args-from:stdin 零命令行明文密码、+dynamic-resolution、共享盘映射与退出监听")
    void testFreeRdp3StdinSpecAndExitCallback(@TempDir Path tempDir) {
        SessionConfig rdpCfg = new SessionConfig();
        rdpCfg.setName("Win11 Office");
        rdpCfg.setProtocol(SessionConfig.PROTOCOL_RDP);
        rdpCfg.setHost("192.168.31.193");
        rdpCfg.setPort(3389);
        rdpCfg.setUsername("Administrator");
        rdpCfg.setPassword("P@ss\nInject!");
        rdpCfg.setRdpDomain("CORP");
        rdpCfg.setRdpResolution("1920x1080");
        rdpCfg.setRemoteDesktopScaleFit(true);
        rdpCfg.setRemoteDesktopClipboardSync(true);
        Path customShareDir = tempDir.resolve("BoviniShare");
        rdpCfg.setRdpSharedDriveEnabled(true);
        rdpCfg.setRdpSharedDrivePath(customShareDir.toString());

        ResolvedEndpoint ep = new ResolvedEndpoint(
                "192.168.31.193", 3389, "192.168.31.193", 3389, false, null, null, null
        );
        LaunchSpec spec = NativeRdpSessionLauncher.buildFreeRdpLaunchSpec("/opt/homebrew/bin/sdl-freerdp", rdpCfg, ep);
        assertEquals(List.of("/opt/homebrew/bin/sdl-freerdp", "/args-from:stdin"), spec.command(),
                "FreeRDP 3 必须仅通过 /args-from:stdin 传参，严禁在进程命令行暴露密码");
        assertTrue(spec.stdinLines().contains("/v:192.168.31.193:3389"));
        assertTrue(spec.stdinLines().contains("/u:Administrator"));
        assertTrue(spec.stdinLines().contains("/d:CORP"));
        assertTrue(spec.stdinLines().contains("/p:P@ssInject!"), "密码中的换行符必须被净化以防参数注入");
        assertTrue(spec.stdinLines().stream().anyMatch(s -> s.startsWith("/smart-sizing:")),
                "macOS sdl-freerdp 必须启用 /smart-sizing:WxH 适配本机屏幕边界与 Retina 2x 缩放");
        assertFalse(spec.stdinLines().contains("+dynamic-resolution"),
                "sdl-freerdp 不得同时传递与 /smart-sizing 互斥的 +dynamic-resolution");
        assertFalse(spec.stdinLines().contains("/dynamic-resolution"));
        assertTrue(spec.stdinLines().contains("+clipboard"));
        assertTrue(spec.stdinLines().contains("/drive:BoviniShare," + customShareDir.toAbsolutePath()),
                "启用 RDP 共享盘时必须透传 /drive:BoviniShare,<path>");
        assertTrue(Files.isDirectory(customShareDir), "启用共享盘构建启动参数时应自动确保本地共享目录存在");
        assertTrue(spec.stdinLines().contains("/size:1920x1080"));
        assertTrue(spec.stdinLines().contains("/cert:tofu"));
        assertTrue(spec.stdinLines().contains("-sdl-connection-dialog"),
                "sdl-freerdp 必须附加 -sdl-connection-dialog 禁用阻塞式原生错误弹窗");
        assertTrue(spec.stdinLines().contains("/t:Win11 Office"));

        // 通过本地回环中继或 SSH 隧道连接时，TOFU 证书应绑定真实远端主机名
        ResolvedEndpoint relayedEp = new ResolvedEndpoint(
                "127.0.0.1", 54321, "192.168.31.193", 3389, false, null, null, null
        );
        LaunchSpec relayedSpec = NativeRdpSessionLauncher.buildFreeRdpLaunchSpec("/opt/homebrew/bin/sdl-freerdp", rdpCfg, relayedEp);
        assertTrue(relayedSpec.stdinLines().contains("/v:127.0.0.1:54321"));
        assertTrue(relayedSpec.stdinLines().contains("/cert:tofu,name:192.168.31.193"),
                "回环中继/隧道连接时应按真实远端主机名做 TOFU 证书绑定");
        assertTrue(relayedSpec.stdinLines().contains("-sdl-connection-dialog"));

        // 禁用共享盘后不得携带 /drive 参数
        rdpCfg.setRdpSharedDriveEnabled(false);
        LaunchSpec noDriveSpec = NativeRdpSessionLauncher.buildFreeRdpLaunchSpec("/opt/homebrew/bin/sdl-freerdp", rdpCfg, ep);
        assertTrue(noDriveSpec.stdinLines().stream().noneMatch(s -> s.startsWith("/drive:")),
                "关闭共享盘后不应再附加 /drive 参数");
        rdpCfg.setRdpSharedDriveEnabled(true);

        // 验证 15 寸 MacBook Air 逻辑可用区 (1440x840) 下默认窗口化铺满可用工作区（扣除 28pt 标题栏且不越界）
        int[] fitted = NativeRdpSessionLauncher.computeFittedLocalWindowSize(1920, 1080, new Rectangle(0, 25, 1440, 840));
        assertEquals(1440, fitted[0], "初始窗口宽度应默认贴合屏幕可用区宽度");
        assertEquals(812, fitted[1], "初始窗口高度应自动扣除 28pt 标题栏，确保底部不溢出");

        // Linux xfreerdp3 仍走 /args-from:stdin + +dynamic-resolution
        LaunchSpec linuxSpec = NativeRdpSessionLauncher.buildFreeRdpLaunchSpec("/usr/bin/xfreerdp3", rdpCfg, ep);
        assertEquals(List.of("/usr/bin/xfreerdp3", "/args-from:stdin"), linuxSpec.command());
        assertTrue(linuxSpec.stdinLines().contains("+dynamic-resolution"));
        assertTrue(linuxSpec.stdinLines().stream().noneMatch(s -> s.contains("smart-sizing")));
    }

    @Test
    @DisplayName("8. 验证 FreeRDP 根因错误提取与中文/英文友好诊断提示（防止 STATE_RUN_FAILED 覆盖 ERRCONNECT_LOGON_FAILURE）")
    void testFreeRdpRootCauseExtractionAndFriendlyDiagnostics() {
        String logonMsg = NativeRdpSessionLauncher.formatProcessExitMessage(
                134,
                "[ERROR][com.freerdp.core] - [nla_recv_pdu]: ERRCONNECT_LOGON_FAILURE [0x00020014]"
        );
        assertTrue(logonMsg.contains("ERRCONNECT_LOGON_FAILURE"), "认证失败诊断应保留根因错误码");
        assertTrue(logonMsg.contains("PIN") || logonMsg.contains("NLA"), "认证失败诊断应提示 PIN 码与 NLA 密码差异");

        String certMsg = NativeRdpSessionLauncher.formatProcessExitMessage(
                134,
                "[ERROR][com.freerdp.crypto] - Host key verification failed."
        );
        assertTrue(certMsg.contains("freerdp/server"), "证书变更诊断应指引清理 freerdp/server 缓存");

        String lockedMsg = NativeRdpSessionLauncher.formatProcessExitMessage(
                134,
                "[ERROR][com.freerdp.core] - ERRCONNECT_ACCOUNT_LOCKED_OUT"
        );
        assertTrue(lockedMsg.contains("ERRCONNECT_ACCOUNT_LOCKED_OUT"));
    }

    @Test
    @DisplayName("9. 验证伴生 SFTP 配置解析（自动复用目标主机与绑定 SSH 会话）及 SessionConfig 字段复制完整性")
    void testCompanionSftpConfigResolutionAndSessionCopy() {
        SessionConfig savedSsh = new SessionConfig();
        savedSsh.setId("ssh-win11-01");
        savedSsh.setName("Win11 OpenSSH");
        savedSsh.setProtocol(SessionConfig.PROTOCOL_SSH);
        savedSsh.setHost("192.168.20.98");
        savedSsh.setPort(2222);
        savedSsh.setUsername("MacUser");
        savedSsh.setPrivateKeyPath("/tmp/id_ed25519");

        CompanionSftpConnector connector = new CompanionSftpConnector(
                id -> "ssh-win11-01".equals(id) ? savedSsh : null,
                SshService::new
        );

        // A. 自动推导模式：继承目标主机、端口、用户名、密码与跳板机
        SessionConfig rdpAuto = new SessionConfig();
        rdpAuto.setProtocol(SessionConfig.PROTOCOL_RDP);
        rdpAuto.setName("RDP Desktop");
        rdpAuto.setHost("192.168.20.98");
        rdpAuto.setPort(3389);
        rdpAuto.setUsername("MacUser");
        rdpAuto.setPassword("secret");
        rdpAuto.setJumpSessionId("bastion-1");
        rdpAuto.setCompanionSshPort(2202);
        rdpAuto.setRdpSharedDriveEnabled(false);
        rdpAuto.setRdpSharedDrivePath("/tmp/custom-share");

        SessionConfig autoDerived = connector.resolveCompanionSshConfig(rdpAuto);
        assertNotNull(autoDerived);
        assertTrue(autoDerived.isSsh());
        assertEquals("192.168.20.98", autoDerived.getHost());
        assertEquals(2202, autoDerived.getPort());
        assertEquals("MacUser", autoDerived.getUsername());
        assertEquals("secret", autoDerived.getPassword());
        assertEquals("bastion-1", autoDerived.getJumpSessionId());

        // B. 显式绑定已有 SSH 会话模式（支持密钥认证 / 不同端口 / 不同账号）
        SessionConfig vncLinked = new SessionConfig();
        vncLinked.setProtocol(SessionConfig.PROTOCOL_VNC);
        vncLinked.setHost("10.0.0.5");
        vncLinked.setPort(5900);
        vncLinked.setCompanionSshSessionId("ssh-win11-01");

        SessionConfig linkedResolved = connector.resolveCompanionSshConfig(vncLinked);
        assertNotNull(linkedResolved);
        assertEquals("192.168.20.98", linkedResolved.getHost());
        assertEquals(2222, linkedResolved.getPort());
        assertEquals("/tmp/id_ed25519", linkedResolved.getPrivateKeyPath());

        // C. SessionConfig copy() 与 copyFrom() 完整保留伴生 SFTP 与 RDP 共享盘字段
        SessionConfig cloned = rdpAuto.copy();
        assertEquals(2202, cloned.getCompanionSshPort());
        assertFalse(cloned.isRdpSharedDriveEnabled());
        assertEquals("/tmp/custom-share", cloned.getRdpSharedDrivePath());

        SessionConfig target = new SessionConfig();
        target.applyFrom(vncLinked);
        assertEquals("ssh-win11-01", target.getCompanionSshSessionId());
    }

    @Test
    @DisplayName("10. 验证 SftpBrowserWidget 兼容 Linux POSIX 与 Windows OpenSSH SFTP 路径规范化与父目录解析")
    void testSftpBrowserWindowsAndPosixPathNormalization() {
        assertEquals("/C:/Users/MacUser", SftpBrowserWidget.normalizeRemotePath("C:\\Users\\MacUser\\"));
        assertEquals("/C:/Users/MacUser", SftpBrowserWidget.normalizeRemotePath("/C:/Users/MacUser/"));
        assertEquals("/C:/", SftpBrowserWidget.normalizeRemotePath("/C:"));
        assertEquals("/C:/", SftpBrowserWidget.normalizeRemotePath("C:\\"));
        assertEquals("/home/ops/logs", SftpBrowserWidget.normalizeRemotePath("/home/ops//logs/"));
        assertEquals("/", SftpBrowserWidget.normalizeRemotePath("/"));

        assertEquals("/C:/Users", SftpBrowserWidget.resolveParentPath("/C:/Users/MacUser"));
        assertEquals("/C:/", SftpBrowserWidget.resolveParentPath("/C:/Users"));
        assertEquals("/C:/", SftpBrowserWidget.resolveParentPath("/C:/"));
        assertEquals("/home", SftpBrowserWidget.resolveParentPath("/home/ops"));
        assertEquals("/", SftpBrowserWidget.resolveParentPath("/home"));
        assertEquals("/", SftpBrowserWidget.resolveParentPath("/"));

        assertEquals("/C:/Users/MacUser/report.zip",
                SftpBrowserWidget.resolveRemotePath("/C:/Users/MacUser", "report.zip"));
        assertEquals("/C:/file.txt",
                SftpBrowserWidget.resolveRemotePath("/C:/", "file.txt"));
        assertEquals("/tmp/a.txt",
                SftpBrowserWidget.resolveRemotePath("/tmp/", "a.txt"));
    }

    @Test
    @DisplayName("11. 验证 RDP 共享盘递归复制文件/嵌套文件夹/压缩包、防自复制环路与 .rdp 文件 drivestoredirect 开关")
    void testRdpSharedDriveRecursiveCopyAndRdpFileDirective(@TempDir Path tempDir) throws Exception {
        Path sourceRoot = tempDir.resolve("src");
        Path nestedDir = sourceRoot.resolve("deploy-bundle").resolve("conf");
        Files.createDirectories(nestedDir);
        Path singleFile = sourceRoot.resolve("notes.txt");
        Path archiveFile = sourceRoot.resolve("release.zip");
        Path nestedFile = nestedDir.resolve("app.yml");
        Files.writeString(singleFile, "hello rdp", StandardCharsets.UTF_8);
        Files.write(archiveFile, new byte[]{0x50, 0x4B, 0x03, 0x04});
        Files.writeString(nestedFile, "port: 8080", StandardCharsets.UTF_8);

        Path sharedDir = tempDir.resolve("BoviniShare");
        int copied = NativeRdpSessionLauncher.copyItemsToSharedDrive(
                List.of(singleFile.toFile(), archiveFile.toFile(), sourceRoot.resolve("deploy-bundle").toFile()),
                sharedDir
        );
        assertEquals(3, copied);
        assertEquals("hello rdp", Files.readString(sharedDir.resolve("notes.txt"), StandardCharsets.UTF_8));
        assertTrue(Files.exists(sharedDir.resolve("release.zip")));
        assertEquals("port: 8080", Files.readString(
                sharedDir.resolve("deploy-bundle").resolve("conf").resolve("app.yml"), StandardCharsets.UTF_8));

        // 防止把包含 sharedDir 的父目录拖入 sharedDir 造成无限递归死循环
        assertThrows(IOException.class, () ->
                NativeRdpSessionLauncher.copyItemsToSharedDrive(List.of(tempDir.toFile()), sharedDir));

        // 验证 .rdp 文件中 drivestoredirect:s:* 随 rdpSharedDriveEnabled 联动
        SessionConfig rdpCfg = new SessionConfig();
        rdpCfg.setProtocol(SessionConfig.PROTOCOL_RDP);
        rdpCfg.setHost("192.168.20.98");
        rdpCfg.setPort(3389);
        rdpCfg.setRdpSharedDriveEnabled(true);
        assertTrue(NativeRdpSessionLauncher.buildRdpFileContent(rdpCfg, "192.168.20.98", 3389).contains("drivestoredirect:s:*"));
        rdpCfg.setRdpSharedDriveEnabled(false);
        assertFalse(NativeRdpSessionLauncher.buildRdpFileContent(rdpCfg, "192.168.20.98", 3389).contains("drivestoredirect:s:*"));
    }

    @Test
    @DisplayName("12. 验证 RemoteDesktopPanel 拖拽解析 (FileList & file:// URI) 及无 SSH 时 RDP 共享盘零配置回退传输")
    void testRemoteDesktopDragDropExtractionAndRdpSharedDriveFallback(@TempDir Path tempDir) throws Exception {
        Path docFile = tempDir.resolve("archive.tar.gz");
        Files.writeString(docFile, "tar-bytes", StandardCharsets.UTF_8);

        // A. javaFileListFlavor 解析
        Transferable fileListTransferable = new Transferable() {
            @Override
            public DataFlavor[] getTransferDataFlavors() {
                return new DataFlavor[]{DataFlavor.javaFileListFlavor};
            }

            @Override
            public boolean isDataFlavorSupported(DataFlavor flavor) {
                return DataFlavor.javaFileListFlavor.equals(flavor);
            }

            @Override
            public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
                if (DataFlavor.javaFileListFlavor.equals(flavor)) {
                    return List.of(docFile.toFile());
                }
                throw new UnsupportedFlavorException(flavor);
            }
        };
        List<File> extractedA = RemoteDesktopPanel.extractDroppedFiles(fileListTransferable);
        assertEquals(1, extractedA.size());
        assertEquals(docFile.toFile(), extractedA.get(0));

        // B. Linux/跨桌面 file:// URI 列表解析
        Transferable uriListTransferable = new Transferable() {
            @Override
            public DataFlavor[] getTransferDataFlavors() {
                return new DataFlavor[]{DataFlavor.stringFlavor};
            }

            @Override
            public boolean isDataFlavorSupported(DataFlavor flavor) {
                return DataFlavor.stringFlavor.equals(flavor);
            }

            @Override
            public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
                if (DataFlavor.stringFlavor.equals(flavor)) {
                    return docFile.toUri() + "\r\n# comment line\r\n";
                }
                throw new UnsupportedFlavorException(flavor);
            }
        };
        List<File> extractedB = RemoteDesktopPanel.extractDroppedFiles(uriListTransferable);
        assertEquals(1, extractedB.size());
        assertEquals(docFile.toFile(), extractedB.get(0));

        // C. RDP 未连通伴生 SSH 时，拖入文件自动零配置回退至 RDP 本地共享目录
        Path shareDir = tempDir.resolve("rdp-share");
        SessionConfig rdpCfg = new SessionConfig();
        rdpCfg.setProtocol(SessionConfig.PROTOCOL_RDP);
        rdpCfg.setName("Win11 RDP");
        rdpCfg.setHost("192.168.20.98");
        rdpCfg.setPort(3389);
        rdpCfg.setRdpSharedDriveEnabled(true);
        rdpCfg.setRdpSharedDrivePath(shareDir.toString());

        RemoteDesktopPanel panel = new RemoteDesktopPanel(rdpCfg);
        try {
            assertTrue(panel.handleDroppedFiles(List.of(docFile.toFile())));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            Path copiedTarget = shareDir.resolve("archive.tar.gz");
            while (!Files.exists(copiedTarget) && System.nanoTime() < deadline) {
                Thread.sleep(25);
            }
            assertTrue(Files.exists(copiedTarget), "无 SSH 伴生通道时，拖入 RDP 的文件应自动复制到共享盘目录");
            assertEquals("tar-bytes", Files.readString(copiedTarget, StandardCharsets.UTF_8));
        } finally {
            panel.close();
        }
    }

    @Test
    @DisplayName("12. 验证 LocalTcpLoopbackRelay 双向转发与关闭回收，以及 FreeRDP 正常关闭退出码识别")
    void testLocalTcpLoopbackRelayAndNormalDisconnectClassification() throws Exception {
        // A. 验证双向透明 TCP 回环中继转发与关闭回收
        try (ServerSocket echoServer = new ServerSocket(0, 4, InetAddress.getLoopbackAddress())) {
            Thread echoThread = Thread.ofVirtual().start(() -> {
                try (Socket s = echoServer.accept()) {
                    byte[] buf = new byte[64];
                    int n = s.getInputStream().read(buf);
                    if (n > 0) {
                        s.getOutputStream().write(buf, 0, n);
                        s.getOutputStream().flush();
                    }
                } catch (IOException ignored) {
                }
            });

            LocalTcpLoopbackRelay relay = LocalTcpLoopbackRelay.start("127.0.0.1", echoServer.getLocalPort());
            try {
                assertEquals("127.0.0.1", relay.getLocalHost());
                assertTrue(relay.getLocalPort() > 0);
                assertFalse(relay.isClosed());

                try (Socket client = new Socket(relay.getLocalHost(), relay.getLocalPort())) {
                    byte[] payload = "RDP-TPKT-PROBE".getBytes(StandardCharsets.UTF_8);
                    client.getOutputStream().write(payload);
                    client.getOutputStream().flush();
                    byte[] echoed = client.getInputStream().readNBytes(payload.length);
                    assertEquals("RDP-TPKT-PROBE", new String(echoed, StandardCharsets.UTF_8));
                }
                echoThread.join(2_000L);
            } finally {
                relay.close();
            }
            assertTrue(relay.isClosed(), "关闭中继器后状态必须置为 closed");
        }

        // B. 验证 FreeRDP 正常用户关闭窗口（0 / 12 / 145+ERRCONNECT_CONNECT_CANCELLED）不会被误报为连接异常
        assertTrue(NativeRdpSessionLauncher.isNormalUserDisconnect(0, ""));
        assertTrue(NativeRdpSessionLauncher.isNormalUserDisconnect(12, ""));
        assertTrue(NativeRdpSessionLauncher.isNormalUserDisconnect(
                145,
                "[ERROR][com.freerdp.core] - [abortConnect]: ERRCONNECT_CONNECT_CANCELLED [0x0002000B]"
        ));
        assertFalse(NativeRdpSessionLauncher.isNormalUserDisconnect(
                141,
                "[ERROR][com.freerdp.core] - [get_next_addrinfo]: ERRCONNECT_CONNECT_FAILED [0x00020006]"
        ));
        assertFalse(NativeRdpSessionLauncher.isNormalUserDisconnect(
                145,
                "[ERROR][com.freerdp.core] - ERRCONNECT_CONNECT_FAILED and ERRCONNECT_CONNECT_CANCELLED"
        ));
    }

    private static void readExpectedClientHandshakeMessages(DataInputStream dis) throws Exception {
        for (int i = 0; i < 3; i++) {
            int msg = dis.readUnsignedByte();
            if (msg == 0) {
                dis.skipBytes(3);
                VncPixelFormat.readFrom(dis);
            } else if (msg == 2) {
                dis.readUnsignedByte();
                int n = dis.readUnsignedShort();
                dis.skipBytes(n * 4);
            } else if (msg == 3) {
                dis.skipBytes(9);
            }
        }
    }

    private static final class CloseableDesktopStub extends JPanel implements AutoCloseable {
        private final ManagedRdpSession delegate;

        CloseableDesktopStub(ManagedRdpSession delegate) {
            this.delegate = delegate;
        }

        @Override
        public void close() {
            delegate.close();
        }
    }
}
