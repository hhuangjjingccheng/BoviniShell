package com.jgl.bovinishell.netscan;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.netscan.engine.PingEngine;
import com.jgl.bovinishell.netscan.engine.PingWorkerHandle;
import com.jgl.bovinishell.netscan.model.HostScanEvent;
import com.jgl.bovinishell.netscan.model.HostScanSnapshot;
import com.jgl.bovinishell.netscan.model.HostScanState;
import com.jgl.bovinishell.netscan.model.LanScanConfig;
import com.jgl.bovinishell.netscan.model.LanScanSummary;
import com.jgl.bovinishell.netscan.model.PingResult;
import com.jgl.bovinishell.repository.SessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 局域网快速扫描并发编排器 (LanScanCoordinator)。
 * <p>
 * 架构特性：
 * <ul>
 *   <li>无状态单例门面：每次扫描产出独立的 {@link ActiveScanHandle}，互不串线；</li>
 *   <li>1 Worker 平台线程 = 1 独占可复用 {@link PingWorkerHandle}，规避虚拟线程调用 JNA 阻塞原生函数导致的载体钉死；</li>
 *   <li>无锁原子抢占索引（{@link AtomicInteger#getAndIncrement()}）+ 单调代际 ID 防高频启停串扰；</li>
 *   <li>在线主机自动进行零依赖本机 ARP 缓存 MAC 补齐及可选常见运维端口并发快扫；</li>
 *   <li>同时提供异步流式模式（供 UI 80ms 节流消费）与同步阻塞模式（供 MCP 工具与单测直接调用）。</li>
 * </ul>
 */
@Singleton
public class LanScanCoordinator {
    private static final Logger log = LoggerFactory.getLogger(LanScanCoordinator.class);
    private static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final PingEngine pingEngine;
    private final ArpTableResolver arpTableResolver;
    private final PortProbeService portProbeService;
    private final AtomicLong generationCounter = new AtomicLong(1L);

    @Inject
    public LanScanCoordinator(
            PingEngine pingEngine,
            ArpTableResolver arpTableResolver,
            PortProbeService portProbeService
    ) {
        this.pingEngine = pingEngine;
        this.arpTableResolver = arpTableResolver;
        this.portProbeService = portProbeService;
    }

    /**
     * 获取当前生效的底层 Ping 引擎名称。
     */
    public String getActiveEngineName() {
        return pingEngine.getName();
    }

    /**
     * 执行单次 ICMP Ping（用于右键单机持续 Ping 监控或连通性探测）。
     */
    public PingResult pingOnce(String ipv4, int timeoutMs) {
        try (PingWorkerHandle handle = pingEngine.openWorkerHandle()) {
            return handle.ping(ipv4, Math.clamp(timeoutMs, LanScanConfig.MIN_TIMEOUT_MS, LanScanConfig.MAX_TIMEOUT_MS));
        } catch (Exception e) {
            log.debug("单次 Ping 探测异常 ({}): {}", ipv4, e.getMessage());
            return PingResult.offline(pingEngine.getName());
        }
    }

    /**
     * 针对单个主机执行常见运维 TCP 端口探测。
     */
    public List<Integer> probeHostPorts(String ipv4, List<Integer> ports, int timeoutMs) {
        return portProbeService.probePorts(ipv4, ports, timeoutMs);
    }

    /**
     * 读取当前系统 ARP 缓存表。
     */
    public Map<String, String> readArpTable() {
        return arpTableResolver.readSystemArpTable();
    }

    /**
     * 启动一次异步流式局域网扫描，将增量事件写入 {@code eventQueue} 供 UI 定时排空。
     *
     * @param config     已校验通过的扫描配置
     * @param eventQueue 非阻塞事件队列
     * @param onFinished 全部 Worker 退出且后处理完成时的回调（携带本次 generationId 与是否被取消）
     * @return 本次扫描的独立控制句柄
     */
    public ActiveScanHandle startAsyncScan(
            LanScanConfig config,
            ConcurrentLinkedQueue<HostScanEvent> eventQueue,
            ScanCompletionCallback onFinished
    ) {
        long generationId = generationCounter.getAndIncrement();
        int total = config.hostCount();
        int workerCount = Math.clamp(config.threads(), 1, Math.min(LanScanConfig.MAX_THREADS, Math.max(1, total)));

        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicInteger nextIndex = new AtomicInteger(0);
        CountDownLatch finishedLatch = new CountDownLatch(1);
        ConcurrentLinkedQueue<OnlineRecord> onlineRecords = new ConcurrentLinkedQueue<>();

        ExecutorService pool = Executors.newFixedThreadPool(workerCount, new ScanWorkerThreadFactory(generationId));
        CountDownLatch workersLatch = new CountDownLatch(workerCount);

        for (int w = 0; w < workerCount; w++) {
            pool.execute(() -> {
                try (PingWorkerHandle handle = pingEngine.openWorkerHandle()) {
                    while (!cancelled.get()) {
                        int idx = nextIndex.getAndIncrement();
                        if (idx >= total) {
                            break;
                        }
                        int hostNum = config.hostNumberAt(idx);
                        String ip = config.ipAt(idx);
                        eventQueue.offer(HostScanEvent.stateOnly(
                                generationId, idx, hostNum, ip, HostScanState.SCANNING, -1));
                        PingResult result = handle.ping(ip, config.timeoutMs());
                        if (result.online()) {
                            eventQueue.offer(HostScanEvent.stateOnly(
                                    generationId, idx, hostNum, ip, HostScanState.ONLINE, result.rttMs()));
                            onlineRecords.offer(new OnlineRecord(idx, hostNum, ip, result.rttMs()));
                        } else {
                            eventQueue.offer(HostScanEvent.stateOnly(
                                    generationId, idx, hostNum, ip, HostScanState.OFFLINE, -1));
                        }
                    }
                } catch (Throwable t) {
                    log.debug("QuickPing 扫描工作线程异常退出 (gen={}): {}", generationId, t.getMessage());
                } finally {
                    workersLatch.countDown();
                }
            });
        }

        AppExecutors.executeVirtual(() -> {
            try {
                workersLatch.await();
                pool.shutdown();

                if (!cancelled.get() && !onlineRecords.isEmpty() && (config.resolveArp() || config.probeCommonPorts())) {
                    enrichOnlineHosts(generationId, config, onlineRecords, cancelled, eventQueue);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                pool.shutdownNow();
                try {
                    if (onFinished != null) {
                        onFinished.onComplete(generationId, cancelled.get());
                    }
                } catch (Throwable t) {
                    log.warn("QuickPing 扫描完成回调执行异常 (gen={}): {}", generationId, t.getMessage(), t);
                } finally {
                    finishedLatch.countDown();
                }
            }
        });

        return new ActiveScanHandle(generationId, cancelled, finishedLatch);
    }

    /**
     * 同步阻塞执行一次局域网扫描并汇总为完整结构化报告（供 MCP 工具与单测使用）。
     */
    public LanScanReport scanBlocking(LanScanConfig config, SessionRepository sessionRepository) {
        long startNs = System.nanoTime();
        ConcurrentLinkedQueue<HostScanEvent> queue = new ConcurrentLinkedQueue<>();
        ActiveScanHandle handle = startAsyncScan(config, queue, null);
        try {
            handle.awaitCompletion(60, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            handle.cancel();
        }

        int total = config.hostCount();
        HostScanState[] states = new HostScanState[total];
        int[] rtts = new int[total];
        String[] macs = new String[total];
        @SuppressWarnings("unchecked")
        List<Integer>[] ports = new List[total];
        for (int i = 0; i < total; i++) {
            states[i] = HostScanState.PENDING;
            rtts[i] = -1;
            macs[i] = "";
            ports[i] = List.of();
        }

        HostScanEvent ev;
        while ((ev = queue.poll()) != null) {
            if (ev.generationId() != handle.generationId()) {
                continue;
            }
            int idx = ev.index();
            if (idx < 0 || idx >= total) {
                continue;
            }
            states[idx] = ev.state();
            if (ev.rttMs() >= 0) {
                rtts[idx] = ev.rttMs();
            }
            if (ev.macAddress() != null && !ev.macAddress().isBlank()) {
                macs[idx] = ev.macAddress();
            }
            if (!ev.openPorts().isEmpty()) {
                ports[idx] = ev.openPorts();
            }
        }

        Map<String, SessionConfig> hostToSession = buildManagedHostIndex(sessionRepository);
        List<HostScanSnapshot> snapshots = new ArrayList<>(total);
        int onlineCount = 0;
        int offlineCount = 0;
        int scanningCount = 0;
        int pendingCount = 0;
        long rttSum = 0;

        for (int i = 0; i < total; i++) {
            String ip = config.ipAt(i);
            HostScanState st = states[i];
            if (st == HostScanState.ONLINE) {
                onlineCount++;
                if (rtts[i] >= 0) {
                    rttSum += rtts[i];
                }
            } else if (st == HostScanState.OFFLINE) {
                offlineCount++;
            } else if (st == HostScanState.SCANNING) {
                scanningCount++;
            } else {
                pendingCount++;
            }
            SessionConfig matched = hostToSession.get(ip);
            snapshots.add(new HostScanSnapshot(
                    ip,
                    config.hostNumberAt(i),
                    st,
                    rtts[i],
                    macs[i],
                    ports[i],
                    matched != null && matched.getId() != null ? matched.getId() : "",
                    matched != null && matched.getName() != null ? matched.getName() : ""
            ));
        }

        long elapsedMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        double avgRtt = onlineCount > 0 ? (double) rttSum / onlineCount : 0.0;
        LanScanSummary summary = new LanScanSummary(total, onlineCount, offlineCount, scanningCount, pendingCount, avgRtt, elapsedMs);
        return new LanScanReport(config, getActiveEngineName(), summary, List.copyOf(snapshots), handle.isCancelled());
    }

    /**
     * 构建已保存会话的 {@code host -> SessionConfig} 快速索引。
     */
    public static Map<String, SessionConfig> buildManagedHostIndex(SessionRepository sessionRepository) {
        if (sessionRepository == null) {
            return Map.of();
        }
        List<SessionConfig> sessions = sessionRepository.findAll();
        if (sessions == null || sessions.isEmpty()) {
            return Map.of();
        }
        Map<String, SessionConfig> index = new LinkedHashMap<>();
        for (SessionConfig cfg : sessions) {
            if (cfg != null && !cfg.isLocal() && cfg.getHost() != null && !cfg.getHost().isBlank()) {
                index.putIfAbsent(cfg.getHost().trim(), cfg);
            }
        }
        return index;
    }

    /**
     * 将扫描结果导出为标准 CSV 文本。
     */
    public static String exportCsv(List<HostScanSnapshot> snapshots) {
        StringBuilder sb = new StringBuilder();
        sb.append("IP,State,RTT_ms,MAC,OpenPorts,ManagedSession\n");
        for (HostScanSnapshot s : snapshots) {
            sb.append(escapeCsv(s.ip())).append(',')
                    .append(s.state().name()).append(',')
                    .append(s.rttMs() >= 0 ? s.rttMs() : "").append(',')
                    .append(escapeCsv(s.macAddress())).append(',')
                    .append(escapeCsv(joinPorts(s.openPorts()))).append(',')
                    .append(escapeCsv(s.matchedSessionName()))
                    .append('\n');
        }
        return sb.toString();
    }

    /**
     * 将扫描结果导出为结构化 JSON 文本。
     */
    public static String exportJson(LanScanConfig config, String engineName, LanScanSummary summary, List<HostScanSnapshot> snapshots) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("exportedAt", Instant.now().toString());
        root.put("engine", engineName);
        root.put("config", config);
        root.put("summary", summary);
        root.put("hosts", snapshots);
        return PRETTY_GSON.toJson(root);
    }

    private void enrichOnlineHosts(
            long generationId,
            LanScanConfig config,
            ConcurrentLinkedQueue<OnlineRecord> onlineRecords,
            AtomicBoolean cancelled,
            ConcurrentLinkedQueue<HostScanEvent> eventQueue
    ) {
        Map<String, String> arpMap = config.resolveArp() ? arpTableResolver.readSystemArpTable() : Map.of();
        List<OnlineRecord> records = new ArrayList<>(onlineRecords);

        if (!config.probeCommonPorts()) {
            for (OnlineRecord rec : records) {
                if (cancelled.get()) {
                    return;
                }
                String mac = arpMap.getOrDefault(rec.ip(), "");
                if (!mac.isEmpty()) {
                    eventQueue.offer(HostScanEvent.enriched(
                            generationId, rec.index(), rec.hostNumber(), rec.ip(), rec.rttMs(), mac, List.of()));
                }
            }
            return;
        }

        int portTimeout = Math.clamp(Math.max(config.timeoutMs(), 250), 150, 800);
        List<CompletableFuture<Void>> futures = new ArrayList<>(records.size());
        for (OnlineRecord rec : records) {
            futures.add(CompletableFuture.runAsync(() -> {
                if (cancelled.get()) {
                    return;
                }
                String mac = arpMap.getOrDefault(rec.ip(), "");
                List<Integer> openPorts = portProbeService.probePorts(rec.ip(), config.portsToProbe(), portTimeout);
                if (!cancelled.get() && (!mac.isEmpty() || !openPorts.isEmpty())) {
                    eventQueue.offer(HostScanEvent.enriched(
                            generationId, rec.index(), rec.hostNumber(), rec.ip(), rec.rttMs(), mac, openPorts));
                }
            }, AppExecutors.virtualIo()));
        }
        for (CompletableFuture<Void> f : futures) {
            if (cancelled.get()) {
                return;
            }
            try {
                f.get(3, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.trace("在线主机附加信息探测任务超时或异常 (gen={}): {}", generationId, e.getMessage());
            }
        }
    }

    private static String joinPorts(List<Integer> ports) {
        if (ports == null || ports.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ports.size(); i++) {
            if (i > 0) {
                sb.append(';');
            }
            sb.append(ports.get(i));
        }
        return sb.toString();
    }

    private static String escapeCsv(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private record OnlineRecord(int index, int hostNumber, String ip, int rttMs) {
    }

    /**
     * 单次扫描完成回调接口。
     */
    @FunctionalInterface
    public interface ScanCompletionCallback {
        void onComplete(long generationId, boolean cancelled);
    }

    /**
     * 同步阻塞扫描完整报告载体。
     */
    public record LanScanReport(
            LanScanConfig config,
            String engineName,
            LanScanSummary summary,
            List<HostScanSnapshot> hosts,
            boolean cancelled
    ) {
    }

    /**
     * 单次进行中扫描的控制句柄。
     */
    public static final class ActiveScanHandle {
        private final long generationId;
        private final AtomicBoolean cancelled;
        private final CountDownLatch finishedLatch;

        ActiveScanHandle(long generationId, AtomicBoolean cancelled, CountDownLatch finishedLatch) {
            this.generationId = generationId;
            this.cancelled = cancelled;
            this.finishedLatch = finishedLatch;
        }

        public long generationId() {
            return generationId;
        }

        public void cancel() {
            cancelled.set(true);
        }

        public boolean isCancelled() {
            return cancelled.get();
        }

        public boolean isFinished() {
            return finishedLatch.getCount() == 0;
        }

        public boolean awaitCompletion(long timeout, TimeUnit unit) throws InterruptedException {
            return finishedLatch.await(timeout, unit);
        }
    }

    private static final class ScanWorkerThreadFactory implements ThreadFactory {
        private final long generationId;
        private final AtomicInteger seq = new AtomicInteger(1);

        ScanWorkerThreadFactory(long generationId) {
            this.generationId = generationId;
        }

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "bovini-quickping-" + generationId + "-" + seq.getAndIncrement());
            t.setDaemon(true);
            return t;
        }
    }
}
