package com.jgl.bovinishell.core;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.ui.ToolWindowManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JPanel;
import javax.swing.JSplitPane;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * JDK 25 LTS Project Leyden AOT 缓存管理与启动期懒加载单元测试。
 */
class AotCacheManagerTest {

    @BeforeAll
    static void setupTestEnv() {
        System.setProperty("bovinishell.test.mode", "true");
    }

    @AfterEach
    void cleanProperties() {
        System.clearProperty(AotCacheManager.CACHE_DIR_OVERRIDE_PROPERTY);
        System.clearProperty(AppConstants.AOT_TRAIN_PROPERTY);
        System.clearProperty(AppConstants.AOT_DISABLE_PROPERTY);
    }

    @Test
    @DisplayName("验证 JDK 25 运行时检测与一键 AOT 训练命令行参数一致性")
    void testJdk25DetectionAndTrainingCommand(@TempDir Path tempDir) {
        assertTrue(AotCacheManager.isJdk25OrHigher(), "当前测试运行环境应为 JDK 25+");

        Path fakeJar = tempDir.resolve("BoviniShell-fat.jar");
        Path tempAot = tempDir.resolve("cache/bovinishell.aot.tmp");
        List<String> cmd = AotCacheManager.buildTrainingCommand("/usr/bin/java", fakeJar, tempAot);

        assertEquals("/usr/bin/java", cmd.get(0));
        assertTrue(cmd.contains("-XX:AOTCacheOutput=" + tempAot.toAbsolutePath()));
        assertTrue(cmd.contains("-XX:+UseG1GC"));
        assertTrue(cmd.contains("-XX:+UseCompactObjectHeaders"));
        assertTrue(cmd.contains("--enable-native-access=ALL-UNNAMED"));
        assertTrue(cmd.contains("--sun-misc-unsafe-memory-access=allow"));
        assertTrue(cmd.contains("-Djava.awt.headless=true"));
        assertTrue(cmd.contains("-D" + AppConstants.AOT_TRAIN_PROPERTY + "=true"));
        assertEquals("-jar", cmd.get(cmd.size() - 2));
        assertEquals(fakeJar.toAbsolutePath().toString(), cmd.get(cmd.size() - 1));
    }

    @Test
    @DisplayName("验证 AOT 缓存指纹计算、原子提交、版本变更失效与全量清理闭环")
    void testFingerprintCommitAndInvalidationLifecycle(@TempDir Path tempDir) throws Exception {
        Path cacheDir = tempDir.resolve("cache");
        Path jarV1 = tempDir.resolve("BoviniShell-fat.jar");
        Files.writeString(jarV1, "FAKE-FAT-JAR-V1", StandardCharsets.UTF_8);

        String fpV1 = AotCacheManager.computeFingerprint(jarV1);
        assertFalse(AotCacheManager.isCacheUpToDate(cacheDir, fpV1), "初始不存在缓存时应判定未就绪");

        // 模拟训练产物落盘并原子提交
        Files.createDirectories(cacheDir);
        Path tmpAot = AotCacheManager.resolveTempCacheFile(cacheDir);
        Files.write(tmpAot, new byte[]{1, 2, 3, 4, 5, 6, 7, 8});
        assertTrue(AotCacheManager.commitTrainedCache(cacheDir, tmpAot, fpV1));
        assertFalse(Files.exists(tmpAot), "提交后临时文件应被原子移动");
        assertTrue(Files.exists(AotCacheManager.resolveCacheFile(cacheDir)));
        assertTrue(AotCacheManager.isCacheUpToDate(cacheDir, fpV1), "指纹一致时应判定 AOT 缓存已最新");

        // 模拟方案 B 热更新覆写 JAR 字节码，指纹自动失配
        Files.writeString(jarV1, "FAKE-FAT-JAR-V2-UPDATED", StandardCharsets.UTF_8);
        String fpV2 = AotCacheManager.computeFingerprint(jarV1);
        assertNotEquals(fpV1, fpV2);
        assertFalse(AotCacheManager.isCacheUpToDate(cacheDir, fpV2), "JAR 变更后旧缓存应自动失效");

        // 清理后缓存文件与元数据均应移除
        AotCacheManager.invalidateCache(cacheDir);
        assertFalse(Files.exists(AotCacheManager.resolveCacheFile(cacheDir)));
        assertFalse(Files.exists(AotCacheManager.resolveMetaFile(cacheDir)));
    }

    @Test
    @DisplayName("验证 ToolWindowManager 懒加载工具窗口仅在首次展开时构造一次")
    void testToolWindowManagerLazyInstantiation() {
        JPanel left = new JPanel();
        JPanel right = new JPanel();
        JPanel bottom = new JPanel();
        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, new JPanel());
        JSplitPane horizSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, mainSplit, right);
        JSplitPane verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, horizSplit, bottom);

        ToolWindowManager manager = new ToolWindowManager(mainSplit, horizSplit, verticalSplit, left, right, bottom);
        AtomicInteger factoryInvocations = new AtomicInteger(0);
        manager.registerLazyToolWindow("OpsHub", "right", () -> {
            factoryInvocations.incrementAndGet();
            return new JPanel();
        });

        assertEquals(0, factoryInvocations.get(), "注册懒加载工具窗口时不应立即实例化组件");
        manager.showRight("OpsHub");
        assertEquals(1, factoryInvocations.get(), "首次展开时应触发懒实例化");
        manager.hideRight();
        manager.showRight("OpsHub");
        assertEquals(1, factoryInvocations.get(), "再次展开应复用已缓存组件，不得重复构造");
    }
}
