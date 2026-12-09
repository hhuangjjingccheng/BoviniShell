package com.jgl.bovinishell.config;

import ch.qos.logback.core.PropertyDefinerBase;

import java.io.File;
import java.nio.file.Paths;

/**
 * Logback 动态日志目录属性解析器 (LogDirPropertyDefiner)
 * <p>
 * 解决应用运行日志在跨平台环境（macOS/Windows/Linux）真机与单测沙箱下的动态重定向：
 * <ul>
 *   <li><b>显式系统属性优先</b>：若外部通过 -Dbovinishell.log.dir=... 指定了路径，则优先遵循；</li>
 *   <li><b>单测沙箱防护隔离</b>：检测到单元测试运行环境时，自动重定向至本地 target/logs，杜绝单测污染真机用户数据目录；</li>
 *   <li><b>真机生产运行环境</b>：精准定位到各 OS 的用户应用数据目录 (AppConstants.LOG_DIR)，
 *       即 macOS 下为 ~/Library/Application Support/BoviniShell/logs，
 *       Windows/Linux 下为 ~/.bovinishell/logs，并自动创建该目录。</li>
 * </ul>
 */
public class LogDirPropertyDefiner extends PropertyDefinerBase {

    public static final String SYSTEM_PROPERTY_KEY = "bovinishell.log.dir";
    public static final String TEST_LOG_DIR = "target" + File.separator + "logs";

    @Override
    public String getPropertyValue() {
        // 1. 优先读取已显式设置的系统属性
        String explicitDir = System.getProperty(SYSTEM_PROPERTY_KEY);
        if (explicitDir != null && !explicitDir.trim().isEmpty()) {
            ensureDirectoryExists(explicitDir.trim());
            return explicitDir.trim();
        }

        // 2. 判定是否处于单元测试沙箱环境
        if (isUnitTestEnvironment()) {
            ensureDirectoryExists(TEST_LOG_DIR);
            return TEST_LOG_DIR;
        }

        // 3. 真机生产环境：重定向至各 OS 标准的用户应用数据 logs 目录
        String productionLogDir = resolveProductionLogDir();
        ensureDirectoryExists(productionLogDir);
        // 回写系统属性，确保后续组件读取一致（严格非空校验防 NPE）
        if (productionLogDir != null && !productionLogDir.isBlank()) {
            System.setProperty(SYSTEM_PROPERTY_KEY, productionLogDir);
        }
        return productionLogDir;
    }

    private static String resolveProductionLogDir() {
        try {
            String dir = AppConstants.LOG_DIR;
            if (dir != null && !dir.isBlank()) {
                return dir;
            }
        } catch (Throwable ignored) {
            // AppConstants 未就绪或发生类加载循环时安全降级
        }
        return resolveFallbackLogDir();
    }

    public static String resolveFallbackLogDir() {
        String os = System.getProperty("os.name", "").toLowerCase();
        String userHome = System.getProperty("user.home", ".");
        if (os.contains("mac")) {
            return Paths.get(userHome, "Library", "Application Support", "BoviniShell", "logs").toString();
        } else {
            return Paths.get(userHome, ".bovinishell", "logs").toString();
        }
    }

    private static boolean isUnitTestEnvironment() {
        try {
            return AppConstants.isUnitTestEnvironment();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void ensureDirectoryExists(String path) {
        if (path == null || path.isBlank()) {
            return;
        }
        try {
            File dir = new File(path);
            if (!dir.exists()) {
                dir.mkdirs();
            }
        } catch (Exception e) {
            // 通过 Logback StatusManager 上报引导期目录创建失败，避免 System.err 裸打
            addWarn("[LogDirPropertyDefiner] 创建日志目录失败: " + e.getMessage(), e);
        }
    }
}
