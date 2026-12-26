package com.jgl.bovinishell.updater;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jgl.bovinishell.BoviniShellLauncher;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AotCacheManager;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.UpdateAvailableEvent;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.core.AppLifecycleManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.CodeSource;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 基于 GitHub Releases 的应用自动更新核心服务（方案 B：应用内检测 + 流式下载 + SHA-256 校验 + 跨平台自替换重启）。
 */
public final class AutoUpdateService {
    private static final Logger log = LoggerFactory.getLogger(AutoUpdateService.class);

    private static final Pattern BODY_SHA256_PATTERN = Pattern.compile(
            "(?i)(?:sha-?256\\s*[:=]\\s*)([a-f0-9]{64})"
    );

    private static final AutoUpdateService INSTANCE = new AutoUpdateService();

    private final HttpClient httpClient;
    private final HttpClient noRedirectHttpClient;
    private final AtomicBoolean downloadCancelled = new AtomicBoolean(false);
    private volatile ReleaseInfo lastDetectedRelease;
    private volatile File lastDownloadedFile;

    public static AutoUpdateService getInstance() {
        return INSTANCE;
    }

    public AutoUpdateService() {
        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(12))
                .executor(AppExecutors.virtualExecutor())
                .build();
        this.noRedirectHttpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(12))
                .executor(AppExecutors.virtualExecutor())
                .build();
    }

    /**
     * 更新检测结果封装
     */
    public record UpdateCheckResult(
            boolean success,
            boolean updateAvailable,
            String currentVersion,
            ReleaseInfo latestRelease,
            String errorMessage
    ) {
        public static UpdateCheckResult upToDate(String currentVer, ReleaseInfo release) {
            return new UpdateCheckResult(true, false, currentVer, release, null);
        }

        public static UpdateCheckResult hasUpdate(String currentVer, ReleaseInfo release) {
            return new UpdateCheckResult(true, true, currentVer, release, null);
        }

        public static UpdateCheckResult error(String currentVer, String errorMsg) {
            return new UpdateCheckResult(false, false, currentVer, null, errorMsg);
        }
    }

    /**
     * 下载进度实时快照
     */
    public record DownloadProgress(
            long bytesRead,
            long totalBytes,
            int percent,
            double speedBytesPerSec
    ) {
    }

    public ReleaseInfo getLastDetectedRelease() {
        return lastDetectedRelease;
    }

    /**
     * 判断当前缓存的最近一次检测结果是否存在高于当前运行版本的新版本。
     */
    public boolean hasDetectedNewerUpdate() {
        ReleaseInfo detected = lastDetectedRelease;
        return detected != null && VersionComparator.isNewer(detected.getVersion(), AppConstants.APP_VERSION);
    }

    public File getLastDownloadedFile() {
        return lastDownloadedFile;
    }

    public void cancelDownload() {
        downloadCancelled.set(true);
    }

    /**
     * 异步向 GitHub Releases API 查询最新版本并与当前版本比对。
     */
    public CompletableFuture<UpdateCheckResult> checkForUpdates() {
        return checkForUpdates(AppConstants.APP_VERSION);
    }

    /**
     * 异步向配置的 GitHub Releases API 查询最新版本并与指定本地版本比对。
     */
    public CompletableFuture<UpdateCheckResult> checkForUpdates(String currentVersion) {
        String apiUrl = System.getProperty("bovinishell.update.api.url", AppConstants.GITHUB_LATEST_RELEASE_API);
        String githubToken = resolveGitHubToken();
        return CompletableFuture.supplyAsync(() -> {
            try {
                HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                        .uri(URI.create(apiUrl))
                        .timeout(Duration.ofSeconds(15))
                        .header("Accept", "application/vnd.github+json")
                        .header("User-Agent", "BoviniShell-Updater/" + currentVersion);
                if (!githubToken.isBlank()) {
                    reqBuilder.header("Authorization", "Bearer " + githubToken);
                }
                HttpRequest request = reqBuilder.GET().build();

                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                int status = response.statusCode();
                if (status == 404) {
                    if (githubToken.isBlank()) {
                        log.info("GitHub Releases API returned HTTP 404 ({}). If the repository is private or only has pre-releases/drafts, /releases/latest returns 404.", apiUrl);
                    }
                    // 仓库尚未创建任何正式 Release 或私有仓库未认证时视为已是最新
                    EventBusManager.post(new UpdateAvailableEvent(null, false));
                    return UpdateCheckResult.upToDate(currentVersion, null);
                }
                if (status < 200 || status >= 300) {
                    return UpdateCheckResult.error(currentVersion, "HTTP " + status);
                }

                ReleaseInfo release = parseGitHubReleaseJson(response.body());
                if (release == null || release.getVersion().isBlank()) {
                    return UpdateCheckResult.error(currentVersion, "Invalid release metadata");
                }

                this.lastDetectedRelease = release;
                boolean newer = VersionComparator.isNewer(release.getVersion(), currentVersion);
                EventBusManager.post(new UpdateAvailableEvent(release, newer));
                if (newer) {
                    return UpdateCheckResult.hasUpdate(currentVersion, release);
                } else {
                    return UpdateCheckResult.upToDate(currentVersion, release);
                }
            } catch (Exception e) {
                log.warn("Check for updates failed: {}", e.getMessage());
                return UpdateCheckResult.error(currentVersion, e.getMessage());
            }
        }, AppExecutors.virtualExecutor());
    }

    /**
     * 解析 GitHub Releases `/releases/latest` 返回的 JSON 报文。
     */
    public static ReleaseInfo parseGitHubReleaseJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        JsonElement element = JsonParser.parseString(json);
        if (!element.isJsonObject()) {
            return null;
        }
        JsonObject obj = element.getAsJsonObject();

        String tagName = getStringOrEmpty(obj, "tag_name");
        String version = VersionComparator.normalize(tagName);
        String name = getStringOrEmpty(obj, "name");
        if (name.isBlank()) {
            name = tagName;
        }
        String body = getStringOrEmpty(obj, "body");
        String htmlUrl = getStringOrEmpty(obj, "html_url");
        if (htmlUrl.isBlank()) {
            htmlUrl = AppConstants.GITHUB_RELEASES_HTML_URL;
        }
        String publishedAt = getStringOrEmpty(obj, "published_at");

        String bestAssetName = "";
        String bestDownloadUrl = "";
        String bestAssetApiUrl = "";
        long bestAssetSize = 0L;
        String bestSha256 = "";
        int bestPriority = -1;

        if (obj.has("assets") && obj.get("assets").isJsonArray()) {
            JsonArray assets = obj.getAsJsonArray("assets");
            for (JsonElement assetElem : assets) {
                if (!assetElem.isJsonObject()) continue;
                JsonObject asset = assetElem.getAsJsonObject();
                String aName = getStringOrEmpty(asset, "name");
                String aUrl = getStringOrEmpty(asset, "browser_download_url");
                String aApiUrl = getStringOrEmpty(asset, "url");
                long aSize = asset.has("size") && !asset.get("size").isJsonNull() ? asset.get("size").getAsLong() : 0L;
                String digest = getStringOrEmpty(asset, "digest");

                int priority = scoreAssetPriority(aName);
                if (priority > bestPriority && !aUrl.isBlank()) {
                    bestPriority = priority;
                    bestAssetName = aName;
                    bestDownloadUrl = aUrl;
                    bestAssetApiUrl = aApiUrl;
                    bestAssetSize = aSize;
                    if (digest.toLowerCase(Locale.ROOT).startsWith("sha256:")) {
                        bestSha256 = digest.substring("sha256:".length()).trim();
                    } else {
                        bestSha256 = "";
                    }
                }
            }
        }

        // 若 asset 字段未带 digest，尝试从 Release Notes 正文中提取 SHA256: <64位hex>
        if (bestSha256.isBlank() && !body.isBlank()) {
            Matcher m = BODY_SHA256_PATTERN.matcher(body);
            if (m.find()) {
                bestSha256 = m.group(1).toLowerCase(Locale.ROOT);
            }
        }

        return new ReleaseInfo(
                tagName,
                version,
                name,
                body,
                htmlUrl,
                publishedAt,
                bestAssetName,
                bestDownloadUrl,
                bestAssetApiUrl,
                bestAssetSize,
                bestSha256
        );
    }

    /**
     * 对 Release 附件进行优先级打分：
     * 100 = *-fat.jar（最优先用于方案 B 热替换）
     * 80  = 其他 *.jar
     * 50  = 当前操作系统对应的原生安装包（.dmg / .exe / .msi / .deb / .tar.gz / .zip）
     */
    private static int scoreAssetPriority(String assetName) {
        if (assetName == null || assetName.isBlank()) return -1;
        String lower = assetName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".sha256") || lower.endsWith(".sig") || lower.endsWith(".asc")) {
            return -1;
        }
        if (lower.endsWith("-fat.jar") || lower.endsWith("-all.jar") || lower.endsWith("-shaded.jar")) {
            return 100;
        }
        if (lower.endsWith(".jar")) {
            return 80;
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("mac") && (lower.endsWith(".dmg") || lower.endsWith(".pkg"))) {
            return 50;
        }
        if (os.contains("win") && (lower.endsWith(".exe") || lower.endsWith(".msi"))) {
            return 50;
        }
        if (lower.endsWith(".zip") || lower.endsWith(".tar.gz")) {
            return 30;
        }
        return 10;
    }

    private static String getStringOrEmpty(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) {
            return "";
        }
        try {
            return obj.get(key).getAsString().trim();
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 异步流式下载更新包至本地 updates 目录，实时回调进度并自动校验 SHA-256 完整性。
     */
    public CompletableFuture<File> downloadUpdate(ReleaseInfo release, Consumer<DownloadProgress> progressListener) {
        return downloadUpdate(release, Path.of(AppConstants.UPDATES_DIR), progressListener);
    }

    /**
     * 异步流式下载更新包至指定目录，实时回调进度并自动校验 SHA-256 完整性。
     */
    public CompletableFuture<File> downloadUpdate(
            ReleaseInfo release,
            Path updatesDir,
            Consumer<DownloadProgress> progressListener) {
        downloadCancelled.set(false);
        return CompletableFuture.supplyAsync(() -> {
            if (release == null || !release.hasDownloadAsset()) {
                throw new IllegalArgumentException("Release does not contain a downloadable asset");
            }
            try {
                Files.createDirectories(updatesDir);
                String safeFileName = sanitizeFileName(release.getAssetName(), release.getVersion());
                Path targetPath = updatesDir.resolve(safeFileName);
                Path partPath = updatesDir.resolve(safeFileName + ".part");

                // 如果目标文件已存在且 SHA-256 校验通过，直接复用免重复下载
                if (Files.exists(targetPath) && Files.size(targetPath) > 0) {
                    if (!release.getSha256().isBlank()) {
                        String existingHash = computeSha256(targetPath);
                        if (release.getSha256().equalsIgnoreCase(existingHash)) {
                            long len = Files.size(targetPath);
                            if (progressListener != null) {
                                progressListener.accept(new DownloadProgress(len, len, 100, 0));
                            }
                            File f = targetPath.toFile();
                            this.lastDownloadedFile = f;
                            return f;
                        }
                    }
                }

                HttpResponse<InputStream> response = openDownloadStream(release);
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    throw new IllegalStateException("Download failed with HTTP " + response.statusCode());
                }

                long totalBytes = response.headers()
                        .firstValueAsLong("Content-Length")
                        .orElse(release.getAssetSize());

                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                long bytesRead = 0L;
                long startNano = System.nanoTime();
                long lastNotifyNano = startNano;

                try (InputStream in = response.body();
                     OutputStream out = Files.newOutputStream(partPath)) {
                    byte[] buffer = new byte[16 * 1024];
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        if (downloadCancelled.get()) {
                            Files.deleteIfExists(partPath);
                            throw new InterruptedException("Download cancelled by user");
                        }
                        out.write(buffer, 0, n);
                        digest.update(buffer, 0, n);
                        bytesRead += n;

                        long now = System.nanoTime();
                        if (progressListener != null && (now - lastNotifyNano >= 80_000_000L || bytesRead == totalBytes)) {
                            lastNotifyNano = now;
                            double elapsedSec = Math.max(0.001, (now - startNano) / 1_000_000_000.0);
                            double speed = bytesRead / elapsedSec;
                            int pct = totalBytes > 0
                                    ? (int) Math.min(100, Math.round((bytesRead * 100.0) / totalBytes))
                                    : -1;
                            progressListener.accept(new DownloadProgress(bytesRead, totalBytes, pct, speed));
                        }
                    }
                }

                String actualSha256 = HexFormat.of().formatHex(digest.digest()).toLowerCase(Locale.ROOT);
                if (!release.getSha256().isBlank() && !release.getSha256().equalsIgnoreCase(actualSha256)) {
                    Files.deleteIfExists(partPath);
                    throw new SecurityException("SHA-256 完整性校验失败：期望 " + release.getSha256() + "，实际 " + actualSha256);
                }

                Files.move(partPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
                if (progressListener != null) {
                    progressListener.accept(new DownloadProgress(bytesRead, Math.max(bytesRead, totalBytes), 100, 0));
                }

                File finalFile = targetPath.toFile();
                this.lastDownloadedFile = finalFile;
                log.info("Update package downloaded and verified successfully: {} (SHA-256: {})", finalFile.getAbsolutePath(), actualSha256);
                return finalFile;
            } catch (Exception e) {
                throw new ProgramException(ErrorCode.PROGRAM_FILE_IO_ERROR, e.getMessage(), e);
            }
        }, AppExecutors.virtualExecutor());
    }

    /**
     * 计算本地文件的 SHA-256 摘要（小写 Hex）。
     */
    public static String computeSha256(Path file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream is = Files.newInputStream(file)) {
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = is.read(buf)) != -1) {
                md.update(buf, 0, n);
            }
        }
        return HexFormat.of().formatHex(md.digest()).toLowerCase(Locale.ROOT);
    }

    private static String sanitizeFileName(String assetName, String version) {
        if (assetName == null || assetName.isBlank()) {
            return "BoviniShell-" + version + "-fat.jar";
        }
        return assetName.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    /**
     * 定位当前正在运行的 JAR 包物理路径。
     * 若当前在 IDE 的 target/classes 目录下直接调试运行，则返回 null。
     */
    public static Path resolveCurrentRunningJar() {
        String overrideJar = System.getProperty("bovinishell.running.jar");
        if (overrideJar != null && !overrideJar.isBlank()) {
            Path p = Paths.get(overrideJar.trim());
            if (Files.isRegularFile(p)) {
                return p.toAbsolutePath();
            }
        }
        try {
            CodeSource codeSource = BoviniShellLauncher.class.getProtectionDomain().getCodeSource();
            if (codeSource != null) {
                URL loc = codeSource.getLocation();
                if (loc != null) {
                    Path path = Paths.get(loc.toURI()).toAbsolutePath();
                    if (Files.isRegularFile(path) && path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                        return path;
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Failed to resolve running JAR path: {}", e.getMessage());
        }
        return null;
    }

    /**
     * 解析当前 JVM 的 java 可执行文件绝对路径。
     */
    public static String resolveJavaExecutable() {
        return ProcessHandle.current()
                .info()
                .command()
                .orElseGet(() -> {
                    boolean isWin = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
                    return Paths.get(System.getProperty("java.home"), "bin", isWin ? "javaw.exe" : "java")
                            .toAbsolutePath()
                            .toString();
                });
    }

    /**
     * 解析可选 GitHub 访问令牌（用于私有仓库 Releases 检测与资产下载）：
     * 优先读取 JVM 属性 {@code -Dbovinishell.update.github.token}，其次环境变量 {@code BOVINISHELL_GITHUB_TOKEN}。
     */
    public static String resolveGitHubToken() {
        String prop = System.getProperty("bovinishell.update.github.token");
        if (prop != null && !prop.isBlank()) {
            return prop.trim();
        }
        String env = System.getenv("BOVINISHELL_GITHUB_TOKEN");
        return env != null ? env.trim() : "";
    }

    private HttpResponse<InputStream> openDownloadStream(ReleaseInfo release) throws Exception {
        String githubToken = resolveGitHubToken();
        if (!githubToken.isBlank() && !release.getAssetApiUrl().isBlank()) {
            HttpRequest apiReq = HttpRequest.newBuilder()
                    .uri(URI.create(release.getAssetApiUrl()))
                    .timeout(Duration.ofMinutes(10))
                    .header("User-Agent", "BoviniShell-Updater/" + AppConstants.APP_VERSION)
                    .header("Accept", "application/octet-stream")
                    .header("Authorization", "Bearer " + githubToken)
                    .GET()
                    .build();
            HttpResponse<InputStream> apiResp = noRedirectHttpClient.send(apiReq, HttpResponse.BodyHandlers.ofInputStream());
            int code = apiResp.statusCode();
            if (code >= 300 && code < 400) {
                String redirectUrl = apiResp.headers().firstValue("Location").orElse("");
                try (InputStream ignored = apiResp.body()) {
                    // 释放重定向响应体连接，随后向预签名对象存储地址发起无 Authorization 头下载
                }
                if (!redirectUrl.isBlank()) {
                    HttpRequest signedReq = HttpRequest.newBuilder()
                            .uri(URI.create(redirectUrl))
                            .timeout(Duration.ofMinutes(10))
                            .header("User-Agent", "BoviniShell-Updater/" + AppConstants.APP_VERSION)
                            .GET()
                            .build();
                    return httpClient.send(signedReq, HttpResponse.BodyHandlers.ofInputStream());
                }
            }
            return apiResp;
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(release.getDownloadUrl()))
                .timeout(Duration.ofMinutes(10))
                .header("User-Agent", "BoviniShell-Updater/" + AppConstants.APP_VERSION)
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
    }

    /**
     * 探测当前 JAR 是否位于 jpackage 自包含原生应用目录内（macOS .app 或 Windows 安装目录），
     * 若存在原生启动器二进制文件则返回其绝对路径，否则返回 null。
     */
    public static Path resolveNativeAppLauncher(Path targetJar) {
        String jpackageAppPath = System.getProperty("jpackage.app-path");
        if (jpackageAppPath != null && !jpackageAppPath.isBlank()) {
            Path p = Paths.get(jpackageAppPath.trim());
            if (Files.isRegularFile(p)) {
                return p.toAbsolutePath();
            }
        }
        if (targetJar == null) {
            return null;
        }
        Path appDir = targetJar.toAbsolutePath().getParent();
        if (appDir != null && "app".equalsIgnoreCase(appDir.getFileName().toString())) {
            Path parentDir = appDir.getParent();
            if (parentDir != null) {
                // macOS jpackage: BoviniShell.app/Contents/app/BoviniShell-fat.jar -> Contents/MacOS/BoviniShell
                Path macLauncher = parentDir.resolve("MacOS").resolve("BoviniShell");
                if (Files.isRegularFile(macLauncher)) {
                    return macLauncher.toAbsolutePath();
                }
                // Windows jpackage: BoviniShell/app/BoviniShell-fat.jar -> BoviniShell/BoviniShell.exe
                Path winLauncher = parentDir.resolve("BoviniShell.exe");
                if (Files.isRegularFile(winLauncher)) {
                    return winLauncher.toAbsolutePath();
                }
            }
        }
        return null;
    }

    /**
     * 生成跨平台外部自替换与重启脚本内容（支持 macOS / Linux sh 与 Windows cmd，兼容 jpackage 原生启动器与独立 JAR）。
     */
    public static String generateUpdateScriptContent(
            Path downloadedJar,
            Path targetJar,
            String javaExec,
            boolean isWindows) {
        return generateUpdateScriptContent(downloadedJar, targetJar, javaExec, resolveNativeAppLauncher(targetJar), isWindows);
    }

    /**
     * 生成跨平台外部自替换与重启脚本内容（支持指定 jpackage 原生启动器或回退至 java -jar）。
     * <p>
     * 方案 B 热更新闭环：覆盖 {@code BoviniShell-fat.jar} 成功后同步清理旧的 JDK 25 Leyden AOT 缓存文件，
     * 使新版本首次启动通过 {@code -XX:AOTMode=auto} 平滑降级并在后台静默重建新版 AOT 缓存；若覆盖失败回滚，则保留旧缓存。
     */
    public static String generateUpdateScriptContent(
            Path downloadedJar,
            Path targetJar,
            String javaExec,
            Path nativeLauncher,
            boolean isWindows) {
        return generateUpdateScriptContent(
                downloadedJar,
                targetJar,
                javaExec,
                nativeLauncher,
                AotCacheManager.resolveCacheDir(),
                isWindows
        );
    }

    /**
     * 生成跨平台外部自替换与重启脚本内容（允许显式指定 AOT 缓存目录以支持单元测试隔离）。
     */
    public static String generateUpdateScriptContent(
            Path downloadedJar,
            Path targetJar,
            String javaExec,
            Path nativeLauncher,
            Path aotCacheDir,
            boolean isWindows) {
        String newJarPath = downloadedJar.toAbsolutePath().toString();
        String curJarPath = targetJar.toAbsolutePath().toString();
        String bakJarPath = curJarPath + ".bak";
        Path effectiveAotDir = aotCacheDir != null ? aotCacheDir.toAbsolutePath() : AotCacheManager.resolveCacheDir();
        String aotFile = AotCacheManager.resolveCacheFile(effectiveAotDir).toString();
        String aotMeta = AotCacheManager.resolveMetaFile(effectiveAotDir).toString();
        String aotTmp = AotCacheManager.resolveTempCacheFile(effectiveAotDir).toString();

        if (isWindows) {
            String launchCmd = (nativeLauncher != null)
                    ? "start \"\" \"" + nativeLauncher.toAbsolutePath() + "\"\r\n"
                    : "start \"\" \"" + javaExec + "\" -jar \"" + curJarPath + "\"\r\n";
            return "@echo off\r\n"
                    + "chcp 65001 >nul\r\n"
                    + "ping 127.0.0.1 -n 2 >nul\r\n"
                    + "copy /Y \"" + curJarPath + "\" \"" + bakJarPath + "\" >nul 2>&1\r\n"
                    + "move /Y \"" + newJarPath + "\" \"" + curJarPath + "\" >nul 2>&1\r\n"
                    + "if errorlevel 1 (\r\n"
                    + "    copy /Y \"" + bakJarPath + "\" \"" + curJarPath + "\" >nul 2>&1\r\n"
                    + ") else (\r\n"
                    + "    del /F /Q \"" + aotFile + "\" >nul 2>&1\r\n"
                    + "    del /F /Q \"" + aotMeta + "\" >nul 2>&1\r\n"
                    + "    del /F /Q \"" + aotTmp + "\" >nul 2>&1\r\n"
                    + ")\r\n"
                    + "del /F /Q \"" + bakJarPath + "\" >nul 2>&1\r\n"
                    + launchCmd;
        } else {
            String launchCmd = (nativeLauncher != null)
                    ? "nohup \"" + escapeShDoubleQuotes(nativeLauncher.toAbsolutePath().toString()) + "\" >/dev/null 2>&1 &\n"
                    : "nohup \"" + escapeShDoubleQuotes(javaExec) + "\" -jar \"" + escapeShDoubleQuotes(curJarPath) + "\" >/dev/null 2>&1 &\n";
            return "#!/bin/sh\n"
                    + "sleep 1\n"
                    + "cp -f \"" + escapeShDoubleQuotes(curJarPath) + "\" \"" + escapeShDoubleQuotes(bakJarPath) + "\" 2>/dev/null\n"
                    + "if mv -f \"" + escapeShDoubleQuotes(newJarPath) + "\" \"" + escapeShDoubleQuotes(curJarPath) + "\"; then\n"
                    + "    rm -f \"" + escapeShDoubleQuotes(bakJarPath) + "\"\n"
                    + "    rm -f \"" + escapeShDoubleQuotes(aotFile) + "\" \"" + escapeShDoubleQuotes(aotMeta) + "\" \"" + escapeShDoubleQuotes(aotTmp) + "\"\n"
                    + "else\n"
                    + "    cp -f \"" + escapeShDoubleQuotes(bakJarPath) + "\" \"" + escapeShDoubleQuotes(curJarPath) + "\" 2>/dev/null\n"
                    + "fi\n"
                    + launchCmd;
        }
    }

    private static String escapeShDoubleQuotes(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /**
     * 执行方案 B 的外部自替换并重启应用：
     * 1. 若当前运行于打包后的 JAR，生成轻量替换脚本，覆盖原 JAR 后自动拉起新进程并退出当前 JVM；
     * 2. 若当前运行于 IDE 调试目录（非 JAR），直接拉起新下载的 JAR 进程并退出当前实例，保护源码编译目录不被破坏。
     */
    public boolean applyUpdateAndRestart(File downloadedFile, Path targetJarOverride, boolean exitProcess) {
        if (downloadedFile == null || !downloadedFile.exists()) {
            return false;
        }
        try {
            Path newJar = downloadedFile.toPath().toAbsolutePath();
            Path targetJar = targetJarOverride != null ? targetJarOverride.toAbsolutePath() : resolveCurrentRunningJar();
            String javaExec = resolveJavaExecutable();
            boolean isWin = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

            if (exitProcess) {
                AppLifecycleManager.prepareForShutdownAndSaveSnapshots();
            }

            if (targetJar != null) {
                Path scriptDir = newJar.getParent() != null ? newJar.getParent() : Path.of(AppConstants.UPDATES_DIR);
                Files.createDirectories(scriptDir);
                Path scriptFile = scriptDir.resolve(isWin ? "apply_update.bat" : "apply_update.sh");
                String scriptContent = generateUpdateScriptContent(newJar, targetJar, javaExec, isWin);
                Files.writeString(scriptFile, scriptContent, StandardCharsets.UTF_8);
                if (!isWin && !scriptFile.toFile().setExecutable(true)) {
                    log.warn("Failed to mark update script as executable: {}", scriptFile);
                }

                ProcessBuilder pb = isWin
                        ? new ProcessBuilder("cmd.exe", "/c", scriptFile.toAbsolutePath().toString())
                        : new ProcessBuilder("/bin/sh", scriptFile.toAbsolutePath().toString());
                pb.directory(scriptDir.toFile());
                pb.start();
                log.info("Update replacement script launched targeting: {}", targetJar);
            } else {
                // IDE 开发调试模式下直接启动下载好的新版本 JAR
                ProcessBuilder pb = new ProcessBuilder(javaExec, "-jar", newJar.toString());
                if (newJar.getParent() != null) {
                    pb.directory(newJar.getParent().toFile());
                }
                pb.start();
                log.info("IDE dev mode detected: directly launched new JAR at {}", newJar);
            }

            if (exitProcess) {
                System.exit(0);
            }
            return true;
        } catch (Exception e) {
            log.error("Failed to apply update and restart", e);
            return false;
        }
    }
}
