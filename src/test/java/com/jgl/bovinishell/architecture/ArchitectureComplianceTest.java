package com.jgl.bovinishell.architecture;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ClearStatusBarEvent;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.utils.PasswordCrypto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.JPanel;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 架构规范自动化质量门禁测试 (ArchitectureComplianceTest)。
 * <p>
 * 将 {@code AGENTS.md} 十大常驻架构红线固化为每次构建必跑的自动化静态与动态守卫。
 */
class ArchitectureComplianceTest {

    private static final Path MAIN_JAVA_ROOT = Path.of("src/main/java/com/jgl/bovinishell");
    private static final Path RESOURCES_ROOT = Path.of("src/main/resources");
    private static final Pattern STRIP_COMMENTS_AND_STRINGS = Pattern.compile(
            "\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|/\\*[\\s\\S]*?\\*/|//[^\\n]*"
    );
    private static final Pattern INLINE_FQN_PATTERN = Pattern.compile(
            "(?<![.\\w$])((?:java|javax|com\\.jgl|com\\.formdev|com\\.jediterm|org\\.apache|org\\.slf4j|com\\.google|com\\.fasterxml)(?:\\.[a-z][A-Za-z0-9_]*)+)\\.([A-Z][A-Za-z0-9_]*)\\b"
    );
    private static final Pattern IPV4_PATTERN = Pattern.compile(
            "\\b(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(?:\\.(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}\\b"
    );
    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("\\{\\d+}");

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
    @DisplayName("3. 主源码严禁出现 printStackTrace、System.out/err 控制台裸打与未实现的 TODO 桩")
    void mainSourcesMustNotContainConsoleDumpsOrTodoStubs() throws IOException {
        List<String> violations = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(MAIN_JAVA_ROOT)) {
            stream.filter(p -> p.toString().endsWith(".java")).forEach(path -> {
                try {
                    List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
                    for (int i = 0; i < lines.size(); i++) {
                        String trimmed = lines.get(i).trim();
                        if (trimmed.startsWith("*") || trimmed.startsWith("/*")) {
                            continue;
                        }
                        if (trimmed.contains(".printStackTrace()")) {
                            violations.add(path + ":" + (i + 1) + " -> forbidden zero-arg printStackTrace()");
                        }
                        if (trimmed.contains("System.out.print") || trimmed.contains("System.err.print")) {
                            violations.add(path + ":" + (i + 1) + " -> forbidden System.out/err console output");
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
    @DisplayName("4. UI 包组件订阅 EventBusManager 必须使用 subscribeWeak 且关闭后可被 GC 回收")
    void uiComponentsMustUseWeakEventBusSubscriptionsAndBeGarbageCollectible() throws Exception {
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

        AppContext.init();
        AtomicInteger invokeCounter = new AtomicInteger();
        WeakReference<JPanel> panelRef = registerEphemeralPanelWithCapturingLambda(invokeCounter);
        WeakReference<Object> controllerRef = registerEphemeralControllerWithBiConsumer(invokeCounter);

        for (int attempt = 0; attempt < 8 && (panelRef.get() != null || controllerRef.get() != null); attempt++) {
            System.gc();
            Thread.sleep(25);
        }
        EventBusManager.post(new ClearStatusBarEvent());
        assertNull(panelRef.get(), "Closed JPanel subscribed via subscribeWeak(this, e -> ...) must not be pinned in memory");
        assertNull(controllerRef.get(), "Disposed controller subscribed via subscribeWeak(this, BiConsumer) must not be pinned in memory");
    }

    private static WeakReference<JPanel> registerEphemeralPanelWithCapturingLambda(AtomicInteger counter) {
        JPanel panel = new JPanel();
        panel.setName("ephemeral-test-panel");
        EventBusManager.subscribeWeak(panel, ClearStatusBarEvent.class,
                event -> {
                    if (panel.getName() != null) {
                        counter.incrementAndGet();
                    }
                },
                EventBusManager.ThreadMode.BACKGROUND);
        return new WeakReference<>(panel);
    }

    private static WeakReference<Object> registerEphemeralControllerWithBiConsumer(AtomicInteger counter) {
        Object controller = new Object();
        EventBusManager.subscribeWeak(controller, ClearStatusBarEvent.class,
                (self, event) -> {
                    if (self != null) {
                        counter.incrementAndGet();
                    }
                },
                EventBusManager.ThreadMode.BACKGROUND);
        return new WeakReference<>(controller);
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

            PasswordCrypto.configureSharedPassphrase(null);
            assertFalse(PasswordCrypto.hasSharedPassphrase());
            assertEquals("local-pat-token", PasswordCrypto.decrypt(machineLocalCipher));
        } finally {
            PasswordCrypto.configureSharedPassphrase(null);
        }
    }

    @Test
    @DisplayName("6. src/main/resources/json 默认模板严禁污染真实服务器 IP、加密密文或运行期通知历史")
    void jsonTemplatesMustBeSanitizedWithoutPublicIpsOrRuntimePollution() throws IOException {
        Path jsonDir = RESOURCES_ROOT.resolve("json");
        for (String emptyArrayFile : List.of("notifications.json", "sessions.json", "key_management.json")) {
            String raw = Files.readString(jsonDir.resolve(emptyArrayFile), StandardCharsets.UTF_8).trim();
            assertEquals("[]", raw, emptyArrayFile + " template in src/main/resources/json must remain an empty array []");
        }
        String historyRaw = Files.readString(jsonDir.resolve("history.json"), StandardCharsets.UTF_8);
        assertFalse(historyRaw.contains("/usr/show") || historyRaw.contains("@"),
                "history.json template must only contain generic starter commands without private server paths");
        String projectsRaw = Files.readString(jsonDir.resolve("project_management.json"), StandardCharsets.UTF_8);
        assertTrue(projectsRaw.contains("\"default\"") && !projectsRaw.contains("ubuntu"),
                "project_management.json template must only contain default starter folder");

        try (Stream<Path> stream = Files.list(jsonDir)) {
            stream.filter(p -> p.toString().endsWith(".json")).forEach(path -> {
                try {
                    String content = Files.readString(path, StandardCharsets.UTF_8);
                    Matcher ipMatcher = IPV4_PATTERN.matcher(content);
                    if (ipMatcher.find()) {
                        String ip = ipMatcher.group();
                        assertEquals("127.0.0.1", ip, "Polluted IP address found in template " + path.getFileName() + ": " + ip);
                    }
                    assertFalse(content.contains("ENC(") || content.contains("ENC_SM4("),
                            "Encrypted credential ciphertext must not be committed to template " + path.getFileName());
                } catch (IOException e) {
                    fail("Failed to inspect JSON template " + path + ": " + e.getMessage());
                }
            });
        }
    }

    @Test
    @DisplayName("7. 主源码正文严禁书写非同名冲突的全限定类名 (No FQN)")
    void mainSourcesMustNotContainNonWhitelistedInlineFqns() throws IOException {
        List<String> violations = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(MAIN_JAVA_ROOT)) {
            stream.filter(p -> p.toString().endsWith(".java")).forEach(path -> {
                try {
                    String raw = Files.readString(path, StandardCharsets.UTF_8);
                    String clean = stripCommentsAndStrings(raw);
                    String[] lines = clean.split("\\R", -1);
                    for (int i = 0; i < lines.length; i++) {
                        String st = lines[i].trim();
                        if (st.startsWith("package ") || st.startsWith("import ")) {
                            continue;
                        }
                        Matcher m = INLINE_FQN_PATTERN.matcher(lines[i]);
                        while (m.find()) {
                            String full = m.group(1) + "." + m.group(2);
                            // 唯一允许的同名冲突特例：同时使用 java.awt.Color 与 com.jediterm.core.Color
                            if ("com.jediterm.core.Color".equals(full) || "java.awt.Color".equals(full)) {
                                continue;
                            }
                            violations.add(path + ":" + (i + 1) + " -> forbidden inline FQN: " + full);
                        }
                    }
                } catch (IOException e) {
                    violations.add("Failed to read " + path + ": " + e.getMessage());
                }
            });
        }
        assertTrue(violations.isEmpty(), "Inline FQN violations:\n" + String.join("\n", violations));
    }

    @Test
    @DisplayName("8. 异步与业务路径严禁使用 synchronized 钉死虚拟线程（AWT getTreeLock 除外）")
    void businessAndAsyncPathsMustNotUseSynchronizedKeyword() throws IOException {
        Pattern syncKeyword = Pattern.compile("\\bsynchronized\\b");
        List<String> violations = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(MAIN_JAVA_ROOT)) {
            stream.filter(p -> p.toString().endsWith(".java")).forEach(path -> {
                if (path.endsWith("WrapLayout.java")) {
                    return; // Swing LayoutManager 规范要求锁定 Container.getTreeLock()
                }
                try {
                    String clean = stripCommentsAndStrings(Files.readString(path, StandardCharsets.UTF_8));
                    String[] lines = clean.split("\\R", -1);
                    for (int i = 0; i < lines.length; i++) {
                        if (syncKeyword.matcher(lines[i]).find()) {
                            violations.add(path + ":" + (i + 1) + " -> use ReentrantLock instead of synchronized");
                        }
                    }
                } catch (IOException e) {
                    violations.add("Failed to read " + path + ": " + e.getMessage());
                }
            });
        }
        assertTrue(violations.isEmpty(), "Forbidden synchronized blocks/methods:\n" + String.join("\n", violations));
    }

    @Test
    @DisplayName("9. 中英文资源包与 I18nKeys 必须保持 1:1 键对齐且无 MessageFormat 单引号转义缺陷")
    void i18nBundlesAndI18nKeysMustMaintainStrictParityAndValidQuotes() throws Exception {
        Map<String, String> enProps = parsePropertiesFile(RESOURCES_ROOT.resolve("messages.properties"));
        Map<String, String> zhProps = parsePropertiesFile(RESOURCES_ROOT.resolve("messages_zh_CN.properties"));

        Set<String> onlyEn = new LinkedHashSet<>(enProps.keySet());
        onlyEn.removeAll(zhProps.keySet());
        Set<String> onlyZh = new LinkedHashSet<>(zhProps.keySet());
        onlyZh.removeAll(enProps.keySet());
        assertTrue(onlyEn.isEmpty(), "Keys missing in messages_zh_CN.properties: " + onlyEn);
        assertTrue(onlyZh.isEmpty(), "Keys missing in messages.properties: " + onlyZh);

        Set<String> i18nConstValues = new LinkedHashSet<>();
        for (Field field : I18nKeys.class.getDeclaredFields()) {
            if (field.getType() == String.class) {
                i18nConstValues.add((String) field.get(null));
            }
        }
        assertEquals(enProps.keySet(), i18nConstValues,
                "I18nKeys.java must stay 1:1 synchronized with messages.properties (run sh sh/generate_i18n_keys.sh)");

        List<String> formatErrors = new ArrayList<>();
        for (Map.Entry<String, String> entry : enProps.entrySet()) {
            String key = entry.getKey();
            String enVal = entry.getValue();
            String zhVal = zhProps.get(key);
            List<String> enPh = extractPlaceholders(enVal);
            List<String> zhPh = extractPlaceholders(zhVal);
            if (!enPh.equals(zhPh)) {
                formatErrors.add(key + " placeholder mismatch: EN=" + enPh + " vs ZH=" + zhPh);
            }
            if (!enPh.isEmpty() && enVal.replace("''", "").contains("'")) {
                formatErrors.add("EN " + key + " has unescaped single quote with MessageFormat placeholder: " + enVal);
            }
            if (!zhPh.isEmpty() && zhVal.replace("''", "").contains("'")) {
                formatErrors.add("ZH " + key + " has unescaped single quote with MessageFormat placeholder: " + zhVal);
            }
        }
        assertTrue(formatErrors.isEmpty(), "i18n MessageFormat errors:\n" + String.join("\n", formatErrors));
    }

    private static String stripCommentsAndStrings(String src) {
        Matcher m = STRIP_COMMENTS_AND_STRINGS.matcher(src);
        StringBuilder sb = new StringBuilder(src.length());
        int last = 0;
        while (m.find()) {
            sb.append(src, last, m.start());
            String tok = m.group();
            sb.append(tok.startsWith("\"") || tok.startsWith("'") ? "\"\"" : " ");
            for (int i = 0; i < tok.length(); i++) {
                if (tok.charAt(i) == '\n') {
                    sb.append('\n');
                }
            }
            last = m.end();
        }
        sb.append(src, last, src.length());
        return sb.toString();
    }

    private static Map<String, String> parsePropertiesFile(Path path) throws IOException {
        Map<String, String> map = new LinkedHashMap<>();
        for (String raw : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            String trimmed = raw.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || !trimmed.contains("=")) {
                continue;
            }
            int eq = raw.indexOf('=');
            map.put(raw.substring(0, eq).trim(), raw.substring(eq + 1).trim());
        }
        return map;
    }

    private static List<String> extractPlaceholders(String text) {
        List<String> list = new ArrayList<>();
        Matcher m = PLACEHOLDER_PATTERN.matcher(text);
        while (m.find()) {
            list.add(m.group());
        }
        list.sort(String::compareTo);
        return list;
    }
}
