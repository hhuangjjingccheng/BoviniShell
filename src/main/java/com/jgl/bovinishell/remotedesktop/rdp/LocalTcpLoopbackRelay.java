package com.jgl.bovinishell.remotedesktop.rdp;

import com.jgl.bovinishell.core.AppExecutors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 面向原生 RDP 客户端的本地回环 TCP 透明中继器 (LocalTcpLoopbackRelay)。
 * <p>
 * 解决 macOS 15+ (Sequoia/Tahoe) 本地网络隐私策略下，由 IDE 或非授权父进程拉起的
 * adhoc 签名原生子进程（如 {@code sdl-freerdp}）直连局域网 IP（如 {@code 192.168.x.x:3389}）
 * 时触发 {@code ERRCONNECT_CONNECT_FAILED [0x00020006]} 的问题：
 * <ul>
 *   <li>仅监听 {@code 127.0.0.1:0} 回环接口并严格校验来源为 loopback，绝不对外暴露端口；</li>
 *   <li>由已具备网络访问能力的宿主 JVM 经由 Java 21 虚拟线程双向零拷贝转发至远端 RDP 主机；</li>
 *   <li>开启 {@code TCP_NODELAY} 确保交互帧与键鼠事件低延迟透传，并在会话关闭时确定性回收所有 Socket。</li>
 * </ul>
 */
public final class LocalTcpLoopbackRelay implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(LocalTcpLoopbackRelay.class);
    private static final int UPSTREAM_CONNECT_TIMEOUT_MS = 15_000;
    private static final int RELAY_BUFFER_SIZE = 64 * 1024;

    private final String remoteHost;
    private final int remotePort;
    private final ServerSocket serverSocket;
    private final Set<Socket> activeSockets = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicReference<String> lastUpstreamError = new AtomicReference<>("");

    private LocalTcpLoopbackRelay(String remoteHost, int remotePort, ServerSocket serverSocket) {
        this.remoteHost = remoteHost;
        this.remotePort = remotePort;
        this.serverSocket = serverSocket;
    }

    /**
     * 启动指向指定远端主机与端口的本地回环 TCP 透明中继器。
     */
    public static LocalTcpLoopbackRelay start(String remoteHost, int remotePort) throws IOException {
        if (remoteHost == null || remoteHost.isBlank()) {
            throw new IOException("Remote host cannot be empty");
        }
        if (remotePort <= 0 || remotePort > 65535) {
            throw new IOException("Invalid remote port: " + remotePort);
        }
        ServerSocket ss = new ServerSocket(0, 16, InetAddress.getLoopbackAddress());
        LocalTcpLoopbackRelay relay = new LocalTcpLoopbackRelay(remoteHost.trim(), remotePort, ss);
        relay.startAcceptLoop();
        return relay;
    }

    private void startAcceptLoop() {
        AppExecutors.virtualIo().execute(() -> {
            while (!closed.get() && !serverSocket.isClosed()) {
                try {
                    Socket client = serverSocket.accept();
                    if (closed.get()) {
                        closeQuietly(client);
                        break;
                    }
                    InetAddress addr = client.getInetAddress();
                    if (addr == null || !addr.isLoopbackAddress()) {
                        log.warn("Rejected non-loopback connection to RDP loopback relay from {}", addr);
                        closeQuietly(client);
                        continue;
                    }
                    activeSockets.add(client);
                    AppExecutors.virtualIo().execute(() -> handleClient(client));
                } catch (IOException ex) {
                    if (!closed.get()) {
                        log.debug("RDP loopback relay accept loop terminated: {}", ex.getMessage());
                    }
                    break;
                }
            }
        });
    }

    private void handleClient(Socket client) {
        Socket upstream = new Socket();
        activeSockets.add(upstream);
        try {
            client.setTcpNoDelay(true);
            upstream.connect(new InetSocketAddress(remoteHost, remotePort), UPSTREAM_CONNECT_TIMEOUT_MS);
            upstream.setTcpNoDelay(true);

            Thread c2u = Thread.ofVirtual().name("rdp-relay-c2u").start(() -> pipe(client, upstream));
            pipe(upstream, client);
            try {
                c2u.join(1_000L);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        } catch (IOException ex) {
            if (!closed.get()) {
                String msg = ex.getClass().getSimpleName() + ": " + ex.getMessage();
                lastUpstreamError.set(msg);
                log.warn("RDP loopback relay failed connecting to {}:{}: {}", remoteHost, remotePort, msg);
            }
        } finally {
            activeSockets.remove(client);
            activeSockets.remove(upstream);
            closeQuietly(client);
            closeQuietly(upstream);
        }
    }

    private void pipe(Socket src, Socket dst) {
        byte[] buf = new byte[RELAY_BUFFER_SIZE];
        try {
            InputStream in = src.getInputStream();
            OutputStream out = dst.getOutputStream();
            int read;
            while ((read = in.read(buf)) != -1) {
                out.write(buf, 0, read);
                out.flush();
            }
            if (!dst.isClosed() && !dst.isOutputShutdown()) {
                dst.shutdownOutput();
            }
        } catch (IOException ex) {
            if (!closed.get() && !src.isClosed() && !dst.isClosed()) {
                log.debug("RDP loopback relay stream ended ({}:{}): {}", remoteHost, remotePort, ex.getMessage());
            }
        }
    }

    public String getLocalHost() {
        return "127.0.0.1";
    }

    public int getLocalPort() {
        return serverSocket.getLocalPort();
    }

    public String getRemoteHost() {
        return remoteHost;
    }

    public int getRemotePort() {
        return remotePort;
    }

    public String getLastUpstreamError() {
        return lastUpstreamError.get();
    }

    public boolean isClosed() {
        return closed.get();
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            closeQuietly(serverSocket);
            for (Socket s : activeSockets) {
                closeQuietly(s);
            }
            activeSockets.clear();
        }
    }

    private static void closeQuietly(AutoCloseable resource) {
        if (resource == null) {
            return;
        }
        try {
            resource.close();
        } catch (Exception ex) {
            log.trace("Ignoring close error in RDP loopback relay: {}", ex.getMessage());
        }
    }
}
