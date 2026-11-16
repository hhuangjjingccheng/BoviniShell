package com.jgl.bovinishell.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Java 运行环境检测与校验工具类。
 * <p>
 * 支持跨平台（重点适配 macOS M系列芯片 aarch64 与 Windows x64）检测本地已安装的 Java 21+ 环境，
 * 并提供对用户指定 Java 路径的解析与有效性验证。
 */
public class JavaEnvUtils {
    private static final Logger log = LoggerFactory.getLogger(JavaEnvUtils.class);

    private static final Pattern VERSION_PATTERN = Pattern.compile("^(?:1\\.)?(\\d+)");
    private static final boolean IS_WINDOWS = System.getProperty("os.name", "").toLowerCase().contains("win");
    private static final boolean IS_MAC = System.getProperty("os.name", "").toLowerCase().contains("mac");

    /**
     * Java 环境信息实体
     */
    public static class JavaEnvInfo {
        private String homePath;
        private String executablePath;
        private String version;
        private int majorVersion;
        private String vendor;
        private String arch;
        private boolean valid;
        private String statusMessage;

        public JavaEnvInfo() {
        }

        public JavaEnvInfo(String homePath, String executablePath, String version, int majorVersion,
                            String vendor, String arch, boolean valid, String statusMessage) {
            this.homePath = homePath;
            this.executablePath = executablePath;
            this.version = version;
            this.majorVersion = majorVersion;
            this.vendor = vendor;
            this.arch = arch;
            this.valid = valid;
            this.statusMessage = statusMessage;
        }

        public String getHomePath() {
            return homePath;
        }

        public void setHomePath(String homePath) {
            this.homePath = homePath;
        }

        public String getExecutablePath() {
            return executablePath;
        }

        public void setExecutablePath(String executablePath) {
            this.executablePath = executablePath;
        }

        public String getVersion() {
            return version;
        }

        public void setVersion(String version) {
            this.version = version;
        }

        public int getMajorVersion() {
            return majorVersion;
        }

        public void setMajorVersion(int majorVersion) {
            this.majorVersion = majorVersion;
        }

        public String getVendor() {
            return vendor;
        }

        public void setVendor(String vendor) {
            this.vendor = vendor;
        }

        public String getArch() {
            return arch;
        }

        public void setArch(String arch) {
            this.arch = arch;
        }

        public boolean isValid() {
            return valid;
        }

        public void setValid(boolean valid) {
            this.valid = valid;
        }

        public String getStatusMessage() {
            return statusMessage;
        }

        public void setStatusMessage(String statusMessage) {
            this.statusMessage = statusMessage;
        }

        /**
         * 获取简明展示文本（适用于下拉框）
         */
        public String getDisplayText() {
            if (!valid) {
                return (homePath != null ? homePath : "") + " (Invalid/Incompatible)";
            }
            StringBuilder sb = new StringBuilder();
            sb.append("Java ").append(version != null ? version : majorVersion);
            if (vendor != null && !vendor.isBlank()) {
                sb.append(" (").append(vendor);
                if (arch != null && !arch.isBlank()) {
                    sb.append(", ").append(arch);
                }
                sb.append(")");
            } else if (arch != null && !arch.isBlank()) {
                sb.append(" (").append(arch).append(")");
            }
            sb.append(" - ").append(homePath);
            return sb.toString();
        }

        @Override
        public String toString() {
            return getDisplayText();
        }
    }

    /**
     * 获取当前 JVM 的运行环境信息
     */
    public static JavaEnvInfo getCurrentJvmInfo() {
        String home = System.getProperty("java.home", "");
        String ver = System.getProperty("java.version", "");
        String vendor = System.getProperty("java.vendor", "");
        String arch = System.getProperty("os.arch", "");
        int major = parseMajorVersion(ver);

        String exeName = IS_WINDOWS ? "java.exe" : "java";
        String exePath = Paths.get(home, "bin", exeName).toString();

        boolean valid = major >= 21;
        String msg = valid ? "Current JVM (Java " + ver + ")" : "JVM Version Too Low (" + ver + " < 21)";
        return new JavaEnvInfo(home, exePath, ver, major, vendor, arch, valid, msg);
    }

    /**
     * 检验给定的 Java Home 路径是否有效且为 Java 21+
     *
     * @param rawPath 用户输入或指定的路径
     * @return 校验结果与环境详细信息
     */
    public static JavaEnvInfo inspectJavaHome(String rawPath) {
        if (rawPath == null || rawPath.trim().isEmpty()) {
            return new JavaEnvInfo("", "", "", 0, "", "", false, "Path not specified");
        }

        String cleanedPath = rawPath.trim();
        // 展开 ~ 符号
        if (cleanedPath.startsWith("~")) {
            cleanedPath = System.getProperty("user.home") + cleanedPath.substring(1);
        }

        File dir = new File(cleanedPath);
        if (!dir.exists()) {
            return new JavaEnvInfo(cleanedPath, "", "", 0, "", "", false, "Path does not exist: " + cleanedPath);
        }

        // macOS 下，如果用户选择了类似 xxx.jdk 目录，自动解析其 Contents/Home
        if (IS_MAC && new File(dir, "Contents/Home").isDirectory()) {
            dir = new File(dir, "Contents/Home");
        }

        // 如果用户选择了 bin 目录或者 java 可执行文件本身，向上回溯至 Java Home
        if ("bin".equalsIgnoreCase(dir.getName()) && dir.getParentFile() != null) {
            dir = dir.getParentFile();
        } else if (dir.isFile()) {
            File parent = dir.getParentFile();
            if (parent != null && "bin".equalsIgnoreCase(parent.getName()) && parent.getParentFile() != null) {
                dir = parent.getParentFile();
            }
        }

        String homePath = dir.getAbsolutePath();
        String exeName = IS_WINDOWS ? "java.exe" : "java";
        File javaExe = new File(dir, "bin" + File.separator + exeName);

        if (!javaExe.exists() || !javaExe.canExecute()) {
            return new JavaEnvInfo(homePath, "", "", 0, "", "", false, "Executable not found in bin: " + exeName);
        }

        // 优先从 release 文件读取（极快且无需启动外部进程）
        File releaseFile = new File(dir, "release");
        String version = null;
        String vendor = null;
        String arch = null;

        if (releaseFile.exists() && releaseFile.isFile()) {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(new FileInputStream(releaseFile), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (line.startsWith("JAVA_VERSION=")) {
                        version = stripQuotes(line.substring("JAVA_VERSION=".length()));
                    } else if (line.startsWith("IMPLEMENTOR=")) {
                        vendor = stripQuotes(line.substring("IMPLEMENTOR=".length()));
                    } else if (line.startsWith("OS_ARCH=")) {
                        arch = stripQuotes(line.substring("OS_ARCH=".length()));
                    }
                }
            } catch (Exception e) {
                log.debug("Failed to read release file in {}", homePath, e);
            }
        }

        // 如果未从 release 文件获取到版本，则执行 `java -version` 进行回退检测
        if (version == null) {
            JavaVersionOutput output = queryJavaVersionFromProcess(javaExe.getAbsolutePath());
            if (output != null) {
                version = output.version;
                if (vendor == null) vendor = output.vendor;
            }
        }

        int major = parseMajorVersion(version);
        boolean valid = major >= 21;
        String statusMsg;
        if (!valid) {
            statusMsg = "Java version requirement not met (Requires Java 21+, detected: " + (version != null ? version : "Unknown") + ")";
        } else {
            statusMsg = "Verified: Java " + version + (vendor != null ? " (" + vendor + ")" : "") + (arch != null ? " [" + arch + "]" : "");
        }

        return new JavaEnvInfo(homePath, javaExe.getAbsolutePath(), version != null ? version : "",
                major, vendor != null ? vendor : "", arch != null ? arch : "", valid, statusMsg);
    }

    /**
     * 自动扫描并检测本机所有已安装的 Java 环境（重点扫描 macOS 与 Windows 标准路径）
     */
    public static List<JavaEnvInfo> detectAllJavaEnvironments() {
        Set<String> candidatePaths = new LinkedHashSet<>();

        // 1. 当前 JVM 的 java.home
        String currentHome = System.getProperty("java.home");
        if (currentHome != null && !currentHome.isBlank()) {
            candidatePaths.add(currentHome);
        }

        // 2. 环境变量 JAVA_HOME 与 JDK_HOME
        String envJavaHome = System.getenv("JAVA_HOME");
        if (envJavaHome != null && !envJavaHome.isBlank()) {
            candidatePaths.add(envJavaHome);
        }
        String envJdkHome = System.getenv("JDK_HOME");
        if (envJdkHome != null && !envJdkHome.isBlank()) {
            candidatePaths.add(envJdkHome);
        }

        String userHome = System.getProperty("user.home", "");

        // 3. 平台特定路径扫描
        if (IS_MAC) {
            // macOS 标准 JDK 目录
            scanChildDirectories(new File("/Library/Java/JavaVirtualMachines"), "Contents/Home", candidatePaths);
            scanChildDirectories(new File(userHome + "/Library/Java/JavaVirtualMachines"), "Contents/Home", candidatePaths);

            // Homebrew 路径 (Apple Silicon 位于 /opt/homebrew, Intel 位于 /usr/local)
            addIfDirectoryExists("/opt/homebrew/opt/openjdk@21", candidatePaths);
            addIfDirectoryExists("/opt/homebrew/opt/openjdk", candidatePaths);
            addIfDirectoryExists("/usr/local/opt/openjdk@21", candidatePaths);
            addIfDirectoryExists("/usr/local/opt/openjdk", candidatePaths);
            scanChildDirectories(new File("/opt/homebrew/Cellar/openjdk"), null, candidatePaths);
            scanChildDirectories(new File("/opt/homebrew/Cellar/openjdk@21"), null, candidatePaths);

            // SDKMAN, ASDF, JENV
            scanChildDirectories(new File(userHome + "/.sdkman/candidates/java"), null, candidatePaths);
            scanChildDirectories(new File(userHome + "/.asdf/installs/java"), null, candidatePaths);
            scanChildDirectories(new File(userHome + "/.jenv/versions"), null, candidatePaths);

            // 通过 /usr/libexec/java_home -V 探测
            detectMacJavaHomeTool(candidatePaths);
        } else if (IS_WINDOWS) {
            // Windows 标准路径
            scanChildDirectories(new File("C:\\Program Files\\Java"), null, candidatePaths);
            scanChildDirectories(new File("C:\\Program Files\\Eclipse Adoptium"), null, candidatePaths);
            scanChildDirectories(new File("C:\\Program Files\\Microsoft"), null, candidatePaths);
            scanChildDirectories(new File("C:\\Program Files\\Amazon Corretto"), null, candidatePaths);
            scanChildDirectories(new File("C:\\Program Files\\Zulu"), null, candidatePaths);
            scanChildDirectories(new File("C:\\Program Files\\BellSoft"), null, candidatePaths);
            scanChildDirectories(new File("C:\\Program Files (x86)\\Java"), null, candidatePaths);

            // IntelliJ IDEA 下载的 JDK
            scanChildDirectories(new File(userHome + "\\.jdks"), null, candidatePaths);
            // SDKMAN / Scoop on Windows
            scanChildDirectories(new File(userHome + "\\.sdkman\\candidates\\java"), null, candidatePaths);
            scanChildDirectories(new File(userHome + "\\scoop\\apps\\openjdk"), "current", candidatePaths);
            scanChildDirectories(new File(userHome + "\\scoop\\apps\\temurin-jdk"), "current", candidatePaths);
        }

        // 4. 解析与验证所有收集到的路径
        Map<String, JavaEnvInfo> resolvedMap = new LinkedHashMap<>();
        for (String raw : candidatePaths) {
            try {
                Path p = Paths.get(raw);
                if (Files.exists(p)) {
                    String canonical = p.toRealPath().toString();
                    if (!resolvedMap.containsKey(canonical)) {
                        JavaEnvInfo info = inspectJavaHome(canonical);
                        if (info.isValid()) {
                            resolvedMap.put(canonical, info);
                        }
                    }
                }
            } catch (Exception e) {
                log.trace("检测 Java 路径异常 [{}]: {}", raw, e.getMessage());
            }
        }

        List<JavaEnvInfo> result = new ArrayList<>(resolvedMap.values());
        // 排序规则：Java 21+ 优先，版本号从高到低排序
        result.sort((a, b) -> {
            if (a.isValid() != b.isValid()) {
                return a.isValid() ? -1 : 1;
            }
            return Integer.compare(b.getMajorVersion(), a.getMajorVersion());
        });

        return result;
    }

    private static void scanChildDirectories(File parent, String subPath, Set<String> results) {
        if (parent == null || !parent.exists() || !parent.isDirectory()) {
            return;
        }
        File[] children = parent.listFiles(File::isDirectory);
        if (children != null) {
            for (File child : children) {
                if (subPath != null && !subPath.isEmpty()) {
                    File target = new File(child, subPath);
                    if (target.exists() && target.isDirectory()) {
                        results.add(target.getAbsolutePath());
                    }
                } else {
                    results.add(child.getAbsolutePath());
                }
            }
        }
    }

    private static void addIfDirectoryExists(String path, Set<String> results) {
        if (path != null && !path.isBlank()) {
            File f = new File(path);
            if (f.exists() && f.isDirectory()) {
                results.add(f.getAbsolutePath());
            }
        }
    }

    private static void detectMacJavaHomeTool(Set<String> results) {
        try {
            Process process = new ProcessBuilder("/usr/libexec/java_home", "-V").start();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    // 格式类似: 21.0.2 (arm64) "Homebrew" - "/Library/Java/JavaVirtualMachines/..."
                    int slashIdx = line.indexOf('/');
                    if (slashIdx >= 0) {
                        String path = line.substring(slashIdx).trim();
                        File f = new File(path);
                        if (f.exists() && f.isDirectory()) {
                            results.add(f.getAbsolutePath());
                        }
                    }
                }
            }
            process.waitFor(2, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.trace("读取 release 文件异常: {}", e.getMessage());
        }
    }

    private static String stripQuotes(String val) {
        if (val == null) return "";
        val = val.trim();
        if (val.startsWith("\"") && val.endsWith("\"") && val.length() >= 2) {
            return val.substring(1, val.length() - 1);
        }
        return val;
    }

    public static int parseMajorVersion(String versionStr) {
        if (versionStr == null || versionStr.isBlank()) {
            return 0;
        }
        Matcher matcher = VERSION_PATTERN.matcher(versionStr.trim());
        if (matcher.find()) {
            try {
                return Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException e) {
                log.trace("解析 Java 主版本号异常 [{}]: {}", versionStr, e.getMessage());
            }
        }
        return 0;
    }

    private static class JavaVersionOutput {
        String version;
        String vendor;
    }

    private static JavaVersionOutput queryJavaVersionFromProcess(String javaExecutablePath) {
        try {
            Process process = new ProcessBuilder(javaExecutablePath, "-version").redirectErrorStream(true).start();
            JavaVersionOutput output = new JavaVersionOutput();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (line.contains("version") && output.version == null) {
                        Matcher m = Pattern.compile("\"([^\"]+)\"").matcher(line);
                        if (m.find()) {
                            output.version = m.group(1);
                        }
                    }
                    if ((line.contains("Runtime") || line.contains("OpenJDK") || line.contains("Java(TM)"))
                            && output.vendor == null) {
                        output.vendor = line;
                    }
                }
            }
            boolean finished = process.waitFor(2, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
            }
            return output;
        } catch (Exception e) {
            log.debug("Failed to query java -version for {}", javaExecutablePath, e);
            return null;
        }
    }
}
