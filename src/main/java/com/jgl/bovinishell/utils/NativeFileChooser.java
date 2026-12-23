package com.jgl.bovinishell.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JFileChooser;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.FileDialog;
import java.awt.Frame;
import java.awt.GraphicsEnvironment;
import java.awt.SecondaryLoop;
import java.awt.Toolkit;
import java.awt.Window;
import java.io.File;
import java.io.FilenameFilter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * 跨平台系统原生文件/文件夹选择器统一入口 ({@code NativeFileChooser})。
 * <p>
 * 架构路由策略：
 * <ul>
 *   <li><b>macOS</b>：调用原生访达 Finder 面板（{@code NSOpenPanel} / {@code NSSavePanel}，经由 JDK {@link FileDialog}
 *       原语桥接，支持目录选择 {@code apple.awt.fileDialogForDirectories}、多选、扩展名过滤、模态父窗口层级保活）；</li>
 *   <li><b>Windows</b>：通过 JNA 直连现代 Windows 10/11 文件资源管理器 COM 接口（{@code IFileOpenDialog} /
 *       {@code IFileSaveDialog}，支持原生 {@code FOS_PICKFOLDERS} 文件夹选择、多选、扩展名筛选、隐藏文件显示、
 *       {@code HWND} 模态绑定，并在独立 STA 线程 + Swing {@link SecondaryLoop} 下保持 UI 零冻结），
 *       极端受限环境下自动降级；</li>
 *   <li><b>Linux</b>：根据桌面环境（GNOME / KDE Plasma / XFCE / Cinnamon / Wayland 等）自动优先调用系统原生
 *       文件管理器（{@code zenity} / {@code kdialog} / {@code qarma}，经由独立线程 + {@link SecondaryLoop} 执行，
 *       零阻塞 EDT），无原生前端时平滑降级至 {@link JFileChooser}。</li>
 * </ul>
 */
public final class NativeFileChooser {
    private static final Logger log = LoggerFactory.getLogger(NativeFileChooser.class);

    private static final String MAC_DIRECTORIES_PROPERTY = "apple.awt.fileDialogForDirectories";
    private static final ReentrantLock MAC_PROPERTY_LOCK = new ReentrantLock();
    private static final AtomicBoolean NATIVE_MODAL_ACTIVE = new AtomicBoolean(false);

    private NativeFileChooser() {
    }

    /**
     * 选择器交互模式。
     */
    public enum Mode {
        OPEN_FILE,
        OPEN_FILES,
        OPEN_DIRECTORY,
        OPEN_DIRECTORIES,
        SAVE_FILE;

        public boolean isDirectoryMode() {
            return this == OPEN_DIRECTORY || this == OPEN_DIRECTORIES;
        }

        public boolean isMultiSelect() {
            return this == OPEN_FILES || this == OPEN_DIRECTORIES;
        }

        public boolean isSaveMode() {
            return this == SAVE_FILE;
        }
    }

    /**
     * 目标操作系统平台枚举。
     */
    public enum Platform {
        MAC,
        WINDOWS,
        LINUX,
        OTHER
    }

    /**
     * 跨平台文件扩展名过滤规则（不可变值对象）。
     *
     * @param description 过滤器展示名称（如 {@code "JSON (*.json)"}）
     * @param extensions  规范化后的小写扩展名列表（不含前导点，如 {@code ["png", "jpg"]}）
     */
    public record FileFilter(String description, List<String> extensions) {
        public FileFilter {
            description = description == null ? "" : description.trim();
            List<String> normalized = normalizeExtensions(extensions);
            extensions = List.copyOf(normalized);
        }

        public static FileFilter of(String description, String... extensions) {
            List<String> raw = new ArrayList<>();
            if (extensions != null) {
                Collections.addAll(raw, extensions);
            }
            return new FileFilter(description, raw);
        }

        public boolean isEmpty() {
            return extensions.isEmpty();
        }
    }

    /**
     * 不可变文件选择请求参数。
     */
    public record Request(
            Mode mode,
            String title,
            File initialDirectory,
            String defaultFileName,
            List<FileFilter> filters,
            boolean showHidden
    ) {
        public Request {
            mode = Objects.requireNonNull(mode, "mode must not be null");
            title = title == null ? "" : title.trim();
            defaultFileName = defaultFileName == null ? "" : defaultFileName.trim();
            List<FileFilter> cleaned = new ArrayList<>();
            if (filters != null) {
                for (FileFilter f : filters) {
                    if (f != null && !f.isEmpty()) {
                        cleaned.add(f);
                    }
                }
            }
            filters = List.copyOf(cleaned);
        }
    }

    /**
     * 请求构造器。
     */
    public static final class Builder {
        private final Mode mode;
        private String title = "";
        private File initialDirectory;
        private String defaultFileName = "";
        private final List<FileFilter> filters = new ArrayList<>();
        private boolean showHidden = false;

        private Builder(Mode mode) {
            this.mode = Objects.requireNonNull(mode, "mode must not be null");
        }

        public Builder title(String title) {
            this.title = title;
            return this;
        }

        public Builder initialDirectory(File initialDirectory) {
            this.initialDirectory = initialDirectory;
            return this;
        }

        public Builder initialPath(String rawPath) {
            this.initialDirectory = resolveInitialDirectory(rawPath, null);
            return this;
        }

        public Builder defaultFileName(String defaultFileName) {
            this.defaultFileName = defaultFileName;
            return this;
        }

        public Builder filter(FileFilter filter) {
            if (filter != null && !filter.isEmpty()) {
                this.filters.add(filter);
            }
            return this;
        }

        public Builder filter(String description, String... extensions) {
            return filter(FileFilter.of(description, extensions));
        }

        public Builder showHidden(boolean showHidden) {
            this.showHidden = showHidden;
            return this;
        }

        public Request build() {
            return new Request(mode, title, initialDirectory, defaultFileName, filters, showHidden);
        }

        public Optional<File> showSingle(Component parent) {
            List<File> files = NativeFileChooser.show(parent, build());
            return files.isEmpty() ? Optional.empty() : Optional.of(files.getFirst());
        }

        public List<File> showMultiple(Component parent) {
            return NativeFileChooser.show(parent, build());
        }
    }

    /**
     * 平台后端执行结果（区分：成功选中 / 用户取消 / 后端不可用需降级）。
     */
    record BackendResult(Status status, List<File> files) {
        enum Status {
            SELECTED,
            CANCELLED,
            UNAVAILABLE
        }

        static BackendResult selected(List<File> files) {
            if (files == null || files.isEmpty()) {
                return cancelled();
            }
            return new BackendResult(Status.SELECTED, List.copyOf(files));
        }

        static BackendResult cancelled() {
            return new BackendResult(Status.CANCELLED, List.of());
        }

        static BackendResult unavailable() {
            return new BackendResult(Status.UNAVAILABLE, List.of());
        }
    }

    public static Builder builder(Mode mode) {
        return new Builder(mode);
    }

    /**
     * 打开系统原生单文件选择器。
     */
    public static Optional<File> openFile(Component parent, String title, File initialDir, FileFilter... filters) {
        Builder b = builder(Mode.OPEN_FILE).title(title).initialDirectory(initialDir);
        if (filters != null) {
            for (FileFilter f : filters) {
                b.filter(f);
            }
        }
        return b.showSingle(parent);
    }

    /**
     * 打开系统原生多文件选择器。
     */
    public static List<File> openFiles(Component parent, String title, File initialDir, FileFilter... filters) {
        Builder b = builder(Mode.OPEN_FILES).title(title).initialDirectory(initialDir);
        if (filters != null) {
            for (FileFilter f : filters) {
                b.filter(f);
            }
        }
        return b.showMultiple(parent);
    }

    /**
     * 打开系统原生单文件夹选择器。
     */
    public static Optional<File> openDirectory(Component parent, String title, File initialDir) {
        return builder(Mode.OPEN_DIRECTORY)
                .title(title)
                .initialDirectory(initialDir)
                .showSingle(parent);
    }

    /**
     * 打开系统原生多文件夹选择器。
     */
    public static List<File> openDirectories(Component parent, String title, File initialDir) {
        return builder(Mode.OPEN_DIRECTORIES)
                .title(title)
                .initialDirectory(initialDir)
                .showMultiple(parent);
    }

    /**
     * 打开系统原生保存文件对话框。
     */
    public static Optional<File> saveFile(
            Component parent,
            String title,
            File initialDir,
            String defaultFileName,
            FileFilter... filters
    ) {
        Builder b = builder(Mode.SAVE_FILE)
                .title(title)
                .initialDirectory(initialDir)
                .defaultFileName(defaultFileName);
        if (filters != null) {
            for (FileFilter f : filters) {
                b.filter(f);
            }
        }
        return b.showSingle(parent);
    }

    /**
     * 执行文件/文件夹选择请求。
     */
    public static List<File> show(Component parent, Request request) {
        Objects.requireNonNull(request, "request must not be null");
        if (GraphicsEnvironment.isHeadless()) {
            log.debug("Headless 环境下跳过系统原生文件选择器: mode={}", request.mode());
            return List.of();
        }
        Window owner = resolveOwnerWindow(parent);
        Platform platform = detectCurrentPlatform();

        BackendResult result = switch (platform) {
            case MAC -> showMacFinderDialog(owner, request);
            case WINDOWS -> showWindowsExplorerDialog(owner, request);
            case LINUX -> showLinuxNativeDialog(owner, request);
            case OTHER -> BackendResult.unavailable();
        };

        if (result.status() == BackendResult.Status.SELECTED) {
            return result.files();
        }
        if (result.status() == BackendResult.Status.CANCELLED) {
            return List.of();
        }
        log.debug("原生文件选择器不可用 (platform={}, mode={})，降级使用 Swing JFileChooser", platform, request.mode());
        return showSwingFallbackDialog(parent, request);
    }

    /**
     * 根据当前 JVM {@code os.name} 检测运行平台。
     */
    public static Platform detectCurrentPlatform() {
        return detectPlatform(System.getProperty("os.name", ""));
    }

    /**
     * 纯函数解析操作系统平台（便于跨平台单元测试）。
     */
    static Platform detectPlatform(String osName) {
        if (osName == null || osName.isBlank()) {
            return Platform.OTHER;
        }
        String lower = osName.toLowerCase(Locale.ROOT);
        if (lower.contains("mac") || lower.contains("darwin")) {
            return Platform.MAC;
        }
        if (lower.contains("win")) {
            return Platform.WINDOWS;
        }
        if (lower.contains("linux") || lower.contains("unix") || lower.contains("bsd")) {
            return Platform.LINUX;
        }
        return Platform.OTHER;
    }

    /**
     * 智能解析初始打开目录：
     * 支持 {@code ~} 展开；若路径指向文件则取其父目录；若不存在则向上回溯最近存在的祖先目录；最终回退到 {@code fallbackDir} 或用户主目录。
     */
    public static File resolveInitialDirectory(String rawPath, File fallbackDir) {
        if (rawPath != null && !rawPath.isBlank()) {
            String trimmed = expandUserHome(rawPath.trim());
            File candidate = new File(trimmed);
            if (candidate.exists()) {
                File dir = candidate.isDirectory() ? candidate : candidate.getParentFile();
                if (dir != null && dir.isDirectory()) {
                    return dir;
                }
            } else {
                File ancestor = candidate.getParentFile();
                while (ancestor != null) {
                    if (ancestor.isDirectory()) {
                        return ancestor;
                    }
                    ancestor = ancestor.getParentFile();
                }
            }
        }
        if (fallbackDir != null && fallbackDir.isDirectory()) {
            return fallbackDir;
        }
        String userHome = System.getProperty("user.home");
        if (userHome != null && !userHome.isBlank()) {
            File homeDir = new File(userHome);
            if (homeDir.isDirectory()) {
                return homeDir;
            }
        }
        return null;
    }

    /**
     * 专用于 SSH 私钥文件的初始目录解析：优先当前路径所在目录 -> {@code ~/.ssh} -> 用户主目录。
     */
    public static File resolveSshKeyInitialDirectory(String currentPath) {
        File sshDir = null;
        String userHome = System.getProperty("user.home");
        if (userHome != null && !userHome.isBlank()) {
            File candidate = new File(userHome, ".ssh");
            if (candidate.isDirectory()) {
                sshDir = candidate;
            }
        }
        return resolveInitialDirectory(currentPath, sshDir);
    }

    /**
     * 解析有效的初始目录（确保不为文件且物理存在）。
     */
    static File sanitizeInitialDirectory(File dir) {
        if (dir == null) {
            return null;
        }
        if (dir.isDirectory()) {
            return dir;
        }
        File parent = dir.getParentFile();
        return (parent != null && parent.isDirectory()) ? parent : null;
    }

    /**
     * 构造用于 macOS {@link FileDialog#setFilenameFilter(FilenameFilter)} 的扩展名过滤器。
     */
    static FilenameFilter createFilenameFilter(List<FileFilter> filters) {
        Set<String> allowedExts = collectExtensions(filters);
        if (allowedExts.isEmpty()) {
            return null;
        }
        return (dir, name) -> {
            if (name == null || name.isBlank()) {
                return false;
            }
            if (dir != null && new File(dir, name).isDirectory()) {
                return true;
            }
            int dot = name.lastIndexOf('.');
            if (dot < 0 || dot == name.length() - 1) {
                return false;
            }
            String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
            return allowedExts.contains(ext);
        };
    }

    /**
     * 汇总所有过滤器的规范化小写扩展名集合。
     */
    static Set<String> collectExtensions(List<FileFilter> filters) {
        Set<String> set = new LinkedHashSet<>();
        if (filters != null) {
            for (FileFilter f : filters) {
                if (f != null && f.extensions() != null) {
                    set.addAll(f.extensions());
                }
            }
        }
        return set;
    }

    /**
     * 清理表单标签末尾的冒号，便于作为原生窗口标题显示。
     */
    public static String cleanTitle(String rawTitle) {
        if (rawTitle == null) {
            return "";
        }
        String t = rawTitle.trim();
        while (t.endsWith(":") || t.endsWith("：")) {
            t = t.substring(0, t.length() - 1).trim();
        }
        return t;
    }

    /**
     * 在后台线程执行阻塞式原生对话框调用，并在 EDT 上启动 {@link SecondaryLoop} 维持界面平滑重绘与零死锁。
     */
    static BackendResult runBlockingNativeDialog(
            Window owner,
            boolean disableOwnerDuringShow,
            String threadName,
            Supplier<BackendResult> task
    ) {
        if (!NATIVE_MODAL_ACTIVE.compareAndSet(false, true)) {
            log.debug("已有原生文件对话框正在打开，忽略重复触发");
            return BackendResult.cancelled();
        }
        boolean onEdt = SwingUtilities.isEventDispatchThread();
        boolean prevOwnerEnabled = owner != null && owner.isEnabled();
        if (onEdt && disableOwnerDuringShow && owner != null) {
            owner.setEnabled(false);
        }
        try {
            if (!onEdt) {
                return safeExecute(task);
            }
            SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
            AtomicReference<BackendResult> resultRef = new AtomicReference<>(BackendResult.unavailable());
            Thread worker = Thread.ofPlatform()
                    .name(threadName)
                    .daemon(true)
                    .start(() -> {
                        try {
                            resultRef.set(safeExecute(task));
                        } finally {
                            // 投递至 EDT 退出 SecondaryLoop：因当前 EDT 正在进入 loop.enter()，
                            // 该任务必然在 enter() 之后执行，从根源消除先 exit 后 enter 的竞态死锁。
                            SwingUtilities.invokeLater(loop::exit);
                        }
                    });
            loop.enter();
            try {
                worker.join(2_000L);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
            return resultRef.get();
        } finally {
            NATIVE_MODAL_ACTIVE.set(false);
            if (onEdt && owner != null) {
                if (disableOwnerDuringShow) {
                    owner.setEnabled(prevOwnerEnabled);
                }
                if (owner.isShowing()) {
                    owner.toFront();
                }
            }
        }
    }

    private static BackendResult safeExecute(Supplier<BackendResult> task) {
        try {
            BackendResult res = task.get();
            return res != null ? res : BackendResult.unavailable();
        } catch (Throwable t) {
            log.warn("调用系统原生文件选择器发生异常: {}", t.getMessage(), t);
            return BackendResult.unavailable();
        }
    }

    private static BackendResult showMacFinderDialog(Window owner, Request request) {
        if (!NATIVE_MODAL_ACTIVE.compareAndSet(false, true)) {
            log.debug("已有 macOS 访达文件面板打开，忽略重复触发");
            return BackendResult.cancelled();
        }
        MAC_PROPERTY_LOCK.lock();
        String previousDirProp = System.getProperty(MAC_DIRECTORIES_PROPERTY);
        try {
            // 同步当前深/浅主题至 macOS NSApplication，保证原生访达 NSOpenPanel / NSSavePanel 主题与主界面严格一致
            MacWindowUtils.syncApplicationAppearance();
            System.setProperty(MAC_DIRECTORIES_PROPERTY, request.mode().isDirectoryMode() ? "true" : "false");
            int awtMode = request.mode().isSaveMode() ? FileDialog.SAVE : FileDialog.LOAD;
            FileDialog dialog = createAwtFileDialog(owner, cleanTitle(request.title()), awtMode);

            File startDir = sanitizeInitialDirectory(request.initialDirectory());
            if (startDir != null) {
                dialog.setDirectory(startDir.getAbsolutePath());
            }
            if (request.mode().isSaveMode() && !request.defaultFileName().isBlank()) {
                dialog.setFile(request.defaultFileName());
            }
            if (request.mode().isMultiSelect()) {
                dialog.setMultipleMode(true);
            }
            if (!request.mode().isDirectoryMode() && !request.mode().isSaveMode() && !request.filters().isEmpty()) {
                FilenameFilter filter = createFilenameFilter(request.filters());
                if (filter != null) {
                    dialog.setFilenameFilter(filter);
                }
            }

            dialog.setVisible(true);
            List<File> selected = extractAwtFileDialogResult(dialog);
            dialog.dispose();

            if (owner != null && owner.isShowing()) {
                owner.toFront();
            }
            return selected.isEmpty() ? BackendResult.cancelled() : BackendResult.selected(selected);
        } catch (Throwable t) {
            log.warn("macOS 原生访达面板打开失败，将回退兼容模式: {}", t.getMessage(), t);
            return BackendResult.unavailable();
        } finally {
            if (previousDirProp == null) {
                System.clearProperty(MAC_DIRECTORIES_PROPERTY);
            } else {
                System.setProperty(MAC_DIRECTORIES_PROPERTY, previousDirProp);
            }
            MAC_PROPERTY_LOCK.unlock();
            NATIVE_MODAL_ACTIVE.set(false);
        }
    }

    private static BackendResult showWindowsExplorerDialog(Window owner, Request request) {
        BackendResult comResult = WindowsNativeFileDialog.show(owner, request);
        if (comResult.status() != BackendResult.Status.UNAVAILABLE) {
            return comResult;
        }
        // COM 不可用时，文件打开/保存可先回退到 Win32 AWT FileDialog（同为原生资源管理器）
        if (!request.mode().isDirectoryMode()) {
            return showAwtFileDialogFallback(owner, request);
        }
        return BackendResult.unavailable();
    }

    private static BackendResult showLinuxNativeDialog(Window owner, Request request) {
        return LinuxNativeFileDialog.show(owner, request);
    }

    private static BackendResult showAwtFileDialogFallback(Window owner, Request request) {
        if (!NATIVE_MODAL_ACTIVE.compareAndSet(false, true)) {
            return BackendResult.cancelled();
        }
        try {
            int awtMode = request.mode().isSaveMode() ? FileDialog.SAVE : FileDialog.LOAD;
            FileDialog dialog = createAwtFileDialog(owner, cleanTitle(request.title()), awtMode);
            File startDir = sanitizeInitialDirectory(request.initialDirectory());
            if (startDir != null) {
                dialog.setDirectory(startDir.getAbsolutePath());
            }
            if (request.mode().isSaveMode() && !request.defaultFileName().isBlank()) {
                dialog.setFile(request.defaultFileName());
            }
            if (request.mode().isMultiSelect()) {
                dialog.setMultipleMode(true);
            }
            dialog.setVisible(true);
            List<File> selected = extractAwtFileDialogResult(dialog);
            dialog.dispose();
            return selected.isEmpty() ? BackendResult.cancelled() : BackendResult.selected(selected);
        } catch (Throwable t) {
            log.warn("AWT FileDialog 降级失败: {}", t.getMessage(), t);
            return BackendResult.unavailable();
        } finally {
            NATIVE_MODAL_ACTIVE.set(false);
        }
    }

    private static List<File> showSwingFallbackDialog(Component parent, Request request) {
        File startDir = sanitizeInitialDirectory(request.initialDirectory());
        JFileChooser chooser = startDir != null ? new JFileChooser(startDir) : new JFileChooser();
        String title = cleanTitle(request.title());
        if (!title.isBlank()) {
            chooser.setDialogTitle(title);
        }
        chooser.setFileHidingEnabled(!request.showHidden());
        if (request.mode().isDirectoryMode()) {
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        } else {
            chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        }
        chooser.setMultiSelectionEnabled(request.mode().isMultiSelect());

        if (!request.mode().isDirectoryMode() && !request.filters().isEmpty()) {
            for (int i = 0; i < request.filters().size(); i++) {
                FileFilter f = request.filters().get(i);
                FileNameExtensionFilter swingFilter = new FileNameExtensionFilter(
                        f.description().isBlank() ? String.join(", ", f.extensions()) : f.description(),
                        f.extensions().toArray(String[]::new)
                );
                chooser.addChoosableFileFilter(swingFilter);
                if (i == 0) {
                    chooser.setFileFilter(swingFilter);
                }
            }
        }
        if (request.mode().isSaveMode() && !request.defaultFileName().isBlank()) {
            File target = startDir != null
                    ? new File(startDir, request.defaultFileName())
                    : new File(request.defaultFileName());
            chooser.setSelectedFile(target);
        }

        int ret = request.mode().isSaveMode()
                ? chooser.showSaveDialog(parent)
                : chooser.showOpenDialog(parent);
        if (ret != JFileChooser.APPROVE_OPTION) {
            return List.of();
        }
        if (request.mode().isMultiSelect()) {
            File[] files = chooser.getSelectedFiles();
            if (files != null && files.length > 0) {
                return List.of(files);
            }
        }
        File single = chooser.getSelectedFile();
        return single != null ? List.of(single) : List.of();
    }

    private static FileDialog createAwtFileDialog(Window owner, String title, int awtMode) {
        if (owner instanceof Dialog dialogOwner) {
            return new FileDialog(dialogOwner, title, awtMode);
        }
        if (owner instanceof Frame frameOwner) {
            return new FileDialog(frameOwner, title, awtMode);
        }
        return new FileDialog((Frame) null, title, awtMode);
    }

    private static List<File> extractAwtFileDialogResult(FileDialog dialog) {
        File[] files = dialog.getFiles();
        if (files != null && files.length > 0) {
            List<File> valid = new ArrayList<>(files.length);
            for (File f : files) {
                if (f != null) {
                    valid.add(f);
                }
            }
            if (!valid.isEmpty()) {
                return valid;
            }
        }
        String file = dialog.getFile();
        String dir = dialog.getDirectory();
        if (file != null && !file.isBlank()) {
            return List.of(dir != null ? new File(dir, file) : new File(file));
        }
        return List.of();
    }

    static Window resolveOwnerWindow(Component parent) {
        if (parent == null) {
            return null;
        }
        if (parent instanceof Window w) {
            return w;
        }
        return SwingUtilities.getWindowAncestor(parent);
    }

    private static String expandUserHome(String path) {
        if (path.equals("~")) {
            return System.getProperty("user.home", path);
        }
        if (path.startsWith("~/") || path.startsWith("~\\")) {
            String home = System.getProperty("user.home", "");
            if (!home.isBlank()) {
                return home + path.substring(1);
            }
        }
        return path;
    }

    private static List<String> normalizeExtensions(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String item : raw) {
            if (item == null) {
                continue;
            }
            String cleaned = item.trim().toLowerCase(Locale.ROOT);
            while (cleaned.startsWith("*") || cleaned.startsWith(".")) {
                cleaned = cleaned.substring(1).trim();
            }
            if (!cleaned.isEmpty()) {
                normalized.add(cleaned);
            }
        }
        return new ArrayList<>(normalized);
    }
}
