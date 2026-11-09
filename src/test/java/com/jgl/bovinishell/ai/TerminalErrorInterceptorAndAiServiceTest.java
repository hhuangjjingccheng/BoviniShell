package com.jgl.bovinishell.ai;

import com.jgl.bovinishell.config.McpConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 终端异常错误流主动感知拦截器与 AI 双擎诊断服务单元测试
 */
@DisplayName("演进七：终端错误流主动感知与 AI 智能诊断拦截测试")
class TerminalErrorInterceptorAndAiServiceTest {

    @Test
    @DisplayName("测试清洗 ANSI 序列并精准匹配 Java OOM 异常")
    void testMatchJavaOomWithAnsiEscapes() {
        TerminalErrorInterceptor interceptor = new TerminalErrorInterceptor(1000L);
        List<TerminalErrorMatch> matches = new ArrayList<>();
        interceptor.setErrorListener(matches::add);

        // 模拟带 ANSI 彩色转义字符的终端输出流
        String ansiChunk = "\u001B[31;1mException in thread \"main\" java.lang.OutOfMemoryError: Java heap space\u001B[0m\n\tat com.app.Main.run(Main.java:42)\n";
        interceptor.feedText(ansiChunk);

        assertEquals(1, matches.size());
        TerminalErrorMatch match = matches.get(0);
        assertEquals("JAVA_OOM", match.getCategory());
        assertTrue(match.getTitle().contains("OutOfMemoryError"));
        assertTrue(match.getMatchedSnippet().contains("java.lang.OutOfMemoryError: Java heap space"));
        assertFalse(match.getSuggestedCommand().isEmpty());
        assertTrue(match.getRootCauseZh().contains("堆内存"));
    }

    @Test
    @DisplayName("测试网络端口冲突特征提取与动态命令生成")
    void testMatchPortInUseAndExtractPort() {
        TerminalErrorInterceptor interceptor = new TerminalErrorInterceptor(1000L);
        List<TerminalErrorMatch> matches = new ArrayList<>();
        interceptor.setErrorListener(matches::add);

        String logOutput = "ERROR: Failed to start web server. listen tcp :8080: bind: address already in use\n";
        interceptor.feedText(logOutput);

        assertEquals(1, matches.size());
        TerminalErrorMatch match = matches.get(0);
        assertEquals("PORT_IN_USE", match.getCategory());
        assertTrue(match.getSuggestedCommand().contains("8080"), "命令中应动态提取并包含冲突端口 8080");
    }

    @Test
    @DisplayName("测试多种经典 SRE 错误特征覆盖 (K8s、权限、磁盘空间、命令未找到)")
    void testMultipleSreSignatures() {
        TerminalErrorInterceptor interceptor = new TerminalErrorInterceptor(10L);
        List<TerminalErrorMatch> matches = new ArrayList<>();
        interceptor.setErrorListener(matches::add);

        // 1. 命令未找到
        interceptor.feedText("zsh: command not found: mycustomtool\n");
        assertEquals(1, matches.size());
        assertEquals("COMMAND_NOT_FOUND", matches.get(0).getCategory());
        assertTrue(matches.get(0).getSuggestedCommand().contains("mycustomtool"));

        // 2. 权限不足
        matches.clear();
        interceptor.feedText("/var/log/app.log: permission denied\n");
        assertEquals(1, matches.size());
        assertEquals("PERMISSION_DENIED", matches.get(0).getCategory());

        // 3. 磁盘满额
        matches.clear();
        interceptor.feedText("cat: write error: No space left on device\n");
        assertEquals(1, matches.size());
        assertEquals("DISK_FULL", matches.get(0).getCategory());
        assertTrue(matches.get(0).getSuggestedCommand().contains("df -hT"));

        // 4. K8s CrashLoopBackOff
        matches.clear();
        interceptor.feedText("pod/payment-service-789d6f-abcde CrashLoopBackOff (restarting)\n");
        assertEquals(1, matches.size());
        assertEquals("K8S_CRASH_LOOP", matches.get(0).getCategory());
        assertTrue(matches.get(0).getSuggestedCommand().contains("kubectl"));
    }

    @Test
    @DisplayName("测试错误流防抖节流 (Cooldown Throttle)")
    void testCooldownThrottling() {
        // 设置 5000ms 冷却时间
        TerminalErrorInterceptor interceptor = new TerminalErrorInterceptor(5000L);
        List<TerminalErrorMatch> matches = new ArrayList<>();
        interceptor.setErrorListener(matches::add);

        // 连续喂入 5 行相同的 OOM 错误
        for (int i = 0; i < 5; i++) {
            interceptor.feedText("java.lang.OutOfMemoryError: Metaspace\n");
        }

        assertEquals(1, matches.size(), "相同类别的错误在防抖冷却期内应当只触发一次");
    }

    @Test
    @DisplayName("测试离线专家知识库格式化输出与无 Key 优雅降级")
    void testOfflineDiagnosisAndNoKeyGracefulHandling() {
        AiDiagnosticService service = new AiDiagnosticService();

        TerminalErrorMatch match = new TerminalErrorMatch(
                "PORT_IN_USE",
                "端口冲突 (Address In Use)",
                "bind: address already in use: 9092",
                "目标网络端口已被其他正在运行的进程绑定监听",
                "Target port is already bound by another running process",
                "lsof -nP -iTCP:9092 -sTCP:LISTEN"
        );

        String offlineReport = service.formatOfflineDiagnosis(match);
        assertNotNull(offlineReport);
        assertTrue(offlineReport.contains("端口冲突"));
        assertTrue(offlineReport.contains("lsof -nP -iTCP:9092 -sTCP:LISTEN"));

        // 未配置 Key 时发起异步 LLM 诊断，应返回指引说明而非异常崩溃
        McpConfig mcpConfig = new McpConfig();
        mcpConfig.setAiApiKey("");
        CompletableFuture<String> future = service.diagnoseWithLlmAsync(match, mcpConfig);
        String result = future.join();
        assertNotNull(result);
        assertTrue(result.contains("未检测到已配置的 AI API Key") || result.contains("全局设置"));
    }
}
