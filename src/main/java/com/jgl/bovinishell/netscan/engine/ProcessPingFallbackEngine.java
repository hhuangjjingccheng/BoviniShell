package com.jgl.bovinishell.netscan.engine;

import com.jgl.bovinishell.netscan.model.PingResult;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.WindowsWindowUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 跨平台系统 {@code ping} 命令兜底引擎（当底层 JNA 原生 ICMP 受限于容器/内核权限时启用）。
 * <p>
 * 内置最大并发子进程信号量（上限 24），避免高线程配置下触发操作系统进程派生风暴。
 */
public final class ProcessPingFallbackEngine implements PingEngine {
    private static final Logger log = LoggerFactory.getLogger(ProcessPingFallbackEngine.class);

    public static final String ENGINE_NAME = "system-ping-fallback";
    private static final int MAX_CONCURRENT_PROCESSES = 24;
    private static final Pattern RTT_PATTERN = Pattern.compile(
            "(?:time|时间)\\s*[=<]\\s*([0-9]+(?:\\.[0-9]+)?)\\s*ms",
            Pattern.CASE_INSENSITIVE
    );

    private final Semaphore processLimiter = new Semaphore(MAX_CONCURRENT_PROCESSES);

    @Override
    public String getName() {
        return ENGINE_NAME;
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public PingWorkerHandle openWorkerHandle() {
        return new FallbackHandle();
    }

    /**
     * 解析系统 {@code ping} 输出文本中的往返延迟（毫秒）。
     */
    static int parseRttMs(String output, long fallbackElapsedMs) {
        if (output != null && !output.isEmpty()) {
            Matcher matcher = RTT_PATTERN.matcher(output);
            if (matcher.find()) {
                try {
                    double val = Double.parseDouble(matcher.group(1));
                    return (int) Math.max(0L, Math.round(val));
                } catch (NumberFormatException e) {
                    log.trace("解析系统 ping RTT 数值失败: {}", e.getMessage());
                }
            }
        }
        return (int) Math.max(0L, fallbackElapsedMs);
    }

    private static List<String> buildCommand(String ipv4, int timeoutMs) {
        int safeTimeout = Math.clamp(timeoutMs, 20, 9999);
        if (WindowsWindowUtils.isWindows()) {
            return List.of("ping", "-n", "1", "-w", String.valueOf(safeTimeout), ipv4);
        }
        if (MacWindowUtils.isMac()) {
            // macOS ping -W 单位为毫秒
            return List.of("ping", "-c", "1", "-W", String.valueOf(safeTimeout), ipv4);
        }
        // Linux iputils ping -W 单位为秒（向上取整最小 1 秒）
        int timeoutSec = Math.max(1, (safeTimeout + 999) / 1000);
        return List.of("ping", "-c", "1", "-W", String.valueOf(timeoutSec), ipv4);
    }

    private final class FallbackHandle implements PingWorkerHandle {

        @Override
        public PingResult ping(String ipv4, int timeoutMs) {
            boolean acquired = false;
            Process process = null;
            try {
                processLimiter.acquire();
                acquired = true;
                long startNs = System.nanoTime();
                ProcessBuilder pb = new ProcessBuilder(buildCommand(ipv4, timeoutMs));
                pb.redirectErrorStream(true);
                process = pb.start();

                long waitMs = Math.clamp(timeoutMs, 20, 9999) + 350L;
                boolean finished = process.waitFor(waitMs, TimeUnit.MILLISECONDS);
                if (!finished) {
                    process.destroyForcibly();
                    return PingResult.offline(ENGINE_NAME);
                }
                int exitCode = process.exitValue();
                if (exitCode != 0) {
                    return PingResult.offline(ENGINE_NAME);
                }
                StringBuilder out = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        out.append(line).append('\n');
                    }
                }
                long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
                return PingResult.online(parseRttMs(out.toString(), elapsedMs), ENGINE_NAME);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                if (process != null) {
                    process.destroyForcibly();
                }
                return PingResult.offline(ENGINE_NAME);
            } catch (Exception e) {
                log.debug("兜底系统 ping 执行失败 ({}): {}", ipv4, e.getMessage());
                if (process != null) {
                    process.destroyForcibly();
                }
                return PingResult.offline(ENGINE_NAME);
            } finally {
                if (acquired) {
                    processLimiter.release();
                }
            }
        }

        @Override
        public void close() {
            // 无持久化底层句柄需释放
        }
    }
}
