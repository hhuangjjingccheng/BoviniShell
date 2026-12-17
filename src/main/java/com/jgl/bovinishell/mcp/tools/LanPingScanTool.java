package com.jgl.bovinishell.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.McpConfig;
import com.jgl.bovinishell.mcp.core.McpExecutionContext;
import com.jgl.bovinishell.mcp.core.McpToolHandler;
import com.jgl.bovinishell.mcp.core.McpToolKind;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.McpToolCallResult;
import com.jgl.bovinishell.mcp.protocol.McpToolSchema.SchemaBuilder;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import com.jgl.bovinishell.netscan.LanScanConfigValidator;
import com.jgl.bovinishell.netscan.LanScanCoordinator;
import com.jgl.bovinishell.netscan.LanScanCoordinator.LanScanReport;
import com.jgl.bovinishell.netscan.SubnetDiscoveryService;
import com.jgl.bovinishell.netscan.model.HostScanSnapshot;
import com.jgl.bovinishell.netscan.model.HostScanState;
import com.jgl.bovinishell.netscan.model.LanScanConfig;
import com.jgl.bovinishell.netscan.model.SubnetCandidate;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.SessionRepository;

import java.util.Optional;

/**
 * MCP 只读工具：QuickPing 局域网快速 ICMP 扫描与在线设备发现 ({@code bovini_lan_ping_scan})。
 * <p>
 * 仅允许只读探测（单次上限 /24 即最多 255 个主机），受设置页 {@code McpConfig.lanScanToolEnabled} 开关热控制。
 */
@Singleton
public class LanPingScanTool implements McpToolHandler {
    public static final String TOOL_NAME = "bovini_lan_ping_scan";

    private final LanScanCoordinator coordinator;
    private final SubnetDiscoveryService subnetDiscoveryService;
    private final SessionRepository sessionRepository;
    private final ConfigRepository configRepository;
    private final McpSecurityGateway securityGateway;

    @Inject
    public LanPingScanTool(
            LanScanCoordinator coordinator,
            SubnetDiscoveryService subnetDiscoveryService,
            SessionRepository sessionRepository,
            ConfigRepository configRepository,
            McpSecurityGateway securityGateway
    ) {
        this.coordinator = coordinator;
        this.subnetDiscoveryService = subnetDiscoveryService;
        this.sessionRepository = sessionRepository;
        this.configRepository = configRepository;
        this.securityGateway = securityGateway;
    }

    @Override
    public McpToolKind getToolKind() {
        return McpToolKind.READ;
    }

    @Override
    public boolean isEnabled() {
        if (configRepository == null) {
            return true;
        }
        AppConfig config = configRepository.loadConfig();
        if (config == null || config.getMcp() == null) {
            return true;
        }
        return config.getMcp().isLanScanToolEnabled();
    }

    @Override
    public McpToolSchema getSchema() {
        return new McpToolSchema(
                TOOL_NAME,
                "Read-only Ping Test LAN IPv4 ICMP scanner. Auto-detects the active local /24 subnet when prefix is omitted, "
                        + "discovers online hosts with RTT latency, optional ARP MAC resolution, common ops port probing (22/80/443/3389/5900), "
                        + "and correlates matches with saved BoviniShell sessions.",
                SchemaBuilder.object()
                        .addString("prefix", "Optional IPv4 /24 prefix like '192.168.1'. Auto-detected from local active interface if omitted.", false)
                        .addInteger("startHost", "Start host octet (1-255, default: 1)", false)
                        .addInteger("endHost", "End host octet (1-255, default: 254)", false)
                        .addInteger("timeoutMs", "Per-host ICMP timeout in milliseconds (20-9999, default: 200)", false)
                        .addInteger("threads", "Concurrent worker threads (1-128, default: 32)", false)
                        .addBoolean("resolveArp", "Resolve local ARP cache MAC addresses for online hosts (default: true)", false)
                        .addBoolean("probeCommonPorts", "Probe common ops TCP ports (22/80/443/3389/5900) on online hosts (default: false)", false)
                        .addBoolean("onlyOnline", "Return only online hosts in the hosts array to reduce payload size (default: true)", false)
                        .build()
        );
    }

    @Override
    public McpToolCallResult execute(JsonObject arguments, McpExecutionContext context) {
        long start = System.currentTimeMillis();
        McpConfig contextMcp = context != null ? context.getMcpConfig() : null;
        boolean enabledByRepo = isEnabled();
        boolean enabledByContext = contextMcp == null || contextMcp.isLanScanToolEnabled();
        if (!enabledByRepo || !enabledByContext) {
            long elapsed = System.currentTimeMillis() - start;
            if (securityGateway != null) {
                securityGateway.recordAudit(TOOL_NAME, "LAN", "Ping Test LAN scan tool disabled by settings", "DENIED", elapsed);
            }
            return McpToolCallResult.error("Ping Test LAN scan MCP tool is disabled in BoviniShell Settings (MCP).");
        }

        String prefix = getStringArg(arguments, "prefix");
        String detectedInterface = "";
        if (prefix == null || prefix.isBlank()) {
            Optional<SubnetCandidate> detected = subnetDiscoveryService.discoverBestSubnet();
            if (detected.isEmpty()) {
                long elapsed = System.currentTimeMillis() - start;
                if (securityGateway != null) {
                    securityGateway.recordAudit(TOOL_NAME, "LAN", "No active local IPv4 subnet detected", "ERROR", elapsed);
                }
                return McpToolCallResult.error("No active local IPv4 subnet was detected. Please provide 'prefix' explicitly (e.g. '192.168.1').");
            }
            prefix = detected.get().prefix();
            detectedInterface = detected.get().interfaceName();
        }

        int startHost = getIntArg(arguments, "startHost", LanScanConfig.DEFAULT_START_HOST);
        int endHost = getIntArg(arguments, "endHost", LanScanConfig.DEFAULT_END_HOST);
        int timeoutMs = getIntArg(arguments, "timeoutMs", LanScanConfig.DEFAULT_TIMEOUT_MS);
        int threads = getIntArg(arguments, "threads", LanScanConfig.DEFAULT_THREADS);
        boolean resolveArp = getBooleanArg(arguments, "resolveArp", true);
        boolean probeCommonPorts = getBooleanArg(arguments, "probeCommonPorts", false);
        boolean onlyOnline = getBooleanArg(arguments, "onlyOnline", true);

        LanScanConfigValidator.ValidationResult validation = LanScanConfigValidator.validate(
                prefix,
                String.valueOf(startHost),
                String.valueOf(endHost),
                String.valueOf(timeoutMs),
                String.valueOf(threads),
                resolveArp,
                probeCommonPorts,
                LanScanConfig.DEFAULT_OPS_PORTS
        );
        if (!validation.valid()) {
            long elapsed = System.currentTimeMillis() - start;
            String msg = validation.error().getDefaultMessage();
            if (securityGateway != null) {
                securityGateway.recordAudit(TOOL_NAME, prefix, "Invalid scan parameters: " + msg, "DENIED", elapsed);
            }
            return McpToolCallResult.error("Invalid scan parameters: " + msg);
        }

        LanScanConfig config = validation.config();
        LanScanReport report = coordinator.scanBlocking(config, sessionRepository);

        JsonObject resp = new JsonObject();
        resp.addProperty("engine", report.engineName());
        resp.addProperty("prefix", config.prefix());
        resp.addProperty("range", config.prefix() + "." + config.startHost() + "-" + config.endHost());
        if (!detectedInterface.isEmpty()) {
            resp.addProperty("detectedInterface", detectedInterface);
        }

        JsonObject summaryJson = new JsonObject();
        summaryJson.addProperty("total", report.summary().total());
        summaryJson.addProperty("online", report.summary().online());
        summaryJson.addProperty("offline", report.summary().offline());
        summaryJson.addProperty("avgRttMs", Math.round(report.summary().avgRttMs() * 10.0) / 10.0);
        summaryJson.addProperty("elapsedMs", report.summary().elapsedMs());
        resp.add("summary", summaryJson);

        JsonArray hostsArray = new JsonArray();
        for (HostScanSnapshot host : report.hosts()) {
            if (onlyOnline && host.state() != HostScanState.ONLINE) {
                continue;
            }
            JsonObject hJson = new JsonObject();
            hJson.addProperty("ip", host.ip());
            hJson.addProperty("state", host.state().name());
            if (host.rttMs() >= 0) {
                hJson.addProperty("rttMs", host.rttMs());
            }
            if (!host.macAddress().isBlank()) {
                hJson.addProperty("mac", host.macAddress());
            }
            if (!host.openPorts().isEmpty()) {
                JsonArray portsArr = new JsonArray();
                for (Integer p : host.openPorts()) {
                    portsArr.add(p);
                }
                hJson.add("openPorts", portsArr);
            }
            if (host.isManagedSession()) {
                hJson.addProperty("managedSessionId", host.matchedSessionId());
                hJson.addProperty("managedSessionName", host.matchedSessionName());
            }
            hostsArray.add(hJson);
        }
        resp.add("hosts", hostsArray);

        long elapsed = System.currentTimeMillis() - start;
        if (securityGateway != null) {
            String target = config.prefix() + "." + config.startHost() + "-" + config.endHost();
            securityGateway.recordAudit(
                    TOOL_NAME,
                    target,
                    "LAN Ping scan: online=" + report.summary().online() + "/" + report.summary().total(),
                    "ALLOWED",
                    elapsed
            );
        }
        return McpToolCallResult.success(JsonRpcMessage.gson().toJson(resp));
    }

    private static String getStringArg(JsonObject args, String key) {
        if (args == null || !args.has(key) || args.get(key).isJsonNull()) {
            return null;
        }
        return args.get(key).getAsString();
    }

    private static int getIntArg(JsonObject args, String key, int defaultValue) {
        if (args == null || !args.has(key) || args.get(key).isJsonNull()) {
            return defaultValue;
        }
        try {
            return args.get(key).getAsInt();
        } catch (Exception e) {
            return defaultValue;
        }
    }

    private static boolean getBooleanArg(JsonObject args, String key, boolean defaultValue) {
        if (args == null || !args.has(key) || args.get(key).isJsonNull()) {
            return defaultValue;
        }
        try {
            return args.get(key).getAsBoolean();
        } catch (Exception e) {
            return defaultValue;
        }
    }
}
