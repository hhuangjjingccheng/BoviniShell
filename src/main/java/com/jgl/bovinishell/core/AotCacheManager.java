package com.jgl.bovinishell.core;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.keymanager.KeyManagerService;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.ProjectRepository;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.service.SessionHierarchyService;
import com.jgl.bovinishell.ui.render.GpuRenderPipeline;
import com.jgl.bovinishell.updater.AutoUpdateService;
import com.jgl.bovinishell.updater.VersionComparator;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

/**
 * JDK 25 Project Leyden AOT Cache 生命周期管理器 (JEP 483 / 514 / 515)。
 * <p>
 * 负责与「方案 B」自动热更新联动的完整 AOT 缓存闭环：
 * <ul>
 *   <li><b>外置可写缓存</b>：统一落盘在 {@code APP_DATA_DIR/cache/bovinishell.aot}，严禁写入 macOS 已公证 {@code .app} 内部；</li>
 *   <li><b>指纹一致性校验</b>：通过版本、JDK 特性版本、CPU 架构与 Fat JAR SHA-256 共同校验缓存是否与当前主包匹配；</li>
 *   <li><b>轻量无界面训练入口</b>：{@code -Dbovinishell.aot.train=true} 预热首屏核心类加载与方法 Profile 后自动退出；</li>
 *   <li><b>原子落盘替换</b>：训练输出至 {@code bovinishell.aot.tmp}，成功后通过 {@code ATOMIC_MOVE} 切换为正式缓存。</li>
 * </ul>
 */
public final class AotCacheManager {
    private static final Logger log = LoggerFactory.getLogger(AotCacheManager.class);

    public static final String CACHE_DIR_OVERRIDE_PROPERTY = "bovinishell.aot.cache.dir";
    public static final String AOT_TRAIN_ENV = "BOVINISHELL_AOT_TRAIN";
    private static final long TRAINING_TIMEOUT_SECONDS = 45L;

    private static final AtomicBoolean REBUILD_IN_PROGRESS = new AtomicBoolean(false);
    private static final ReentrantLock CACHE_IO_LOCK = new ReentrantLock();

    private AotCacheManager() {
    }

    /**
     * 判断当前进程是否处于 Leyden AOT 训练采集模式。
     */
    public static boolean isTrainingMode() {
        return Boolean.getBoolean(AppConstants.AOT_TRAIN_PROPERTY)
                || "true".equalsIgnoreCase(System.getenv(AOT_TRAIN_ENV));
    }

    /**
     * 判断用户是否显式禁用了后台 AOT 缓存重建。
     */
    public static boolean isDisabled() {
        return Boolean.getBoolean(AppConstants.AOT_DISABLE_PROPERTY);
    }

    /**
     * 判断当前运行时是否为支持一键 AOT Cache（JEP 514/515）的 JDK 25+。
     */
    public static boolean isJdk25OrHigher() {
        return Runtime.version().feature() >= 25;
    }

    /**
     * 解析当前生效的 AOT 缓存目录（支持通过 {@code -Dbovinishell.aot.cache.dir} 覆盖，便于测试隔离）。
     */
    public static Path resolveCacheDir() {
        String override = System.getProperty(CACHE_DIR_OVERRIDE_PROPERTY);
        if (override != null && !override.isBlank()) {
            return Paths.get(override.trim()).toAbsolutePath().normalize();
        }
        return Paths.get(AppConstants.AOT_CACHE_DIR).toAbsolutePath().normalize();
    }

    public static Path resolveCacheFile() {
        return resolveCacheFile(resolveCacheDir());
    }

    public static Path resolveCacheFile(Path cacheDir) {
        return cacheDir.resolve(AppConstants.AOT_CACHE_FILENAME);
    }

    public static Path resolveMetaFile(Path cacheDir) {
        return cacheDir.resolve(AppConstants.AOT_META_FILENAME);
    }

    public static Path resolveTempCacheFile(Path cacheDir) {
        return cacheDir.resolve(AppConstants.AOT_CACHE_FILENAME + ".tmp");
    }

    /**
     * 计算与指定主程序 JAR 绑定的 AOT 缓存指纹，任何版本、JDK、架构或 JAR 字节码变更都会使旧指纹失效。
     */
    public static String computeFingerprint(Path jarPath) throws Exception {
        String sha256 = AutoUpdateService.computeSha256(jarPath);
        return buildFingerprint(
                AppConstants.APP_VERSION,
                Runtime.version().toString(),
                System.getProperty("os.arch", "unknown"),
                sha256
        );
    }

    static String buildFingerprint(String appVersion, String javaVersion, String osArch, String jarSha256) {
        return "ver=" + safeToken(appVersion)
                + "|jdk=" + safeToken(javaVersion)
                + "|arch=" + safeToken(osArch)
                + "|sha256=" + safeToken(jarSha256);
    }

    private static String safeToken(String value) {
        return value == null ? "" : value.trim().replace('|', '_').replace('\n', '_').replace('\r', '_');
    }

    /**
     * 检查目标缓存目录下的 AOT 缓存文件是否完整且与预期指纹一致。
     */
    public static boolean isCacheUpToDate(Path cacheDir, String expectedFingerprint) {
        if (cacheDir == null || expectedFingerprint == null || expectedFingerprint.isBlank()) {
            return false;
        }
        Path cacheFile = resolveCacheFile(cacheDir);
        Path metaFile = resolveMetaFile(cacheDir);
        try {
            if (!Files.isRegularFile(cacheFile) || Files.size(cacheFile) <= 0L) {
                return false;
            }
            if (!Files.isRegularFile(metaFile)) {
                return false;
            }
            String stored = Files.readString(metaFile, StandardCharsets.UTF_8).trim();
            return expectedFingerprint.equals(stored);
        } catch (IOException e) {
            log.debug("读取 AOT 缓存状态异常: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 清理指定目录下的 AOT 缓存、指纹文件与遗留临时文件。
     */
    public static void invalidateCache(Path cacheDir) {
        if (cacheDir == null) {
            return;
        }
        CACHE_IO_LOCK.lock();
        try {
            deleteQuietly(resolveCacheFile(cacheDir));
            deleteQuietly(resolveMetaFile(cacheDir));
            deleteQuietly(resolveTempCacheFile(cacheDir));
            deleteQuietly(cacheDir.resolve(AppConstants.AOT_META_FILENAME + ".tmp"));
        } finally {
            CACHE_IO_LOCK.unlock();
        }
    }

    /**
     * 原子提交训练产出的临时 AOT 缓存文件与对应指纹元数据。
     */
    public static boolean commitTrainedCache(Path cacheDir, Path tempAotFile, String expectedFingerprint) {
        if (cacheDir == null || tempAotFile == null || expectedFingerprint == null || expectedFingerprint.isBlank()) {
            return false;
        }
        CACHE_IO_LOCK.lock();
        try {
            if (!Files.isRegularFile(tempAotFile) || Files.size(tempAotFile) <= 0L) {
                return false;
            }
            Files.createDirectories(cacheDir);
            Path targetCache = resolveCacheFile(cacheDir);
            Path targetMeta = resolveMetaFile(cacheDir);
            Path tempMeta = cacheDir.resolve(AppConstants.AOT_META_FILENAME + ".tmp");

            moveAtomically(tempAotFile, targetCache);
            Files.writeString(tempMeta, expectedFingerprint + "\n", StandardCharsets.UTF_8);
            moveAtomically(tempMeta, targetMeta);
            return true;
        } catch (IOException e) {
            log.warn("提交 AOT 缓存文件失败: {}", e.getMessage());
            deleteQuietly(tempAotFile);
            return false;
        } finally {
            CACHE_IO_LOCK.unlock();
        }
    }

    /**
     * 构造 JDK 25 Project Leyden 一键训练子进程命令行（JEP 514 + JEP 515 + JEP 519）。
     * <p>
     * 关键约束：GC 策略（G1GC）与紧凑对象头参数（{@code -XX:+UseCompactObjectHeaders}）必须与正式启动参数保持一致，
     * 以确保生成的 {@code .aot} 缓存可被生产启动无缝挂载。
     */
    public static List<String> buildTrainingCommand(String javaExec, Path jarPath, Path tempAotFile) {
        List<String> cmd = new ArrayList<>();
        cmd.add(javaExec);
        cmd.add("-XX:AOTCacheOutput=" + tempAotFile.toAbsolutePath());
        cmd.add("-XX:+UseG1GC");
        cmd.add("-XX:+UseCompactObjectHeaders");
        cmd.add("-XX:+UseStringDeduplication");
        cmd.add("--enable-native-access=ALL-UNNAMED");
        cmd.add("--sun-misc-unsafe-memory-access=allow");
        cmd.add("-Dfile.encoding=UTF-8");
        cmd.add("-Djava.awt.headless=true");
        cmd.add("-D" + AppConstants.AOT_TRAIN_PROPERTY + "=true");
        cmd.add("-jar");
        cmd.add(jarPath.toAbsolutePath().toString());
        return cmd;
    }

    /**
     * 执行无界面 AOT 启动热点训练流程：覆盖首屏核心配置、Guice 容器、i18n、字体、主题与基础工具类加载，
     * 不创建任何可见窗口、不拉起网络/云同步/MCP 监听，完成后优雅清理上下文以触发 JVM 落盘 {@code .aot} 文件。
     */
    public static void runTrainingPass() {
        long startNanos = System.nanoTime();
        log.info("Starting BoviniShell Leyden AOT training pass on Java {}...", Runtime.version());
        try {
            GpuRenderPipeline.bootstrapHardwarePipeline();
            AppContext.init();

            ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
            AppConfig startupConfig = configRepo != null ? configRepo.loadConfig() : new AppConfig();
            Locale startupLocale = (startupConfig != null && AppConstants.LANG_EN_US.equalsIgnoreCase(startupConfig.getLanguage()))
                    ? Locale.of("en", "US") : Locale.of("zh", "CN");
            I18nUtils.setLocale(startupLocale);
            I18nUtils.getString(I18nKeys.WINDOW_EXIT_CONFIRM_TITLE);

            SessionRepository sessionRepo = AppContext.getService(SessionRepository.class);
            if (sessionRepo != null) {
                sessionRepo.findAll();
            }
            ProjectRepository projectRepo = AppContext.getService(ProjectRepository.class);
            if (projectRepo != null) {
                projectRepo.findAll();
            }
            AppContext.getService(SessionHierarchyService.class);

            VersionComparator.normalize(AppConstants.APP_VERSION);
            FontUtils.initGlobalFonts();
            try {
                ThemeUtils.initLookAndFeel();
            } catch (Throwable t) {
                log.debug("AOT training headless LookAndFeel skip: {}", t.getMessage());
            }
            try {
                KeyManagerService.ensureEdDSASupport();
            } catch (Throwable t) {
                log.debug("AOT training crypto warmup skip: {}", t.getMessage());
            }
        } catch (Throwable t) {
            log.warn("AOT training pass encountered non-fatal error: {}", t.getMessage());
        } finally {
            try {
                AppContext.shutdown();
            } catch (Throwable t) {
                log.debug("AOT training AppContext shutdown cleanup warning: {}", t.getMessage());
            }
            AppExecutors.shutdown();
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
            log.info("BoviniShell Leyden AOT training pass completed in {} ms", elapsedMs);
        }
    }

    /**
     * 在应用启动完成后的空闲窗口期异步检查并按需重建 AOT 缓存。
     * <p>
     * 仅在 JDK 25+、非单测环境、非训练模式、未显式禁用且运行于打包 JAR 时触发。
     */
    public static void scheduleBackgroundRebuildIfNeeded() {
        if (!isJdk25OrHigher() || isDisabled() || isTrainingMode() || AppConstants.isUnitTestEnvironment()) {
            return;
        }
        AppExecutors.scheduler().schedule(() ->
                        AppExecutors.executeVirtual(() -> rebuildCacheIfNeeded(
                                AutoUpdateService.resolveCurrentRunningJar(),
                                resolveCacheDir(),
                                resolveTrainingJavaExecutable()
                        )),
                AppConstants.AOT_REBUILD_DELAY_SECONDS,
                TimeUnit.SECONDS
        );
    }

    /**
     * 检查并在需要时启动独立训练子进程重建 AOT 缓存（同步执行，供后台虚拟线程或单测调用）。
     *
     * @param jarPath  当前运行的主 Fat JAR 路径
     * @param cacheDir 目标 AOT 缓存目录
     * @param javaExec 可用的 JDK 25+ {@code java} 可执行文件路径
     * @return 若本次成功重建并提交了新缓存返回 true，否则返回 false
     */
    public static boolean rebuildCacheIfNeeded(Path jarPath, Path cacheDir, String javaExec) {
        if (!isJdk25OrHigher() || isDisabled() || jarPath == null || cacheDir == null || javaExec == null || javaExec.isBlank()) {
            return false;
        }
        if (!Files.isRegularFile(jarPath) || !Files.isExecutable(Paths.get(javaExec))) {
            log.debug("跳过后台 AOT 重建：缺少可执行 java 或主 JAR (java={}, jar={})", javaExec, jarPath);
            return false;
        }
        if (!REBUILD_IN_PROGRESS.compareAndSet(false, true)) {
            return false;
        }
        Path tempAotFile = resolveTempCacheFile(cacheDir);
        try {
            String expectedFingerprint = computeFingerprint(jarPath);
            if (isCacheUpToDate(cacheDir, expectedFingerprint)) {
                log.debug("Leyden AOT 缓存已最新，跳过重建: {}", resolveCacheFile(cacheDir));
                return false;
            }
            Files.createDirectories(cacheDir);
            deleteQuietly(tempAotFile);

            List<String> command = buildTrainingCommand(javaExec, jarPath, tempAotFile);
            log.info("正在后台静默构建 JDK 25 Leyden AOT 缓存: target={}", resolveCacheFile(cacheDir));
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectErrorStream(true);
            pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            Process process = pb.start();
            boolean finished = process.waitFor(TRAINING_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                deleteQuietly(tempAotFile);
                log.warn("后台 AOT 训练子进程超时（>{}s），已中止并清理临时文件", TRAINING_TIMEOUT_SECONDS);
                return false;
            }
            int exitCode = process.exitValue();
            if (exitCode != 0) {
                deleteQuietly(tempAotFile);
                log.warn("后台 AOT 训练子进程退出码异常: {}", exitCode);
                return false;
            }
            boolean committed = commitTrainedCache(cacheDir, tempAotFile, expectedFingerprint);
            if (committed) {
                long sizeKb = Files.size(resolveCacheFile(cacheDir)) / 1024L;
                log.info("JDK 25 Leyden AOT 缓存重建完成: {} ({} KB)，下次启动自动生效",
                        resolveCacheFile(cacheDir), sizeKb);
            }
            return committed;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            deleteQuietly(tempAotFile);
            return false;
        } catch (Exception e) {
            log.warn("后台 AOT 缓存重建跳过: {}", e.getMessage());
            deleteQuietly(tempAotFile);
            return false;
        } finally {
            REBUILD_IN_PROGRESS.set(false);
        }
    }

    /**
     * 探测可用于启动 AOT 训练子进程的当前 JDK {@code java} 可执行文件路径。
     */
    public static String resolveTrainingJavaExecutable() {
        String javaHome = System.getProperty("java.home");
        if (javaHome == null || javaHome.isBlank()) {
            return null;
        }
        boolean isWin = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        Path javaBin = Paths.get(javaHome, "bin", isWin ? "java.exe" : "java");
        if (Files.isRegularFile(javaBin) && Files.isExecutable(javaBin)) {
            return javaBin.toAbsolutePath().toString();
        }
        return null;
    }

    private static void moveAtomically(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteQuietly(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.trace("清理 AOT 缓存文件跳过 ({}): {}", path, e.getMessage());
        }
    }
}
