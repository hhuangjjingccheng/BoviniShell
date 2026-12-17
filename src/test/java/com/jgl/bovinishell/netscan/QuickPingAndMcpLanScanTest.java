package com.jgl.bovinishell.netscan;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.mcp.core.McpCapabilityRegistry;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.tools.LanPingScanTool;
import com.jgl.bovinishell.netscan.LanScanConfigValidator.ValidationError;
import com.jgl.bovinishell.netscan.LanScanConfigValidator.ValidationResult;
import com.jgl.bovinishell.netscan.LanScanCoordinator.ActiveScanHandle;
import com.jgl.bovinishell.netscan.LanScanCoordinator.LanScanReport;
import com.jgl.bovinishell.netscan.engine.PingEngine;
import com.jgl.bovinishell.netscan.engine.PingWorkerHandle;
import com.jgl.bovinishell.netscan.model.HostScanEvent;
import com.jgl.bovinishell.netscan.model.HostScanSnapshot;
import com.jgl.bovinishell.netscan.model.HostScanState;
import com.jgl.bovinishell.netscan.model.LanScanConfig;
import com.jgl.bovinishell.netscan.model.PingResult;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.ui.components.IpMatrixCanvas;
import com.jgl.bovinishell.ui.dialog.settings.McpSettingsPanel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * QuickPing 局域网扫描核心引擎、ARP/端口探测、矩阵 UI、MCP 工具与设置开关无头综合单测。
 */
class QuickPingAndMcpLanScanTest {

    @Test
    @DisplayName("1. 校验 5 项输入参数边界与 IPv4 前缀规范化规则")
    void testConfigValidationBoundaries() {
        ValidationResult ok = LanScanConfigValidator.validate(
                "192.168.1.", "1", "254", "200", "32", true, false, null);
        assertTrue(ok.valid());
        assertEquals("192.168.1", ok.config().prefix());
        assertEquals(254, ok.config().hostCount());

        assertEquals(ValidationError.INVALID_PREFIX,
                LanScanConfigValidator.validate("192.168.999", "1", "10", "200", "8", false, false, null).error());
        assertEquals(ValidationError.INVALID_PREFIX,
                LanScanConfigValidator.validate("192.168", "1", "10", "200", "8", false, false, null).error());
        assertEquals(ValidationError.INVALID_START_HOST,
                LanScanConfigValidator.validate("10.0.0", "0", "10", "200", "8", false, false, null).error());
        assertEquals(ValidationError.INVALID_END_HOST,
                LanScanConfigValidator.validate("10.0.0", "1", "256", "200", "8", false, false, null).error());
        assertEquals(ValidationError.START_GREATER_THAN_END,
                LanScanConfigValidator.validate("10.0.0", "20", "10", "200", "8", false, false, null).error());
        assertEquals(ValidationError.INVALID_TIMEOUT,
                LanScanConfigValidator.validate("10.0.0", "1", "10", "19", "8", false, false, null).error());
        assertEquals(ValidationError.INVALID_TIMEOUT,
                LanScanConfigValidator.validate("10.0.0", "1", "10", "10000", "8", false, false, null).error());
        assertEquals(ValidationError.INVALID_THREADS,
                LanScanConfigValidator.validate("10.0.0", "1", "10", "200", "0", false, false, null).error());
        assertEquals(ValidationError.INVALID_THREADS,
                LanScanConfigValidator.validate("10.0.0", "1", "10", "200", "129", false, false, null).error());
    }

    @Test
    @DisplayName("2. 验证跨平台 ARP 文本解析（Linux /proc/net/arp 与 macOS arp -an）与 MAC 规范化")
    void testArpParsersAndMacNormalization() {
        String linuxProc = """
                IP address       HW type     Flags       HW address            Mask     Device
                192.168.1.1      0x1         0x2         aa:bb:cc:dd:ee:01     *        eth0
                192.168.1.2      0x1         0x0         00:00:00:00:00:00     *        eth0
                192.168.1.255    0x1         0x2         ff:ff:ff:ff:ff:ff     *        eth0
                """;
        Map<String, String> procMap = ArpTableResolver.parseLinuxProcArpContent(linuxProc);
        assertEquals(1, procMap.size());
        assertEquals("AA:BB:CC:DD:EE:01", procMap.get("192.168.1.1"));

        String macArpAn = """
                ? (192.168.1.1) at 0:1a:2b:3c:4d:5e on en0 ifscope [ethernet]
                ? (192.168.1.20) at (incomplete) on en0 ifscope [ethernet]
                ? (192.168.1.255) at ff:ff:ff:ff:ff:ff on en0 ifscope [ethernet]
                """;
        Map<String, String> macMap = ArpTableResolver.parseArpAnOutput(macArpAn);
        assertEquals(1, macMap.size());
        assertEquals("00:1A:2B:3C:4D:5E", macMap.get("192.168.1.1"));
    }

    @Test
    @DisplayName("3. 验证本机网段启发式评分：默认出网物理私网高于虚拟 Docker 网卡")
    void testSubnetScoringPrioritizesPhysicalDefaultRoute() {
        int physicalDefault = SubnetDiscoveryService.scoreCandidate("192.168.31.88", "en0", "Wi-Fi", true, false);
        int dockerBridge = SubnetDiscoveryService.scoreCandidate("172.17.0.1", "docker0", "Docker Bridge", false, false);
        int utunVirtual = SubnetDiscoveryService.scoreCandidate("10.10.0.2", "utun3", "VPN Tunnel", false, true);
        assertTrue(physicalDefault > dockerBridge);
        assertTrue(physicalDefault > utunVirtual);
        assertTrue(SubnetDiscoveryService.isRfc1918Private("192.168.1.10"));
        assertTrue(SubnetDiscoveryService.isRfc1918Private("172.16.5.2"));
        assertFalse(SubnetDiscoveryService.isRfc1918Private("8.8.8.8"));
    }

    @Test
    @DisplayName("4. 验证并发扫描协调器、已纳管会话关联、ARP 补齐、取消响应与 CSV/JSON 导出")
    void testCoordinatorScanCorrelationCancelAndExport() throws Exception {
        PingEngine mockEngine = new MockPingEngine(Map.of(
                "192.168.50.1", 1,
                "192.168.50.5", 4,
                "192.168.50.10", 9
        ));
        ArpTableResolver mockArp = new ArpTableResolver() {
            @Override
            public Map<String, String> readSystemArpTable() {
                return Map.of("192.168.50.5", "AA:11:22:33:44:55");
            }
        };
        PortProbeService mockPorts = new PortProbeService() {
            @Override
            public List<Integer> probePorts(String ipv4, List<Integer> ports, int timeoutMs) {
                return "192.168.50.5".equals(ipv4) ? List.of(22, 443) : List.of();
            }
        };

        SessionConfig managedSession = new SessionConfig();
        managedSession.setId("sess-prod-5");
        managedSession.setName("Prod-Gateway");
        managedSession.setHost("192.168.50.5");
        SessionRepository mockSessions = stubSessionRepo(List.of(managedSession));

        LanScanCoordinator coordinator = new LanScanCoordinator(mockEngine, mockArp, mockPorts);
        LanScanConfig cfg = new LanScanConfig("192.168.50", 1, 10, 100, 4, true, true);
        LanScanReport report = coordinator.scanBlocking(cfg, mockSessions);

        assertFalse(report.cancelled());
        assertEquals("mock-ping-engine", report.engineName());
        assertEquals(10, report.summary().total());
        assertEquals(3, report.summary().online());
        assertEquals(7, report.summary().offline());

        HostScanSnapshot host5 = report.hosts().stream()
                .filter(h -> "192.168.50.5".equals(h.ip()))
                .findFirst().orElseThrow();
        assertEquals(HostScanState.ONLINE, host5.state());
        assertEquals(4, host5.rttMs());
        assertEquals("AA:11:22:33:44:55", host5.macAddress());
        assertEquals(List.of(22, 443), host5.openPorts());
        assertTrue(host5.isManagedSession());
        assertEquals("Prod-Gateway", host5.matchedSessionName());

        String csv = LanScanCoordinator.exportCsv(report.hosts());
        assertTrue(csv.contains("192.168.50.5,ONLINE,4,AA:11:22:33:44:55,22;443,Prod-Gateway"));

        String json = LanScanCoordinator.exportJson(cfg, report.engineName(), report.summary(), report.hosts());
        JsonObject parsed = JsonParser.parseString(json).getAsJsonObject();
        assertEquals(3, parsed.getAsJsonObject("summary").get("online").getAsInt());

        // 测试异步取消响应
        ConcurrentLinkedQueue<HostScanEvent> queue = new ConcurrentLinkedQueue<>();
        AtomicBoolean completedFlag = new AtomicBoolean(false);
        ActiveScanHandle handle = coordinator.startAsyncScan(cfg, queue, (genId, cancelled) -> completedFlag.set(true));
        handle.cancel();
        assertTrue(handle.awaitCompletion(5, TimeUnit.SECONDS));
        assertTrue(handle.isCancelled());
        assertTrue(completedFlag.get());
    }

    @Test
    @DisplayName("5. 验证 JDK 21 虚拟线程 TCP 端口快扫准确识别环回开放端口")
    void testPortProbeServiceDetectsLoopbackOpenPort() throws Exception {
        PortProbeService probeService = new PortProbeService();
        try (ServerSocket ss = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            int openPort = ss.getLocalPort();
            int closedPort = openPort == 65535 ? 65534 : openPort + 1;
            List<Integer> detected = probeService.probePorts("127.0.0.1", List.of(openPort, closedPort), 300);
            assertTrue(detected.contains(openPort), "应检测到已监听的本地环回端口");
        }
        assertEquals("22(SSH)", PortProbeService.formatPortBadge(22));
        assertEquals("3389(RDP)", PortProbeService.formatPortBadge(3389));
    }

    @Test
    @DisplayName("6. 验证 MCP LanPingScanTool 动态开关热生效与 McpSettingsPanel 双向绑定")
    void testMcpLanPingScanToolAndSettingsToggle() {
        AppConfig appConfig = new AppConfig();
        McpConfig mcpConfig = appConfig.getMcp();
        assertTrue(mcpConfig.isLanScanToolEnabled(), "QuickPing MCP 工具默认应开启");

        ConfigRepository stubConfigRepo = new ConfigRepository() {
            @Override
            public AppConfig loadConfig() {
                return appConfig;
            }

            @Override
            public void saveConfig(AppConfig config) {
            }
        };

        LanScanCoordinator coordinator = new LanScanCoordinator(
                new MockPingEngine(Map.of("10.0.8.1", 2)),
                new ArpTableResolver() {
                    @Override
                    public Map<String, String> readSystemArpTable() {
                        return Map.of("10.0.8.1", "00:11:22:33:44:55");
                    }
                },
                new PortProbeService()
        );

        LanPingScanTool tool = new LanPingScanTool(
                coordinator,
                new SubnetDiscoveryService(),
                stubSessionRepo(List.of()),
                stubConfigRepo,
                null
        );
        McpCapabilityRegistry registry = new McpCapabilityRegistry(Set.of(tool), Set.of(), Set.of());

        // 1. 默认开启时出现在 tools/list 且调用成功
        assertEquals(1, registry.listTools().size());
        assertEquals(LanPingScanTool.TOOL_NAME, registry.listTools().get(0).name());

        JsonObject args = new JsonObject();
        args.addProperty("prefix", "10.0.8");
        args.addProperty("startHost", 1);
        args.addProperty("endHost", 3);
        args.addProperty("threads", 2);
        args.addProperty("onlyOnline", true);
        McpToolCallResult okRes = tool.execute(args, new McpExecutionContext("test-agent", mcpConfig));
        assertFalse(okRes.isError());
        JsonObject payload = JsonParser.parseString(okRes.text()).getAsJsonObject();
        JsonArray hosts = payload.getAsJsonArray("hosts");
        assertEquals(1, hosts.size());
        assertEquals("10.0.8.1", hosts.get(0).getAsJsonObject().get("ip").getAsString());
        assertEquals("00:11:22:33:44:55", hosts.get(0).getAsJsonObject().get("mac").getAsString());

        // 2. 通过 McpSettingsPanel 勾选框关闭开关并写回配置
        McpSettingsPanel panel = new McpSettingsPanel(null);
        panel.loadFromConfig(appConfig);
        assertNotNull(panel.getMcpLanScanToolCheckBox());
        assertTrue(panel.getMcpLanScanToolCheckBox().isSelected());

        panel.getMcpLanScanToolCheckBox().setSelected(false);
        panel.applyToConfigReadOnly(appConfig);
        assertFalse(mcpConfig.isLanScanToolEnabled());

        // 3. 关闭后自动从 tools/list 隐藏，直接 execute 亦被拒绝
        assertTrue(registry.listTools().isEmpty(), "关闭开关后 tools/list 不应再暴露 QuickPing 工具");
        McpToolCallResult deniedRes = tool.execute(args, new McpExecutionContext("test-agent", mcpConfig));
        assertTrue(deniedRes.isError(), "关闭开关后直接调用 QuickPing MCP 工具必须被拒绝");

        // 4. 恢复默认重新勾选
        panel.resetDefaults();
        assertTrue(panel.getMcpLanScanToolCheckBox().isSelected());
    }

    @Test
    @DisplayName("7. 验证 IpMatrixCanvas 在线筛选、纳管计数与无头离屏绘制稳定性")
    void testIpMatrixCanvasFilteringAndOffscreenPaint() {
        SessionConfig managed = new SessionConfig();
        managed.setId("s-2");
        managed.setName("Dev-Box");
        managed.setHost("192.168.10.2");

        IpMatrixCanvas canvas = new IpMatrixCanvas();
        canvas.resetRange("192.168.10", 1, 5, Map.of("192.168.10.2", managed));
        canvas.updateSlot(0, HostScanState.OFFLINE, -1, "", List.of());
        canvas.updateSlot(1, HostScanState.ONLINE, 3, "AA:BB:CC:DD:EE:FF", List.of(22));
        canvas.updateSlot(2, HostScanState.ONLINE, 7, "", List.of());
        canvas.commitBatchRepaint();

        assertEquals(2, canvas.getOnlineCount());
        assertEquals(1, canvas.getOfflineCount());
        assertEquals(2, canvas.getPendingCount());
        assertEquals(1, canvas.getManagedOnlineCount());
        assertEquals(5.0, canvas.getAverageOnlineRttMs(), 0.01);

        canvas.setOnlyOnline(true);
        assertEquals(2, canvas.exportSnapshots(true).size());
        assertEquals(5, canvas.exportSnapshots(false).size());

        // 无头离屏绘制烟雾校验（确保无 NPE 或图形异常）
        canvas.setSize(860, 320);
        BufferedImage img = new BufferedImage(860, 320, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            canvas.paint(g2);
        } finally {
            g2.dispose();
        }
    }

    private static SessionRepository stubSessionRepo(List<SessionConfig> sessions) {
        return new SessionRepository() {
            @Override
            public List<SessionConfig> findAll() {
                return sessions;
            }

            @Override
            public void saveAll(List<SessionConfig> list) {
            }

            @Override
            public Optional<SessionConfig> findById(String id) {
                return sessions.stream().filter(s -> id != null && id.equals(s.getId())).findFirst();
            }

            @Override
            public Optional<SessionConfig> findByName(String name) {
                return sessions.stream().filter(s -> name != null && name.equals(s.getName())).findFirst();
            }

            @Override
            public void save(SessionConfig session) {
            }

            @Override
            public void deleteById(String id) {
            }
        };
    }

    private static final class MockPingEngine implements PingEngine {
        private final Map<String, Integer> onlineMap;

        MockPingEngine(Map<String, Integer> onlineMap) {
            this.onlineMap = onlineMap;
        }

        @Override
        public String getName() {
            return "mock-ping-engine";
        }

        @Override
        public boolean isAvailable() {
            return true;
        }

        @Override
        public PingWorkerHandle openWorkerHandle() {
            return new PingWorkerHandle() {
                @Override
                public PingResult ping(String ipv4, int timeoutMs) {
                    Integer rtt = onlineMap.get(ipv4);
                    return rtt != null ? PingResult.online(rtt, getName()) : PingResult.offline(getName());
                }

                @Override
                public void close() {
                }
            };
        }
    }
}
