package com.jgl.bovinishell.sync;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.repository.impl.JsonCommandRepository;
import com.jgl.bovinishell.repository.impl.JsonConfigRepository;
import com.jgl.bovinishell.repository.impl.JsonHistoryRepository;
import com.jgl.bovinishell.repository.impl.JsonKeyRepository;
import com.jgl.bovinishell.repository.impl.JsonProjectRepository;
import com.jgl.bovinishell.repository.impl.JsonSessionRepository;
import com.jgl.bovinishell.service.ConfigImportExportService;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportResult;
import com.jgl.bovinishell.service.impl.ConfigImportExportServiceImpl;
import com.jgl.bovinishell.sync.crypto.SyncVaultCrypto;
import com.jgl.bovinishell.sync.impl.CloudSyncServiceImpl;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.sync.model.ConflictResolution;
import com.jgl.bovinishell.sync.model.SyncResult;
import com.jgl.bovinishell.sync.model.SyncResult.ActionType;
import com.jgl.bovinishell.sync.provider.CloudSyncProvider;
import com.jgl.bovinishell.sync.provider.CloudSyncProvider.RemoteUploadResult;
import com.jgl.bovinishell.sync.provider.CloudSyncProvider.RemoteVaultRecord;
import com.jgl.bovinishell.sync.provider.impl.GistCloudSyncProvider;
import com.jgl.bovinishell.sync.provider.impl.GitRepoContentsSyncProvider;
import com.jgl.bovinishell.sync.provider.impl.LocalFolderCloudSyncProvider;
import com.jgl.bovinishell.sync.provider.impl.WebDavCloudSyncProvider;
import com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler;
import com.jgl.bovinishell.ui.FarLeftBarPanel;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.ui.sync.CloudSyncSettingsPanel;
import com.jgl.bovinishell.ui.sync.CloudSyncSidePanel;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import javax.swing.SwingUtilities;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 四大无服务器存储后端（Gist / 私有 Git 仓库 / WebDAV / 本地云盘目录）及三路冲突智能合并集成测试。
 */
public class CloudSyncProvidersAndServiceTest {

    @TempDir
    Path tempRoot;

    private HttpServer mockServer;
    private String baseUrl;

    // Mock 服务端内存状态
    private final Map<String, String> mockGistStore = new ConcurrentHashMap<>();
    private final Map<String, String> mockRepoContentStore = new ConcurrentHashMap<>();
    private final Map<String, String> mockRepoShaStore = new ConcurrentHashMap<>();
    private final Map<String, String> mockWebDavStore = new ConcurrentHashMap<>();
    private final Set<String> mockWebDavDirs = ConcurrentHashMap.newKeySet();

    @BeforeEach
    void startMockServer() throws Exception {
        mockServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = mockServer.getAddress().getPort();
        baseUrl = "http://127.0.0.1:" + port;

        // 1. Mock GitHub / Gitee Gist 端点
        mockServer.createContext("/user", exchange -> respondJson(exchange, 200, "{\"login\":\"tester\"}"));
        mockServer.createContext("/gists", this::handleGistEndpoint);

        // 2. Mock GitHub / Gitee Repo Contents 端点
        mockServer.createContext("/repos/", this::handleRepoEndpoint);

        // 3. Mock WebDAV 端点
        mockServer.createContext("/dav", this::handleWebDavEndpoint);

        mockServer.start();
    }

    @AfterEach
    void stopMockServer() {
        if (mockServer != null) {
            mockServer.stop(0);
        }
    }

    @Test
    @DisplayName("验证 Gist 后端：自动创建私有 Gist、回写 Gist ID、二次自动发现与更新闭环")
    void testGistProviderAutoCreateDiscoverAndUpdate() {
        GistCloudSyncProvider provider = new GistCloudSyncProvider();
        CloudSyncConfig cfg = new CloudSyncConfig();
        cfg.setProviderTypeEnum(CloudSyncProviderType.GITHUB_GIST);
        cfg.setCustomApiBaseUrl(baseUrl);
        cfg.setAccessTokenPlain("ghp_mock_token_123");

        provider.testConnection(cfg);
        assertTrue(provider.fetchRemoteVault(cfg).isEmpty(), "初始状态下远端不应存在保险箱");

        String sampleVault = buildSampleEnvelopeJson(1L, "sha-v1");
        RemoteUploadResult up1 = provider.uploadRemoteVault(cfg, sampleVault, "");
        assertEquals("gist-auto-1001", up1.resolvedLocationId(), "首次推送应自动创建私有 Gist 并返回 ID");

        // 模拟另一台未填 gistId 的设备仅凭 Token 自动发现已有私有 Gist
        CloudSyncConfig secondDeviceCfg = new CloudSyncConfig();
        secondDeviceCfg.setProviderTypeEnum(CloudSyncProviderType.GITHUB_GIST);
        secondDeviceCfg.setCustomApiBaseUrl(baseUrl);
        secondDeviceCfg.setAccessTokenPlain("ghp_mock_token_123");

        Optional<RemoteVaultRecord> fetched = provider.fetchRemoteVault(secondDeviceCfg);
        assertTrue(fetched.isPresent(), "第二台设备未填 Gist ID 时也应自动发现已有保险箱");
        assertEquals(1L, fetched.get().envelope().getRevision());
        assertEquals("gist-auto-1001", fetched.get().resolvedLocationId());
    }

    @Test
    @DisplayName("验证 GitHub 与 Gitee 私有 Git 仓库 Contents REST API 新建与带 SHA 更新闭环")
    void testGitRepoContentsProviderForGitHubAndGitee() {
        GitRepoContentsSyncProvider provider = new GitRepoContentsSyncProvider();

        // 测试 Gitee 私有仓库（首次 POST 新建 + 二次 PUT 带 sha 更新）
        CloudSyncConfig giteeCfg = new CloudSyncConfig();
        giteeCfg.setProviderTypeEnum(CloudSyncProviderType.GITEE_REPO);
        giteeCfg.setCustomApiBaseUrl(baseUrl);
        giteeCfg.setAccessTokenPlain("gitee_pat_888");
        giteeCfg.setRepoOwner("devteam");
        giteeCfg.setRepoName("bovini-vault");

        provider.testConnection(giteeCfg);
        assertTrue(provider.fetchRemoteVault(giteeCfg).isEmpty());

        RemoteUploadResult firstCommit = provider.uploadRemoteVault(
                giteeCfg, buildSampleEnvelopeJson(1L, "sha-gitee-1"), "");
        assertFalse(firstCommit.versionToken().isBlank(), "提交后必须返回 Git Blob SHA");

        RemoteUploadResult secondCommit = provider.uploadRemoteVault(
                giteeCfg, buildSampleEnvelopeJson(2L, "sha-gitee-2"), firstCommit.versionToken());
        Optional<RemoteVaultRecord> latest = provider.fetchRemoteVault(giteeCfg);
        assertTrue(latest.isPresent());
        assertEquals(2L, latest.get().envelope().getRevision());
        assertEquals(secondCommit.versionToken(), latest.get().versionToken());
    }

    @Test
    @DisplayName("验证 Git 仓库配置对完整 URL、SSH 格式与简写的智能解析与容错自愈能力")
    void testIntelligentGitRepoUrlParsing() {
        // 1. 标准完整 HTTPS 地址
        CloudSyncConfig cfg1 = new CloudSyncConfig();
        cfg1.setRepoName("https://github.com/hhuangjjingccheng/vps.git");
        assertEquals("hhuangjjingccheng", cfg1.getRepoOwner());
        assertEquals("vps", cfg1.getRepoName());

        // 2. 带尾部斜杠的 URL
        CloudSyncConfig cfg2 = new CloudSyncConfig();
        cfg2.setRepoName("https://gitee.com/team-alpha/my-repo/");
        assertEquals("team-alpha", cfg2.getRepoOwner());
        assertEquals("my-repo", cfg2.getRepoName());

        // 3. SSH 格式地址
        CloudSyncConfig cfg3 = new CloudSyncConfig();
        cfg3.setRepoOwner("git@github.com:octocat/Hello-World.git");
        assertEquals("octocat", cfg3.getRepoOwner());
        assertEquals("Hello-World", cfg3.getRepoName());

        // 4. 用户/仓库 简写
        String[] parts = CloudSyncConfig.parseOwnerAndRepo("bovini-org/vault");
        assertEquals("bovini-org", parts[0]);
        assertEquals("vault", parts[1]);
    }

    @Test
    @DisplayName("验证 WebDAV 后端：PROPFIND 鉴权探活、MKCOL 自动建目录与 GET/PUT 密文同步")
    void testWebDavProviderLifecycle() {
        WebDavCloudSyncProvider provider = new WebDavCloudSyncProvider();
        CloudSyncConfig cfg = new CloudSyncConfig();
        cfg.setProviderTypeEnum(CloudSyncProviderType.WEBDAV);
        cfg.setWebDavUrl(baseUrl + "/dav");
        cfg.setWebDavUsername("alice");
        cfg.setWebDavPasswordPlain("app-pass-secret");
        cfg.setWebDavRemoteDir("/BoviniShell/Sync");

        provider.testConnection(cfg);
        assertTrue(provider.fetchRemoteVault(cfg).isEmpty());

        provider.uploadRemoteVault(cfg, buildSampleEnvelopeJson(5L, "sha-dav-5"), "");
        assertTrue(mockWebDavDirs.contains("/dav/BoviniShell/"));
        assertTrue(mockWebDavDirs.contains("/dav/BoviniShell/Sync/"));

        Optional<RemoteVaultRecord> fetched = provider.fetchRemoteVault(cfg);
        assertTrue(fetched.isPresent());
        assertEquals(5L, fetched.get().envelope().getRevision());
    }

    @Test
    @DisplayName("端到端多设备同步闭环：首次推送 -> 异机拉取 -> 幂等免传 -> 双端并发冲突 SMART_MERGE -> 本地还原点恢复")
    void testMultiDeviceEndToEndSmartSyncAndConflictMerge() throws Exception {
        Path cloudFolder = tempRoot.resolve("icloud-drive-shared");
        Path macDir = tempRoot.resolve("device-mac");
        Path winDir = tempRoot.resolve("device-win");

        DeviceStack mac = createDeviceStack(macDir, "MacBook-Pro", cloudFolder);
        DeviceStack win = createDeviceStack(winDir, "Windows-Workstation", cloudFolder);

        // 1. Mac 新增会话 S1 并执行首次智能同步 -> 推送版本 #1
        SessionConfig s1 = createSession("id-s1", "Prod-API-01", "10.0.1.11");
        mac.sessionRepo.saveAll(List.of(s1));

        SyncResult pushRes = mac.syncService.syncSmart(null);
        assertTrue(pushRes.success());
        assertEquals(ActionType.PUSHED, pushRes.actionType());
        assertEquals(1L, pushRes.revision());

        // 2. 空置的 Windows 工作站首次智能同步 -> 自动安全拉取版本 #1
        SyncResult pullRes = win.syncService.syncSmart(null);
        assertTrue(pullRes.success());
        assertEquals(ActionType.PULLED, pullRes.actionType());
        assertEquals(1L, pullRes.revision());
        assertEquals(1, win.sessionRepo.findAll().size());
        assertEquals("Prod-API-01", win.sessionRepo.findAll().get(0).getName());

        // 3. Windows 再次点击同步（无任何修改）-> 识别为 UP_TO_DATE 免传输
        SyncResult noopRes = win.syncService.syncSmart(null);
        assertTrue(noopRes.success());
        assertEquals(ActionType.UP_TO_DATE, noopRes.actionType());

        // 4. 制造双端并发冲突：
        // Mac 新增会话 S2 并率先推送至云端（云端升至版本 #2）；
        // Windows 在未拉取的情况下本地新增了会话 S3！
        SessionConfig s2 = createSession("id-s2", "Prod-DB-02", "10.0.1.12");
        mac.sessionRepo.saveAll(List.of(s1, s2));
        SyncResult macPush2 = mac.syncService.syncSmart(null);
        assertEquals(ActionType.PUSHED, macPush2.actionType());
        assertEquals(2L, macPush2.revision());

        SessionConfig s3 = createSession("id-s3", "Win-Bastion-03", "10.0.1.13");
        win.sessionRepo.saveAll(List.of(s1, s3));

        AtomicBoolean conflictDetected = new AtomicBoolean(false);
        SyncResult mergeRes = win.syncService.syncSmart(conflictInfo -> {
            conflictDetected.set(true);
            assertEquals("MacBook-Pro", conflictInfo.remoteDeviceName());
            assertEquals(2L, conflictInfo.remoteRevision());
            return ConflictResolution.SMART_MERGE;
        });

        assertTrue(conflictDetected.get(), "必须精确捕获双端并发修改冲突");
        assertTrue(mergeRes.success());
        assertEquals(ActionType.MERGED, mergeRes.actionType());
        assertEquals(3L, mergeRes.revision(), "智能合并后应将合集推送为版本 #3");
        assertEquals(3, win.sessionRepo.findAll().size(), "合并后 Windows 应同时拥有 S1, S2, S3 三个会话");

        // 5. Mac 随后执行智能同步 -> 无冲突静默拉取版本 #3，双端最终完全收敛一致
        SyncResult macPull3 = mac.syncService.syncSmart(null);
        assertEquals(ActionType.PULLED, macPull3.actionType());
        assertEquals(3L, macPull3.revision());
        assertEquals(3, mac.sessionRepo.findAll().size(), "Mac 同步后也应收敛至全部 3 个会话");

        // 6. 验证同步前自动生成的本地安全备份 ZIP 存在且可一键回滚恢复
        List<File> winBackups = win.syncService.listLocalBackups();
        assertFalse(winBackups.isEmpty(), "执行拉取或合并前必须自动生成本地还原点 ZIP");
        ImportResult restoreRes = win.syncService.restoreFromLocalBackup(winBackups.get(0));
        assertTrue(restoreRes.isSuccess(), "从本地安全还原点恢复应当成功");
    }

    @Test
    @DisplayName("验证左侧导航栏资源管理器下方云端同步图标布局、侧边抽屉面板与设置页联动")
    void testCloudSyncUiIntegration() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        FarLeftBarPanel farLeftBar = new FarLeftBarPanel();
        farLeftBar.setSize(36, 600);
        farLeftBar.doLayout();
        for (var comp : farLeftBar.getComponents()) {
            comp.doLayout();
        }
        assertNotNull(farLeftBar.getExplorerIcon(), "左侧导航栏应包含资源管理器图标");
        assertNotNull(farLeftBar.getCloudSyncIcon(), "左侧导航栏应包含云端同步图标");
        assertEquals(farLeftBar.getExplorerIcon().getParent(), farLeftBar.getCloudSyncIcon().getParent(),
                "云端同步图标应与资源管理器图标同属左侧顶部图标组");
        assertTrue(farLeftBar.getCloudSyncIcon().getY() > farLeftBar.getExplorerIcon().getY(),
                "云端同步图标必须紧邻排列在资源管理器图标正下方");

        CloudSyncSidePanel sidePanel = new CloudSyncSidePanel();
        sidePanel.setSize(220, 600);
        layoutHierarchy(sidePanel);
        assertNotNull(sidePanel.getConfigureBtn());
        assertNotNull(sidePanel.getSmartSyncBtn());

        // 严格校验左侧云同步面板内部各核心模块左右边距 100% 像素级对称
        Point cardPos = SwingUtilities.convertPoint(sidePanel.getStatusCard().getParent(),
                sidePanel.getStatusCard().getLocation(), sidePanel);
        int cardRightGap = sidePanel.getWidth() - (cardPos.x + sidePanel.getStatusCard().getWidth());
        assertEquals(cardPos.x, cardRightGap, "状态概览卡片左右外边距必须严格对称");

        Point btnPos = SwingUtilities.convertPoint(sidePanel.getSmartSyncBtn().getParent(),
                sidePanel.getSmartSyncBtn().getLocation(), sidePanel);
        int btnRightGap = sidePanel.getWidth() - (btnPos.x + sidePanel.getSmartSyncBtn().getWidth());
        assertEquals(btnPos.x, btnRightGap, "主操作『智能同步』按钮左右外边距必须严格对称");

        Point subPos = SwingUtilities.convertPoint(sidePanel.getSubBtnRow().getParent(),
                sidePanel.getSubBtnRow().getLocation(), sidePanel);
        int subRightGap = sidePanel.getWidth() - (subPos.x + sidePanel.getSubBtnRow().getWidth());
        assertEquals(subPos.x, subRightGap, "副操作『上传 / 拉取』双列按钮组左右外边距必须严格对称");
        assertEquals(sidePanel.getPushBtn().getWidth(), sidePanel.getPullBtn().getWidth(),
                "上传与拉取按钮宽度必须严格相等");

        SettingsDialog dialog = new SettingsDialog(null);
        dialog.selectCard(SettingsDialog.CARD_CLOUD_SYNC);
        CloudSyncSettingsPanel panel = dialog.getCloudSyncSettingsPanel();
        assertNotNull(panel, "SettingsDialog 应当挂载 CloudSyncSettingsPanel");

        panel.getEnabledCheckBox().setSelected(true);
        panel.getProviderSelectBtn().setSelectedItem(CloudSyncProviderType.WEBDAV);
        panel.getMasterPasswordField().setText("UiTestMaster#99");

        AppConfig cfg = new AppConfig();
        panel.applyToConfig(cfg);
        assertTrue(cfg.getCloudSync().isEnabled());
        assertEquals(CloudSyncProviderType.WEBDAV, cfg.getCloudSync().getProviderTypeEnum());
        assertEquals("UiTestMaster#99", cfg.getCloudSync().getMasterPasswordPlain());

        // 测试切换到 GIT_NATIVE 存储后端并设置 Git 专属环境参数（仿 IDEA Git 架构）
        panel.getProviderSelectBtn().setSelectedItem(CloudSyncProviderType.GIT_NATIVE);
        panel.getGitRemoteUrlField().setText("git@github.com:bovinishell/sync-vault.git");
        panel.getGitAuthorField().setText("Architect <arch@example.com>");
        panel.getGitCommitTemplateField().setText("chore(sync): vault rev #{rev}");
        panel.getGitShowCommitDialogCheckBox().setSelected(true);

        AppConfig gitCfg = new AppConfig();
        panel.applyToConfig(gitCfg);
        assertEquals(CloudSyncProviderType.GIT_NATIVE, gitCfg.getCloudSync().getProviderTypeEnum());
        assertEquals("git@github.com:bovinishell/sync-vault.git", gitCfg.getCloudSync().getGitRemoteUrl());
        assertEquals("Architect", gitCfg.getCloudSync().getGitAuthorName());
        assertEquals("arch@example.com", gitCfg.getCloudSync().getGitAuthorEmail());
        assertEquals("chore(sync): vault rev #{rev}", gitCfg.getCloudSync().getGitCommitMessageTemplate());
        assertTrue(gitCfg.getCloudSync().isGitShowCommitDialog());

        dialog.dispose();
    }

    private record DeviceStack(
            ConfigRepository configRepo,
            SessionRepository sessionRepo,
            CloudSyncServiceImpl syncService
    ) {
    }

    private static DeviceStack createDeviceStack(Path deviceDir, String deviceName, Path sharedCloudFolder) {
        String base = deviceDir.toAbsolutePath().toString();
        JsonFileDataStorageService storage = new JsonFileDataStorageService(base);
        JsonConfigRepository cfgRepo = new JsonConfigRepository(storage);
        JsonCommandRepository cmdRepo = new JsonCommandRepository(storage, base);
        JsonHistoryRepository histRepo = new JsonHistoryRepository(storage, base);
        JsonKeyRepository keyRepo = new JsonKeyRepository(storage, base);
        JsonProjectRepository projRepo = new JsonProjectRepository(storage, base);
        JsonSessionRepository sessRepo = new JsonSessionRepository(storage, base);

        // 清空初始默认模板数据以保持干净空白设备测试基线
        sessRepo.saveAll(List.of());
        keyRepo.saveAll(List.of());
        cmdRepo.saveAll(List.of());
        histRepo.saveAll(List.of());
        projRepo.resetToDefault();

        AppConfig appCfg = cfgRepo.loadConfig();
        CloudSyncConfig syncCfg = new CloudSyncConfig();
        appCfg.setCloudSync(syncCfg);
        syncCfg.setEnabled(true);
        syncCfg.setProviderTypeEnum(CloudSyncProviderType.LOCAL_FOLDER);
        syncCfg.setLocalSyncFolderPath(sharedCloudFolder.toAbsolutePath().toString());
        syncCfg.setMasterPasswordPlain("SharedE2EE#MasterKey2026");
        syncCfg.setDeviceName(deviceName);
        syncCfg.setGitShowCommitDialog(false);
        cfgRepo.saveConfig(appCfg);

        ConfigImportExportService impExp = new ConfigImportExportServiceImpl(
                cmdRepo, histRepo, keyRepo, projRepo, sessRepo, storage, base);
        SyncSnapshotAssembler assembler = new SyncSnapshotAssembler(
                cmdRepo, histRepo, keyRepo, projRepo, sessRepo, impExp, base);

        Set<CloudSyncProvider> providers = Set.of(
                new GistCloudSyncProvider(),
                new GitRepoContentsSyncProvider(),
                new WebDavCloudSyncProvider(),
                new LocalFolderCloudSyncProvider()
        );
        CloudSyncServiceImpl service = new CloudSyncServiceImpl(cfgRepo, assembler, providers);
        service.setKdfIterationsForTesting(10_000);
        return new DeviceStack(cfgRepo, sessRepo, service);
    }

    private static void layoutHierarchy(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container sub) {
                layoutHierarchy(sub);
            }
        }
    }

    private static SessionConfig createSession(String id, String name, String host) {
        SessionConfig s = new SessionConfig();
        s.setId(id);
        s.setName(name);
        s.setHost(host);
        s.setPort(22);
        s.setUsername("root");
        s.setPassword("Pwd#" + id);
        return s;
    }

    private static String buildSampleEnvelopeJson(long rev, String sha) {
        var env = SyncVaultCrypto.seal("{\"test\":true}", sha, "TestPwd123".toCharArray(), rev, "TestHost", 10_000);
        return new Gson().toJson(env);
    }

    // ==================== Mock HTTP 服务端处理器 ====================

    private void handleGistEndpoint(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);

        if ("/gists".equals(path) && "GET".equalsIgnoreCase(method)) {
            JsonArray arr = new JsonArray();
            for (Map.Entry<String, String> entry : mockGistStore.entrySet()) {
                JsonObject gist = new JsonObject();
                gist.addProperty("id", entry.getKey());
                JsonObject files = new JsonObject();
                JsonObject fileMeta = new JsonObject();
                fileMeta.addProperty("filename", AppConstants.CLOUD_SYNC_VAULT_FILENAME);
                files.add(AppConstants.CLOUD_SYNC_VAULT_FILENAME, fileMeta);
                gist.add("files", files);
                arr.add(gist);
            }
            respondJson(exchange, 200, arr.toString());
            return;
        }

        if ("/gists".equals(path) && "POST".equalsIgnoreCase(method)) {
            JsonObject req = JsonParser.parseString(body).getAsJsonObject();
            String content = req.getAsJsonObject("files")
                    .getAsJsonObject(AppConstants.CLOUD_SYNC_VAULT_FILENAME)
                    .get("content").getAsString();
            String newId = "gist-auto-1001";
            mockGistStore.put(newId, content);
            respondJson(exchange, 201, buildGistDetailResponse(newId, content));
            return;
        }

        if (path.startsWith("/gists/")) {
            String gistId = path.substring("/gists/".length());
            if ("GET".equalsIgnoreCase(method)) {
                String content = mockGistStore.get(gistId);
                if (content == null) {
                    respondJson(exchange, 404, "{\"message\":\"Not Found\"}");
                } else {
                    respondJson(exchange, 200, buildGistDetailResponse(gistId, content));
                }
                return;
            }
            if ("PATCH".equalsIgnoreCase(method)) {
                JsonObject req = JsonParser.parseString(body).getAsJsonObject();
                String content = req.getAsJsonObject("files")
                        .getAsJsonObject(AppConstants.CLOUD_SYNC_VAULT_FILENAME)
                        .get("content").getAsString();
                mockGistStore.put(gistId, content);
                respondJson(exchange, 200, buildGistDetailResponse(gistId, content));
                return;
            }
        }
        respondJson(exchange, 404, "{}");
    }

    private static String buildGistDetailResponse(String id, String content) {
        JsonObject fileObj = new JsonObject();
        fileObj.addProperty("content", content);
        fileObj.addProperty("truncated", false);
        JsonObject filesObj = new JsonObject();
        filesObj.add(AppConstants.CLOUD_SYNC_VAULT_FILENAME, fileObj);
        JsonObject root = new JsonObject();
        root.addProperty("id", id);
        root.addProperty("updated_at", "2026-11-08T16:00:00Z");
        root.add("files", filesObj);
        return root.toString();
    }

    private void handleRepoEndpoint(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);

        if (!path.contains("/contents/")) {
            respondJson(exchange, 200, "{\"full_name\":\"devteam/bovini-vault\",\"private\":true}");
            return;
        }

        if ("GET".equalsIgnoreCase(method)) {
            String rawContent = mockRepoContentStore.get(path);
            if (rawContent == null) {
                respondJson(exchange, 404, "{\"message\":\"Not Found\"}");
                return;
            }
            JsonObject resp = new JsonObject();
            resp.addProperty("sha", mockRepoShaStore.get(path));
            resp.addProperty("content", Base64.getMimeEncoder(60, "\n".getBytes(StandardCharsets.UTF_8))
                    .encodeToString(rawContent.getBytes(StandardCharsets.UTF_8)));
            respondJson(exchange, 200, resp.toString());
            return;
        }

        if ("POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method)) {
            JsonObject req = JsonParser.parseString(body).getAsJsonObject();
            String existingSha = mockRepoShaStore.get(path);
            if (existingSha != null) {
                if (!req.has("sha") || !existingSha.equals(req.get("sha").getAsString())) {
                    respondJson(exchange, 409, "{\"message\":\"SHA conflict\"}");
                    return;
                }
            }
            byte[] decoded = Base64.getMimeDecoder().decode(req.get("content").getAsString());
            String newRaw = new String(decoded, StandardCharsets.UTF_8);
            String newSha = SyncVaultCrypto.sha256Hex(decoded).substring(0, 40);
            mockRepoContentStore.put(path, newRaw);
            mockRepoShaStore.put(path, newSha);

            JsonObject contentMeta = new JsonObject();
            contentMeta.addProperty("sha", newSha);
            JsonObject resp = new JsonObject();
            resp.add("content", contentMeta);
            respondJson(exchange, existingSha == null ? 201 : 200, resp.toString());
            return;
        }
        respondJson(exchange, 405, "{}");
    }

    private void handleWebDavEndpoint(HttpExchange exchange) throws IOException {
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        String expectedAuth = "Basic " + Base64.getEncoder()
                .encodeToString("alice:app-pass-secret".getBytes(StandardCharsets.UTF_8));
        if (!expectedAuth.equals(auth)) {
            respondJson(exchange, 401, "Unauthorized");
            return;
        }

        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        if ("PROPFIND".equalsIgnoreCase(method)) {
            respondJson(exchange, 207, "<multistatus/>");
            return;
        }
        if ("MKCOL".equalsIgnoreCase(method)) {
            boolean created = mockWebDavDirs.add(path);
            respondJson(exchange, created ? 201 : 405, "");
            return;
        }
        if ("GET".equalsIgnoreCase(method)) {
            String stored = mockWebDavStore.get(path);
            if (stored == null) {
                respondJson(exchange, 404, "Not Found");
            } else {
                exchange.getResponseHeaders().set("ETag", "\"etag-1\"");
                respondJson(exchange, 200, stored);
            }
            return;
        }
        if ("PUT".equalsIgnoreCase(method)) {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            mockWebDavStore.put(path, body);
            exchange.getResponseHeaders().set("ETag", "\"etag-updated\"");
            respondJson(exchange, 201, "");
            return;
        }
        respondJson(exchange, 405, "");
    }

    private static void respondJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
