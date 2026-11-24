package com.jgl.bovinishell.ui.dialog.settings;

import com.jgl.bovinishell.config.AppConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("设置中心全部 SettingsSection 子面板生命周期与配置回写全覆盖测试")
public class SettingsSectionsUiTest {

    @Test
    @DisplayName("验证 SystemGeneral / Keymap / JavaRuntime / ImportExport / About 面板的加载与回写契约")
    void testAllSettingsSectionPanelsContract() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            AppConfig config = new AppConfig();
            config.setConfirmExit(false);
            config.setRestoreActiveSessions(false);
            config.setJavaHome("/opt/test/jdk21");

            SystemGeneralSettingsPanel generalPanel = new SystemGeneralSettingsPanel();
            KeymapSettingsPanel keymapPanel = new KeymapSettingsPanel();
            JavaRuntimeSettingsPanel javaPanel = new JavaRuntimeSettingsPanel(null);
            ImportExportSettingsPanel importExportPanel = new ImportExportSettingsPanel(null);
            AboutSettingsPanel aboutPanel = new AboutSettingsPanel(null);

            List<SettingsSection> sections = List.of(
                    generalPanel, keymapPanel, javaPanel, importExportPanel, aboutPanel
            );

            for (SettingsSection section : sections) {
                assertNotNull(section.getCardKey(), "getCardKey() 不得返回 null");
                assertNotNull(section.createComponent(), "createComponent() 不得返回 null: " + section.getClass().getSimpleName());
                assertDoesNotThrow(() -> section.loadFromConfig(config));
                assertDoesNotThrow(() -> section.applyToConfig(config));
            }

            // 验证 SystemGeneralSettingsPanel 重置默认值契约
            generalPanel.resetDefaults();
            AppConfig resetTarget = new AppConfig();
            resetTarget.setConfirmExit(false);
            generalPanel.applyToConfig(resetTarget);
            assertTrue(resetTarget.isConfirmExit(), "恢复默认设置后退出二次确认应恢复为 true");
        });
    }
}
