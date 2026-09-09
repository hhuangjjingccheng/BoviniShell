package com.jgl.bovinishell.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.model.ActiveSessionInfo;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ui.CommandEditorPanel;
import com.jgl.bovinishell.ui.TerminalSessionManager;
import com.jgl.bovinishell.utils.FontUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.JTabbedPane;
import java.io.File;
import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class SettingsFeatureVerificationTest {

    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    @Test
    @DisplayName("验证 AppConfig compactMode 字段默认值、赋值与 JSON 序列化")
    void testCompactModeConfigAndJsonSerialization() {
        AppConfig config = new AppConfig();
        assertFalse(config.isCompactMode(), "默认紧凑模式应为 false");

        config.setCompactMode(true);
        assertTrue(config.isCompactMode(), "设置紧凑模式后应为 true");

        String json = gson.toJson(config);
        assertTrue(json.contains("\"compactMode\": true"), "JSON 序列化中应包含 compactMode 字段");

        AppConfig deserialized = gson.fromJson(json, AppConfig.class);
        assertNotNull(deserialized);
        assertTrue(deserialized.isCompactMode(), "JSON 反序列化后 compactMode 应为 true");
    }

    @Test
    @DisplayName("验证 SSH 超时与保活周期配置读取与边界兜底")
    void testSshTimeoutAndKeepAliveConfig() {
        AppConfig config = new AppConfig();
        assertEquals(15, config.getSshTimeoutSeconds(), "默认超时时间应为 15 秒");
        assertEquals(30, config.getSshKeepAliveInterval(), "默认心跳周期应为 30 秒");

        config.setSshTimeoutSeconds(60);
        assertEquals(60, config.getSshTimeoutSeconds(), "自定义超时时间应生效");

        config.setSshKeepAliveInterval(120);
        assertEquals(120, config.getSshKeepAliveInterval(), "自定义心跳保活应生效");

        // 边界保护：小于等于 0 时自动兜底为默认值
        config.setSshTimeoutSeconds(0);
        assertEquals(15, config.getSshTimeoutSeconds(), "非法超时值应兜底");

        config.setSshKeepAliveInterval(-5);
        assertEquals(30, config.getSshKeepAliveInterval(), "非法心跳值应兜底");
    }

    @Test
    @DisplayName("验证 FontUtils.reloadFonts 能安全重置并重新初始化全局字体")
    void testFontUtilsReloadFonts() {
        assertDoesNotThrow(FontUtils::reloadFonts, "reloadFonts 执行不应抛出异常");
        assertNotNull(FontUtils.getUIFont(java.awt.Font.PLAIN, 13f), "重载后应能获取 UI 字体");
        assertNotNull(FontUtils.getTerminalFont(java.awt.Font.PLAIN, 13f), "重载后应能获取终端字体");
    }

    @Test
    @DisplayName("验证 TerminalSessionManager 活跃会话快照持久化、读取与清理机制")
    void testActiveSessionSnapshotPersistence() {
        TerminalModel model = new TerminalModel();
        JTabbedPane tabbedPane = new JTabbedPane();
        TerminalSessionManager manager = new TerminalSessionManager(model, tabbedPane, null);

        SessionConfig session1 = new SessionConfig();
        session1.setName("Prod-Gateway");
        session1.setHost("192.168.1.100");
        session1.setFolderName("default");

        TerminalTab tab1 = new TerminalTab(1, "Prod-Gateway", session1, null);
        model.addTabToFolder("default", tab1);

        List<ActiveSessionInfo> snapshots = manager.getActiveSessionSnapshots();
        assertEquals(1, snapshots.size(), "应捕获 1 个活跃会话快照");
        assertEquals(session1.getId(), snapshots.get(0).getSessionId());
        assertEquals("default", snapshots.get(0).getFolderName());
        assertEquals("Prod-Gateway", snapshots.get(0).getSessionName());

        // 保存快照
        manager.saveActiveSessionsSnapshot();
        File snapshotFile = new File(TerminalSessionManager.ACTIVE_SESSIONS_FILE);
        assertTrue(snapshotFile.exists(), "active_sessions.json 文件应存在");
        assertTrue(snapshotFile.length() > 0, "active_sessions.json 文件不应为空");

        // 清除快照
        manager.clearActiveSessionsSnapshot();
        assertFalse(snapshotFile.exists(), "clear 后快照文件应被安全移除");
    }

    @Test
    @DisplayName("验证 CommandEditorPanel 读取初始配置并通过 AppConfigChangedEvent 实时同步")
    void testCommandEditorPanelConfigSync() throws Exception {
        AppConfig config = AppConfigManager.loadConfig();
        boolean origClear = config.isClearAfterSend();
        boolean origCr = config.isAppendCR();

        CommandEditorPanel panel = new CommandEditorPanel(null);

        Field clearField = CommandEditorPanel.class.getDeclaredField("clearAfterSend");
        clearField.setAccessible(true);
        Field crField = CommandEditorPanel.class.getDeclaredField("appendCR");
        crField.setAccessible(true);

        assertEquals(origClear, clearField.get(panel), "初始 clearAfterSend 应与 AppConfig 一致");
        assertEquals(origCr, crField.get(panel), "初始 appendCR 应与 AppConfig 一致");

        // 模拟设置保存并派发配置变更事件
        AppConfig newConfig = new AppConfig();
        newConfig.setClearAfterSend(!origClear);
        newConfig.setAppendCR(!origCr);

        EventBusManager.post(new AppConfigChangedEvent(newConfig));

        // 等待 EDT 处理完成
        Thread.sleep(100);

        assertEquals(!origClear, clearField.get(panel), "事件派发后 clearAfterSend 应实时同步");
        assertEquals(!origCr, crField.get(panel), "事件派发后 appendCR 应实时同步");
    }
}
