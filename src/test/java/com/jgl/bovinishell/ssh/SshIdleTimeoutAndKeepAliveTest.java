package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.ui.dialog.settings.TerminalConnectionSettingsPanel;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.session.SessionHeartbeatController;
import org.apache.sshd.core.CoreModuleProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("SSH 保活心跳与自定义客户端空闲超时断连测试")
public class SshIdleTimeoutAndKeepAliveTest {

    @Test
    @DisplayName("AppConfig 空闲超时配置默认为 0（禁用），并正确裁剪上下边界")
    void testAppConfigIdleTimeoutBounds() {
        AppConfig config = new AppConfig();
        assertEquals(0, config.getSshIdleTimeoutMinutes(), "默认应禁用客户端 10 分钟空闲强踢");

        config.setSshIdleTimeoutMinutes(10);
        assertEquals(10, config.getSshIdleTimeoutMinutes());

        config.setSshIdleTimeoutMinutes(-5);
        assertEquals(0, config.getSshIdleTimeoutMinutes(), "负数应安全归零");

        config.setSshIdleTimeoutMinutes(9999);
        assertEquals(1440, config.getSshIdleTimeoutMinutes(), "超过 24 小时应封顶至 1440 分钟");
    }

    @Test
    @DisplayName("SshClientManager 在默认禁用空闲超时时应预置双向 keepalive@openssh.com 与 IDLE_TIMEOUT=0")
    void testSshClientManagerDefaultKeepAliveAndDisabledIdleTimeout() {
        SshClient client = SshClient.setUpDefaultClient();
        try {
            AppConfig config = new AppConfig();
            config.setSshKeepAliveInterval(45);
            config.setSshIdleTimeoutMinutes(0);

            SshClientManager.applyConnectionProperties(client, config);

            assertEquals(Duration.ZERO, CoreModuleProperties.IDLE_TIMEOUT.getRequired(client));
            assertEquals(Duration.ZERO, CoreModuleProperties.NIO2_READ_TIMEOUT.getRequired(client));
            assertEquals(Boolean.TRUE, CoreModuleProperties.SOCKET_KEEPALIVE.getRequired(client));
            assertEquals(Duration.ofSeconds(45), CoreModuleProperties.HEARTBEAT_INTERVAL.getRequired(client));
            assertEquals(SshClientManager.KEEPALIVE_REQUEST_NAME, CoreModuleProperties.HEARTBEAT_REQUEST.getRequired(client));
            assertEquals(SshClientManager.DEFAULT_HEARTBEAT_NO_REPLY_MAX, CoreModuleProperties.HEARTBEAT_NO_REPLY_MAX.getRequired(client));
        } finally {
            client.close(true);
        }
    }

    @Test
    @DisplayName("SshClientManager 在启用自定义空闲超时时应设置目标分钟数并避免双向回包重置空闲计时器")
    void testSshClientManagerCustomIdleTimeout() {
        SshClient client = SshClient.setUpDefaultClient();
        try {
            AppConfig config = new AppConfig();
            config.setSshKeepAliveInterval(30);
            config.setSshIdleTimeoutMinutes(25);

            SshClientManager.applyConnectionProperties(client, config);

            assertEquals(Duration.ofMinutes(25), CoreModuleProperties.IDLE_TIMEOUT.getRequired(client));
            assertEquals(Duration.ZERO, CoreModuleProperties.HEARTBEAT_INTERVAL.getRequired(client),
                    "启用空闲强踢时应关闭会触发 requestFailure 的全局请求心跳，改由会话级 SSH_MSG_IGNORE 单向保活");
        } finally {
            client.close(true);
        }
    }

    @Test
    @DisplayName("SshService 会话级心跳与空闲超时配置：禁用空闲超时用 NONE，启用空闲超时用 IGNORE 单向保活")
    void testSshServiceSessionHeartbeatAndIdleTimeoutConfiguration() {
        Map<String, Object> props = new HashMap<>();
        AtomicReference<SessionHeartbeatController.HeartbeatType> capturedType = new AtomicReference<>();
        AtomicReference<Duration> capturedInterval = new AtomicReference<>();

        ClientSession proxySession = (ClientSession) Proxy.newProxyInstance(
                ClientSession.class.getClassLoader(),
                new Class<?>[]{ClientSession.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getProperties":
                            return props;
                        case "getParentPropertyResolver":
                            return null;
                        case "setSessionHeartbeat":
                            capturedType.set((SessionHeartbeatController.HeartbeatType) args[0]);
                            capturedInterval.set((Duration) args[1]);
                            return null;
                        default:
                            return null;
                    }
                });

        // 场景 1：禁用空闲强踢（默认）
        SshService.configureSessionHeartbeatAndIdleTimeout(proxySession, Duration.ofSeconds(30), Duration.ZERO);
        assertEquals(Duration.ZERO, CoreModuleProperties.IDLE_TIMEOUT.getRequired(proxySession));
        assertEquals(Duration.ZERO, CoreModuleProperties.NIO2_READ_TIMEOUT.getRequired(proxySession));
        assertEquals(SessionHeartbeatController.HeartbeatType.NONE, capturedType.get());
        assertEquals(Duration.ZERO, capturedInterval.get());

        // 场景 2：自定义 15 分钟空闲强踢
        SshService.configureSessionHeartbeatAndIdleTimeout(proxySession, Duration.ofSeconds(60), Duration.ofMinutes(15));
        assertEquals(Duration.ofMinutes(15), CoreModuleProperties.IDLE_TIMEOUT.getRequired(proxySession));
        assertEquals(Duration.ZERO, CoreModuleProperties.NIO2_READ_TIMEOUT.getRequired(proxySession));
        assertEquals(SessionHeartbeatController.HeartbeatType.IGNORE, capturedType.get());
        assertEquals(Duration.ofSeconds(60), capturedInterval.get());
    }

    @Test
    @DisplayName("设置面板 TerminalConnectionSettingsPanel 支持预设值、自定义分钟数与恢复默认回写")
    void testTerminalConnectionSettingsPanelIdleTimeoutUiRoundTrip() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            TerminalConnectionSettingsPanel panel = new TerminalConnectionSettingsPanel();
            assertNotNull(panel.getIdleTimeoutSelectBtn());
            assertNotNull(panel.getCustomIdleTimeoutField());
            assertFalse(panel.getTimeoutSelectBtn().getTrailingUnitText().isBlank(),
                    "连接超时下拉框右侧应显示时间单位（秒 / sec）");
            assertFalse(panel.getKeepAliveSelectBtn().getTrailingUnitText().isBlank(),
                    "心跳保活下拉框右侧应显示时间单位（秒 / sec）");

            // 1. 加载预设值（10 分钟）并验证数值居中、单位右对齐展示（与连接超时/心跳保活一致）且不再标记 SSHD 默认
            AppConfig presetConfig = new AppConfig();
            presetConfig.setSshIdleTimeoutMinutes(10);
            panel.loadFromConfig(presetConfig);
            assertEquals(10, panel.getIdleTimeoutSelectBtn().getSelectedItem());
            assertEquals("10", panel.getIdleTimeoutSelectBtn().getText(),
                    "客户端空闲断开选择数值档位时，按钮中间应只显示数字，单位统一显示在右侧");
            assertFalse(panel.getIdleTimeoutSelectBtn().getTrailingUnitText().isBlank(),
                    "客户端空闲断开选择正整数档位时，右侧应显示单位（分钟 / min）");
            assertFalse(panel.getIdleTimeoutSelectBtn().getText().contains("SSHD"),
                    "10 分钟选项不应再标注为 SSHD 默认，SSHD 与客户端默认均为永不超时");

            AppConfig outPreset = new AppConfig();
            panel.applyToConfig(outPreset);
            assertEquals(10, outPreset.getSshIdleTimeoutMinutes());

            // 2. 加载自定义分钟数（25 分钟）
            AppConfig customConfig = new AppConfig();
            customConfig.setSshIdleTimeoutMinutes(25);
            panel.loadFromConfig(customConfig);
            assertEquals(TerminalConnectionSettingsPanel.IDLE_TIMEOUT_CUSTOM_SENTINEL,
                    panel.getIdleTimeoutSelectBtn().getSelectedItem());
            assertEquals("25", panel.getCustomIdleTimeoutField().getText());

            // 修改为 42 分钟并回写
            panel.getCustomIdleTimeoutField().setText("42");
            AppConfig outCustom = new AppConfig();
            panel.applyToConfig(outCustom);
            assertEquals(42, outCustom.getSshIdleTimeoutMinutes());

            // 3. 恢复默认设置应回到 0（禁用空闲强踢），此时右侧不显示多余单位
            panel.resetDefaults();
            assertEquals(0, panel.getIdleTimeoutSelectBtn().getSelectedItem());
            assertEquals("", panel.getIdleTimeoutSelectBtn().getTrailingUnitText(),
                    "永不超时选项右侧不应显示多余单位");
            AppConfig outReset = new AppConfig();
            outReset.setSshIdleTimeoutMinutes(30);
            panel.applyToConfig(outReset);
            assertEquals(0, outReset.getSshIdleTimeoutMinutes());
        });
    }
}
