package com.jgl.bovinishell.updater;

import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * GitHub Releases 自动更新服务（方案 B：检测、流式下载、SHA-256 校验、跨平台自替换脚本及 UI 集成）单元测试。
 */
public class AutoUpdateServiceTest {

    private HttpServer mockServer;

    @BeforeAll
    static void setupTestEnv() {
        System.setProperty("bovinishell.test.mode", "true");
    }

    @AfterEach
    void tearDown() {
        System.clearProperty("bovinishell.update.api.url");
        if (mockServer != null) {
            mockServer.stop(0);
            mockServer = null;
        }
    }

    @Test
    @DisplayName("验证 SemVer 语义化版本号规范化与比较逻辑")
    void testVersionComparator() {
        assertEquals("1.2.0", VersionComparator.normalize("v1.2.0"));
        assertEquals("1.2.0", VersionComparator.normalize("V1.2.0+20261104"));
        assertTrue(VersionComparator.isNewer("v1.1.0", "1.0.0"));
        assertTrue(VersionComparator.isNewer("1.10.0", "1.2.9"));
        assertTrue(VersionComparator.isNewer("1.1.0", "1.1.0-beta.1"));
        assertFalse(VersionComparator.isNewer("v1.0.0", "1.0.0"));
        assertFalse(VersionComparator.isNewer("0.9.9", "1.0.0"));
    }

    @Test
    @DisplayName("验证 GitHub Releases JSON 报文解析、Fat JAR 优先级选择与 SHA-256 提取")
    void testParseGitHubReleaseJson() {
        String sampleJson = """
                {
                  "tag_name": "v1.2.0",
                  "name": "BoviniShell v1.2.0 Release",
                  "body": "## What's Changed\\n- Added auto-update support\\nSHA256: e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                  "html_url": "https://github.com/hhuangjjingccheng/BoviniShell/releases/tag/v1.2.0",
                  "published_at": "2026-11-04T06:00:00Z",
                  "assets": [
                    {
                      "name": "BoviniShell-1.2.0.zip",
                      "size": 102400,
                      "browser_download_url": "https://example.com/BoviniShell-1.2.0.zip"
                    },
                    {
                      "name": "BoviniShell-1.2.0-fat.jar",
                      "size": 25165824,
                      "url": "https://api.github.com/repos/hhuangjjingccheng/BoviniShell/releases/assets/999",
                      "digest": "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                      "browser_download_url": "https://example.com/BoviniShell-1.2.0-fat.jar"
                    }
                  ]
                }
                """;

        ReleaseInfo info = AutoUpdateService.parseGitHubReleaseJson(sampleJson);
        assertNotNull(info);
        assertEquals("v1.2.0", info.getTagName());
        assertEquals("1.2.0", info.getVersion());
        assertEquals("BoviniShell-1.2.0-fat.jar", info.getAssetName(), "应优先选择 *-fat.jar 作为方案 B 自更新包");
        assertTrue(info.hasJarAsset());
        assertEquals(25165824L, info.getAssetSize());
        assertEquals("https://api.github.com/repos/hhuangjjingccheng/BoviniShell/releases/assets/999", info.getAssetApiUrl());
        assertEquals("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", info.getSha256());
    }

    @Test
    @DisplayName("验证端到端模拟 GitHub Releases 版本检测、流式下载进度回调与 SHA-256 完整性校验")
    void testEndToEndCheckAndDownloadWithSha256(@TempDir Path tempDir) throws Exception {
        byte[] fakeJarBytes = "FAKE-BOVINISHELL-FAT-JAR-BINARY-PAYLOAD-V1.2.0".repeat(256).getBytes(StandardCharsets.UTF_8);
        String expectedSha256 = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(fakeJarBytes)
        ).toLowerCase();

        mockServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = mockServer.getAddress().getPort();
        String baseUrl = "http://127.0.0.1:" + port;

        mockServer.createContext("/repos/hhuangjjingccheng/BoviniShell/releases/latest", exchange -> {
            String json = """
                    {
                      "tag_name": "v1.2.0",
                      "name": "BoviniShell 1.2.0",
                      "body": "### Release Notes\\n- Full auto-update support",
                      "html_url": "%s/release-page",
                      "assets": [
                        {
                          "name": "BoviniShell-1.2.0-fat.jar",
                          "size": %d,
                          "digest": "sha256:%s",
                          "browser_download_url": "%s/download/BoviniShell-1.2.0-fat.jar"
                        }
                      ]
                    }
                    """.formatted(baseUrl, fakeJarBytes.length, expectedSha256, baseUrl);
            byte[] resp = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });

        mockServer.createContext("/download/BoviniShell-1.2.0-fat.jar", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/java-archive");
            exchange.sendResponseHeaders(200, fakeJarBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(fakeJarBytes);
            }
        });
        mockServer.start();

        System.setProperty("bovinishell.update.api.url", baseUrl + "/repos/hhuangjjingccheng/BoviniShell/releases/latest");
        AutoUpdateService service = new AutoUpdateService();

        // 1. 检测新版本
        AutoUpdateService.UpdateCheckResult checkResult = service.checkForUpdates("1.0.0").get();
        assertTrue(checkResult.success());
        assertTrue(checkResult.updateAvailable());
        assertNotNull(checkResult.latestRelease());
        assertEquals("1.2.0", checkResult.latestRelease().getVersion());

        // 2. 流式下载并验证 SHA-256
        AtomicInteger maxPct = new AtomicInteger(0);
        File downloaded = service.downloadUpdate(checkResult.latestRelease(), tempDir, prog -> {
            maxPct.set(Math.max(maxPct.get(), prog.percent()));
        }).get();

        assertNotNull(downloaded);
        assertTrue(downloaded.exists());
        assertEquals(fakeJarBytes.length, downloaded.length());
        assertEquals(100, maxPct.get());
        assertEquals(expectedSha256, AutoUpdateService.computeSha256(downloaded.toPath()));

        // 3. 验证篡改 SHA-256 时自动拦截并删除临时文件
        ReleaseInfo tamperedRelease = new ReleaseInfo(
                "v1.2.0", "1.2.0", "Tampered", "", baseUrl, "",
                "BoviniShell-tampered-fat.jar",
                baseUrl + "/download/BoviniShell-1.2.0-fat.jar",
                fakeJarBytes.length,
                "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff"
        );
        ExecutionExceptionOrSecurityCheck:
        {
            Exception ex = assertThrows(Exception.class, () ->
                    service.downloadUpdate(tamperedRelease, tempDir, null).get()
            );
            assertTrue(ex.getMessage().contains("SHA-256"), "篡改的包应触发 SHA-256 校验异常");
            assertFalse(Files.exists(tempDir.resolve("BoviniShell-tampered-fat.jar")));
        }
    }

    @Test
    @DisplayName("验证跨平台自替换重启脚本生成 (macOS/Linux sh 与 Windows bat)")
    void testGenerateUpdateScriptContent(@TempDir Path tempDir) {
        Path newJar = tempDir.resolve("updates/BoviniShell-1.2.0-fat.jar");
        Path curJar = tempDir.resolve("app/BoviniShell.jar");
        Path aotDir = tempDir.resolve("cache");

        String shScript = AutoUpdateService.generateUpdateScriptContent(newJar, curJar, "/usr/bin/java", null, aotDir, false);
        assertTrue(shScript.contains("#!/bin/sh"));
        assertTrue(shScript.contains("mv -f"));
        assertTrue(shScript.contains("nohup \"/usr/bin/java\" -jar"));
        assertTrue(shScript.contains("bovinishell.aot"), "macOS/Linux 自替换脚本应在覆盖成功后清理旧 Leyden AOT 缓存");

        String batScript = AutoUpdateService.generateUpdateScriptContent(newJar, curJar, "C:\\Program Files\\Java\\bin\\javaw.exe", null, aotDir, true);
        assertTrue(batScript.contains("@echo off"));
        assertTrue(batScript.contains("move /Y"));
        assertTrue(batScript.contains("start \"\" \"C:\\Program Files\\Java\\bin\\javaw.exe\" -jar"));
        assertTrue(batScript.contains("bovinishell.aot"), "Windows 自替换脚本应在覆盖成功后清理旧 Leyden AOT 缓存");

        // 验证 jpackage 原生打包结构 (macOS .app/Contents/app/BoviniShell-fat.jar) 下的原生启动器探测与重启指令
        Path macBundleJar = tempDir.resolve("BoviniShell.app/Contents/app/BoviniShell-fat.jar");
        Path macNativeBin = tempDir.resolve("BoviniShell.app/Contents/MacOS/BoviniShell");
        assertDoesNotThrow(() -> {
            Files.createDirectories(macBundleJar.getParent());
            Files.createDirectories(macNativeBin.getParent());
            Files.writeString(macBundleJar, "jar");
            Files.writeString(macNativeBin, "bin");
        });
        Path resolvedLauncher = AutoUpdateService.resolveNativeAppLauncher(macBundleJar);
        assertEquals(macNativeBin.toAbsolutePath(), resolvedLauncher, "应自动识别 jpackage .app 内的原生启动器");
        String macBundleScript = AutoUpdateService.generateUpdateScriptContent(newJar, macBundleJar, "/usr/bin/java", false);
        String expectedShLauncher = macNativeBin.toAbsolutePath().toString().replace("\\", "\\\\");
        assertTrue(macBundleScript.contains(expectedShLauncher), "jpackage 环境下应直接拉起原生启动器");

        // 验证 Windows jpackage 自包含原生打包结构 (BoviniShell/app/BoviniShell-fat.jar) 下的原生启动器探测
        Path winBundleJar = tempDir.resolve("WinApp/BoviniShell/app/BoviniShell-fat.jar");
        Path winNativeBin = tempDir.resolve("WinApp/BoviniShell/BoviniShell.exe");
        assertDoesNotThrow(() -> {
            Files.createDirectories(winBundleJar.getParent());
            Files.writeString(winBundleJar, "jar");
            Files.writeString(winNativeBin, "exe");
        });
        assertEquals(winNativeBin.toAbsolutePath(), AutoUpdateService.resolveNativeAppLauncher(winBundleJar),
                "应自动识别 Windows jpackage 自包含安装包内的原生启动器");
    }

    @Test
    @DisplayName("验证 SettingsDialog 关于面板已集成自动更新控制组件")
    void testSettingsDialogAboutUpdateControls() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        SettingsDialog dialog = new SettingsDialog(null);
        try {
            assertNotNull(dialog.getCheckUpdateBtn(), "关于面板应包含「检查更新」按钮");
            assertNotNull(dialog.getDownloadUpdateBtn(), "关于面板应包含「立即下载更新」按钮");
            assertNotNull(dialog.getApplyUpdateBtn(), "关于面板应包含「立即重启并更新」按钮");
            assertNotNull(dialog.getAutoCheckUpdateCheckBox(), "关于面板应包含「启动时自动检查新版本更新」复选框");
            assertNotNull(dialog.getUpdateStatusLabel(), "关于面板应包含更新状态标签");
            assertTrue(dialog.getAutoCheckUpdateCheckBox().isSelected(), "默认应启用启动时自动检查更新");
        } finally {
            dialog.dispose();
        }
    }
}
