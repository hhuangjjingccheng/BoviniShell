package com.jgl.bovinishell.remotedesktop.vnc;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.remotedesktop.SshTunnelEndpointResolver;
import com.jgl.bovinishell.remotedesktop.SshTunnelEndpointResolver.ResolvedEndpoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * 纯 Java 21 零外部依赖 RFB 3.3 / 3.7 / 3.8 嵌入式 VNC 协议客户端。
 * <p>
 * 架构核心保证：
 * <ul>
 *   <li><b>零 GC 抖动帧缓冲</b>：整个连接生命周期仅分配单张 {@code BufferedImage.TYPE_INT_ARGB_PRE} 离屏缓冲，
 *       所有增量脏矩形直接解码写入底层 {@code DataBufferInt} {@code int[]} 数组（仅在服务端下发 DesktopSize 变更时重分配）；</li>
 *   <li><b>Java 21 虚拟线程友好</b>：读帧循环运行于 {@link AppExecutors#virtualIo()}，写通道全部采用 {@link ReentrantLock} 互斥；</li>
 *   <li><b>多编码与弱网自适应</b>：支持 {@code Raw (0)}、{@code CopyRect (1)}、{@code RRE (2)}、{@code Hextile (5)}、
 *       {@code ZRLE (16)} 与 {@code DesktopSize (-223)} 伪编码，以及 24/16/8-bit 像素位深协商；</li>
 *   <li><b>自动 SSH 跳板穿透</b>：当配置 {@code jumpSessionId} 时自动通过 {@link SshTunnelEndpointResolver} 建立本地安全隧道。</li>
 * </ul>
 */
public class RfbVncClient implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(RfbVncClient.class);

    public static final int SEC_INVALID = 0;
    public static final int SEC_NONE = 1;
    public static final int SEC_VNC_AUTH = 2;

    public static final int ENCODING_RAW = 0;
    public static final int ENCODING_COPYRECT = 1;
    public static final int ENCODING_RRE = 2;
    public static final int ENCODING_HEXTILE = 5;
    public static final int ENCODING_ZRLE = 16;
    public static final int ENCODING_DESKTOP_SIZE = -223;

    private static final int CLIENT_SET_PIXEL_FORMAT = 0;
    private static final int CLIENT_SET_ENCODINGS = 2;
    private static final int CLIENT_FB_UPDATE_REQUEST = 3;
    private static final int CLIENT_KEY_EVENT = 4;
    private static final int CLIENT_POINTER_EVENT = 5;
    private static final int CLIENT_CUT_TEXT = 6;

    private static final int SERVER_FB_UPDATE = 0;
    private static final int SERVER_SET_COLOR_MAP = 1;
    private static final int SERVER_BELL = 2;
    private static final int SERVER_CUT_TEXT = 3;

    private static final int CONNECT_TIMEOUT_MS = 12_000;
    private static final int MAX_REASON_LEN = 4096;
    private static final int MAX_CUT_TEXT_LEN = 256 * 1024;
    private static final int MAX_ZRLE_COMPRESSED_LEN = 16 * 1024 * 1024;
    private static final long HOVER_COALESCE_NS = 16_000_000L; // ~60Hz 悬停合并节流，防止触控板高刷风暴
    private static final long CLICK_HOLD_MIN_NS = 12_000_000L; // 触控板轻点 Press->Release 最小保持间隔，防止 X11/GNOME 吞点击
    private static final long TYPE_CHAR_DELAY_MS = 6L;
    private static final int MAX_TYPE_TEXT_LEN = 2048;

    public interface DirtyRectListener {
        void onDirtyRect(int x, int y, int width, int height);

        default void onDesktopResized(int newWidth, int newHeight) {
        }
    }

    private final SessionConfig config;
    private final SshTunnelEndpointResolver tunnelResolver;
    private final ReentrantLock writeLock = new ReentrantLock();
    private final ReentrantLock framebufferLock = new ReentrantLock();
    private final LinkedBlockingQueue<Runnable> outboundQueue = new LinkedBlockingQueue<>(4096);
    private final AtomicReference<int[]> pendingHoverMove = new AtomicReference<>();
    private final AtomicBoolean hoverDrainScheduled = new AtomicBoolean(false);
    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicInteger framebufferAllocationCount = new AtomicInteger(0);

    private ResolvedEndpoint resolvedEndpoint;
    private Socket socket;
    private DataInputStream in;
    private DataOutputStream out;
    private Inflater zrleInflater;

    private volatile int protocolMinorVersion = 8;
    private volatile int negotiatedSecurityType = SEC_NONE;
    private volatile String desktopName = "";
    private volatile int framebufferWidth;
    private volatile int framebufferHeight;
    private volatile VncPixelFormat activePixelFormat = VncPixelFormat.rgb888();
    private volatile BufferedImage framebuffer;
    private volatile int[] framebufferPixels;
    private volatile long lastFrameUpdateNanos;
    private long lastHoverSentNanos;
    private long lastButtonPressNanos;
    private int lastSentButtonMask;

    private volatile DirtyRectListener dirtyRectListener;
    private volatile Consumer<String> serverClipboardListener;
    private volatile Consumer<Throwable> disconnectListener;

    public RfbVncClient(SessionConfig config) {
        this(config, new SshTunnelEndpointResolver());
    }

    public RfbVncClient(SessionConfig config, SshTunnelEndpointResolver tunnelResolver) {
        this.config = config;
        this.tunnelResolver = tunnelResolver != null ? tunnelResolver : new SshTunnelEndpointResolver();
    }

    public void setDirtyRectListener(DirtyRectListener dirtyRectListener) {
        this.dirtyRectListener = dirtyRectListener;
    }

    public void setServerClipboardListener(Consumer<String> serverClipboardListener) {
        this.serverClipboardListener = serverClipboardListener;
    }

    public void setDisconnectListener(Consumer<Throwable> disconnectListener) {
        this.disconnectListener = disconnectListener;
    }

    /**
     * 同步完成 SSH 跳板隧道解析、TCP 建连、RFB 版本协商、安全鉴权与 ServerInit 帧缓冲初始化，随后启动后台虚拟线程持续拉帧。
     */
    public void connect() throws ServerException {
        if (closed.get()) {
            throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR, "VNC client has already been closed");
        }
        try {
            resolvedEndpoint = tunnelResolver.resolve(config);
            socket = new Socket();
            socket.setTcpNoDelay(true);
            socket.setKeepAlive(true);
            socket.setReceiveBufferSize(256 * 1024);
            socket.connect(
                    new InetSocketAddress(resolvedEndpoint.getConnectHost(), resolvedEndpoint.getConnectPort()),
                    CONNECT_TIMEOUT_MS
            );

            in = new DataInputStream(new BufferedInputStream(socket.getInputStream(), 64 * 1024));
            out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream(), 16 * 1024));
            zrleInflater = new Inflater();

            negotiateProtocolVersion();
            negotiateSecurity();
            performInitialization();

            connected.set(true);
            lastFrameUpdateNanos = System.nanoTime();
            log.info("VNC connected: endpoint={}:{}, rfb=3.{}, security={}, desktop=[{}], size={}x{}, pixelFormat={}bpp",
                    resolvedEndpoint.getConnectHost(),
                    resolvedEndpoint.getConnectPort(),
                    protocolMinorVersion,
                    negotiatedSecurityType,
                    desktopName,
                    framebufferWidth,
                    framebufferHeight,
                    activePixelFormat.bitsPerPixel());
            requestFramebufferUpdate(false, 0, 0, framebufferWidth, framebufferHeight);

            AppExecutors.virtualIo().execute(this::outboundWriteLoop);
            AppExecutors.virtualIo().execute(this::frameReceiveLoop);
        } catch (ServerException se) {
            close();
            throw se;
        } catch (Exception ex) {
            close();
            throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                    "VNC connection failed: " + ex.getMessage(), ex);
        }
    }

    private void negotiateProtocolVersion() throws IOException, ServerException {
        byte[] verBytes = new byte[12];
        in.readFully(verBytes);
        String serverVer = new String(verBytes, StandardCharsets.US_ASCII);
        if (!serverVer.startsWith("RFB ")) {
            throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                    "Invalid RFB server banner: " + serverVer.strip());
        }
        int parsedMinor = 8;
        try {
            parsedMinor = Integer.parseInt(serverVer.substring(8, 11).trim());
        } catch (Exception ex) {
            log.debug("Fallback RFB minor version for banner [{}]: {}", serverVer.strip(), ex.getMessage());
        }
        if (parsedMinor >= 8) {
            protocolMinorVersion = 8;
        } else if (parsedMinor == 7) {
            protocolMinorVersion = 7;
        } else {
            protocolMinorVersion = 3;
        }
        String clientBanner = String.format("RFB 003.%03d\n", protocolMinorVersion);
        out.write(clientBanner.getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }

    private void negotiateSecurity() throws IOException, ServerException {
        int chosenType;
        if (protocolMinorVersion == 3) {
            int serverType = in.readInt();
            if (serverType == SEC_INVALID) {
                throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                        "VNC server rejected connection: " + readReasonString());
            }
            chosenType = serverType;
        } else {
            int count = in.readUnsignedByte();
            if (count == 0) {
                throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                        "VNC security handshake failed: " + readReasonString());
            }
            byte[] types = new byte[count];
            in.readFully(types);
            chosenType = selectSupportedSecurityType(types);
            if (chosenType < 0) {
                throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                        "Unsupported VNC security types offered by server: " + Arrays.toString(types));
            }
            out.writeByte(chosenType);
            out.flush();
        }

        negotiatedSecurityType = chosenType;
        if (chosenType == SEC_VNC_AUTH) {
            String pwd = config.getPassword() != null ? config.getPassword() : "";
            byte[] challenge = new byte[16];
            in.readFully(challenge);
            byte[] response = encryptVncDesChallenge(pwd, challenge);
            out.write(response);
            out.flush();
        } else if (chosenType != SEC_NONE) {
            throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                    "Unsupported VNC security type: " + chosenType);
        }

        if (protocolMinorVersion >= 8 || chosenType == SEC_VNC_AUTH) {
            int status = in.readInt();
            if (status != 0) {
                String reason = protocolMinorVersion >= 8 ? readReasonString() : "Authentication failed";
                throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                        "VNC authentication failed: " + reason);
            }
        }
    }

    private int selectSupportedSecurityType(byte[] offered) {
        boolean hasPassword = config.getPassword() != null && !config.getPassword().isEmpty();
        if (hasPassword) {
            for (byte b : offered) {
                if ((b & 0xFF) == SEC_VNC_AUTH) {
                    return SEC_VNC_AUTH;
                }
            }
        }
        for (byte b : offered) {
            if ((b & 0xFF) == SEC_NONE) {
                return SEC_NONE;
            }
        }
        for (byte b : offered) {
            if ((b & 0xFF) == SEC_VNC_AUTH) {
                return SEC_VNC_AUTH;
            }
        }
        return -1;
    }

    private void performInitialization() throws IOException, ServerException {
        // ClientInit: shared-flag = 1 (允许与远程其他控制台共享桌面)
        out.writeByte(1);
        out.flush();

        int width = in.readUnsignedShort();
        int height = in.readUnsignedShort();
        if (width <= 0 || height <= 0 || width > 16384 || height > 16384) {
            throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                    "Illegal VNC framebuffer dimensions: " + width + "x" + height);
        }
        VncPixelFormat.readFrom(in); // 消费服务端默认像素格式，紧接着由客户端显式下发协商像素格式
        int nameLen = in.readInt();
        if (nameLen < 0 || nameLen > MAX_REASON_LEN) {
            throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                    "Illegal VNC desktop name length: " + nameLen);
        }
        byte[] nameBytes = new byte[nameLen];
        in.readFully(nameBytes);
        this.desktopName = new String(nameBytes, StandardCharsets.UTF_8);

        allocateOrResizeFramebuffer(width, height);

        this.activePixelFormat = VncPixelFormat.forColorDepth(config.getRemoteDesktopColorDepth());
        sendSetPixelFormat(activePixelFormat);
        sendSetEncodings(new int[]{
                ENCODING_ZRLE,
                ENCODING_HEXTILE,
                ENCODING_COPYRECT,
                ENCODING_RRE,
                ENCODING_RAW,
                ENCODING_DESKTOP_SIZE
        });
    }

    private void allocateOrResizeFramebuffer(int width, int height) {
        framebufferLock.lock();
        try {
            if (framebuffer != null && framebufferWidth == width && framebufferHeight == height) {
                return;
            }
            BufferedImage newImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE);
            int[] pixels = ((DataBufferInt) newImage.getRaster().getDataBuffer()).getData();
            Arrays.fill(pixels, 0xFF121417);
            this.framebuffer = newImage;
            this.framebufferPixels = pixels;
            this.framebufferWidth = width;
            this.framebufferHeight = height;
            this.framebufferAllocationCount.incrementAndGet();
        } finally {
            framebufferLock.unlock();
        }
    }

    private void frameReceiveLoop() {
        Throwable fatalError = null;
        try {
            while (!closed.get() && connected.get()) {
                int msgType = in.readUnsignedByte();
                switch (msgType) {
                    case SERVER_FB_UPDATE -> handleFramebufferUpdate();
                    case SERVER_SET_COLOR_MAP -> skipSetColorMapEntries();
                    case SERVER_BELL -> log.debug("Received VNC Bell signal from [{}]", desktopName);
                    case SERVER_CUT_TEXT -> handleServerCutText();
                    default -> throw new IOException("Unknown RFB server message type: " + msgType);
                }
            }
        } catch (EOFException eof) {
            if (!closed.get()) {
                fatalError = eof;
            }
        } catch (Throwable ex) {
            if (!closed.get()) {
                fatalError = ex;
                log.warn("VNC frame loop ended for [{}]: {}", desktopName, ex.getMessage());
            }
        } finally {
            boolean wasConnected = connected.getAndSet(false);
            if (wasConnected && !closed.get()) {
                Consumer<Throwable> listener = disconnectListener;
                if (listener != null) {
                    listener.accept(fatalError);
                }
            }
        }
    }

    private void handleFramebufferUpdate() throws IOException {
        in.readUnsignedByte(); // padding
        int numRects = in.readUnsignedShort();
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = 0;
        int maxY = 0;
        boolean hasPixelUpdate = false;
        boolean desktopResized = false;

        for (int i = 0; i < numRects; i++) {
            int rx = in.readUnsignedShort();
            int ry = in.readUnsignedShort();
            int rw = in.readUnsignedShort();
            int rh = in.readUnsignedShort();
            int encoding = in.readInt();

            if (encoding == ENCODING_DESKTOP_SIZE) {
                if (rw > 0 && rh > 0 && rw <= 16384 && rh <= 16384) {
                    allocateOrResizeFramebuffer(rw, rh);
                    desktopResized = true;
                    DirtyRectListener listener = dirtyRectListener;
                    if (listener != null) {
                        listener.onDesktopResized(rw, rh);
                    }
                }
                continue;
            }

            if (rw == 0 || rh == 0) {
                continue;
            }

            switch (encoding) {
                case ENCODING_RAW -> decodeRawRect(rx, ry, rw, rh);
                case ENCODING_COPYRECT -> decodeCopyRect(rx, ry, rw, rh);
                case ENCODING_RRE -> decodeRreRect(rx, ry, rw, rh);
                case ENCODING_HEXTILE -> decodeHextileRect(rx, ry, rw, rh);
                case ENCODING_ZRLE -> decodeZrleRect(rx, ry, rw, rh);
                default -> throw new IOException("Unsupported RFB rectangle encoding: " + encoding);
            }

            minX = Math.min(minX, rx);
            minY = Math.min(minY, ry);
            maxX = Math.max(maxX, rx + rw);
            maxY = Math.max(maxY, ry + rh);
            hasPixelUpdate = true;
        }

        lastFrameUpdateNanos = System.nanoTime();
        if (hasPixelUpdate) {
            DirtyRectListener listener = dirtyRectListener;
            if (listener != null) {
                listener.onDirtyRect(minX, minY, Math.max(1, maxX - minX), Math.max(1, maxY - minY));
            }
        }

        if (connected.get() && !closed.get()) {
            // RFC 6143 §7.8.2：桌面尺寸变化重分配帧缓冲后必须请求非增量全量刷新，避免未更新区域残留空白
            requestFramebufferUpdate(!desktopResized, 0, 0, framebufferWidth, framebufferHeight);
        }
    }

    private void decodeRawRect(int rx, int ry, int rw, int rh) throws IOException {
        VncPixelFormat pf = activePixelFormat;
        int bpp = pf.bytesPerPixel();
        byte[] rowBuf = new byte[rw * bpp];

        framebufferLock.lock();
        try {
            int fbW = framebufferWidth;
            int fbH = framebufferHeight;
            int[] pixels = framebufferPixels;
            for (int row = 0; row < rh; row++) {
                in.readFully(rowBuf);
                int py = ry + row;
                if (py < 0 || py >= fbH) {
                    continue;
                }
                int rowOffset = py * fbW;
                int limitW = Math.min(rw, fbW - rx);
                for (int col = 0; col < limitW; col++) {
                    int px = rx + col;
                    if (px >= 0) {
                        pixels[rowOffset + px] = pf.decodePixel(rowBuf, col * bpp);
                    }
                }
            }
        } finally {
            framebufferLock.unlock();
        }
    }

    private void decodeCopyRect(int dstX, int dstY, int rw, int rh) throws IOException {
        int srcX = in.readUnsignedShort();
        int srcY = in.readUnsignedShort();

        framebufferLock.lock();
        try {
            int fbW = framebufferWidth;
            int fbH = framebufferHeight;
            int[] pixels = framebufferPixels;
            int clampedW = Math.min(rw, Math.min(fbW - dstX, fbW - srcX));
            int clampedH = Math.min(rh, Math.min(fbH - dstY, fbH - srcY));
            if (clampedW <= 0 || clampedH <= 0) {
                return;
            }
            if (dstY > srcY) {
                for (int row = clampedH - 1; row >= 0; row--) {
                    System.arraycopy(
                            pixels, (srcY + row) * fbW + srcX,
                            pixels, (dstY + row) * fbW + dstX,
                            clampedW
                    );
                }
            } else {
                for (int row = 0; row < clampedH; row++) {
                    System.arraycopy(
                            pixels, (srcY + row) * fbW + srcX,
                            pixels, (dstY + row) * fbW + dstX,
                            clampedW
                    );
                }
            }
        } finally {
            framebufferLock.unlock();
        }
    }

    private void decodeRreRect(int rx, int ry, int rw, int rh) throws IOException {
        VncPixelFormat pf = activePixelFormat;
        int bpp = pf.bytesPerPixel();
        int numSubrects = in.readInt();
        byte[] pixBuf = new byte[bpp];
        in.readFully(pixBuf);
        int bgArgb = pf.decodePixel(pixBuf, 0);

        framebufferLock.lock();
        try {
            fillSolidRectLocked(rx, ry, rw, rh, bgArgb);
            for (int i = 0; i < numSubrects; i++) {
                in.readFully(pixBuf);
                int fgArgb = pf.decodePixel(pixBuf, 0);
                int sx = in.readUnsignedShort();
                int sy = in.readUnsignedShort();
                int sw = in.readUnsignedShort();
                int sh = in.readUnsignedShort();
                fillSolidRectLocked(rx + sx, ry + sy, sw, sh, fgArgb);
            }
        } finally {
            framebufferLock.unlock();
        }
    }

    private void decodeHextileRect(int rx, int ry, int rw, int rh) throws IOException {
        VncPixelFormat pf = activePixelFormat;
        int bpp = pf.bytesPerPixel();
        byte[] pixBuf = new byte[bpp];
        int bgArgb = 0xFF000000;
        int fgArgb = 0xFFFFFFFF;

        for (int ty = ry; ty < ry + rh; ty += 16) {
            int th = Math.min(16, ry + rh - ty);
            for (int tx = rx; tx < rx + rw; tx += 16) {
                int tw = Math.min(16, rx + rw - tx);
                int subencoding = in.readUnsignedByte();
                if ((subencoding & 1) != 0) {
                    decodeRawRect(tx, ty, tw, th);
                    continue;
                }
                if ((subencoding & 2) != 0) {
                    in.readFully(pixBuf);
                    bgArgb = pf.decodePixel(pixBuf, 0);
                }
                if ((subencoding & 4) != 0) {
                    in.readFully(pixBuf);
                    fgArgb = pf.decodePixel(pixBuf, 0);
                }
                framebufferLock.lock();
                try {
                    fillSolidRectLocked(tx, ty, tw, th, bgArgb);
                    if ((subencoding & 8) != 0) {
                        int nSubrects = in.readUnsignedByte();
                        boolean colored = (subencoding & 16) != 0;
                        for (int s = 0; s < nSubrects; s++) {
                            int color = fgArgb;
                            if (colored) {
                                in.readFully(pixBuf);
                                color = pf.decodePixel(pixBuf, 0);
                            }
                            int xy = in.readUnsignedByte();
                            int wh = in.readUnsignedByte();
                            int sx = (xy >>> 4) & 0x0F;
                            int sy = xy & 0x0F;
                            int sw = ((wh >>> 4) & 0x0F) + 1;
                            int sh = (wh & 0x0F) + 1;
                            fillSolidRectLocked(tx + sx, ty + sy, sw, sh, color);
                        }
                    }
                } finally {
                    framebufferLock.unlock();
                }
            }
        }
    }

    private void decodeZrleRect(int rx, int ry, int rw, int rh) throws IOException {
        int compressedLen = in.readInt();
        if (compressedLen <= 0 || compressedLen > MAX_ZRLE_COMPRESSED_LEN) {
            throw new IOException("Illegal ZRLE payload length: " + compressedLen);
        }
        byte[] compressed = new byte[compressedLen];
        in.readFully(compressed);

        byte[] uncompressed = inflateZrleBlock(compressed);
        DataInputStream tileIn = new DataInputStream(new ByteArrayInputStream(uncompressed));
        VncPixelFormat pf = activePixelFormat;
        int cpBytes = pf.bytesPerCpixel();
        byte[] cpBuf = new byte[cpBytes];
        int[] palette = new int[128];

        framebufferLock.lock();
        try {
            for (int ty = ry; ty < ry + rh; ty += 64) {
                int th = Math.min(64, ry + rh - ty);
                for (int tx = rx; tx < rx + rw; tx += 64) {
                    int tw = Math.min(64, rx + rw - tx);
                    int subenc = tileIn.readUnsignedByte();
                    if (subenc == 0) {
                        // Raw CPIXEL tile
                        for (int row = 0; row < th; row++) {
                            for (int col = 0; col < tw; col++) {
                                tileIn.readFully(cpBuf);
                                setPixelLocked(tx + col, ty + row, pf.decodeCpixel(cpBuf, 0));
                            }
                        }
                    } else if (subenc == 1) {
                        // Solid single-color tile
                        tileIn.readFully(cpBuf);
                        fillSolidRectLocked(tx, ty, tw, th, pf.decodeCpixel(cpBuf, 0));
                    } else if (subenc >= 2 && subenc <= 16) {
                        // Packed palette tile
                        for (int p = 0; p < subenc; p++) {
                            tileIn.readFully(cpBuf);
                            palette[p] = pf.decodeCpixel(cpBuf, 0);
                        }
                        int bitsPerIdx = subenc == 2 ? 1 : (subenc <= 4 ? 2 : 4);
                        int mask = (1 << bitsPerIdx) - 1;
                        for (int row = 0; row < th; row++) {
                            int shift = 0;
                            int packedByte = 0;
                            for (int col = 0; col < tw; col++) {
                                if (shift == 0) {
                                    packedByte = tileIn.readUnsignedByte();
                                    shift = 8;
                                }
                                shift -= bitsPerIdx;
                                int idx = (packedByte >>> shift) & mask;
                                setPixelLocked(tx + col, ty + row, palette[Math.min(idx, subenc - 1)]);
                            }
                        }
                    } else if (subenc == 128) {
                        // Plain RLE
                        int totalPixels = tw * th;
                        int pos = 0;
                        while (pos < totalPixels) {
                            tileIn.readFully(cpBuf);
                            int color = pf.decodeCpixel(cpBuf, 0);
                            int runLen = readZrleRunLength(tileIn);
                            for (int k = 0; k < runLen && pos < totalPixels; k++, pos++) {
                                setPixelLocked(tx + (pos % tw), ty + (pos / tw), color);
                            }
                        }
                    } else if (subenc >= 130) {
                        // Palette RLE
                        int palSize = subenc - 128;
                        for (int p = 0; p < palSize; p++) {
                            tileIn.readFully(cpBuf);
                            palette[p] = pf.decodeCpixel(cpBuf, 0);
                        }
                        int totalPixels = tw * th;
                        int pos = 0;
                        while (pos < totalPixels) {
                            int indexByte = tileIn.readUnsignedByte();
                            int palIdx = indexByte & 0x7F;
                            int color = palette[Math.min(palIdx, palSize - 1)];
                            int runLen = (indexByte & 0x80) != 0 ? readZrleRunLength(tileIn) : 1;
                            for (int k = 0; k < runLen && pos < totalPixels; k++, pos++) {
                                setPixelLocked(tx + (pos % tw), ty + (pos / tw), color);
                            }
                        }
                    } else {
                        throw new IOException("Invalid ZRLE tile subencoding: " + subenc);
                    }
                }
            }
        } finally {
            framebufferLock.unlock();
        }
    }

    private static int readZrleRunLength(DataInputStream tileIn) throws IOException {
        int len = 1;
        int b;
        do {
            b = tileIn.readUnsignedByte();
            len += b;
        } while (b == 255);
        return len;
    }

    private byte[] inflateZrleBlock(byte[] compressed) throws IOException {
        zrleInflater.setInput(compressed);
        ByteArrayOutputStream bos = new ByteArrayOutputStream(Math.max(4096, compressed.length * 4));
        byte[] chunk = new byte[16 * 1024];
        try {
            while (!zrleInflater.needsInput() && !zrleInflater.finished()) {
                int count = zrleInflater.inflate(chunk);
                if (count == 0) {
                    break;
                }
                bos.write(chunk, 0, count);
            }
        } catch (DataFormatException dfe) {
            throw new IOException("Corrupted ZRLE zlib stream: " + dfe.getMessage(), dfe);
        }
        return bos.toByteArray();
    }

    private void fillSolidRectLocked(int rx, int ry, int rw, int rh, int argbColor) {
        int fbW = framebufferWidth;
        int fbH = framebufferHeight;
        int[] pixels = framebufferPixels;
        int startX = Math.max(0, rx);
        int startY = Math.max(0, ry);
        int endX = Math.min(fbW, rx + rw);
        int endY = Math.min(fbH, ry + rh);
        if (startX >= endX || startY >= endY) {
            return;
        }
        for (int y = startY; y < endY; y++) {
            Arrays.fill(pixels, y * fbW + startX, y * fbW + endX, argbColor);
        }
    }

    private void setPixelLocked(int px, int py, int argbColor) {
        if (px >= 0 && px < framebufferWidth && py >= 0 && py < framebufferHeight) {
            framebufferPixels[py * framebufferWidth + px] = argbColor;
        }
    }

    private void skipSetColorMapEntries() throws IOException {
        in.readUnsignedByte(); // padding
        in.readUnsignedShort(); // firstColor
        int numColors = in.readUnsignedShort();
        in.skipBytes(numColors * 6);
    }

    private void handleServerCutText() throws IOException {
        in.skipBytes(3);
        int length = in.readInt();
        if (length < 0 || length > MAX_CUT_TEXT_LEN) {
            throw new IOException("Illegal ServerCutText length: " + length);
        }
        byte[] textBytes = new byte[length];
        in.readFully(textBytes);
        String text = new String(textBytes, StandardCharsets.ISO_8859_1);
        Consumer<String> listener = serverClipboardListener;
        if (listener != null && !text.isEmpty()) {
            listener.accept(text);
        }
    }

    private String readReasonString() throws IOException {
        int len = Math.clamp(in.readInt(), 0, MAX_REASON_LEN);
        byte[] buf = new byte[len];
        in.readFully(buf);
        return new String(buf, StandardCharsets.UTF_8);
    }

    private void sendSetPixelFormat(VncPixelFormat pixelFormat) throws IOException {
        writeLock.lock();
        try {
            out.writeByte(CLIENT_SET_PIXEL_FORMAT);
            out.writeByte(0);
            out.writeByte(0);
            out.writeByte(0);
            pixelFormat.writeTo(out);
            out.flush();
        } finally {
            writeLock.unlock();
        }
    }

    private void sendSetEncodings(int[] encodings) throws IOException {
        writeLock.lock();
        try {
            out.writeByte(CLIENT_SET_ENCODINGS);
            out.writeByte(0);
            out.writeShort(encodings.length);
            for (int enc : encodings) {
                out.writeInt(enc);
            }
            out.flush();
        } finally {
            writeLock.unlock();
        }
    }

    public void requestFramebufferUpdate(boolean incremental, int x, int y, int width, int height) {
        if (closed.get() || out == null) {
            return;
        }
        writeLock.lock();
        try {
            out.writeByte(CLIENT_FB_UPDATE_REQUEST);
            out.writeByte(incremental ? 1 : 0);
            out.writeShort(x);
            out.writeShort(y);
            out.writeShort(width);
            out.writeShort(height);
            out.flush();
        } catch (IOException ex) {
            log.debug("Failed to request VNC framebuffer update: {}", ex.getMessage());
        } finally {
            writeLock.unlock();
        }
    }

    public void requestFullRefresh() {
        if (connected.get()) {
            requestFramebufferUpdate(false, 0, 0, framebufferWidth, framebufferHeight);
        }
    }

    public long getLastFrameUpdateNanos() {
        return lastFrameUpdateNanos;
    }

    /**
     * 按字符序列逐键模拟远端键盘输入（支持 Shift 大小写与符号，适用于不支持剪贴板粘贴的锁屏密码框/BMC KVM）。
     */
    public void sendTypeText(String text) {
        if (!connected.get() || closed.get() || text == null || text.isEmpty()) {
            return;
        }
        int limit = Math.min(text.length(), MAX_TYPE_TEXT_LEN);
        for (int i = 0; i < limit; i++) {
            if (!connected.get() || closed.get()) {
                return;
            }
            char ch = text.charAt(i);
            if (ch == '\r' && i + 1 < limit && text.charAt(i + 1) == '\n') {
                continue;
            }
            int keysym = VncKeysymMapper.toKeysymForChar(ch);
            if (keysym <= 0) {
                continue;
            }
            boolean needShift = VncKeysymMapper.requiresShift(ch);
            writeLock.lock();
            try {
                if (needShift) {
                    writeKeyRawLocked(true, VncKeysymMapper.XK_SHIFT_L);
                }
                writeKeyRawLocked(true, keysym);
                writeKeyRawLocked(false, keysym);
                if (needShift) {
                    writeKeyRawLocked(false, VncKeysymMapper.XK_SHIFT_L);
                }
                out.flush();
            } catch (IOException ex) {
                log.debug("Failed to type VNC character: {}", ex.getMessage());
                return;
            } finally {
                writeLock.unlock();
            }
            sleepQuietly(TYPE_CHAR_DELAY_MS);
        }
    }

    public void sendKeyEvent(boolean down, int keysym) {
        if (!connected.get() || closed.get() || keysym <= 0) {
            return;
        }
        writeLock.lock();
        try {
            out.writeByte(CLIENT_KEY_EVENT);
            out.writeByte(down ? 1 : 0);
            out.writeShort(0);
            out.writeInt(keysym);
            out.flush();
        } catch (IOException ex) {
            log.debug("Failed to send VNC key event: {}", ex.getMessage());
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * 发送标准远程控制台安全热键 {@code Ctrl + Alt + Delete} 序列。
     */
    public void sendCtrlAltDelete() {
        if (!connected.get() || closed.get()) {
            return;
        }
        writeLock.lock();
        try {
            writeKeyRawLocked(true, VncKeysymMapper.XK_CONTROL_L);
            writeKeyRawLocked(true, VncKeysymMapper.XK_ALT_L);
            writeKeyRawLocked(true, VncKeysymMapper.XK_DELETE);
            writeKeyRawLocked(false, VncKeysymMapper.XK_DELETE);
            writeKeyRawLocked(false, VncKeysymMapper.XK_ALT_L);
            writeKeyRawLocked(false, VncKeysymMapper.XK_CONTROL_L);
            out.flush();
        } catch (IOException ex) {
            log.debug("Failed to send VNC Ctrl+Alt+Del: {}", ex.getMessage());
        } finally {
            writeLock.unlock();
        }
    }

    private void writeKeyRawLocked(boolean down, int keysym) throws IOException {
        out.writeByte(CLIENT_KEY_EVENT);
        out.writeByte(down ? 1 : 0);
        out.writeShort(0);
        out.writeInt(keysym);
    }

    public void sendPointerEvent(int buttonMask, int x, int y) {
        if (!connected.get() || closed.get()) {
            return;
        }
        int clampedX = Math.clamp(x, 0, Math.max(0, framebufferWidth - 1));
        int clampedY = Math.clamp(y, 0, Math.max(0, framebufferHeight - 1));
        writeLock.lock();
        try {
            out.writeByte(CLIENT_POINTER_EVENT);
            out.writeByte(buttonMask & 0xFF);
            out.writeShort(clampedX);
            out.writeShort(clampedY);
            out.flush();
        } catch (IOException ex) {
            log.debug("Failed to send VNC pointer event: {}", ex.getMessage());
        } finally {
            writeLock.unlock();
        }
    }

    public void sendClientCutText(String text) {
        if (!connected.get() || closed.get() || text == null || text.isEmpty()) {
            return;
        }
        byte[] bytes = text.getBytes(StandardCharsets.ISO_8859_1);
        if (bytes.length > MAX_CUT_TEXT_LEN) {
            bytes = Arrays.copyOf(bytes, MAX_CUT_TEXT_LEN);
        }
        writeLock.lock();
        try {
            out.writeByte(CLIENT_CUT_TEXT);
            out.writeByte(0);
            out.writeByte(0);
            out.writeByte(0);
            out.writeInt(bytes.length);
            out.write(bytes);
            out.flush();
        } catch (IOException ex) {
            log.debug("Failed to send VNC ClientCutText: {}", ex.getMessage());
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * RFC 6143 §7.2.2 标准 VNC DES 质询响应加密（每个密码字节内部 8-bit 高低位翻转）。
     */
    public static byte[] encryptVncDesChallenge(String password, byte[] challenge16) throws ServerException {
        if (challenge16 == null || challenge16.length != 16) {
            throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR, "VNC challenge must be 16 bytes");
        }
        byte[] rawKey = new byte[8];
        if (password != null && !password.isEmpty()) {
            byte[] pwdBytes = password.getBytes(StandardCharsets.ISO_8859_1);
            System.arraycopy(pwdBytes, 0, rawKey, 0, Math.min(8, pwdBytes.length));
        }
        byte[] bitReversedKey = new byte[8];
        for (int i = 0; i < 8; i++) {
            bitReversedKey[i] = (byte) (Integer.reverse(rawKey[i] & 0xFF) >>> 24);
        }
        Arrays.fill(rawKey, (byte) 0);
        try {
            Cipher cipher = Cipher.getInstance("DES/ECB/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(bitReversedKey, "DES"));
            return cipher.doFinal(challenge16);
        } catch (Exception ex) {
            throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                    "VNC DES challenge encryption failed: " + ex.getMessage(), ex);
        } finally {
            Arrays.fill(bitReversedKey, (byte) 0);
        }
    }

    public BufferedImage getFramebuffer() {
        return framebuffer;
    }

    public int getFramebufferWidth() {
        return framebufferWidth;
    }

    public int getFramebufferHeight() {
        return framebufferHeight;
    }

    public int getFramebufferAllocationCount() {
        return framebufferAllocationCount.get();
    }

    public String getDesktopName() {
        return desktopName;
    }

    public boolean isConnected() {
        return connected.get() && !closed.get();
    }

    public ResolvedEndpoint getResolvedEndpoint() {
        return resolvedEndpoint;
    }

    public ReentrantLock getFramebufferLock() {
        return framebufferLock;
    }

    private void outboundWriteLoop() {
        while (!closed.get()) {
            try {
                Runnable task = outboundQueue.take();
                if (closed.get()) {
                    break;
                }
                task.run();
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                break;
            } catch (Throwable ex) {
                log.debug("VNC outbound write task skipped: {}", ex.getMessage());
            }
        }
    }

    private void drainPendingHoverMove() {
        hoverDrainScheduled.set(false);
        int[] pt = pendingHoverMove.getAndSet(null);
        if (pt == null || !connected.get() || closed.get()) {
            return;
        }
        long remainNs = HOVER_COALESCE_NS - (System.nanoTime() - lastHoverSentNanos);
        if (remainNs > 1_000_000L && outboundQueue.isEmpty()) {
            sleepQuietly(remainNs / 1_000_000L);
            int[] newer = pendingHoverMove.getAndSet(null);
            if (newer != null) {
                pt = newer;
            }
        }
        sendPointerEvent(0, pt[0], pt[1]);
        lastHoverSentNanos = System.nanoTime();
        if (pendingHoverMove.get() != null && hoverDrainScheduled.compareAndSet(false, true)) {
            outboundQueue.offer(this::drainPendingHoverMove);
        }
    }

    private void flushPendingHoverIfAny() {
        int[] pt = pendingHoverMove.getAndSet(null);
        if (pt != null && connected.get() && !closed.get()) {
            sendPointerEvent(0, pt[0], pt[1]);
            lastHoverSentNanos = System.nanoTime();
        }
    }

    private void sleepQuietly(long millis) {
        if (millis <= 0L || closed.get()) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 高频纯悬停移动（buttonMask == 0）采用 60Hz 合并槽位，彻底避免触控板高刷风暴阻塞点击与刷新请求。
     */
    public void enqueuePointerMove(int x, int y) {
        if (!connected.get() || closed.get()) {
            return;
        }
        pendingHoverMove.set(new int[]{x, y});
        if (hoverDrainScheduled.compareAndSet(false, true)) {
            outboundQueue.offer(this::drainPendingHoverMove);
        }
    }

    /**
     * 按严格 FIFO 顺序异步入队离散鼠标事件（点击/释放/拖拽/滚轮）；
     * 对 macOS 触控板轻点 Press→Release 自动保证最小按压间隔，防止 X11/GNOME Shell 吞掉 0ms 点击。
     */
    public void enqueuePointerEvent(int buttonMask, int x, int y) {
        if (!connected.get() || closed.get()) {
            return;
        }
        // 离散指针事件已携带最新坐标，直接取代尚未发送的悬停坐标
        pendingHoverMove.set(null);
        outboundQueue.offer(() -> {
            if (buttonMask == 0 && lastSentButtonMask != 0) {
                long heldNs = System.nanoTime() - lastButtonPressNanos;
                if (heldNs < CLICK_HOLD_MIN_NS) {
                    sleepQuietly((CLICK_HOLD_MIN_NS - heldNs + 999_999L) / 1_000_000L);
                }
            }
            sendPointerEvent(buttonMask, x, y);
            lastSentButtonMask = buttonMask;
            if (buttonMask != 0) {
                lastButtonPressNanos = System.nanoTime();
            }
        });
    }

    /**
     * 按严格 FIFO 顺序异步入队键盘事件。
     */
    public void enqueueKeyEvent(boolean down, int keysym) {
        if (!connected.get() || closed.get() || keysym <= 0) {
            return;
        }
        outboundQueue.offer(() -> {
            flushPendingHoverIfAny();
            sendKeyEvent(down, keysym);
        });
    }

    public void enqueueTypeText(String text) {
        if (!connected.get() || closed.get() || text == null || text.isEmpty()) {
            return;
        }
        outboundQueue.offer(() -> {
            flushPendingHoverIfAny();
            sendTypeText(text);
        });
    }

    public void enqueueFullRefresh() {
        if (!connected.get() || closed.get()) {
            return;
        }
        outboundQueue.offer(this::requestFullRefresh);
    }

    public void enqueueCtrlAltDelete() {
        if (!connected.get() || closed.get()) {
            return;
        }
        outboundQueue.offer(this::sendCtrlAltDelete);
    }

    public void enqueueClientCutText(String text) {
        if (!connected.get() || closed.get() || text == null || text.isEmpty()) {
            return;
        }
        outboundQueue.offer(() -> sendClientCutText(text));
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        connected.set(false);
        pendingHoverMove.set(null);
        outboundQueue.clear();
        outboundQueue.offer(() -> {
            // 唤醒退出单消费写循环
        });
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ex) {
                log.debug("Closing VNC socket failed: {}", ex.getMessage());
            }
        }
        if (zrleInflater != null) {
            try {
                zrleInflater.end();
            } catch (Exception ex) {
                log.debug("Ending ZRLE inflater failed: {}", ex.getMessage());
            }
        }
        if (resolvedEndpoint != null) {
            resolvedEndpoint.close();
        }
    }
}
