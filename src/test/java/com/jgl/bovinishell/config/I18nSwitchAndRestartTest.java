package com.jgl.bovinishell.config;

import com.jgl.bovinishell.core.AppLifecycleManager;
import com.jgl.bovinishell.utils.I18nUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 语言热切换、资源包防劫持与生命周期重启引导机制自动化测试
 */
public class I18nSwitchAndRestartTest {
    private Locale originalLocale;

    @BeforeEach
    void setUp() {
        originalLocale = Locale.getDefault();
    }

    @AfterEach
    void tearDown() {
        I18nUtils.setLocale(Locale.of("zh", "CN"));
        AppLifecycleManager.setExitOnRestart(true);
    }

    @Test
    @DisplayName("测试语言动态切换至英文，资源包准确加载英文词条且不被中文包劫持")
    void testSwitchToEnglishLocale() {
        // 模拟中文环境
        Locale.setDefault(Locale.of("zh", "CN"));

        // 动态切为英文
        I18nUtils.setLocale(Locale.of("en", "US"));

        assertEquals(Locale.of("en", "US"), I18nUtils.getCurrentLocale());
        assertEquals("Cancel", I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        assertEquals("Restart Application", I18nUtils.getString(I18nKeys.SETTINGS_RESTART_TITLE));
        assertEquals("Restart Now", I18nUtils.getString(I18nKeys.SETTINGS_RESTART_NOW));
        assertEquals("Later", I18nUtils.getString(I18nKeys.SETTINGS_RESTART_LATER));
        assertTrue(I18nUtils.getString(I18nKeys.SETTINGS_DESC_LANGUAGE_RESTART).contains("Language settings"));

        // 验证标准 Locale.ENGLISH 与变体 en_GB 在中文环境下均能直接回退至根资源包 messages.properties，不发生中文劫持
        I18nUtils.setLocale(Locale.ENGLISH);
        assertEquals("Cancel", I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        I18nUtils.setLocale(Locale.of("en", "GB"));
        assertEquals("Cancel", I18nUtils.getString(I18nKeys.COMMON_CANCEL));

        // 即使 JVM 默认 Locale 在运行期被外部改回 zh_CN，reload 后英文环境仍不得被中文包劫持
        Locale.setDefault(Locale.of("zh", "CN"));
        I18nUtils.reload();
        assertEquals("Cancel", I18nUtils.getString(I18nKeys.COMMON_CANCEL));
    }

    @Test
    @DisplayName("测试语言动态切换至中文，资源包准确加载中文词条")
    void testSwitchToChineseLocale() {
        // 先切为英文
        I18nUtils.setLocale(Locale.of("en", "US"));

        // 再切为中文
        I18nUtils.setLocale(Locale.of("zh", "CN"));

        assertEquals(Locale.of("zh", "CN"), I18nUtils.getCurrentLocale());
        assertEquals("取消", I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        assertEquals("重启应用", I18nUtils.getString(I18nKeys.SETTINGS_RESTART_TITLE));
        assertEquals("立即重启", I18nUtils.getString(I18nKeys.SETTINGS_RESTART_NOW));
        assertEquals("稍后", I18nUtils.getString(I18nKeys.SETTINGS_RESTART_LATER));
        assertTrue(I18nUtils.getString(I18nKeys.SETTINGS_DESC_LANGUAGE_RESTART).contains("语言设置"));
        assertTrue(I18nUtils.getString(I18nKeys.SETTINGS_RESTART_MSG_THEME).contains("界面主题已更改"));
        assertTrue(I18nUtils.getString(I18nKeys.SETTINGS_RESTART_MSG_BOTH).contains("界面主题与语言设置已更改"));
    }

    @Test
    @DisplayName("测试在英文环境下验证主题与语言重启提示国际化资源词条")
    void testThemeAndLanguageRestartI18nInEnglish() {
        I18nUtils.setLocale(Locale.of("en", "US"));
        assertEquals("Restart Application", I18nUtils.getString(I18nKeys.SETTINGS_RESTART_TITLE));
        assertTrue(I18nUtils.getString(I18nKeys.SETTINGS_RESTART_MSG_THEME).contains("Theme setting has been changed"));
        assertTrue(I18nUtils.getString(I18nKeys.SETTINGS_RESTART_MSG_BOTH).contains("Theme and language settings have been changed"));
    }

    @Test
    @DisplayName("测试主题切换后点击应用实时热生效无需重启，并安全持久化切换的主题配置")
    void testThemeSwitchAppliesLiveWithoutRestartAndPersistsConfig() throws Exception {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            return;
        }
        AppLifecycleManager.setExitOnRestart(false);
        // 记录原始主题：本用例会把主题持久化为 Light，结束时必须原样还原，否则会泄漏到后续依赖默认深色主题的像素断言用例
        com.jgl.bovinishell.repository.ConfigRepository repo =
                com.jgl.bovinishell.core.AppContext.getService(com.jgl.bovinishell.repository.ConfigRepository.class);
        String originalTheme = repo.loadConfig().getTheme();
        com.jgl.bovinishell.utils.ThemeUtils.switchThemeLive(AppConstants.THEME_DARK, null);

        com.jgl.bovinishell.ui.dialog.SettingsDialog dialog = new com.jgl.bovinishell.ui.dialog.SettingsDialog(null);
        try {
            // 切换主题为 Light (索引 1)
            dialog.getThemeSelectBtn().setSelectedIndex(1);

            java.lang.reflect.Method saveMethod = com.jgl.bovinishell.ui.dialog.SettingsDialog.class.getDeclaredMethod("saveSettings");
            saveMethod.setAccessible(true);
            Object resObj = saveMethod.invoke(dialog);

            assertNotNull(resObj);
            assertTrue(resObj instanceof com.jgl.bovinishell.ui.dialog.SettingsDialog.SettingsSaveResult);
            com.jgl.bovinishell.ui.dialog.SettingsDialog.SettingsSaveResult res =
                    (com.jgl.bovinishell.ui.dialog.SettingsDialog.SettingsSaveResult) resObj;

            assertTrue(res.themeChanged(), "切换为 Light 后应识别为主题发生变更");
            assertFalse(res.restartNeeded(), "主题变更支持实时热生效，不应再弹出重启应用提示");
            assertFalse(com.jgl.bovinishell.utils.ThemeUtils.isDark(), "点击应用后当前运行期主题应已实时切换为浅色");

            // 验证已持久化至应用配置，确保下次启动同样保持新主题
            AppConfig savedCfg = repo.loadConfig();
            assertEquals(AppConstants.THEME_LIGHT, savedCfg.getTheme(), "持久化配置中的主题必须更新为 Light");
        } finally {
            dialog.dispose();
            restoreTheme(repo, originalTheme);
        }
    }

    /**
     * 还原运行期主题与持久化配置中的主题（未显式配置主题时按默认 Light 还原），并清除主题覆盖状态。
     */
    private static void restoreTheme(com.jgl.bovinishell.repository.ConfigRepository repo, String theme) {
        AppConfig restored = repo.loadConfig();
        restored.setTheme(theme != null ? theme : AppConstants.THEME_LIGHT);
        repo.saveConfig(restored);
        com.jgl.bovinishell.utils.ThemeUtils.switchThemeLive(restored.getTheme(), restored);
        com.jgl.bovinishell.utils.ThemeUtils.resetThemeOverride();
    }

    @Test
    @DisplayName("测试 AppLifecycleManager 在非退出测试模式下平滑执行重启准备")
    void testAppLifecycleManagerRestartSafety() {
        AppLifecycleManager.setExitOnRestart(false);
        assertFalse(AppLifecycleManager.isExitOnRestart());

        // 验证调用 restartApplication 不抛异常且不退出 JVM
        assertDoesNotThrow(AppLifecycleManager::restartApplication);
    }

    @Test
    @DisplayName("测试在英文环境下打开 SettingsDialog，标题与导航树展示为纯英文")
    void testSettingsDialogInEnglish() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JDialog");
        I18nUtils.setLocale(Locale.of("en", "US"));
        com.jgl.bovinishell.ui.dialog.SettingsDialog dialog = new com.jgl.bovinishell.ui.dialog.SettingsDialog(null);
        assertEquals("Settings", dialog.getTitle());
        assertEquals("Appearance & Behavior", I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCE_BEHAVIOR));
        dialog.dispose();
    }
}
