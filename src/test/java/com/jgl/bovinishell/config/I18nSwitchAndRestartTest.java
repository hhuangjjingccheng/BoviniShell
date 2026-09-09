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

        // 验证标准 Locale.ENGLISH 与变体 en_GB 在中文环境下均能准确匹配 messages_en.properties，不发生中文劫持
        I18nUtils.setLocale(Locale.ENGLISH);
        assertEquals("Cancel", I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        I18nUtils.setLocale(Locale.of("en", "GB"));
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
        I18nUtils.setLocale(Locale.of("en", "US"));
        com.jgl.bovinishell.ui.dialog.SettingsDialog dialog = new com.jgl.bovinishell.ui.dialog.SettingsDialog(null);
        assertEquals("Settings", dialog.getTitle());
        assertEquals("Appearance & Behavior", I18nUtils.getString(I18nKeys.SETTINGS_TREE_APPEARANCE_BEHAVIOR));
        dialog.dispose();
    }
}
