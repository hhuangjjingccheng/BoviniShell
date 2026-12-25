package com.jgl.bovinishell.sync;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.impl.JsonConfigRepository;
import com.jgl.bovinishell.sync.model.CloudSyncProviderType;
import com.jgl.bovinishell.ui.FarLeftBarPanel;
import com.jgl.bovinishell.ui.sync.CloudSyncSidePanel;
import com.jgl.bovinishell.utils.I18nUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("云端同步未配置时左侧 Git Log & Commit 导航守卫与拦截单元测试")
public class CloudSyncNavGuardTest {

    @TempDir
    Path tempDir;

    private ConfigRepository configRepository;

    @BeforeEach
    void setUp() {
        FarLeftBarPanel.setPromptDialogEnabled(false);
        String testDataDir = tempDir.toAbsolutePath().toString();
        File configFile = tempDir.resolve("app_config.json").toFile();
        JsonFileDataStorageService storage = new JsonFileDataStorageService(configFile.getAbsolutePath());
        configRepository = new JsonConfigRepository(storage);

        Injector testInjector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bindConstant().annotatedWith(Names.named("app.data.dir")).to(testDataDir);
                bind(DataStorageService.class).toInstance(storage);
                bind(ConfigRepository.class).toInstance(configRepository);
            }
        });
        AppContext.setInjectorForTesting(testInjector);
    }

    @AfterEach
    void tearDown() {
        FarLeftBarPanel.setPromptDialogEnabled(true);
        I18nUtils.setLocale(Locale.of("zh", "CN"));
        AppContext.shutdown();
    }

    @Test
    @DisplayName("测试 CloudSyncConfig#isConfigured 对各类存储后端的配置完整性校验")
    void testCloudSyncConfigIsConfiguredLogic() {
        CloudSyncConfig cfg = new CloudSyncConfig();
        // 1. 默认未启用
        assertFalse(cfg.isEnabled());
        assertFalse(cfg.isConfigured(), "未启用时必须判定为未配置");

        // 2. 启用但空配置
        cfg.setEnabled(true);
        cfg.setProviderTypeEnum(CloudSyncProviderType.GITHUB_REPO);
        assertFalse(cfg.isConfigured(), "未填写 Token 和仓库信息时必须判定为未配置");

        // 3. GitHub Repo 模式：Token + Repo 完整
        cfg.setAccessTokenPlain("ghp_test_token_123456");
        cfg.setRepoOwner("hhuangjjingccheng");
        cfg.setRepoName("vps");
        assertTrue(cfg.isConfigured(), "GitHub Repo 模式配置完整时应判定为已配置");

        // 4. Git Native 模式
        cfg.setProviderTypeEnum(CloudSyncProviderType.GIT_NATIVE);
        cfg.setGitRemoteUrl("");
        assertFalse(cfg.isConfigured(), "Git Native 模式未填 remote URL 应判定为未配置");
        cfg.setGitRemoteUrl("https://github.com/user/repo.git");
        assertTrue(cfg.isConfigured(), "Git Native 模式填写 remote URL 应判定为已配置");

        // 5. Gist 模式：需要 Token 与主密码
        cfg.setProviderTypeEnum(CloudSyncProviderType.GITHUB_GIST);
        cfg.setAccessTokenPlain("ghp_test_token_123456");
        cfg.setMasterPasswordPlain("");
        assertFalse(cfg.isConfigured(), "Gist 模式未设置同步主密码应判定为未配置");
        cfg.setMasterPasswordPlain("TestMasterPass123!");
        assertTrue(cfg.isConfigured(), "Gist 模式设置了 Token 与主密码应判定为已配置");

        // 6. 即使尚未手动勾选启用开关，只要后端关键连接凭据已完整配置，依然判定为已配置（允许打开 Git Log & Commit 面板）
        cfg.setEnabled(false);
        assertTrue(cfg.isConfigured(), "后端凭据已完整配置时，即使未手动勾选启用开关也应判定为已配置");

        // 7. 清空关键凭据后才判定为未配置
        cfg.setAccessTokenPlain("");
        assertFalse(cfg.isConfigured(), "清空关键连接凭据后必须判定为未配置");
    }

    @Test
    @DisplayName("测试用户在设置面板填写完整凭据并应用或拉取后，自动联动启用开关且允许打开 Git 面板")
    void testSettingsPanelAutoEnablesWhenCredentialsConfigured() {
        com.jgl.bovinishell.ui.sync.CloudSyncSettingsPanel panel =
                new com.jgl.bovinishell.ui.sync.CloudSyncSettingsPanel(null);
        AppConfig appConfig = new AppConfig();
        panel.loadFromConfig(appConfig);
        assertFalse(panel.getEnabledCheckBox().isSelected(), "初始空白配置下启用复选框应未勾选");

        // 模拟用户选择 GitHub 私有 Git 仓库并填写 Token、远端 URL、所属者与仓库名，未手动点击顶部启用复选框
        panel.getProviderSelectBtn().setSelectedItem(CloudSyncProviderType.GITHUB_REPO);
        panel.getRepoTokenField().setText("ghp_real_user_pat_token_999");
        panel.getRepoRemoteUrlField().setText("https://github.com/hhuangjjingccheng/vps.git");
        panel.getRepoOwnerField().setText("hhuangjjingccheng");
        panel.getRepoNameField().setText("vps");
        panel.getRepoBranchField().setText("main");

        panel.applyToConfig(appConfig);

        assertTrue(panel.getEnabledCheckBox().isSelected(), "填写完整凭据并应用后应自动勾选启用复选框");
        assertTrue(appConfig.getCloudSync().isEnabled(), "配置实体的 enabled 应自动设为 true");
        assertTrue(appConfig.getCloudSync().isConfigured(), "配置实体应判定为已配置");

        configRepository.saveConfig(appConfig);
        FarLeftBarPanel farLeft = new FarLeftBarPanel();
        assertTrue(farLeft.isCloudSyncConfigured(), "左侧导航栏应识别为已配置");
    }

    @Test
    @DisplayName("测试未配置云端同步时，点击左侧 Git Commit 与 Git Log 图标被拦截且不派发切换事件")
    void testFarLeftBarPanelInterceptsClickWhenUnconfigured() {
        AppConfig appConfig = new AppConfig();
        appConfig.getCloudSync().setEnabled(false);
        configRepository.saveConfig(appConfig);

        FarLeftBarPanel farLeft = new FarLeftBarPanel();
        assertFalse(farLeft.isCloudSyncConfigured(), "读取的云端同步配置应为未配置");

        AtomicReference<ToggleToolWindowEvent> capturedEvent = new AtomicReference<>();
        EventBusManager.Subscription sub = EventBusManager.subscribe(
                ToggleToolWindowEvent.class,
                capturedEvent::set,
                EventBusManager.ThreadMode.BACKGROUND
        );

        try {
            // 尝试触发 CloudSync
            farLeft.handleToolWindowToggle("CloudSync");
            assertNull(capturedEvent.get(), "未配置云端同步时不得派发 ToggleToolWindowEvent('CloudSync')");

            // 尝试触发 GitLog
            farLeft.handleToolWindowToggle("GitLog");
            assertNull(capturedEvent.get(), "未配置云端同步时不得派发 ToggleToolWindowEvent('GitLog')");

            // 验证未受影响的其他图标依然正常派发
            farLeft.handleToolWindowToggle("Explorer");
            assertNotNull(capturedEvent.get(), "Explorer 面板应正常派发");
            assertEquals("Explorer", capturedEvent.get().getToolWindowId());
        } finally {
            sub.unsubscribe();
        }
    }

    @Test
    @DisplayName("测试正确配置并启用云端同步后，左侧 Git Commit 与 Git Log 允许正常点击并打开")
    void testFarLeftBarPanelPermitsToggleWhenConfigured() {
        AppConfig appConfig = new AppConfig();
        CloudSyncConfig syncCfg = appConfig.getCloudSync();
        syncCfg.setEnabled(true);
        syncCfg.setProviderTypeEnum(CloudSyncProviderType.GITHUB_REPO);
        syncCfg.setAccessTokenPlain("ghp_valid_token_xyz");
        syncCfg.setRepoOwner("user");
        syncCfg.setRepoName("repo");
        configRepository.saveConfig(appConfig);

        FarLeftBarPanel farLeft = new FarLeftBarPanel();
        assertTrue(farLeft.isCloudSyncConfigured(), "读取的云端同步配置应为已配置");

        AtomicReference<ToggleToolWindowEvent> capturedEvent = new AtomicReference<>();
        EventBusManager.Subscription sub = EventBusManager.subscribe(
                ToggleToolWindowEvent.class,
                capturedEvent::set,
                EventBusManager.ThreadMode.BACKGROUND
        );

        try {
            // 点击 CloudSync
            farLeft.handleToolWindowToggle("CloudSync");
            assertNotNull(capturedEvent.get());
            assertEquals("CloudSync", capturedEvent.get().getToolWindowId());

            capturedEvent.set(null);
            // 点击 GitLog
            farLeft.handleToolWindowToggle("GitLog");
            assertNotNull(capturedEvent.get());
            assertEquals("GitLog", capturedEvent.get().getToolWindowId());
        } finally {
            sub.unsubscribe();
        }
    }

    @Test
    @DisplayName("测试未配置状态下悬浮提示 ToolTip 包含 '(未配置)' 状态标识")
    void testFarLeftBarPanelTooltipReflectsUnconfiguredState() {
        AppConfig appConfig = new AppConfig();
        appConfig.getCloudSync().setEnabled(false);
        configRepository.saveConfig(appConfig);

        FarLeftBarPanel farLeft = new FarLeftBarPanel();
        assertFalse(farLeft.isCloudSyncConfigured());

        String cloudSyncTip = farLeft.getCloudSyncIcon().getToolTipText();
        String gitLogTip = farLeft.getGitLogIcon().getToolTipText();

        assertNotNull(cloudSyncTip);
        assertNotNull(gitLogTip);
        assertTrue(cloudSyncTip.contains("未配置") || cloudSyncTip.contains("Not Configured"),
                "CloudSync 图标 ToolTip 必须提示未配置: " + cloudSyncTip);
        assertTrue(gitLogTip.contains("未配置") || gitLogTip.contains("Not Configured"),
                "GitLog 图标 ToolTip 必须提示未配置: " + gitLogTip);
    }

    @Test
    @DisplayName("验证 Commit / Commit and Push 成功提示仅截取提交信息前 6 字并以 ... 替代超出部分")
    void testCommitSuccessPreviewTruncatesAfterSixChars() {
        assertEquals("更新配置", CloudSyncSidePanel.formatCommitMessagePreview("更新配置"));
        assertEquals("修复中文同步", CloudSyncSidePanel.formatCommitMessagePreview("修复中文同步"));
        assertEquals("修复中文文件...", CloudSyncSidePanel.formatCommitMessagePreview("修复中文文件名同步问题\n补充细节说明"));
        assertEquals("chore(...", CloudSyncSidePanel.formatCommitMessagePreview("  chore(sync): update sessions.json  "));
        assertEquals("", CloudSyncSidePanel.formatCommitMessagePreview("   \n  "));

        I18nUtils.setLocale(Locale.of("zh", "CN"));
        assertEquals("提交成功：修复中文文件...",
                CloudSyncSidePanel.formatCommitSuccessMessage(false, "修复中文文件名同步问题"));
        assertEquals("提交并推送成功：修复中文文件...",
                CloudSyncSidePanel.formatCommitSuccessMessage(true, "修复中文文件名同步问题"));
        assertEquals("提交成功：更新配置",
                CloudSyncSidePanel.formatCommitSuccessMessage(false, "更新配置"));

        I18nUtils.setLocale(Locale.ENGLISH);
        assertEquals("Committed: chore(...",
                CloudSyncSidePanel.formatCommitSuccessMessage(false, "chore(sync): update config"));
        assertEquals("Committed & Pushed: chore(...",
                CloudSyncSidePanel.formatCommitSuccessMessage(true, "chore(sync): update config"));
    }
}
