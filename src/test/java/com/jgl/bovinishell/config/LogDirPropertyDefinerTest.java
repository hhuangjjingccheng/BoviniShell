package com.jgl.bovinishell.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.*;

public class LogDirPropertyDefinerTest {

    @Test
    @DisplayName("验证显式指定 bovinishell.log.dir 系统属性时的绝对优先级")
    void testExplicitSystemPropertyPriority() {
        String originalProp = System.getProperty(LogDirPropertyDefiner.SYSTEM_PROPERTY_KEY);
        String customPath = Paths.get("target", "test-custom-logs").toAbsolutePath().toString();
        try {
            System.setProperty(LogDirPropertyDefiner.SYSTEM_PROPERTY_KEY, customPath);
            LogDirPropertyDefiner definer = new LogDirPropertyDefiner();
            String resolved = definer.getPropertyValue();
            assertEquals(customPath, resolved);
            assertTrue(new File(customPath).exists());
        } finally {
            if (originalProp != null) {
                System.setProperty(LogDirPropertyDefiner.SYSTEM_PROPERTY_KEY, originalProp);
            } else {
                System.clearProperty(LogDirPropertyDefiner.SYSTEM_PROPERTY_KEY);
            }
            new File(customPath).delete();
        }
    }

    @Test
    @DisplayName("验证真机生产路径规范：AppConstants.LOG_DIR 严格对齐各 OS 应用数据规范并位于 logs 目录下")
    void testProductionLogDirConventions() {
        String logDir = AppConstants.LOG_DIR;
        assertNotNull(logDir);
        assertTrue(logDir.endsWith("logs") || logDir.endsWith("logs" + File.separator));
        assertTrue(logDir.contains("BoviniShell") || logDir.contains(".bovinishell"));

        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("mac")) {
            assertTrue(logDir.contains("Library/Application Support/BoviniShell/logs")
                    || logDir.contains("Library" + File.separator + "Application Support" + File.separator + "BoviniShell" + File.separator + "logs"));
        }
    }

    @Test
    @DisplayName("验证单元测试沙箱隔离：在单测环境下自动降级重定向至 target/logs 杜绝污染生产目录")
    void testUnitTestEnvironmentSandbox() {
        String originalProp = System.getProperty(LogDirPropertyDefiner.SYSTEM_PROPERTY_KEY);
        try {
            System.clearProperty(LogDirPropertyDefiner.SYSTEM_PROPERTY_KEY);
            assertTrue(AppConstants.isUnitTestEnvironment(), "当前执行应判定处于单测沙箱环境");

            LogDirPropertyDefiner definer = new LogDirPropertyDefiner();
            String resolved = definer.getPropertyValue();
            assertEquals(LogDirPropertyDefiner.TEST_LOG_DIR, resolved);
            assertTrue(new File(resolved).exists());
        } finally {
            if (originalProp != null) {
                System.setProperty(LogDirPropertyDefiner.SYSTEM_PROPERTY_KEY, originalProp);
            } else {
                System.clearProperty(LogDirPropertyDefiner.SYSTEM_PROPERTY_KEY);
            }
        }
    }
}
