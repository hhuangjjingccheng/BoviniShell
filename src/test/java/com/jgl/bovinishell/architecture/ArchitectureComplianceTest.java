package com.jgl.bovinishell.architecture;

import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.utils.PasswordCrypto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 架构规范自动化质量门禁测试 (ArchitectureComplianceTest)。
 * <p>
 * 将 {@code skills/SKILL-zh.md} 核心架构约束固化为每次构建必跑的自动化静态守卫：
 * <ol>
 *   <li>状态化 {@link SshService} 严禁被绑定为全局单例；</li>
 *   <li>已退役的 7 个历史兼容门面类与分裂 {@code util} 包严禁回潮；</li>
 *   <li>主业务源码严禁出现 {@code printStackTrace()}、{@code System.out.print} 或遗留 {@code TODO} 死桩；</li>
 *   <li>UI 视图层订阅 {@code EventBusManager} 必须采用 {@code subscribeWeak} 防内存泄漏；</li>
 *   <li>跨机凭据 PBKDF2 共享口令派生加解密与本机隔离密钥互不干扰。</li>
 * </ol>
 */
class ArchitectureComplianceTest {

    private static final Path MAIN_JAVA_ROOT = Path.of("src/main/java/com/jgl/bovinishell");

    @Test
    @DisplayName("1. 状态化 SshService 在 Guice 容器中必须为非单例原型作用域")
    void sshServiceMustBePrototypeScoped() {
        AppContext.init();
        SshService first = AppContext.getService(SshService.class);
        SshService second = AppContext.getService(SshService.class);
        assertNotNull(first);
        assertNotNull(second);
        assertNotSame(first, second, "Stateful SshService must NOT be bound as a singleton in Guice");
    }

    @Test
    @DisplayName("2. 已退役的历史静态门面类与分裂 util 包严禁回潮")
    void retiredLegacyClassesAndSplitUtilPackageMustNotExist() {
        List<Path> forbiddenPaths = List.of(
                MAIN_JAVA_ROOT.resolve("util"),
                MAIN_JAVA_ROOT.resolve("config/AppConfigManager.java"),
                MAIN_JAVA_ROOT.resolve("config/SessionManager.java"),
                MAIN_JAVA_ROOT.resolve("config/HistoryManager.java"),
                MAIN_JAVA_ROOT.resolve("config/ProjectManager.java"),
                MAIN_JAVA_ROOT.resolve("config/ScriptManager.java"),
                MAIN_JAVA_ROOT.resolve("ui/TerminalWallpaperRenderer.java"),
                MAIN_JAVA_ROOT.resolve("ui/dialog/KeyManagerDialog.java")
        );
        for (Path forbidden : forbiddenPaths) {
            assertFalse(Files.exists(forbidden), "Retired legacy artifact must not reappear: " + forbidden);
        }
    }

    @Test
    @DisplayName("3. 主源码严禁出现 printStackTrace、System.out 输出与未实现的 TODO 桩")
    void mainSourcesMustNotContainConsoleDumpsOrTodoStubs() throws IOException {
        List<String> violations = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(MAIN_JAVA_ROOT)) {
            stream.filter(p -> p.toString().endsWith(".java")).forEach(path -> {
                try {
                    List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
                    for (int i = 0; i < lines.size(); i++) {
                        String line = lines.get(i);
                        String trimmed = line.trim();
                        if (trimmed.startsWith("*") || trimmed.startsWith("/*")) {
                            continue;
                        }
                        if (trimmed.contains(".printStackTrace()")) {
                            violations.add(path + ":" + (i + 1) + " -> forbidden zero-arg printStackTrace()");
                        }
                        if (trimmed.contains("System.out.print")) {
                            violations.add(path + ":" + (i + 1) + " -> forbidden System.out.print*");
                        }
                        if (trimmed.contains("// TODO") || trimmed.contains("// FIXME")) {
                            violations.add(path + ":" + (i + 1) + " -> unresolved TODO/FIXME stub");
                        }
                    }
                } catch (IOException e) {
                    violations.add("Failed to read " + path + ": " + e.getMessage());
                }
            });
        }
        assertTrue(violations.isEmpty(), "Architecture hygiene violations:\n" + String.join("\n", violations));
    }

    @Test
    @DisplayName("4. UI 包组件订阅 EventBusManager 必须使用 subscribeWeak 防内存泄漏")
    void uiComponentsMustUseWeakEventBusSubscriptions() throws IOException {
        Path uiRoot = MAIN_JAVA_ROOT.resolve("ui");
        List<String> violations = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(uiRoot)) {
            stream.filter(p -> p.toString().endsWith(".java")).forEach(path -> {
                try {
                    List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
                    for (int i = 0; i < lines.size(); i++) {
                        String trimmed = lines.get(i).trim();
                        if (trimmed.startsWith("//") || trimmed.startsWith("*")) {
                            continue;
                        }
                        if (trimmed.contains("EventBusManager.subscribe(")) {
                            violations.add(path + ":" + (i + 1) + " -> UI component must use EventBusManager.subscribeWeak");
                        }
                    }
                } catch (IOException e) {
                    violations.add("Failed to read " + path + ": " + e.getMessage());
                }
            });
        }
        assertTrue(violations.isEmpty(), "Strong EventBus subscriptions in UI layer:\n" + String.join("\n", violations));
    }

    @Test
    @DisplayName("5. 验证跨机共享口令 PBKDF2 派生加密与本机 .master.key 隔离密钥协同工作")
    void sharedPassphraseCryptoRoundTripAndMachineLocalIsolation() {
        try {
            PasswordCrypto.configureSharedPassphrase("SreTeamVault#2026!");
            assertTrue(PasswordCrypto.hasSharedPassphrase());

            String crossDeviceCipher = PasswordCrypto.encrypt("prod-db-secret");
            String crossDeviceSm4 = PasswordCrypto.encryptSm4("gm-secret-123");
            String machineLocalCipher = PasswordCrypto.encryptMachineLocal("local-pat-token");

            assertEquals("prod-db-secret", PasswordCrypto.decrypt(crossDeviceCipher));
            assertEquals("gm-secret-123", PasswordCrypto.decrypt(crossDeviceSm4));
            assertEquals("local-pat-token", PasswordCrypto.decrypt(machineLocalCipher));

            // 清除共享口令后，本机专用密文依然可由 .master.key 正常解密（保证冷启动零循环依赖）
            PasswordCrypto.configureSharedPassphrase(null);
            assertFalse(PasswordCrypto.hasSharedPassphrase());
            assertEquals("local-pat-token", PasswordCrypto.decrypt(machineLocalCipher));
        } finally {
            PasswordCrypto.configureSharedPassphrase(null);
        }
    }
}
