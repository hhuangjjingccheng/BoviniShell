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
import com.jgl.bovinishell.service.ConfigImportExportService.ImportStrategy;
import com.jgl.bovinishell.service.impl.ConfigImportExportServiceImpl;
import com.jgl.bovinishell.sync.crypto.SyncVaultCrypto;
import com.jgl.bovinishell.sync.impl.CloudSyncServiceImpl;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.sync.model.ConflictResolution;
import com.jgl.bovinishell.sync.model.RepoMetadata;
import com.jgl.bovinishell.sync.model.SyncResult;
import com.jgl.bovinishell.sync.model.SyncResult.ActionType;
import com.jgl.bovinishell.sync.provider.CloudSyncProvider;
import com.jgl.bovinishell.sync.provider.CloudSyncProvider.RemoteUploadResult;
import com.jgl.bovinishell.sync.provider.CloudSyncProvider.RemoteVaultRecord;
import com.jgl.bovinishell.sync.provider.impl.GistCloudSyncProvider;
import com.jgl.bovinishell.sync.provider.impl.GitRepoContentsSyncProvider;
import com.jgl.bovinishell.sync.provider.impl.LocalFolderCloudSyncProvider;
import com.jgl.bovinishell.sync.provider.impl.WebDavCloudSyncProvider;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitBranchInfo;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitChangeStatus;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitCommitRecord;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitFileChange;
import com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler;
import com.jgl.bovinishell.ui.FarLeftBarPanel;
import com.jgl.bovinishell.ui.dialog.GitDiffDialog;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.ui.sync.CloudSyncSettingsPanel;
import com.jgl.bovinishell.ui.sync.CloudSyncSidePanel;
import com.jgl.bovinishell.ui.sync.GitLogPanel;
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
import javax.swing.JFrame;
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
import static org.junit.jupiter.api.Assertions.assertNull;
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

        // 2. Mock GitHub / Gitee Repo Contents 端点与 GitLab v4 Projects 端点
        mockServer.createContext("/repos/", this::handleRepoEndpoint);
        mockServer.createContext("/projects/", this::handleGitLabEndpoint);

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

        // 测试拉取远端仓库元信息（所属者、仓库名称、默认分支）
        RepoMetadata meta = provider.fetchRepoMetadata(giteeCfg);
        assertNotNull(meta);
        assertEquals("devteam", meta.owner());
        assertEquals("bovini-vault", meta.repo());
        assertEquals("main", meta.defaultBranch());
    }

    @Test
    @DisplayName("验证 GitLab 私有仓库 REST API v4 全流程（含自建实例地址推导、子组路径解析与下拉选项更新）")
    void testGitLabPrivateRepoProviderAndDropdownOptions() {
        assertTrue(CloudSyncProviderType.GITLAB_REPO.isGitRepositoryMode(), "GITLAB_REPO 必须归类为 Git 仓库模式");

        GitRepoContentsSyncProvider provider = new GitRepoContentsSyncProvider();
        assertTrue(provider.getSupportedTypes().contains(CloudSyncProviderType.GITLAB_REPO));

        // 1. 验证 GitLab REST API v4 连通性测试、元信息拉取、POST 新建与 PUT 更新闭环
        CloudSyncConfig gitlabCfg = new CloudSyncConfig();
        gitlabCfg.setProviderTypeEnum(CloudSyncProviderType.GITLAB_REPO);
        gitlabCfg.setCustomApiBaseUrl(baseUrl);
        gitlabCfg.setAccessTokenPlain("glpat-test-token-999");
        gitlabCfg.setRepoOwner("infra/ops");
        gitlabCfg.setRepoName("bovini-vault");

        assertTrue(gitlabCfg.isConfigured(), "GitLab 私有仓库配置 Token 与仓库信息后无需主密码即判定为已配置");
        provider.testConnection(gitlabCfg);
        assertTrue(provider.fetchRemoteVault(gitlabCfg).isEmpty());

        RemoteUploadResult firstCommit = provider.uploadRemoteVault(
                gitlabCfg, buildSampleEnvelopeJson(1L, "sha-gitlab-1"), "");
        assertFalse(firstCommit.versionToken().isBlank(), "GitLab 首次提交后必须返回版本令牌");

        RemoteUploadResult secondCommit = provider.uploadRemoteVault(
                gitlabCfg, buildSampleEnvelopeJson(2L, "sha-gitlab-2"), firstCommit.versionToken());
        Optional<RemoteVaultRecord> latest = provider.fetchRemoteVault(gitlabCfg);
        assertTrue(latest.isPresent());
        assertEquals(2L, latest.get().envelope().getRevision());
        assertEquals(secondCommit.versionToken(), latest.get().versionToken());

        RepoMetadata meta = provider.fetchRepoMetadata(gitlabCfg);
        assertNotNull(meta);
        assertEquals("infra/ops", meta.owner());
        assertEquals("bovini-vault", meta.repo());
        assertEquals("main", meta.defaultBranch());
        assertTrue(meta.isPrivate());

        // 2. 验证自建 GitLab 实例 URL 推导与多级子组路径解析
        CloudSyncConfig selfHosted = new CloudSyncConfig();
        selfHosted.setProviderTypeEnum(CloudSyncProviderType.GITLAB_REPO);
        selfHosted.setGitRemoteUrl("https://git.corp.local:8443/platform/sre/shell-vault.git");
        assertEquals("platform/sre", selfHosted.getRepoOwner());
        assertEquals("shell-vault", selfHosted.getRepoName());
        assertEquals("https://git.corp.local:8443/api/v4",
                com.jgl.bovinishell.sync.provider.impl.GitRepoContentsSyncProvider.resolveBaseUrl(selfHosted));

        // 3. 验证设置界面下拉选项仅保留 3 个私有仓库后端并简化展示名为 GitHub / Gitee / GitLab
        CloudSyncSettingsPanel panel = new CloudSyncSettingsPanel(null);
        List<CloudSyncProviderType> options = new java.util.ArrayList<>();
        for (int i = 0; i < panel.getProviderSelectBtn().getItemCount(); i++) {
            options.add(panel.getProviderSelectBtn().getItemAt(i));
        }
        assertEquals(List.of(
                CloudSyncProviderType.GITHUB_REPO,
                CloudSyncProviderType.GITEE_REPO,
                CloudSyncProviderType.GITLAB_REPO
        ), options, "存储后端下拉列表应仅包含 GitHub / Gitee / GitLab 三个私有仓库后端");
        assertEquals("GitHub", CloudSyncProviderType.GITHUB_REPO.getDisplayName());
        assertEquals("Gitee", CloudSyncProviderType.GITEE_REPO.getDisplayName());
        assertEquals("GitLab", CloudSyncProviderType.GITLAB_REPO.getDisplayName());
        assertFalse(options.contains(CloudSyncProviderType.GIT_NATIVE));
        assertFalse(options.contains(CloudSyncProviderType.GITHUB_GIST));
        assertFalse(options.contains(CloudSyncProviderType.GITEE_GIST));

        panel.getProviderSelectBtn().setSelectedItem(CloudSyncProviderType.GITLAB_REPO);
        assertFalse(panel.getMasterPasswordField().isEnabled(), "GitLab 私有仓库模式下同步主密码应置灰禁用");
        panel.getRepoRemoteUrlField().setText("https://gitlab.com/infra/ops/bovini-vault.git");
        panel.getRepoTokenField().setText("glpat-ui-token");
        AppConfig outCfg = new AppConfig();
        panel.applyToConfig(outCfg);
        assertEquals(CloudSyncProviderType.GITLAB_REPO, outCfg.getCloudSync().getProviderTypeEnum());
        assertEquals("infra/ops", outCfg.getCloudSync().getRepoOwner());
        assertEquals("bovini-vault", outCfg.getCloudSync().getRepoName());
        assertEquals("glpat-ui-token", outCfg.getCloudSync().getAccessTokenPlain());
    }

    @Test
    @DisplayName("验证 GitHub / Gitee / GitLab 私有仓库在 allowSilentUpload=false 时不会静默向远端生成自动 commit")
    void testPrivateGitReposNeverSilentAutoCommitWhenSilentUploadDisabled() {
        GitRepoContentsSyncProvider repoProvider = new GitRepoContentsSyncProvider();
        for (CloudSyncProviderType repoType : List.of(
                CloudSyncProviderType.GITHUB_REPO,
                CloudSyncProviderType.GITEE_REPO,
                CloudSyncProviderType.GITLAB_REPO)) {
            Path devRoot = tempRoot.resolve("no-silent-commit-" + repoType.name().toLowerCase());
            DeviceStack dev = createDeviceStack(devRoot, "Mac-" + repoType.name(), devRoot.resolve("local-unused"));
            AppConfig cfg = dev.configRepo().loadConfig();
            CloudSyncConfig sync = cfg.getCloudSync();
            sync.setEnabled(true);
            sync.setProviderTypeEnum(repoType);
            sync.setCustomApiBaseUrl(baseUrl);
            sync.setAccessTokenPlain("pat_" + repoType.name());
            sync.setRepoOwner("audit-org");
            sync.setRepoName("audit-repo-" + repoType.name().toLowerCase());
            sync.setRepoBranch("main");
            sync.setGitLocalRepoDir(devRoot.resolve("workspace").toString());
            dev.configRepo().saveConfig(cfg);

            SessionConfig s1 = new SessionConfig();
            s1.setName("Host-Local-Only");
            s1.setHost("10.0.1.10");
            dev.sessionRepo().saveAll(List.of(s1));

            // 1. 远端为空时：allowSilentUpload=false 绝不能向远端自动生成 rev #1 提交
            SyncResult resEmpty = dev.syncService().syncSmart(info -> ConflictResolution.CANCEL, false);
            assertTrue(resEmpty.success());
            assertTrue(repoProvider.fetchRemoteVault(sync).isEmpty(),
                    repoType + " 远端为空且禁止静默上传时，绝不应向远端创建自动 commit");

            // 2. 先模拟远端已有第 1 版，本机修改后再次以 allowSilentUpload=false 检测：绝不能向远端自动生成 rev #2 提交
            SyncResult explicitPush = dev.syncService().pushNow(true, "manual commit");
            assertTrue(explicitPush.success());
            assertEquals(1L, explicitPush.revision());

            SessionConfig s2 = new SessionConfig();
            s2.setName("Host-Local-Edited");
            s2.setHost("10.0.1.20");
            dev.sessionRepo().saveAll(List.of(s1, s2));
            SyncResult resLocalAhead = dev.syncService().syncSmart(info -> ConflictResolution.CANCEL, false);
            assertTrue(resLocalAhead.success());
            Optional<RemoteVaultRecord> remoteAfter = repoProvider.fetchRemoteVault(sync);
            assertTrue(remoteAfter.isPresent());
            assertEquals(1L, remoteAfter.get().envelope().getRevision(),
                    repoType + " 仅本地修改且禁止静默上传时，远端版本必须保持为 1，不得自动生成新 commit");
        }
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

        // 5. 包含分支树路径的 Web URL 智能解析
        assertEquals("develop", CloudSyncConfig.parseBranchFromUrl("https://github.com/owner/repo/tree/develop"));
        assertEquals("release/1.0", CloudSyncConfig.parseBranchFromUrl("https://gitee.com/owner/repo/tree/release/1.0"));

        // 6. setGitRemoteUrl 联动自动推导 repoOwner 与 repoName
        CloudSyncConfig cfg4 = new CloudSyncConfig();
        cfg4.setGitRemoteUrl("https://github.com/hhuangjjingccheng/vps.git");
        assertEquals("hhuangjjingccheng", cfg4.getRepoOwner());
        assertEquals("vps", cfg4.getRepoName());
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

        // 7. 验证智能同步完成后不再静默自动创建本地 commit（所有 Git 提交由用户在 Commit / Git Log 面板手动触发），
        //    但工作区目录已完成 .git 与同步文件落盘，可供用户在 Commit 面板查看变更并自主提交。
        GitEnvironmentService gitService = new GitEnvironmentService();
        String gitPath = gitService.detectGitExecutable("");
        if (!gitPath.isBlank()) {
            File macGitVault = macDir.toFile();
            assertTrue(new File(macGitVault, ".git").isDirectory(),
                    "智能同步完成后本地工作区应已就绪 .git 仓库");
            assertFalse(gitService.hasLocalBranchRef(gitPath, macGitVault, "main"),
                    "智能同步不应在后台静默自动生成本地 commit，所有提交交由用户手动控制");
            assertFalse(gitService.getWorkingTreeChanges(gitPath, macGitVault).isEmpty(),
                    "同步落盘的变更文件应保留在工作区 Changes 列表中等待用户确认提交");
        }
    }

    @Test
    @DisplayName("验证私有 Git 仓库模式 (GITHUB_REPO) 无需填写同步主密码即可完成推送、拉取与智能同步")
    void testGitRepoModePasswordlessSmartSyncAndPull() {
        Path devA = tempRoot.resolve("git-repo-dev-a");
        Path devB = tempRoot.resolve("git-repo-dev-b");
        Path dummyFolder = tempRoot.resolve("dummy-cloud");

        DeviceStack stackA = createDeviceStack(devA, "GitRepo-Mac", dummyFolder);
        DeviceStack stackB = createDeviceStack(devB, "GitRepo-Win", dummyFolder);

        // 将两台设备均切换为 GITHUB_REPO 且清空同步主密码（模拟同步主密码置灰不填的场景）
        for (DeviceStack st : List.of(stackA, stackB)) {
            AppConfig appCfg = st.configRepo.loadConfig();
            CloudSyncConfig syncCfg = appCfg.getCloudSync();
            syncCfg.setProviderTypeEnum(CloudSyncProviderType.GITHUB_REPO);
            syncCfg.setCustomApiBaseUrl(baseUrl);
            syncCfg.setAccessTokenPlain("ghp_repo_token_001");
            syncCfg.setRepoOwner("devteam");
            syncCfg.setRepoName("bovini-passwordless-repo");
            syncCfg.setMasterPasswordPlain("");
            st.configRepo.saveConfig(appCfg);
        }

        SessionConfig s1 = createSession("repo-s1", "Passwordless-VPS-01", "192.168.50.10");
        stackA.sessionRepo.saveAll(List.of(s1));

        // 设备 A 在未填写同步主密码的情况下执行智能同步 -> 必须成功推送
        SyncResult pushRes = stackA.syncService.syncSmart(null);
        assertTrue(pushRes.success(), "私有 Git 仓库模式未填写同步主密码时智能同步必须成功: " + pushRes.errorMessage());
        assertEquals(ActionType.PUSHED, pushRes.actionType());

        // 设备 B 在未填写同步主密码的情况下执行从云端拉取 -> 必须成功解密并恢复会话与密码
        SyncResult pullRes = stackB.syncService.pullNow(ImportStrategy.OVERWRITE);
        assertTrue(pullRes.success(), "私有 Git 仓库模式未填写同步主密码时从云端拉取必须成功: " + pullRes.errorMessage());
        assertEquals(ActionType.PULLED, pullRes.actionType());
        assertEquals(1, stackB.sessionRepo.findAll().size());
        assertEquals("Pwd#repo-s1", stackB.sessionRepo.findAll().get(0).getPassword(),
                "拉取后的会话密码必须完整还原");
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
        assertNull(sidePanel.getSmartSyncBtn(), "左侧 Pull / 智能同步按钮已按需求删除");

        // 验证冗余状态卡片已按需求删除，顶部紧贴 Changes 树
        org.junit.jupiter.api.Assertions.assertNull(sidePanel.getStatusCard(), "顶部状态卡片已移除，由下方提交区域承载");

        Point subPos = SwingUtilities.convertPoint(sidePanel.getSubBtnRow().getParent(),
                sidePanel.getSubBtnRow().getLocation(), sidePanel);
        int subRightGap = sidePanel.getWidth() - (subPos.x + sidePanel.getSubBtnRow().getWidth());
        assertEquals(subPos.x, subRightGap, "操作『Commit / Commit and Push…』双列按钮组左右外边距必须严格对称");
        assertEquals(sidePanel.getPushBtn().getWidth(), sidePanel.getPullBtn().getWidth(),
                "Commit 与 Commit and Push 按钮宽度必须严格相等");

        SettingsDialog dialog = new SettingsDialog(null);
        dialog.selectCard(SettingsDialog.CARD_CLOUD_SYNC);
        CloudSyncSettingsPanel panel = dialog.getCloudSyncSettingsPanel();
        assertNotNull(panel, "SettingsDialog 应当挂载 CloudSyncSettingsPanel");

        panel.getEnabledCheckBox().setSelected(true);
        panel.getProviderSelectBtn().setSelectedItem(CloudSyncProviderType.WEBDAV);
        assertTrue(panel.getMasterPasswordField().isEnabled(), "WebDAV 模式下同步主密码输入框必须为启用态");
        assertTrue(panel.getMasterPasswordEyeBtn().isEnabled(), "WebDAV 模式下同步主密码显隐按钮必须为启用态");
        panel.getMasterPasswordField().setText("UiTestMaster#99");

        AppConfig cfg = new AppConfig();
        panel.applyToConfig(cfg);
        assertTrue(cfg.getCloudSync().isEnabled());
        assertEquals(CloudSyncProviderType.WEBDAV, cfg.getCloudSync().getProviderTypeEnum());
        assertEquals("UiTestMaster#99", cfg.getCloudSync().getMasterPasswordPlain());

        // 测试切换到 GITHUB_REPO 存储后端：同步主密码应自动置灰，且 repoRemoteUrlField 不会被空的 gitRemoteUrlField 覆盖丢失
        panel.getProviderSelectBtn().setSelectedItem(CloudSyncProviderType.GITHUB_REPO);
        assertFalse(panel.getMasterPasswordField().isEnabled(), "私有 Git 仓库 (GITHUB_REPO) 模式下同步主密码输入框必须置灰禁用");
        assertFalse(panel.getMasterPasswordEyeBtn().isEnabled(), "私有 Git 仓库 (GITHUB_REPO) 模式下同步主密码显隐按钮必须置灰禁用");
        assertFalse(panel.getMasterPasswordLabel().isEnabled(), "私有 Git 仓库 (GITHUB_REPO) 模式下同步主密码标签必须置灰禁用");
        panel.getGitRemoteUrlField().setText("");
        panel.getRepoRemoteUrlField().setText("https://github.com/hhuangjjingccheng/vps.git");
        panel.getRepoOwnerField().setText("hhuangjjingccheng");
        panel.getRepoNameField().setText("vps");
        panel.getRepoBranchField().setText("main");
        panel.getRepoTokenField().setText("ghp_test_token_vps");

        AppConfig repoCfg = new AppConfig();
        panel.applyToConfig(repoCfg);
        assertEquals(CloudSyncProviderType.GITHUB_REPO, repoCfg.getCloudSync().getProviderTypeEnum());
        assertEquals("https://github.com/hhuangjjingccheng/vps.git", repoCfg.getCloudSync().getRawGitRemoteUrl(),
                "GITHUB_REPO 模式下填写的远端仓库路径绝不能被 GIT_NATIVE 卡片的空输入框覆盖");
        assertEquals("https://github.com/hhuangjjingccheng/vps.git", repoCfg.getCloudSync().getGitRemoteUrl());
        assertEquals("main", repoCfg.getCloudSync().getRepoBranch());

        // 测试切换到 GITHUB_GIST 时同步主密码自动恢复启用，再切回 GIT_NATIVE 时再次置灰
        panel.getProviderSelectBtn().setSelectedItem(CloudSyncProviderType.GITHUB_GIST);
        assertTrue(panel.getMasterPasswordField().isEnabled(), "切换到 Gist 模式时同步主密码输入框应恢复启用");
        assertTrue(panel.getMasterPasswordEyeBtn().isEnabled(), "切换到 Gist 模式时同步主密码显隐按钮应恢复启用");

        // 测试切换到 GIT_NATIVE 存储后端并设置 Git 专属环境参数（仿 IDEA Git 架构）
        panel.getProviderSelectBtn().setSelectedItem(CloudSyncProviderType.GIT_NATIVE);
        assertFalse(panel.getMasterPasswordField().isEnabled(), "原生 Git 仓库 (GIT_NATIVE) 模式下同步主密码输入框必须置灰禁用");
        assertFalse(panel.getMasterPasswordEyeBtn().isEnabled(), "原生 Git 仓库 (GIT_NATIVE) 模式下同步主密码显隐按钮必须置灰禁用");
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

    @Test
    @DisplayName("验证 1:1 复刻 IDEA Git Commit / Git Log / Side-by-Side Diff 全链路功能")
    void testIdeaGitCommitLogAndSideBySideDiffWorkflow() throws Exception {
        // 1. 验证设置页下拉框仅保留 3 种私有 Git 仓库存储后端（GitHub / Gitee / GitLab）
        if (!GraphicsEnvironment.isHeadless()) {
            CloudSyncSettingsPanel settingsPanel = new CloudSyncSettingsPanel(null);
            assertEquals(3, settingsPanel.getProviderSelectBtn().getItemCount(),
                    "存储后端下拉列表应仅展示 3 种私有 Git 仓库后端（GitHub / Gitee / GitLab）");

            CloudSyncSidePanel commitPanel = new CloudSyncSidePanel();
            assertNotNull(commitPanel.getMasterChangesCheckBox(), "Commit 面板必须包含 Changes 全选复选框");
            assertNotNull(commitPanel.getCollapseToggleBtn(), "Commit 面板必须包含 Changes 折叠/展开按钮");
            assertFalse(commitPanel.isChangesCollapsed(), "初始状态 Changes 列表默认展开");
            commitPanel.toggleChangesCollapsed();
            assertTrue(commitPanel.isChangesCollapsed(), "点击折叠按钮后 Changes 列表应收起");
            commitPanel.toggleChangesCollapsed();
            assertFalse(commitPanel.isChangesCollapsed(), "再次点击后 Changes 列表应展开");
            assertNotNull(commitPanel.getAmendCheckBox(), "Commit 面板必须包含 Amend 复选框");
            assertNotNull(commitPanel.getCommitMessageArea(), "Commit 面板必须包含多行 Commit Message 编辑器");
            assertNotNull(commitPanel.getChangesListPanel(), "Changes 列表面板不应为空");

            // 验证当无变更 (clean working tree) 时，彻底移除 "No changes" 提示标签，仅留白
            List<javax.swing.JLabel> changesLabels = new java.util.ArrayList<>();
            collectAll(commitPanel.getChangesListPanel(), javax.swing.JLabel.class, changesLabels);
            boolean hasNoChangesPrompt = changesLabels.stream()
                    .anyMatch(l -> l.getText() != null && l.getText().toLowerCase().contains("no changes"));
            assertFalse(hasNoChangesPrompt, "无文件变更时应保持纯净留白，不应展示 No changes 文本卡片");

            GitLogPanel logPanel = new GitLogPanel(null);
            assertNotNull(logPanel.getCommitTable(), "Git Log 面板必须包含中央提交图谱表格");
            assertNotNull(logPanel.getBranchTree(), "Git Log 面板必须包含左侧分支树");
        }

        // 2. 验证双栏 Side-by-Side Diff LCS 行级对齐算法
        List<GitDiffDialog.AlignedDiffRow> diffRows = GitDiffDialog.computeAlignedDiff(
                "line1\noldLine2\nline3\nremovedLine",
                "line1\nnewLine2\nline3\naddedLine1\naddedLine2"
        );
        assertFalse(diffRows.isEmpty());
        assertEquals(GitDiffDialog.DiffRowType.EQUAL, diffRows.get(0).type());
        assertEquals(GitDiffDialog.DiffRowType.MODIFY, diffRows.get(1).type());
        assertEquals("oldLine2", diffRows.get(1).leftText());
        assertEquals("newLine2", diffRows.get(1).rightText());

        // 3. 验证 GitEnvironmentService 精细化暂存、Amend、Rollback、Log 图谱与 Console 日志
        GitEnvironmentService gitService = new GitEnvironmentService();
        String gitPath = gitService.detectGitExecutable("");
        if (gitPath.isEmpty()) {
            return;
        }
        File repoDir = tempRoot.resolve("idea-git-workflow-repo").toFile();
        gitService.ensureRepository(gitPath, repoDir, "", "main");

        File sessionsFile = new File(repoDir, "sessions.json");
        File commandsFile = new File(repoDir, "command_management.json");
        java.nio.file.Files.writeString(sessionsFile.toPath(), "[\n  {\"name\": \"prod-01\"}\n]\n");
        java.nio.file.Files.writeString(commandsFile.toPath(), "[\n  {\"name\": \"restart-nginx\"}\n]\n");

        List<GitFileChange> workingChanges = gitService.getWorkingTreeChanges(gitPath, repoDir);
        assertEquals(2, workingChanges.size(), "工作区应检测到 2 个未跟踪变更文件");

        // 仅勾选提交 sessions.json
        String sha1 = gitService.commitSelectedFiles(
                gitPath, repoDir, List.of("sessions.json"),
                "feat(sessions): add prod-01 session", "Tester", "tester@example.com", false
        );
        assertFalse(sha1.isBlank());

        List<GitFileChange> remainingChanges = gitService.getWorkingTreeChanges(gitPath, repoDir);
        assertEquals(1, remainingChanges.size(), "部分提交后工作区应仅剩 command_management.json 未提交");
        assertEquals("command_management.json", remainingChanges.get(0).getFileName());

        // 修改 sessions.json 并测试 Rollback 回滚至 HEAD
        java.nio.file.Files.writeString(sessionsFile.toPath(), "[\n  {\"name\": \"dirty-edit\"}\n]\n");
        gitService.rollbackFiles(gitPath, repoDir, List.of("sessions.json"));
        String restoredContent = gitService.getWorkingTreeFileContent(repoDir, "sessions.json");
        assertTrue(restoredContent.contains("prod-01"), "Rollback 后文件内容必须恢复为 HEAD 版本");

        // 提交剩余文件并测试 Amend 修正提交说明
        gitService.commitSelectedFiles(
                gitPath, repoDir, List.of("command_management.json"),
                "feat(cmd): add command", "Tester", "tester@example.com", false
        );
        gitService.commitSelectedFiles(
                gitPath, repoDir, List.of(),
                "feat(cmd): add restart-nginx command (amended)", "Tester", "tester@example.com", true
        );
        assertEquals("feat(cmd): add restart-nginx command (amended)",
                gitService.getLastCommitMessage(gitPath, repoDir));

        // 查询 Git Log 与提交变更文件清单
        List<GitCommitRecord> logRecords = gitService.getCommitLog(gitPath, repoDir, "All", null, null, null, 20);
        assertEquals(2, logRecords.size(), "Git Log 应包含 2 条提交记录（Amend 覆盖了第 2 条）");
        List<GitFileChange> commitFiles = gitService.getCommitChangedFiles(gitPath, repoDir, logRecords.get(0).hash());
        assertEquals(1, commitFiles.size());
        assertEquals("command_management.json", commitFiles.get(0).getFileName());
        assertEquals(GitChangeStatus.ADDED, commitFiles.get(0).status());

        GitBranchInfo branchInfo = gitService.getBranchesAndTags(gitPath, repoDir);
        assertFalse(branchInfo.localBranches().isEmpty(), "应能读取本地分支列表");
        assertFalse(GitEnvironmentService.getCommandLogs().isEmpty(), "Git Console 应记录所有执行过的原生 Git 命令");

        // 验证远程仓库 URL 智能推导与 Remote 关联检验
        CloudSyncConfig testCfg = new CloudSyncConfig();
        testCfg.setProviderTypeEnum(CloudSyncProviderType.GITHUB_REPO);
        testCfg.setRepoOwner("hhuangjjingccheng");
        testCfg.setRepoName("vps");
        assertEquals("https://github.com/hhuangjjingccheng/vps.git", testCfg.getEffectiveGitRemoteUrl(),
                "未填写 gitRemoteUrl 时应自动根据 repoOwner 与 repoName 推导 GitHub 仓库 URL");
        assertEquals("https://github.com/hhuangjjingccheng/vps.git", testCfg.getGitRemoteUrl(),
                "getGitRemoteUrl 亦应无缝返回推导后的有效 URL");

        gitService.ensureRepository(gitPath, repoDir, testCfg.getEffectiveGitRemoteUrl(), "main");
        assertTrue(gitService.hasRemote(gitPath, repoDir, "origin"), "ensureRepository 后应成功绑定 origin 远端");
    }

    @Test
    @DisplayName("验证分割线贴边、Commit Message 与 Log 表头去黑底、点击 JSON 文件在主体 Terminal 区域打开编辑器")
    void testEdgeToEdgeDividersGlassAreasAndOpenJsonInTerminalArea() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        File jsonFile = tempRoot.resolve("sessions.json").toFile();
        java.nio.file.Files.writeString(jsonFile.toPath(), "[\n  {\"name\": \"prod-01\"}\n]\n");

        java.util.concurrent.atomic.AtomicReference<com.jgl.bovinishell.core.event.OpenLocalFileEvent> captured =
                new java.util.concurrent.atomic.AtomicReference<>();

        SwingUtilities.invokeAndWait(() -> {
            // 1. 左侧 Commit 面板：中部分割线必须 100% 贴边，且无双线边框
            CloudSyncSidePanel sidePanel = new CloudSyncSidePanel();
            sidePanel.setSize(260, 640);
            layoutHierarchy(sidePanel);
            javax.swing.JSplitPane centerSplit = findFirst(sidePanel, javax.swing.JSplitPane.class);
            assertNotNull(centerSplit, "Commit 面板必须包含 Changes / Commit Message 上下分栏");
            javax.swing.plaf.basic.BasicSplitPaneDivider divider =
                    ((javax.swing.plaf.basic.BasicSplitPaneUI) centerSplit.getUI()).getDivider();
            Point dividerPos = SwingUtilities.convertPoint(divider.getParent(), divider.getLocation(), sidePanel);
            assertEquals(0, dividerPos.x, "Commit 面板分割线必须从左边缘开始");
            assertEquals(sidePanel.getWidth(), divider.getWidth(), "Commit 面板分割线必须延伸到右边缘");
            java.awt.Insets dividerInsets = divider.getBorder() != null
                    ? divider.getBorder().getBorderInsets(divider) : new java.awt.Insets(0, 0, 0, 0);
            assertEquals(new java.awt.Insets(0, 0, 0, 0), dividerInsets, "分割线不得带默认边框（避免双线）");

            // 2. Commit Message 编辑器不得再是实心黑色矩形
            assertFalse(sidePanel.getCommitMessageArea().isOpaque(), "Commit Message 编辑器必须为透明微透玻璃样式");
            javax.swing.JScrollPane editorScroll = (javax.swing.JScrollPane) SwingUtilities.getAncestorOfClass(
                    javax.swing.JScrollPane.class, sidePanel.getCommitMessageArea());
            assertNotNull(editorScroll);
            assertFalse(editorScroll.isOpaque(), "Commit Message 滚动容器必须透明");
            assertFalse(editorScroll.getViewport().isOpaque(), "Commit Message 视口必须透明");

            // 3. 底部 Git Log 面板：表头与虚线删除、内容上移；右栏上下分割线贴边
            GitLogPanel logPanel = new GitLogPanel(null);
            logPanel.setSize(1000, 300);
            layoutHierarchy(logPanel);
            assertNull(logPanel.getCommitTable().getTableHeader(), "Git Log 提交列表表头与虚线已删除，内容上移");
            javax.swing.JScrollPane commitScroll = (javax.swing.JScrollPane) SwingUtilities.getAncestorOfClass(
                    javax.swing.JScrollPane.class, logPanel.getCommitTable());
            assertNotNull(commitScroll);
            assertNull(commitScroll.getColumnHeader(), "Git Log 提交列表滚动容器不得挂载列头视口，内容直接置顶");

            List<javax.swing.JSplitPane> splits = new java.util.ArrayList<>();
            collectAll(logPanel, javax.swing.JSplitPane.class, splits);
            javax.swing.JSplitPane rightVert = splits.stream()
                    .filter(sp -> sp.getOrientation() == javax.swing.JSplitPane.VERTICAL_SPLIT)
                    .findFirst().orElse(null);
            assertNotNull(rightVert, "Git Log 右栏必须包含 Changes / Commit Details 上下分栏");
            Container rightPane = rightVert.getParent();
            assertEquals(0, rightVert.getX(), "右栏分割线必须贴近左侧竖向分割线");
            assertEquals(rightPane.getWidth(), rightVert.getWidth(), "右栏分割线必须延伸到面板右边缘");
            javax.swing.plaf.basic.BasicSplitPaneDivider rightDivider =
                    ((javax.swing.plaf.basic.BasicSplitPaneUI) rightVert.getUI()).getDivider();
            assertEquals(rightVert.getWidth(), rightDivider.getWidth(), "右栏分割线宽度必须铺满");

            // 验证 T 字接缝补齐：中央竖向分割条 (fullDivider) 在右侧子分栏分割线高度处正确绘制水平延伸线，消除 3px 悬空缝隙
            javax.swing.JSplitPane fullSplit = splits.stream()
                    .filter(sp -> sp.getOrientation() == javax.swing.JSplitPane.HORIZONTAL_SPLIT && sp.getRightComponent() == rightPane)
                    .findFirst().orElse(null);
            assertNotNull(fullSplit);
            javax.swing.plaf.basic.BasicSplitPaneDivider fullDivider =
                    ((javax.swing.plaf.basic.BasicSplitPaneUI) fullSplit.getUI()).getDivider();
            Point bridgeP = SwingUtilities.convertPoint(rightDivider, 0, rightDivider.getHeight() / 2, fullDivider);
            java.awt.image.BufferedImage divImg = new java.awt.image.BufferedImage(
                    fullDivider.getWidth(), fullDivider.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g2 = divImg.createGraphics();
            fullDivider.paint(g2);
            g2.dispose();
            java.awt.Color sepColor = com.jgl.bovinishell.utils.ThemeUtils.getHeaderSeparatorColor();
            for (int bx = fullDivider.getWidth() / 2; bx < fullDivider.getWidth(); bx++) {
                assertEquals(sepColor.getRGB(), divImg.getRGB(bx, bridgeP.y),
                        "T 字接缝处 x=" + bx + " 必须补齐分割线颜色，消除悬空缝隙");
            }

            // 4. 单击左侧 JSON 文件：投递 OpenLocalFileEvent，在主体 Terminal 区域打开
            var sub = com.jgl.bovinishell.core.EventBusManager.subscribe(
                    com.jgl.bovinishell.core.event.OpenLocalFileEvent.class, captured::set,
                    com.jgl.bovinishell.core.EventBusManager.ThreadMode.BACKGROUND);
            try {
                sidePanel.openFileInMainTerminalEditor(
                        new GitFileChange("sessions.json", GitChangeStatus.MODIFIED, 1, 0));
            } finally {
                sub.unsubscribe();
            }
        });

        assertNotNull(captured.get(), "单击 JSON 文件应投递 OpenLocalFileEvent");
        assertEquals("sessions.json", captured.get().getLocalFile().getName());
        assertNotNull(captured.get().getOnSavedCallback(), "保存回调必须存在，用于回写仓储并刷新 Changes");

        // 5. TerminalSessionManager 收到事件后在中央 Terminal 区域打开 / 复用文件编辑器标签
        com.jgl.bovinishell.ui.TerminalAreaController[] holder = new com.jgl.bovinishell.ui.TerminalAreaController[1];
        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new com.jgl.bovinishell.ui.TerminalAreaController(null);
            holder[0].getSessionManager().onOpenLocalFile(
                    new com.jgl.bovinishell.core.event.OpenLocalFileEvent(jsonFile));
        });
        SwingUtilities.invokeAndWait(() -> { });
        SwingUtilities.invokeAndWait(() -> {
            javax.swing.JTabbedPane tabs = holder[0].getTerminalTabbedPane();
            assertEquals(1, tabs.getTabCount(), "应在主体 Terminal 区域新增 1 个文件标签");
            assertTrue(tabs.getComponentAt(0) instanceof com.jgl.bovinishell.ui.editor.SftpFileEditorPanel,
                    "文件标签内容必须为带行号与语法高亮的编辑器");
            holder[0].getSessionManager().onOpenLocalFile(
                    new com.jgl.bovinishell.core.event.OpenLocalFileEvent(jsonFile));
        });
        SwingUtilities.invokeAndWait(() -> { });
        SwingUtilities.invokeAndWait(() ->
                assertEquals(1, holder[0].getTerminalTabbedPane().getTabCount(), "重复点击同一文件应复用已打开的标签"));

        // 6. 验证 Changes 列表右键菜单弹出安全机制（杜绝 IllegalComponentStateException: component must be showing on the screen）
        SwingUtilities.invokeAndWait(() -> {
            JFrame testFrame = new JFrame();
            CloudSyncSidePanel testSidePanel = new CloudSyncSidePanel();
            testFrame.setContentPane(testSidePanel);
            testFrame.pack();
            org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> {
                // 模拟右键点击
                testSidePanel.syncWorkingTreeAndReloadChangesAsync();
            });
            testFrame.dispose();
        });
    }

    private static <T extends Component> T findFirst(Container root, Class<T> type) {
        for (Component c : root.getComponents()) {
            if (type.isInstance(c)) {
                return type.cast(c);
            }
            if (c instanceof Container sub) {
                T found = findFirst(sub, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static <T extends Component> void collectAll(Container root, Class<T> type, List<T> out) {
        for (Component c : root.getComponents()) {
            if (type.isInstance(c)) {
                out.add(type.cast(c));
            }
            if (c instanceof Container sub) {
                collectAll(sub, type, out);
            }
        }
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
        syncCfg.setGitLocalRepoDir(deviceDir.toAbsolutePath().toString());
        syncCfg.setRepoBranch("main");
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
            respondJson(exchange, 200, "{\"full_name\":\"devteam/bovini-vault\",\"name\":\"bovini-vault\",\"owner\":{\"login\":\"devteam\"},\"default_branch\":\"main\",\"private\":true}");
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

    private void handleGitLabEndpoint(HttpExchange exchange) throws IOException {
        String token = exchange.getRequestHeaders().getFirst("PRIVATE-TOKEN");
        if (token == null || token.isBlank()) {
            respondJson(exchange, 401, "{\"message\":\"401 Unauthorized\"}");
            return;
        }

        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getRawPath();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);

        if (!path.contains("/repository/files/")) {
            respondJson(exchange, 200,
                    "{\"path\":\"bovini-vault\",\"name\":\"bovini-vault\",\"namespace\":{\"full_path\":\"infra/ops\"},"
                            + "\"default_branch\":\"main\",\"visibility\":\"private\",\"web_url\":\"https://gitlab.com/infra/ops/bovini-vault\"}");
            return;
        }

        if ("GET".equalsIgnoreCase(method)) {
            String rawContent = mockRepoContentStore.get(path);
            if (rawContent == null) {
                respondJson(exchange, 404, "{\"message\":\"404 File Not Found\"}");
                return;
            }
            JsonObject resp = new JsonObject();
            resp.addProperty("last_commit_id", mockRepoShaStore.get(path));
            resp.addProperty("blob_id", mockRepoShaStore.get(path));
            resp.addProperty("encoding", "base64");
            resp.addProperty("content", Base64.getEncoder().encodeToString(rawContent.getBytes(StandardCharsets.UTF_8)));
            respondJson(exchange, 200, resp.toString());
            return;
        }

        if ("POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method)) {
            JsonObject req = JsonParser.parseString(body).getAsJsonObject();
            if (!"base64".equals(req.has("encoding") ? req.get("encoding").getAsString() : "")
                    || !req.has("commit_message")) {
                respondJson(exchange, 400, "{\"message\":\"Missing encoding=base64 or commit_message\"}");
                return;
            }
            String existingCommit = mockRepoShaStore.get(path);
            if (existingCommit != null) {
                if (!"PUT".equalsIgnoreCase(method)
                        || !req.has("last_commit_id")
                        || !existingCommit.equals(req.get("last_commit_id").getAsString())) {
                    respondJson(exchange, 400, "{\"message\":\"You are attempting to update a file that has changed since you started editing it.\"}");
                    return;
                }
            } else if (!"POST".equalsIgnoreCase(method)) {
                respondJson(exchange, 400, "{\"message\":\"Use POST to create new file\"}");
                return;
            }

            byte[] decoded = Base64.getMimeDecoder().decode(req.get("content").getAsString());
            String newRaw = new String(decoded, StandardCharsets.UTF_8);
            String newCommitId = SyncVaultCrypto.sha256Hex(decoded).substring(0, 40);
            mockRepoContentStore.put(path, newRaw);
            mockRepoShaStore.put(path, newCommitId);

            exchange.getResponseHeaders().set("X-Gitlab-Last-Commit-Id", newCommitId);
            JsonObject resp = new JsonObject();
            resp.addProperty("file_path", "bovinishell-vault.json");
            resp.addProperty("branch", req.get("branch").getAsString());
            respondJson(exchange, existingCommit == null ? 201 : 200, resp.toString());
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
