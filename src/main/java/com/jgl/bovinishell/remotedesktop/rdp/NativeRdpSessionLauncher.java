package com.jgl.bovinishell.remotedesktop.rdp;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.remotedesktop.SshTunnelEndpointResolver;
import com.jgl.bovinishell.remotedesktop.SshTunnelEndpointResolver.ResolvedEndpoint;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.stream.Stream;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;

/**
 * 自动 SSH 跳板隧道穿透 + 操作系统硬件加速原生 RDP 客户端受管调度器 (Option A)。
 * <p>
 * 核心职责：
 * <ul>
 *   <li>当 {@link SessionConfig#hasJumpHost()} 为真时，自动建立 {@code 127.0.0.1:0 -> rdpHost:3389} 本地 SSH 加密隧道；</li>
 *   <li>在私有临时目录生成 {@code 0600} 权限临时 {@code .rdp} 启动描述文件（绝不落盘任何明文密码）；</li>
 *   <li>按当前操作系统智能唤起 {@code mstsc.exe} / macOS {@code Windows App} ({@code Microsoft Remote Desktop}) /
 *       Linux {@code xfreerdp} / {@code remmina}，享受原生远程桌面 H.264/AVC444 GPU 硬件解码与 NLA 安全认证；</li>
 *   <li>标签页关闭时确定性覆写删除临时 {@code .rdp} 文件、终止直接拉起的子进程并销毁底层 SSH 跳板隧道。</li>
 * </ul>
 */
public class NativeRdpSessionLauncher {

    private static final Logger log = LoggerFactory.getLogger(NativeRdpSessionLauncher.class);

    @FunctionalInterface
    public interface RdpProcessStarter {
        Process start(List<String> command, Path rdpFile) throws IOException;
    }

    public record LaunchSpec(List<String> command, List<String> stdinLines) {
        public LaunchSpec {
            command = command != null ? List.copyOf(command) : List.of();
            stdinLines = stdinLines != null ? List.copyOf(stdinLines) : List.of();
        }
    }

    private final SshTunnelEndpointResolver tunnelResolver;
    private final RdpProcessStarter processStarter;

    public NativeRdpSessionLauncher() {
        this(new SshTunnelEndpointResolver(), NativeRdpSessionLauncher::defaultStartProcess);
    }

    public NativeRdpSessionLauncher(SshTunnelEndpointResolver tunnelResolver, RdpProcessStarter processStarter) {
        this.tunnelResolver = tunnelResolver != null ? tunnelResolver : new SshTunnelEndpointResolver();
        this.processStarter = processStarter != null ? processStarter : NativeRdpSessionLauncher::defaultStartProcess;
    }

    /**
     * 解析端点（含自动 SSH 跳板隧道）、安全生成临时 {@code .rdp} 配置文件并拉起原生客户端。
     */
    public ManagedRdpSession launch(SessionConfig config) throws ServerException {
        if (config == null || !config.isRdp()) {
            throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR, "Invalid RDP session configuration");
        }
        ResolvedEndpoint endpoint = tunnelResolver.resolve(config);
        Path tempDir = null;
        Path rdpFile = null;
        LocalTcpLoopbackRelay loopbackRelay = null;
        try {
            tempDir = Files.createTempDirectory("bovinishell-rdp-");
            applyPosixPermissions(tempDir, EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE
            ));

            String safeSlug = sanitizeFileStem(config.getDisplayName());
            rdpFile = tempDir.resolve(safeSlug + ".rdp");
            String rdpContent = buildRdpFileContent(config, endpoint.getConnectHost(), endpoint.getConnectPort());
            Files.writeString(
                    rdpFile,
                    rdpContent,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE
            );
            applyPosixPermissions(rdpFile, EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE
            ));

            LaunchSpec spec = buildLaunchSpec(config, endpoint, rdpFile);
            if (shouldUseLocalLoopbackRelay(spec.command(), endpoint)) {
                loopbackRelay = LocalTcpLoopbackRelay.start(endpoint.getConnectHost(), endpoint.getConnectPort());
                ResolvedEndpoint relayedEndpoint = new ResolvedEndpoint(
                        loopbackRelay.getLocalHost(),
                        loopbackRelay.getLocalPort(),
                        endpoint.getRemoteHost(),
                        endpoint.getRemotePort(),
                        false,
                        null,
                        null,
                        null
                );
                spec = buildFreeRdpLaunchSpec(spec.command().get(0), config, relayedEndpoint);
                log.info("Enabled macOS local loopback TCP relay for RDP [{}]: {}:{} -> {}:{}",
                        config.getDisplayName(), loopbackRelay.getLocalHost(), loopbackRelay.getLocalPort(),
                        endpoint.getConnectHost(), endpoint.getConnectPort());
            }
            Process proc = processStarter.start(spec.command(), rdpFile);
            feedStdinQuietly(proc, spec.stdinLines());
            ManagedRdpSession session = new ManagedRdpSession(
                    config, endpoint, loopbackRelay, tempDir, rdpFile, spec, proc, processStarter
            );
            ProcessOutputMonitor monitor = session.attachProcessMonitor(proc);
            verifyLaunchedProcess(proc, spec.command(), monitor);
            log.info("Launched native RDP client {} for [{}] ({})",
                    spec.command().get(0), config.getDisplayName(), endpoint.describeSummary());
            return session;
        } catch (ServerException se) {
            closeRelayQuietly(loopbackRelay);
            scrubTempFiles(rdpFile, tempDir);
            endpoint.close();
            throw se;
        } catch (Exception ex) {
            closeRelayQuietly(loopbackRelay);
            scrubTempFiles(rdpFile, tempDir);
            endpoint.close();
            throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                    "Failed to launch native RDP client: " + ex.getMessage(), ex);
        }
    }

    /**
     * 生成标准 Microsoft RDP 配置文件文本（严禁写入任何明文口令字段）。
     */
    public static String buildRdpFileContent(SessionConfig config, String connectHost, int connectPort) {
        StringBuilder sb = new StringBuilder(512);
        sb.append("full address:s:").append(connectHost).append(':').append(connectPort).append("\r\n");
        sb.append("prompt for credentials:i:1\r\n");
        sb.append("administrative session:i:0\r\n");
        sb.append("authentication level:i:2\r\n");
        sb.append("enablecredsspsupport:i:1\r\n");

        if (config.getUsername() != null && !config.getUsername().isBlank()) {
            sb.append("username:s:").append(sanitizeRdpValue(config.getUsername().trim())).append("\r\n");
        }
        if (config.getRdpDomain() != null && !config.getRdpDomain().isBlank()) {
            sb.append("domain:s:").append(sanitizeRdpValue(config.getRdpDomain().trim())).append("\r\n");
        }

        int bpp = switch (config.getRemoteDesktopColorDepth()) {
            case 8, 15, 16, 24, 32 -> Math.max(16, config.getRemoteDesktopColorDepth());
            default -> 24;
        };
        sb.append("session bpp:i:").append(bpp).append("\r\n");
        sb.append("redirectclipboard:i:").append(config.isRemoteDesktopClipboardSync() ? 1 : 0).append("\r\n");
        if (config.isRdpSharedDriveEnabled()) {
            sb.append("drivestoredirect:s:*\r\n");
        }
        sb.append("smart sizing:i:").append(config.isRemoteDesktopScaleFit() ? 1 : 0).append("\r\n");

        String res = config.getRdpResolution() != null ? config.getRdpResolution().trim() : "Fit";
        if ("Fullscreen".equalsIgnoreCase(res)) {
            sb.append("screen mode id:i:2\r\n");
        } else {
            sb.append("screen mode id:i:1\r\n");
            int[] wh = parseResolutionDimensions(res);
            sb.append("desktopwidth:i:").append(wh[0]).append("\r\n");
            sb.append("desktopheight:i:").append(wh[1]).append("\r\n");
        }
        return sb.toString();
    }

    static int[] parseResolutionDimensions(String resolution) {
        if (resolution != null) {
            int xIdx = resolution.toLowerCase(Locale.ROOT).indexOf('x');
            if (xIdx > 0 && xIdx < resolution.length() - 1) {
                try {
                    int w = Math.clamp(Integer.parseInt(resolution.substring(0, xIdx).trim()), 640, 7680);
                    int h = Math.clamp(Integer.parseInt(resolution.substring(xIdx + 1).trim()), 480, 4320);
                    return new int[]{w, h};
                } catch (NumberFormatException ignoredEx) {
                    log.trace("Fallback RDP resolution for value: {}", resolution);
                }
            }
        }
        return new int[]{1600, 900};
    }

    static List<String> buildLaunchCommand(SessionConfig config, ResolvedEndpoint endpoint, Path rdpFile) {
        return buildLaunchSpec(config, endpoint, rdpFile).command();
    }

    static LaunchSpec buildLaunchSpec(SessionConfig config, ResolvedEndpoint endpoint, Path rdpFile) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String rdpPath = rdpFile.toAbsolutePath().toString();

        if (os.contains("win")) {
            return new LaunchSpec(List.of("mstsc.exe", rdpPath), List.of());
        }
        if (os.contains("mac")) {
            Path appBundle = findMacRdpAppBundle();
            if (appBundle != null) {
                return new LaunchSpec(List.of("open", "-a", appBundle.toString(), rdpPath), List.of());
            }
            String freerdp = findExecutableOnPath("sdl-freerdp", "xfreerdp3", "xfreerdp");
            if (freerdp != null) {
                return buildFreeRdpLaunchSpec(freerdp, config, endpoint);
            }
            return new LaunchSpec(List.of("open", rdpPath), List.of());
        }

        // Linux / BSD
        String freerdp = findExecutableOnPath("xfreerdp3", "xfreerdp", "wlfreerdp", "sdl-freerdp");
        if (freerdp != null) {
            return buildFreeRdpLaunchSpec(freerdp, config, endpoint);
        }
        String remmina = findExecutableOnPath("remmina");
        if (remmina != null) {
            return new LaunchSpec(List.of(remmina, "-c", rdpPath), List.of());
        }
        return new LaunchSpec(List.of("xdg-open", rdpPath), List.of());
    }

    /**
     * 构建 FreeRDP 2 / FreeRDP 3（含 macOS {@code sdl-freerdp}）安全启动参数：
     * FreeRDP 3 使用 {@code /args-from:stdin} 经由私有管道传入凭据与缩放参数，
     * 严禁在进程命令行 {@code ps} 或磁盘文件中暴露明文密码；
     * macOS {@code sdl-freerdp} 在 Retina 2x 屏下启用 {@code +smart-sizing}（与 {@code +dynamic-resolution} 互斥）
     * 确保远端帧缓冲经 Metal 硬件缩放铺满整个窗口，彻底消除左上角 1/4 黑边问题。
     */
    public static LaunchSpec buildFreeRdpLaunchSpec(String binary, SessionConfig config, ResolvedEndpoint endpoint) {
        String lowerBin = Path.of(binary).getFileName().toString().toLowerCase(Locale.ROOT);
        boolean isSdlFreeRdp = lowerBin.contains("sdl-freerdp");
        boolean isFreeRdp3 = isSdlFreeRdp || lowerBin.contains("freerdp3");

        List<String> flags = new ArrayList<>();
        flags.add("/v:" + endpoint.getConnectHost() + ":" + endpoint.getConnectPort());
        if (config.getUsername() != null && !config.getUsername().isBlank()) {
            flags.add("/u:" + sanitizeRdpValue(config.getUsername().trim()));
        }
        if (config.getRdpDomain() != null && !config.getRdpDomain().isBlank()) {
            flags.add("/d:" + sanitizeRdpValue(config.getRdpDomain().trim()));
        }
        boolean hasPassword = config.getPassword() != null && !config.getPassword().isEmpty();
        if (isFreeRdp3 && hasPassword) {
            flags.add("/p:" + sanitizeRdpValue(config.getPassword()));
        }
        String res = config.getRdpResolution() != null ? config.getRdpResolution().trim() : "Fit";
        boolean fullscreen = "Fullscreen".equalsIgnoreCase(res);
        int[] wh = parseResolutionDimensions(res);
        if (config.isRemoteDesktopScaleFit() && !fullscreen) {
            if (isSdlFreeRdp) {
                Rectangle usableBounds = detectUsableScreenBounds();
                int[] fittedWin = computeFittedLocalWindowSize(wh[0], wh[1], usableBounds);
                flags.add("/smart-sizing:" + fittedWin[0] + "x" + fittedWin[1]);
                if (usableBounds != null) {
                    flags.add("/window-position:" + Math.max(0, usableBounds.x) + "x" + Math.max(0, usableBounds.y));
                }
            } else {
                flags.add(isFreeRdp3 ? "+dynamic-resolution" : "/dynamic-resolution");
            }
        }
        if (config.isRemoteDesktopClipboardSync()) {
            flags.add("+clipboard");
        }
        Path sharedDriveDir = resolveRdpSharedDriveDir(config, true);
        if (sharedDriveDir != null) {
            flags.add("/drive:BoviniShare," + sanitizeRdpValue(sharedDriveDir.toAbsolutePath().toString()));
        }
        if (fullscreen) {
            flags.add("/f");
        } else {
            flags.add("/size:" + wh[0] + "x" + wh[1]);
        }
        String remoteHost = endpoint.getRemoteHost();
        if (isFreeRdp3 && remoteHost != null && !remoteHost.isBlank()
                && !remoteHost.equalsIgnoreCase(endpoint.getConnectHost())) {
            // 经由 SSH 隧道或本地回环中继连接时，按真实远端主机名做 TOFU 证书绑定，避免随机回环端口污染证书缓存
            flags.add("/cert:tofu,name:" + sanitizeRdpValue(remoteHost.trim()));
        } else {
            flags.add("/cert:tofu");
        }
        if (isSdlFreeRdp) {
            // 禁用 sdl-freerdp 阻塞式原生 SDL 连接/错误弹窗，错误统一由 BoviniShell 托管面板与 Toast 呈现
            flags.add("-sdl-connection-dialog");
        }
        if (config.getDisplayName() != null && !config.getDisplayName().isBlank()) {
            flags.add("/t:" + sanitizeRdpValue(config.getDisplayName().trim()));
        }

        if (isFreeRdp3) {
            return new LaunchSpec(List.of(binary, "/args-from:stdin"), flags);
        }

        List<String> cmd = new ArrayList<>(flags.size() + 2);
        cmd.add(binary);
        cmd.addAll(flags);
        List<String> stdin = new ArrayList<>();
        if (hasPassword) {
            cmd.add("/from-stdin");
            stdin.add(sanitizeRdpValue(config.getPassword()));
        }
        return new LaunchSpec(cmd, stdin);
    }

    /**
     * 解析 RDP 本地共享盘根目录（RDPDR {@code \\tsclient\BoviniShare}）。
     *
     * @param config          RDP 会话配置
     * @param createIfMissing 当目录不存在时是否自动创建
     * @return 本地共享目录路径；若未启用共享盘返回 null
     */
    public static Path resolveRdpSharedDriveDir(SessionConfig config, boolean createIfMissing) {
        if (config == null || !config.isRdpSharedDriveEnabled()) {
            return null;
        }
        String custom = config.getRdpSharedDrivePath();
        Path dir;
        if (!custom.isEmpty()) {
            dir = Path.of(custom);
        } else {
            String userHome = System.getProperty("user.home", ".");
            Path desktop = Path.of(userHome, "Desktop");
            Path base = Files.isDirectory(desktop) ? desktop : Path.of(userHome);
            dir = base.resolve("BoviniShellShare");
        }
        if (createIfMissing) {
            try {
                Files.createDirectories(dir);
            } catch (IOException ex) {
                log.warn("Failed to create RDP shared drive directory {}: {}", dir, ex.getMessage());
                return null;
            }
        }
        return dir;
    }

    /**
     * 将拖拽入窗口的本地文件、嵌套文件夹与压缩包递归复制到 RDP 共享目录（自动防止将目录复制到自身子目录导致死循环）。
     *
     * @param items     待传输的文件/文件夹列表
     * @param sharedDir 目标本地共享目录
     * @return 成功复制的顶级条目数量
     */
    public static int copyItemsToSharedDrive(List<File> items, Path sharedDir) throws IOException {
        if (items == null || items.isEmpty() || sharedDir == null) {
            return 0;
        }
        Files.createDirectories(sharedDir);
        Path normalizedDestRoot = sharedDir.toAbsolutePath().normalize();
        int copiedTopItems = 0;
        for (File item : items) {
            if (item == null || !item.exists()) {
                continue;
            }
            Path src = item.toPath().toAbsolutePath().normalize();
            Path dst = normalizedDestRoot.resolve(src.getFileName()).normalize();
            if (!dst.startsWith(normalizedDestRoot)) {
                throw new IOException("Illegal target path outside shared drive: " + item.getName());
            }
            if (src.equals(dst)) {
                copiedTopItems++;
                continue;
            }
            if (Files.isDirectory(src)) {
                if (dst.startsWith(src)) {
                    throw new IOException("Cannot copy directory into itself: " + src);
                }
                copyDirectoryRecursively(src, dst);
            } else {
                Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
            }
            copiedTopItems++;
        }
        return copiedTopItems;
    }

    private static void copyDirectoryRecursively(Path sourceDir, Path targetDir) throws IOException {
        try (Stream<Path> walk = Files.walk(sourceDir)) {
            List<Path> entries = walk.toList();
            for (Path src : entries) {
                Path rel = sourceDir.relativize(src);
                Path dst = targetDir.resolve(rel);
                if (Files.isDirectory(src)) {
                    Files.createDirectories(dst);
                } else {
                    if (dst.getParent() != null) {
                        Files.createDirectories(dst.getParent());
                    }
                    Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static Rectangle detectUsableScreenBounds() {
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                return GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
            }
        } catch (Exception ex) {
            log.debug("Detecting usable screen bounds skipped: {}", ex.getMessage());
        }
        return null;
    }

    /**
     * 按当前显示器可用逻辑工作区（自动扣除 macOS 顶部菜单栏、Dock 与 28pt 窗口标题栏）
     * 默认以“窗口化铺满屏幕可用区域”尺寸打开原生 RDP 窗口，左右与底部严丝合缝不溢出边界。
     */
    public static int[] computeFittedLocalWindowSize(int remoteW, int remoteH, Rectangle usableBounds) {
        int safeW = Math.max(640, remoteW);
        int safeH = Math.max(480, remoteH);
        if (usableBounds == null || usableBounds.width <= 0 || usableBounds.height <= 0) {
            return new int[]{Math.min(safeW, 1440), Math.min(safeH, 900)};
        }
        int titleBarHeight = 28;
        int winW = Math.max(640, usableBounds.width);
        int winH = Math.max(480, usableBounds.height - titleBarHeight);
        return new int[]{winW, winH};
    }

    private static Path findMacRdpAppBundle() {
        String userHome = System.getProperty("user.home", "");
        List<Path> candidates = List.of(
                Path.of("/Applications/Windows App.app"),
                Path.of(userHome, "Applications", "Windows App.app"),
                Path.of("/Applications/Microsoft Remote Desktop.app"),
                Path.of(userHome, "Applications", "Microsoft Remote Desktop.app")
        );
        for (Path candidate : candidates) {
            if (Files.exists(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static String findExecutableOnPath(String... candidates) {
        List<String> searchDirs = new ArrayList<>();
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null && !pathEnv.isBlank()) {
            String[] dirs = pathEnv.split(System.getProperty("path.separator", ":"));
            for (String dir : dirs) {
                if (dir != null && !dir.isBlank()) {
                    searchDirs.add(dir);
                }
            }
        }
        // macOS GUI 进程默认 PATH 不一定包含 Homebrew 目录，补充常见安装路径
        searchDirs.add("/opt/homebrew/bin");
        searchDirs.add("/usr/local/bin");
        for (String name : candidates) {
            for (String dir : searchDirs) {
                Path bin = Path.of(dir, name);
                if (Files.isRegularFile(bin) && Files.isExecutable(bin)) {
                    return bin.toAbsolutePath().toString();
                }
            }
        }
        return null;
    }

    private static void feedStdinQuietly(Process proc, List<String> stdinLines) {
        if (proc == null || stdinLines == null || stdinLines.isEmpty()) {
            return;
        }
        try (OutputStream os = proc.getOutputStream()) {
            for (String line : stdinLines) {
                if (line != null) {
                    os.write(line.getBytes(StandardCharsets.UTF_8));
                    os.write('\n');
                }
            }
            os.flush();
        } catch (IOException ex) {
            log.debug("Writing RDP stdin arguments skipped: {}", ex.getMessage());
        }
    }

    private static boolean isLauncherShimCommand(List<String> command) {
        if (command == null || command.isEmpty()) {
            return false;
        }
        String cmd0 = command.get(0).toLowerCase(Locale.ROOT);
        return "open".equals(cmd0) || "xdg-open".equals(cmd0);
    }

    static boolean isFreeRdpCommand(List<String> command) {
        if (command == null || command.isEmpty() || command.get(0) == null) {
            return false;
        }
        String bin = Path.of(command.get(0)).getFileName().toString().toLowerCase(Locale.ROOT);
        return bin.contains("freerdp");
    }

    static boolean isLoopbackHost(String host) {
        if (host == null || host.isBlank()) {
            return false;
        }
        String normalized = host.trim().toLowerCase(Locale.ROOT);
        return "127.0.0.1".equals(normalized)
                || "localhost".equals(normalized)
                || "::1".equals(normalized)
                || "[::1]".equals(normalized);
    }

    static boolean shouldUseLocalLoopbackRelay(List<String> command, ResolvedEndpoint endpoint) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return os.contains("mac")
                && endpoint != null
                && !endpoint.isTunneled()
                && !isLoopbackHost(endpoint.getConnectHost())
                && isFreeRdpCommand(command);
    }

    private static void closeRelayQuietly(LocalTcpLoopbackRelay relay) {
        if (relay != null) {
            relay.close();
        }
    }

    static void verifyLaunchedProcess(Process proc, List<String> command, ProcessOutputMonitor monitor)
            throws ServerException {
        if (proc == null || command == null || command.isEmpty()) {
            return;
        }
        boolean isLauncherShim = isLauncherShimCommand(command);
        long waitMs = isLauncherShim ? 3_000L : 350L;
        try {
            if (!proc.waitFor(waitMs, TimeUnit.MILLISECONDS)) {
                return;
            }
            int exitCode = proc.exitValue();
            if (exitCode == 0) {
                return;
            }
            if (monitor != null) {
                monitor.awaitDrain(300L);
            }
            String output = monitor != null ? monitor.getErrorSummary() : "";
            String cmd0 = command.get(0).toLowerCase(Locale.ROOT);
            if ("open".equals(cmd0)) {
                String msg = I18nUtils.getString(I18nKeys.DESKTOP_RDP_NO_CLIENT_MAC);
                if (!output.isEmpty()) {
                    msg = msg + " (" + output + ")";
                }
                throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR, msg);
            }
            String detail = output.isEmpty() ? ("exitCode=" + exitCode) : output;
            throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                    "Native RDP client failed to launch (" + command.get(0) + "): " + detail);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 后台虚拟线程持续排空原生 RDP 客户端 stdout/stderr（彻底避免 64KB 管道写满阻塞），
     * 并在客户端意外退出时记录错误摘要与触发上层回调。
     */
    static final class ProcessOutputMonitor {
        private final Process process;
        private final String sessionName;
        private final boolean launcherShim;
        private final AtomicBoolean sessionClosed;
        private final AtomicReference<Process> activeProcessRef;
        private final LocalTcpLoopbackRelay loopbackRelay;
        private final AtomicReference<BiConsumer<Integer, String>> exitListenerRef;
        private final AtomicReference<String> rootCauseErrorLine = new AtomicReference<>("");
        private final AtomicReference<String> lastErrorLine = new AtomicReference<>("");
        private final AtomicReference<String> lastOutputLine = new AtomicReference<>("");
        private final CountDownLatch drainFinished = new CountDownLatch(1);

        ProcessOutputMonitor(
                Process process,
                String sessionName,
                boolean launcherShim,
                AtomicBoolean sessionClosed,
                AtomicReference<Process> activeProcessRef,
                LocalTcpLoopbackRelay loopbackRelay,
                AtomicReference<BiConsumer<Integer, String>> exitListenerRef
        ) {
            this.process = process;
            this.sessionName = sessionName;
            this.launcherShim = launcherShim;
            this.sessionClosed = sessionClosed;
            this.activeProcessRef = activeProcessRef;
            this.loopbackRelay = loopbackRelay;
            this.exitListenerRef = exitListenerRef;
        }

        void start() {
            AppExecutors.virtualIo().execute(() -> {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        String trimmed = line.trim();
                        if (trimmed.isEmpty()) {
                            continue;
                        }
                        lastOutputLine.set(trimmed);
                        if (trimmed.contains("[ERROR]") || trimmed.contains("ERRCONNECT_")
                                || trimmed.contains("failed") || trimmed.contains("Failed")) {
                            if (isRootCauseErrorLine(trimmed)) {
                                rootCauseErrorLine.compareAndSet("", trimmed);
                            }
                            lastErrorLine.set(trimmed);
                            log.warn("RDP client [{}]: {}", sessionName, trimmed);
                        } else {
                            log.debug("RDP client [{}]: {}", sessionName, trimmed);
                        }
                    }
                } catch (IOException ex) {
                    log.debug("RDP client output stream closed for [{}]: {}", sessionName, ex.getMessage());
                } finally {
                    drainFinished.countDown();
                }

                try {
                    int exitCode = process.waitFor();
                    boolean isCurrentProcess = activeProcessRef == null || activeProcessRef.get() == process;
                    if (!launcherShim && !sessionClosed.get() && isCurrentProcess) {
                        String detail = getErrorSummary();
                        if (isNormalUserDisconnect(exitCode, detail)) {
                            log.info("RDP client [{}] closed by user (code={})", sessionName, exitCode);
                        } else {
                            log.warn("RDP client [{}] exited abnormally (code={}): {}", sessionName, exitCode, detail);
                        }
                        BiConsumer<Integer, String> listener = exitListenerRef.get();
                        if (listener != null) {
                            listener.accept(exitCode, detail);
                        }
                    }
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
            });
        }

        void awaitDrain(long timeoutMs) {
            try {
                drainFinished.await(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }

        String getErrorSummary() {
            String summary;
            String root = rootCauseErrorLine.get();
            if (root != null && !root.isEmpty()) {
                summary = root;
            } else {
                String err = lastErrorLine.get();
                if (err != null && !err.isEmpty()) {
                    summary = err;
                } else {
                    String out = lastOutputLine.get();
                    summary = out != null ? out : "";
                }
            }
            if (loopbackRelay != null) {
                String upstreamErr = loopbackRelay.getLastUpstreamError();
                if (upstreamErr != null && !upstreamErr.isEmpty() && !summary.contains(upstreamErr)) {
                    summary = summary.isEmpty() ? upstreamErr : (summary + " (" + upstreamErr + ")");
                }
            }
            return summary;
        }

        private static boolean isRootCauseErrorLine(String line) {
            return line.contains("ERRCONNECT_LOGON_FAILURE")
                    || line.contains("ERRCONNECT_AUTHENTICATION_FAILED")
                    || line.contains("ERRCONNECT_ACCOUNT_LOCKED_OUT")
                    || line.contains("ERRCONNECT_PASSWORD_EXPIRED")
                    || line.contains("ERRCONNECT_PASSWORD_MUST_CHANGE")
                    || line.contains("ERRCONNECT_ACCOUNT_DISABLED")
                    || line.contains("ERRCONNECT_INSUFFICIENT_PRIVILEGES")
                    || line.contains("Host key verification failed")
                    || line.contains("ERRCONNECT_CONNECT_FAILED")
                    || line.contains("ERRCONNECT_SECURITY_NEGO_CONNECT_FAILED")
                    || line.contains("ERRCONNECT_DNS_NAME_NOT_FOUND");
        }
    }

    /**
     * 判断原生 RDP 客户端退出是否属于用户主动关闭窗口（例如 FreeRDP 3 正常关闭窗口时返回退出码 12 或 145 / ERRCONNECT_CONNECT_CANCELLED），
     * 避免将正常关闭误报为异常连接失败。
     */
    public static boolean isNormalUserDisconnect(int exitCode, String rawError) {
        if (exitCode == 0 || exitCode == 12) {
            return true;
        }
        String raw = rawError != null ? rawError : "";
        if (exitCode == 145 && raw.contains("ERRCONNECT_CONNECT_CANCELLED")) {
            return !raw.contains("ERRCONNECT_CONNECT_FAILED")
                    && !raw.contains("ERRCONNECT_LOGON_FAILURE")
                    && !raw.contains("ERRCONNECT_AUTHENTICATION_FAILED")
                    && !raw.contains("ERRCONNECT_SECURITY_NEGO_CONNECT_FAILED")
                    && !raw.contains("Host key verification failed");
        }
        return false;
    }

    /**
     * 将底层 FreeRDP / 原生客户端退出码与原始错误行翻译为面向用户的清晰双语诊断提示。
     */
    public static String formatProcessExitMessage(int exitCode, String rawError) {
        String raw = rawError != null ? rawError.trim() : "";
        if (raw.contains("ERRCONNECT_LOGON_FAILURE") || raw.contains("ERRCONNECT_AUTHENTICATION_FAILED")) {
            return I18nUtils.getString(I18nKeys.DESKTOP_RDP_ERROR_LOGON_FAILURE);
        }
        if (raw.contains("ERRCONNECT_ACCOUNT_LOCKED_OUT")) {
            return I18nUtils.getString(I18nKeys.DESKTOP_RDP_ERROR_ACCOUNT_LOCKED);
        }
        if (raw.contains("ERRCONNECT_PASSWORD_EXPIRED")) {
            return I18nUtils.getString(I18nKeys.DESKTOP_RDP_ERROR_PASSWORD_EXPIRED, "ERRCONNECT_PASSWORD_EXPIRED");
        }
        if (raw.contains("ERRCONNECT_PASSWORD_MUST_CHANGE")) {
            return I18nUtils.getString(I18nKeys.DESKTOP_RDP_ERROR_PASSWORD_EXPIRED, "ERRCONNECT_PASSWORD_MUST_CHANGE");
        }
        if (raw.contains("Host key verification failed")) {
            return I18nUtils.getString(I18nKeys.DESKTOP_RDP_ERROR_CERT_MISMATCH);
        }
        if (raw.contains("ERRCONNECT_CONNECT_FAILED")
                || raw.contains("ERRCONNECT_SECURITY_NEGO_CONNECT_FAILED")
                || raw.contains("ERRCONNECT_DNS_NAME_NOT_FOUND")) {
            return I18nUtils.getString(I18nKeys.DESKTOP_RDP_ERROR_CONNECT_FAILED, raw);
        }
        String fallback = raw.isEmpty() ? ("exitCode=" + exitCode) : raw;
        return I18nUtils.getString(I18nKeys.DESKTOP_RDP_ERROR_GENERIC, exitCode, fallback);
    }

    private static Process defaultStartProcess(List<String> command, Path rdpFile) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);
        if (isFreeRdpCommand(command)) {
            // 清除系统 HTTP/SOCKS 代理变量，避免 FreeRDP 误将直连或 127.0.0.1 中继流量路由到本机代理端口
            Map<String, String> env = pb.environment();
            env.remove("http_proxy");
            env.remove("https_proxy");
            env.remove("all_proxy");
            env.remove("HTTP_PROXY");
            env.remove("HTTPS_PROXY");
            env.remove("ALL_PROXY");
        }
        return pb.start();
    }

    private static void applyPosixPermissions(Path path, Set<PosixFilePermission> perms) {
        try {
            if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                Files.setPosixFilePermissions(path, perms);
            }
        } catch (IOException ex) {
            log.debug("Skipping POSIX permission hardening on {}: {}", path, ex.getMessage());
        }
    }

    private static void scrubTempFiles(Path rdpFile, Path tempDir) {
        if (rdpFile != null) {
            try {
                if (Files.exists(rdpFile)) {
                    Files.writeString(rdpFile, "", StandardCharsets.UTF_8, StandardOpenOption.TRUNCATE_EXISTING);
                    Files.deleteIfExists(rdpFile);
                }
            } catch (IOException ex) {
                log.debug("Cleaning temporary .rdp file failed: {}", ex.getMessage());
            }
        }
        if (tempDir != null) {
            try {
                Files.deleteIfExists(tempDir);
            } catch (IOException ex) {
                log.debug("Cleaning temporary RDP directory failed: {}", ex.getMessage());
            }
        }
    }

    private static String sanitizeFileStem(String name) {
        if (name == null || name.isBlank()) {
            return "session";
        }
        String cleaned = name.replaceAll("[^a-zA-Z0-9._-]", "_");
        return cleaned.isEmpty() ? "session" : cleaned.substring(0, Math.min(48, cleaned.length()));
    }

    private static String sanitizeRdpValue(String val) {
        return val.replace("\r", "").replace("\n", "");
    }

    /**
     * 活动受管原生 RDP 会话句柄（维护临时 `.rdp` 配置、拉起命令与底层 SSH 跳板隧道生命周期）。
     */
    public static final class ManagedRdpSession implements AutoCloseable {
        private final SessionConfig config;
        private final ResolvedEndpoint endpoint;
        private final LocalTcpLoopbackRelay loopbackRelay;
        private final Path tempDir;
        private final Path rdpFile;
        private final LaunchSpec launchSpec;
        private final RdpProcessStarter processStarter;
        private final AtomicReference<BiConsumer<Integer, String>> onProcessExitListener = new AtomicReference<>();
        private final AtomicReference<Process> activeProcessRef = new AtomicReference<>();
        private final AtomicBoolean closed = new AtomicBoolean(false);

        ManagedRdpSession(
                SessionConfig config,
                ResolvedEndpoint endpoint,
                LocalTcpLoopbackRelay loopbackRelay,
                Path tempDir,
                Path rdpFile,
                LaunchSpec launchSpec,
                Process process,
                RdpProcessStarter processStarter
        ) {
            this.config = config;
            this.endpoint = endpoint;
            this.loopbackRelay = loopbackRelay;
            this.tempDir = tempDir;
            this.rdpFile = rdpFile;
            this.launchSpec = launchSpec;
            this.activeProcessRef.set(process);
            this.processStarter = processStarter;
        }

        ProcessOutputMonitor attachProcessMonitor(Process targetProcess) {
            if (targetProcess == null) {
                return null;
            }
            ProcessOutputMonitor monitor = new ProcessOutputMonitor(
                    targetProcess,
                    config.getDisplayName(),
                    isLauncherShimCommand(launchSpec.command()),
                    closed,
                    activeProcessRef,
                    loopbackRelay,
                    onProcessExitListener
            );
            monitor.start();
            return monitor;
        }

        public void setOnProcessExitListener(BiConsumer<Integer, String> listener) {
            this.onProcessExitListener.set(listener);
        }

        public void relaunchClient() throws ServerException {
            if (closed.get()) {
                throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR, "Managed RDP session is closed");
            }
            try {
                if (!Files.exists(rdpFile)) {
                    Files.writeString(
                            rdpFile,
                            buildRdpFileContent(config, endpoint.getConnectHost(), endpoint.getConnectPort()),
                            StandardCharsets.UTF_8,
                            StandardOpenOption.CREATE,
                            StandardOpenOption.TRUNCATE_EXISTING,
                            StandardOpenOption.WRITE
                    );
                }
                Process previous = activeProcessRef.get();
                Process restarted = processStarter.start(launchSpec.command(), rdpFile);
                feedStdinQuietly(restarted, launchSpec.stdinLines());
                activeProcessRef.set(restarted);
                if (previous != null && previous.isAlive() && !isLauncherShimCommand(launchSpec.command())) {
                    previous.destroy();
                }
                ProcessOutputMonitor monitor = attachProcessMonitor(restarted);
                verifyLaunchedProcess(restarted, launchSpec.command(), monitor);
            } catch (ServerException se) {
                throw se;
            } catch (IOException ex) {
                throw new ServerException(ErrorCode.SERVER_REMOTE_DESKTOP_ERROR,
                        "Failed to relaunch native RDP client: " + ex.getMessage(), ex);
            }
        }

        public ResolvedEndpoint getEndpoint() {
            return endpoint;
        }

        public Path getRdpFile() {
            return rdpFile;
        }

        public List<String> getLaunchCommand() {
            return launchSpec.command();
        }

        public boolean isActive() {
            return !closed.get() && !endpoint.isClosed() && (loopbackRelay == null || !loopbackRelay.isClosed());
        }

        @Override
        public void close() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            Process p = activeProcessRef.getAndSet(null);
            if (p != null && p.isAlive() && !isLauncherShimCommand(launchSpec.command())) {
                // 仅对直接阻塞运行的前台客户端进程（mstsc / freerdp / remmina）发送关闭信号，避免误杀 macOS open 命令启动器
                p.destroy();
            }
            closeRelayQuietly(loopbackRelay);
            scrubTempFiles(rdpFile, tempDir);
            endpoint.close();
        }
    }
}
