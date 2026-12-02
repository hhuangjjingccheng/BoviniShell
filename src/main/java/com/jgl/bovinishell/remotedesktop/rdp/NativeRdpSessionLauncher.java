package com.jgl.bovinishell.remotedesktop.rdp;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.remotedesktop.SshTunnelEndpointResolver;
import com.jgl.bovinishell.remotedesktop.SshTunnelEndpointResolver.ResolvedEndpoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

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

            List<String> command = buildLaunchCommand(config, endpoint, rdpFile);
            Process proc = processStarter.start(command, rdpFile);
            log.info("Launched native RDP client {} for [{}] ({})",
                    command.get(0), config.getDisplayName(), endpoint.describeSummary());
            return new ManagedRdpSession(config, endpoint, tempDir, rdpFile, command, proc, processStarter);
        } catch (Exception ex) {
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
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String rdpPath = rdpFile.toAbsolutePath().toString();

        if (os.contains("win")) {
            return List.of("mstsc.exe", rdpPath);
        }
        if (os.contains("mac")) {
            Path windowsApp = Path.of("/Applications/Windows App.app");
            if (Files.exists(windowsApp)) {
                return List.of("open", "-a", windowsApp.toString(), rdpPath);
            }
            Path msRemoteDesktop = Path.of("/Applications/Microsoft Remote Desktop.app");
            if (Files.exists(msRemoteDesktop)) {
                return List.of("open", "-a", msRemoteDesktop.toString(), rdpPath);
            }
            String freerdp = findExecutableOnPath("sdl-freerdp", "xfreerdp3", "xfreerdp");
            if (freerdp != null) {
                return buildFreeRdpArgs(freerdp, config, endpoint);
            }
            return List.of("open", rdpPath);
        }

        // Linux / BSD
        String freerdp = findExecutableOnPath("xfreerdp3", "xfreerdp", "wlfreerdp", "sdl-freerdp");
        if (freerdp != null) {
            return buildFreeRdpArgs(freerdp, config, endpoint);
        }
        String remmina = findExecutableOnPath("remmina");
        if (remmina != null) {
            return List.of(remmina, "-c", rdpPath);
        }
        return List.of("xdg-open", rdpPath);
    }

    private static List<String> buildFreeRdpArgs(String binary, SessionConfig config, ResolvedEndpoint endpoint) {
        List<String> args = new ArrayList<>();
        args.add(binary);
        args.add("/v:" + endpoint.getConnectHost() + ":" + endpoint.getConnectPort());
        if (config.getUsername() != null && !config.getUsername().isBlank()) {
            args.add("/u:" + config.getUsername().trim());
        }
        if (config.getRdpDomain() != null && !config.getRdpDomain().isBlank()) {
            args.add("/d:" + config.getRdpDomain().trim());
        }
        if (config.isRemoteDesktopScaleFit()) {
            args.add("/dynamic-resolution");
        }
        int[] wh = parseResolutionDimensions(config.getRdpResolution());
        args.add("/size:" + wh[0] + "x" + wh[1]);
        args.add("/cert:tofu");
        return args;
    }

    private static String findExecutableOnPath(String... candidates) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null || pathEnv.isBlank()) {
            return null;
        }
        String[] dirs = pathEnv.split(System.getProperty("path.separator", ":"));
        for (String name : candidates) {
            for (String dir : dirs) {
                if (dir == null || dir.isBlank()) {
                    continue;
                }
                Path bin = Path.of(dir, name);
                if (Files.isRegularFile(bin) && Files.isExecutable(bin)) {
                    return bin.toAbsolutePath().toString();
                }
            }
        }
        return null;
    }

    private static Process defaultStartProcess(List<String> command, Path rdpFile) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);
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
        private final Path tempDir;
        private final Path rdpFile;
        private final List<String> launchCommand;
        private final RdpProcessStarter processStarter;
        private volatile Process process;
        private final AtomicBoolean closed = new AtomicBoolean(false);

        ManagedRdpSession(
                SessionConfig config,
                ResolvedEndpoint endpoint,
                Path tempDir,
                Path rdpFile,
                List<String> launchCommand,
                Process process,
                RdpProcessStarter processStarter
        ) {
            this.config = config;
            this.endpoint = endpoint;
            this.tempDir = tempDir;
            this.rdpFile = rdpFile;
            this.launchCommand = List.copyOf(launchCommand);
            this.process = process;
            this.processStarter = processStarter;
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
                this.process = processStarter.start(launchCommand, rdpFile);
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
            return launchCommand;
        }

        public boolean isActive() {
            return !closed.get() && !endpoint.isClosed();
        }

        @Override
        public void close() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            Process p = this.process;
            if (p != null && p.isAlive()) {
                String cmd0 = launchCommand.isEmpty() ? "" : launchCommand.get(0).toLowerCase(Locale.ROOT);
                // 仅对直接阻塞运行的前台客户端进程（mstsc / freerdp / remmina）发送关闭信号，避免误杀 macOS open 命令启动器
                if (!cmd0.equals("open") && !cmd0.equals("xdg-open")) {
                    p.destroy();
                }
            }
            scrubTempFiles(rdpFile, tempDir);
            endpoint.close();
        }
    }
}
