package com.jgl.bovinishell.remotedesktop;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.remotedesktop.SshTunnelEndpointResolver.ResolvedEndpoint;
import com.jgl.bovinishell.remotedesktop.rdp.NativeRdpSessionLauncher;
import com.jgl.bovinishell.remotedesktop.rdp.NativeRdpSessionLauncher.ManagedRdpSession;
import com.jgl.bovinishell.remotedesktop.vnc.RfbVncClient;
import com.jgl.bovinishell.remotedesktop.vnc.VncKeysymMapper;
import com.jgl.bovinishell.remotedesktop.vnc.VncPixelFormat;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.JPanel;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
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
