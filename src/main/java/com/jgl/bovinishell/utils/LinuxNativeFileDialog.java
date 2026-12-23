package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.utils.NativeFileChooser.BackendResult;
import com.jgl.bovinishell.utils.NativeFileChooser.FileFilter;
import com.jgl.bovinishell.utils.NativeFileChooser.Mode;
import com.jgl.bovinishell.utils.NativeFileChooser.Request;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Window;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Linux 桌面原生文件管理器桥接器 ({@code LinuxNativeFileDialog})。
 * <p>
 * 自动感知当前桌面环境（{@code XDG_CURRENT_DESKTOP} / {@code DESKTOP_SESSION} / {@code KDE_FULL_SESSION}）：
 * <ul>
 *   <li><b>KDE Plasma / LXQt</b>：优先调用 {@code kdialog}（原生 Qt/Dolphin 文件管理器），其次 {@code zenity} / {@code qarma}；</li>
 *   <li><b>GNOME / Ubuntu / Fedora / XFCE / Cinnamon / MATE / Wayland / Flatpak</b>：优先调用 {@code zenity}
 *       （原生 GTK / XDG Desktop Portal 文件管理器），其次 {@code kdialog} / {@code qarma}；</li>
 *   <li>通过独立后台线程 + Swing {@code SecondaryLoop} 执行子进程，零阻塞 EDT，且精准区分用户取消（退出码 1）与工具不可用。</li>
 * </ul>
 */
final class LinuxNativeFileDialog {
    private static final Logger log = LoggerFactory.getLogger(LinuxNativeFileDialog.class);

    private static final Map<String, String> EXECUTABLE_CACHE = new ConcurrentHashMap<>();
    private static final String NOT_FOUND_MARKER = "";

    private LinuxNativeFileDialog() {
    }

    /**
     * Linux 原生桌面文件对话框后端。
     */
    enum LinuxBackend {
        ZENITY("zenity"),
        KDIALOG("kdialog"),
        QARMA("qarma");

        private final String executable;

        LinuxBackend(String executable) {
            this.executable = executable;
        }

        String executable() {
            return executable;
        }
    }

    /**
     * 打开 Linux 当前桌面环境的原生文件/文件夹管理器。
     */
    static BackendResult show(Window owner, Request request) {
        List<LinuxBackend> order = resolveBackendOrder(
                System.getenv("XDG_CURRENT_DESKTOP"),
                System.getenv("DESKTOP_SESSION"),
                System.getenv("KDE_FULL_SESSION"),
                request.mode()
        );
        List<Map.Entry<LinuxBackend, String>> available = new ArrayList<>();
        for (LinuxBackend backend : order) {
            String execPath = findExecutableOnPath(backend.executable());
            if (execPath != null) {
                available.add(Map.entry(backend, execPath));
            }
        }
        if (available.isEmpty()) {
            return BackendResult.unavailable();
        }
        return NativeFileChooser.runBlockingNativeDialog(
                owner,
                true,
                "linux-native-file-dialog",
                () -> executeFirstWorkingBackend(available, request)
        );
    }

    /**
     * 根据桌面环境与选择模式解析优先后端顺序（纯函数，便于跨平台单测）。
     */
    static List<LinuxBackend> resolveBackendOrder(
            String xdgCurrentDesktop,
            String desktopSession,
            String kdeFullSession,
            Mode mode
    ) {
        boolean isKde = isKdeDesktop(xdgCurrentDesktop, desktopSession, kdeFullSession);
        // kdialog 的 --getexistingdirectory 仅支持单目录选择；多目录选择时优先 zenity
        if (mode == Mode.OPEN_DIRECTORIES) {
            return isKde
                    ? List.of(LinuxBackend.ZENITY, LinuxBackend.KDIALOG, LinuxBackend.QARMA)
                    : List.of(LinuxBackend.ZENITY, LinuxBackend.QARMA, LinuxBackend.KDIALOG);
        }
        if (isKde) {
            return List.of(LinuxBackend.KDIALOG, LinuxBackend.ZENITY, LinuxBackend.QARMA);
        }
        return List.of(LinuxBackend.ZENITY, LinuxBackend.KDIALOG, LinuxBackend.QARMA);
    }

    static boolean isKdeDesktop(String xdgCurrentDesktop, String desktopSession, String kdeFullSession) {
        if ("true".equalsIgnoreCase(kdeFullSession)) {
            return true;
        }
        String combined = ((xdgCurrentDesktop != null ? xdgCurrentDesktop : "")
                + " " + (desktopSession != null ? desktopSession : "")).toLowerCase(Locale.ROOT);
        return combined.contains("kde") || combined.contains("plasma") || combined.contains("lxqt");
    }

    /**
     * 构造 {@code zenity} / {@code qarma} 命令行参数（纯函数，便于跨平台单测）。
     */
    static List<String> buildZenityCommand(String executable, Request request) {
        List<String> cmd = new ArrayList<>();
        cmd.add(executable);
        cmd.add("--file-selection");

        String title = NativeFileChooser.cleanTitle(request.title());
        if (!title.isBlank()) {
            cmd.add("--title=" + title);
        }
        if (request.mode().isDirectoryMode()) {
            cmd.add("--directory");
        }
        if (request.mode().isMultiSelect()) {
            cmd.add("--multiple");
            cmd.add("--separator=\n");
        }
        if (request.mode().isSaveMode()) {
            cmd.add("--save");
            cmd.add("--confirm-overwrite");
        }

        String filenameArg = formatZenityFilenameArg(request);
        if (filenameArg != null && !filenameArg.isBlank()) {
            cmd.add("--filename=" + filenameArg);
        }

        if (!request.mode().isDirectoryMode() && !request.filters().isEmpty()) {
            for (FileFilter f : request.filters()) {
                if (f.isEmpty()) {
                    continue;
                }
                StringJoiner patterns = new StringJoiner(" ");
                for (String ext : f.extensions()) {
                    patterns.add("*." + ext);
                    String upper = ext.toUpperCase(Locale.ROOT);
                    if (!upper.equals(ext)) {
                        patterns.add("*." + upper);
                    }
                }
                String label = f.description().isBlank() ? patterns.toString() : f.description();
                cmd.add("--file-filter=" + label + " | " + patterns);
            }
            cmd.add("--file-filter=All files | *");
        }
        return cmd;
    }

    /**
     * 构造 {@code kdialog} 命令行参数（纯函数，便于跨平台单测）。
     */
    static List<String> buildKDialogCommand(String executable, Request request) {
        List<String> cmd = new ArrayList<>();
        cmd.add(executable);

        String title = NativeFileChooser.cleanTitle(request.title());
        if (!title.isBlank()) {
            cmd.add("--title");
            cmd.add(title);
        }

        File startDir = NativeFileChooser.sanitizeInitialDirectory(request.initialDirectory());
        String startDirPath = startDir != null
                ? startDir.getAbsolutePath()
                : System.getProperty("user.home", ".");

        switch (request.mode()) {
            case OPEN_DIRECTORY, OPEN_DIRECTORIES -> {
                cmd.add("--getexistingdirectory");
                cmd.add(startDirPath);
            }
            case SAVE_FILE -> {
                cmd.add("--getsavefilename");
                String saveStart = !request.defaultFileName().isBlank()
                        ? new File(startDirPath, request.defaultFileName()).getAbsolutePath()
                        : startDirPath;
                cmd.add(saveStart);
                String filter = formatKDialogFilter(request.filters());
                if (!filter.isBlank()) {
                    cmd.add(filter);
                }
            }
            case OPEN_FILE, OPEN_FILES -> {
                cmd.add("--getopenfilename");
                if (request.mode().isMultiSelect()) {
                    cmd.add("--multiple");
                    cmd.add("--separate-output");
                }
                cmd.add(startDirPath);
                String filter = formatKDialogFilter(request.filters());
                if (!filter.isBlank()) {
                    cmd.add(filter);
                }
            }
        }
        return cmd;
    }

    /**
     * 格式化 {@code zenity --filename} 参数：
     * 目录路径末尾补齐 {@code /} 以确保 Zenity 直接进入该目录内部（如 {@code ~/.ssh/}），而非选中目录本身。
     */
    static String formatZenityFilenameArg(Request request) {
        File startDir = NativeFileChooser.sanitizeInitialDirectory(request.initialDirectory());
        if (request.mode().isSaveMode()) {
            if (!request.defaultFileName().isBlank()) {
                return startDir != null
                        ? new File(startDir, request.defaultFileName()).getAbsolutePath()
                        : request.defaultFileName();
            }
            if (startDir != null) {
                return ensureTrailingSlash(startDir.getAbsolutePath());
            }
            return null;
        }
        if (startDir != null) {
            return ensureTrailingSlash(startDir.getAbsolutePath());
        }
        return null;
    }

    /**
     * 格式化 {@code kdialog} 文件类型过滤器字符串（{@code *.ext1 *.ext2|Label\n*|All files}）。
     */
    static String formatKDialogFilter(List<FileFilter> filters) {
        if (filters == null || filters.isEmpty()) {
            return "";
        }
        StringJoiner lines = new StringJoiner("\n");
        for (FileFilter f : filters) {
            if (f == null || f.isEmpty()) {
                continue;
            }
            StringJoiner patterns = new StringJoiner(" ");
            for (String ext : f.extensions()) {
                patterns.add("*." + ext);
            }
            String label = f.description().isBlank() ? patterns.toString() : f.description();
            lines.add(patterns + "|" + label);
        }
        if (lines.length() == 0) {
            return "";
        }
        lines.add("*|All files");
        return lines.toString();
    }

    /**
     * 解析子进程标准输出中的文件路径列表（按换行拆分，兼容路径含空格与尾部换行）。
     */
    static List<File> parseOutputLines(String stdout) {
        if (stdout == null || stdout.isBlank()) {
            return List.of();
        }
        List<File> files = new ArrayList<>();
        String[] lines = stdout.split("\\R");
        for (String line : lines) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                files.add(new File(trimmed));
            }
        }
        return files;
    }

    private static BackendResult executeFirstWorkingBackend(
            List<Map.Entry<LinuxBackend, String>> backends,
            Request request
    ) {
        for (Map.Entry<LinuxBackend, String> entry : backends) {
            LinuxBackend backend = entry.getKey();
            String executable = entry.getValue();
            List<String> cmd = backend == LinuxBackend.KDIALOG
                    ? buildKDialogCommand(executable, request)
                    : buildZenityCommand(executable, request);
            BackendResult result = runProcess(cmd);
            if (result.status() != BackendResult.Status.UNAVAILABLE) {
                return result;
            }
        }
        return BackendResult.unavailable();
    }

    private static BackendResult runProcess(List<String> command) {
        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);
            process = pb.start();

            String stdout;
            try (InputStream in = process.getInputStream()) {
                stdout = readUtf8(in);
            }

            int exitCode = process.waitFor();
            if (exitCode == 0) {
                List<File> files = parseOutputLines(stdout);
                return files.isEmpty() ? BackendResult.cancelled() : BackendResult.selected(files);
            }
            if (exitCode == 1) {
                // zenity / kdialog 约定退出码 1 表示用户点击取消或关闭
                return BackendResult.cancelled();
            }
            log.debug("Linux 原生文件管理器退出异常: cmd={}, exitCode={}", command.getFirst(), exitCode);
            return BackendResult.unavailable();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            if (process != null) {
                process.destroyForcibly();
            }
            return BackendResult.cancelled();
        } catch (IOException ioe) {
            log.debug("启动 Linux 原生文件管理器失败: cmd={}, err={}", command.getFirst(), ioe.getMessage());
            return BackendResult.unavailable();
        }
    }

    private static String readUtf8(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    private static String findExecutableOnPath(String binaryName) {
        String cached = EXECUTABLE_CACHE.get(binaryName);
        if (cached != null) {
            return cached.isEmpty() ? null : cached;
        }
        String pathEnv = System.getenv("PATH");
        String resolved = null;
        if (pathEnv != null && !pathEnv.isBlank()) {
            for (String dir : pathEnv.split(File.pathSeparator)) {
                if (dir.isBlank()) {
                    continue;
                }
                Path candidate = Path.of(dir, binaryName);
                if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                    resolved = candidate.toAbsolutePath().toString();
                    break;
                }
            }
        }
        EXECUTABLE_CACHE.put(binaryName, resolved != null ? resolved : NOT_FOUND_MARKER);
        return resolved;
    }

    private static String ensureTrailingSlash(String path) {
        if (path.endsWith("/") || path.endsWith(File.separator)) {
            return path;
        }
        return path + "/";
    }
}
