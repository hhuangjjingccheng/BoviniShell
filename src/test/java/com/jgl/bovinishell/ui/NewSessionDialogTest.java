package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.NewNotificationEvent;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.dialog.NewSessionDialog;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.PasswordCrypto;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

public class NewSessionDialogTest {

    @BeforeAll
    static void setUp() {
        try {
            FlatMacDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    private void layoutRecursively(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container) {
                layoutRecursively((Container) child);
            }
        }
    }

    @Test
    @DisplayName("验证新建会话对话框各项视觉重构与功能设计")
    void testNewSessionDialogStylingAndComponents() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        NewSessionDialog dialog = new NewSessionDialog();
        dialog.setSize(480, 410);

        // 1. 验证 macOS / 顶层窗口无缝沉浸与透明标题栏设置
        JRootPane rootPane = dialog.getRootPane();
        assertNotNull(rootPane);
        if (MacWindowUtils.isMac()) {
            assertEquals(Boolean.TRUE, rootPane.getClientProperty("apple.awt.fullWindowContent"));
            assertEquals(Boolean.TRUE, rootPane.getClientProperty("apple.awt.transparentTitleBar"));
            assertEquals(Boolean.FALSE, rootPane.getClientProperty("apple.awt.windowTitleVisible"));
        }
        assertEquals(Boolean.FALSE, rootPane.getClientProperty(FlatClientProperties.TITLE_BAR_SHOW_TITLE));

        // 2. 验证标题标签为左对齐
        assertNotNull(dialog.getTitleLabel(), "应当存在自定义标题标签");
        assertEquals(dialog.getTitle(), dialog.getTitleLabel().getText());
        assertEquals(SwingConstants.LEFT, dialog.getTitleLabel().getHorizontalAlignment());

        // 3. 验证测试连接按钮存在且位于底部左侧对称位置
        JButton testBtn = dialog.getTestBtn();
        assertNotNull(testBtn, "应当存在测试连接按钮");
        assertEquals(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BTN_TEST), testBtn.getText());
        assertEquals("toolBarButton", testBtn.getClientProperty("JButton.buttonType"), "测试连接按钮应为 toolBarButton 风格，无实心灰底");

        // 4. 验证取消与保存按钮对齐设置按钮样式：取消为标准实体圆角按钮，保存为主操作 default 高亮按键
        JButton cancelBtn = dialog.getCancelBtn();
        JButton saveBtn = dialog.getSaveBtn();
        assertNotNull(cancelBtn);
        assertNotNull(saveBtn);
        assertNull(cancelBtn.getClientProperty("JButton.buttonType"), "取消按钮应为标准实体圆角按键风格");
        assertEquals("default", saveBtn.getClientProperty("JButton.buttonType"), "保存按钮应为 default 主要按键风格");

        // 5. 验证浏览按钮也为 toolBarButton 风格
        JButton browseBtn = dialog.getBrowseBtn();
        assertNotNull(browseBtn);
        assertEquals("toolBarButton", browseBtn.getClientProperty("JButton.buttonType"), "浏览按钮应为 toolBarButton 风格");

        // 6. 验证下拉框组件已应用输入框质感样式 (消除实心灰底按钮外观，兼容标准底色或微透水晶玻璃风)
        DropdownSelectButton<String> folderBtn = dialog.getFolderSelectBtn();
        DropdownSelectButton<String> authTypeBtn = dialog.getAuthTypeSelectBtn();
        assertNotNull(folderBtn);
        assertNotNull(authTypeBtn);
        assertNotNull(folderBtn.getClientProperty(FlatClientProperties.STYLE), "分类下拉框应设置输入框样式");
        String folderStyle = folderBtn.getClientProperty(FlatClientProperties.STYLE).toString();
        assertTrue(folderStyle.contains("$TextField.background") || folderStyle.contains("arc: 6"),
                "分类下拉框应采用 TextField.background 或微透水晶玻璃样式");
        String authStyle = authTypeBtn.getClientProperty(FlatClientProperties.STYLE).toString();
        assertTrue(authStyle.contains("$TextField.background") || authStyle.contains("arc: 6"),
                "认证方式下拉框应采用 TextField.background 或微透水晶玻璃样式");

        // 7. 执行布局与渲染并输出快照验证
        Container contentPane = dialog.getContentPane();
        contentPane.setSize(480, 410);
        layoutRecursively(contentPane);

        for (Component c : contentPane.getComponents()) {
            System.out.println("CP Child: " + c.getClass().getSimpleName() + " bounds=" + c.getBounds());
            if (c instanceof Container) {
                for (Component sub : ((Container)c).getComponents()) {
                    System.out.println("  Sub: " + sub.getClass().getSimpleName() + " bounds=" + sub.getBounds() + (sub instanceof JLabel ? " text=" + ((JLabel)sub).getText() : ""));
                }
            }
        }

        BufferedImage img = new BufferedImage(480, 410, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        contentPane.paint(g2);
        g2.dispose();

        File out = File.createTempFile("new_session_dialog_snapshot", ".png");
        out.deleteOnExit();
        ImageIO.write(img, "png", out);
        assertTrue(out.exists() && out.length() > 0, "应生成新对话框渲染快照");
    }

    @Test
    @DisplayName("验证下拉选择组件应用输入框质感样式（无灰底，边框/圆角/背景与文本框一致）")
    void testDropdownInputFieldStyleDefaults() {
        DropdownSelectButton<String> btn = new DropdownSelectButton<>(new String[]{"default", "prod"});
        assertNotNull(btn.getClientProperty(FlatClientProperties.STYLE));
        String style = btn.getClientProperty(FlatClientProperties.STYLE).toString();
        assertTrue(style.contains("background: $TextField.background"), "应继承输入框背景色");
        assertTrue(style.contains("borderColor: $Component.borderColor"), "应使用标准输入框边框颜色");
        assertTrue(style.contains("borderWidth: 1"), "边框宽度应为 1");
        assertTrue(style.contains("arc: 6"), "圆角弧度应为 6");
    }

    @Test
    @DisplayName("验证新建会话连接协议下拉选中后表单与按钮立即同步切换")
    void testProtocolDropdownImmediateSwitch() {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        NewSessionDialog dialog = new NewSessionDialog(null, null, "default");
        try {
            DropdownSelectButton<String> protocolBtn = dialog.getProtocolSelectBtn();
            assertNotNull(protocolBtn);

            // 1. 初始默认选中 SSH 远程连接 (index 0)
            assertEquals(0, protocolBtn.getSelectedIndex());
            assertTrue(dialog.getHostField().isVisible(), "SSH 模式下主机输入框应可见");
            assertTrue(dialog.getPortField().isVisible(), "SSH 模式下端口输入框应可见");
            assertTrue(dialog.getUsernameField().isVisible(), "SSH 模式下用户名输入框应可见");
            assertTrue(dialog.getAuthTypeSelectBtn().isVisible(), "SSH 模式下认证方式下拉框应可见");
            assertTrue(dialog.getJumpHostSelectBtn().isVisible(), "SSH 模式下跳板机下拉框应可见");
            assertTrue(dialog.getPortForwardBtn().isVisible(), "SSH 模式下端口转发按钮应可见");
            assertTrue(dialog.getTestBtn().isVisible(), "SSH 模式下左下角测试连接按钮应可见");
            assertFalse(dialog.getWorkingDirField().getParent().isVisible(), "SSH 模式下本地工作目录面板应隐藏");

            // 2. 切换至「本地终端」(index 1)，验证表单立即切换且保留测试连接按钮
            protocolBtn.setSelectedIndex(1);
            assertTrue(dialog.getWorkingDirField().getParent().isVisible(), "切换至本地终端后，工作目录面板必须立即显示");
            assertFalse(dialog.getHostField().isVisible(), "切换至本地终端后，主机输入框必须立即隐藏");
            assertFalse(dialog.getPortField().isVisible(), "切换至本地终端后，端口输入框必须立即隐藏");
            assertFalse(dialog.getUsernameField().isVisible(), "切换至本地终端后，用户名输入框必须立即隐藏");
            assertFalse(dialog.getAuthTypeSelectBtn().isVisible(), "切换至本地终端后，认证方式下拉框必须立即隐藏");
            assertFalse(dialog.getJumpHostSelectBtn().isVisible(), "切换至本地终端后，跳板机下拉框必须立即隐藏");
            assertFalse(dialog.getPortForwardBtn().isVisible(), "切换至本地终端后，端口转发按钮必须立即隐藏");
            assertTrue(dialog.getTestBtn().isVisible(), "本地终端模式下左下角测试连接按钮应保持可见");
            assertEquals("Local Terminal", dialog.getNameField().getText(), "切换至本地终端后应自动填充默认名称 Local Terminal");

            // 3. 从「本地终端」切换回「SSH 远程连接」(index 0)，验证表单立即恢复为 SSH 模式
            protocolBtn.setSelectedIndex(0);
            assertFalse(dialog.getWorkingDirField().getParent().isVisible(), "切回 SSH 后，工作目录面板必须立即隐藏");
            assertTrue(dialog.getHostField().isVisible(), "切回 SSH 后，主机输入框必须立即显示");
            assertTrue(dialog.getPortField().isVisible(), "切回 SSH 后，端口输入框必须立即显示");
            assertTrue(dialog.getUsernameField().isVisible(), "切回 SSH 后，用户名输入框必须立即显示");
            assertTrue(dialog.getAuthTypeSelectBtn().isVisible(), "切回 SSH 后，认证方式下拉框必须立即显示");
            assertTrue(dialog.getJumpHostSelectBtn().isVisible(), "切回 SSH 后，跳板机下拉框必须立即显示");
            assertTrue(dialog.getPortForwardBtn().isVisible(), "切回 SSH 后，端口转发按钮必须立即显示");
            assertTrue(dialog.getTestBtn().isVisible(), "切回 SSH 后，左下角测试连接按钮必须立即显示");
            assertEquals("", dialog.getNameField().getText(), "从本地终端切回 SSH 后，自动占位名 Local Terminal 应自动清空");

            // 4. 切换至「Docker 容器直连」(index 2)
            protocolBtn.setSelectedIndex(2);
            assertFalse(dialog.getWorkingDirField().getParent().isVisible());
            assertTrue(dialog.getHostField().isVisible(), "Docker 模式下容器名称/ID 输入框应可见");
            assertFalse(dialog.getPortField().isVisible(), "Docker 模式下端口输入框应隐藏");
            assertTrue(dialog.getUsernameField().isVisible(), "Docker 模式下执行用户输入框应可见");
            assertFalse(dialog.getAuthTypeSelectBtn().isVisible(), "Docker 模式下认证方式应隐藏");
            assertTrue(dialog.getTestBtn().isVisible(), "Docker 模式下左下角测试连接按钮应可见");
            assertEquals("Docker Container", dialog.getNameField().getText());

            // 5. 切换至「Kubernetes Pod 直连」(index 3)
            protocolBtn.setSelectedIndex(3);
            assertTrue(dialog.getHostField().isVisible(), "K8s 模式下 Pod 名称输入框应可见");
            assertTrue(dialog.getPortField().isVisible(), "K8s 模式下命名空间输入框应可见");
            assertEquals("default", dialog.getPortField().getText(), "K8s 模式下命名空间应默认填充 default");
            assertTrue(dialog.getUsernameField().isVisible(), "K8s 模式下容器名输入框应可见");
            assertTrue(dialog.getTestBtn().isVisible(), "K8s 模式下左下角测试连接按钮应可见");
            assertEquals("Kubernetes Pod", dialog.getNameField().getText());

            // 6. 切换至「串口调试」(index 4)、「VNC」(index 5) 与「RDP」(index 6)，测试连接按钮均应可见
            protocolBtn.setSelectedIndex(4);
            assertTrue(dialog.getTestBtn().isVisible(), "串口调试模式下测试连接按钮应可见");

            protocolBtn.setSelectedIndex(5);
            assertTrue(dialog.getTestBtn().isVisible(), "VNC 模式下测试连接按钮应可见");
            assertEquals("5900", dialog.getPortField().getText());

            protocolBtn.setSelectedIndex(6);
            assertTrue(dialog.getTestBtn().isVisible(), "RDP 模式下测试连接按钮应可见");
            assertEquals("3389", dialog.getPortField().getText());
        } finally {
            dialog.dispose();
        }
    }

    @Test
    @DisplayName("验证测试连接成功与失败结果均同步派发至右侧通知事件总线")
    void testPostTestConnectionNotification() {
        java.util.List<NotificationItem> received = new java.util.concurrent.CopyOnWriteArrayList<>();
        Object owner = new Object();
        EventBusManager.subscribeWeak(owner, NewNotificationEvent.class,
                e -> received.add(e.getItem()), EventBusManager.ThreadMode.BACKGROUND);

        SessionConfig cfg = new SessionConfig();
        cfg.setName("Prod-1");
        cfg.setHost("47.116.42.175");
        cfg.setPort(22);
        cfg.setUsername("root");

        NewSessionDialog.postTestConnectionNotification(cfg, true, null);
        NewSessionDialog.postTestConnectionNotification(cfg, false, "Auth failed");

        assertEquals(2, received.size(), "应收到成功与失败两条通知");

        NotificationItem okItem = received.get(0);
        assertEquals(NotificationItem.NotificationType.SUCCESS, okItem.getType());
        assertFalse(okItem.isSuppressExceptionDialog());
        assertTrue(okItem.getSubtitle().contains("root@47.116.42.175:22"));

        NotificationItem errItem = received.get(1);
        assertEquals(NotificationItem.NotificationType.ERROR, errItem.getType());
        assertTrue(errItem.isSuppressExceptionDialog(), "测试连接失败通知应抑制冗余 ExceptionDialog");
        assertTrue(errItem.getTitle().contains("root@47.116.42.175:22"));
        assertTrue(errItem.getSubtitle().contains("Auth failed"));
        assertNotNull(owner);
    }

    @Test
    @DisplayName("验证 RDP 测试连接探活：合法 TPKT/X.224 响应通过，非 RDP 协议响应拒绝")
    void testProbeRdpEndpointHandshake() throws Exception {
        try (java.net.ServerSocket validRdp = new java.net.ServerSocket(0, 2, java.net.InetAddress.getByName("127.0.0.1"));
             java.net.ServerSocket invalidProto = new java.net.ServerSocket(0, 2, java.net.InetAddress.getByName("127.0.0.1"))) {

            Thread validThread = Thread.ofVirtual().start(() -> {
                try (java.net.Socket s = validRdp.accept()) {
                    s.getInputStream().readNBytes(19);
                    // 标准 TPKT v3 + X.224 Connection Confirm 响应头
                    s.getOutputStream().write(new byte[]{0x03, 0x00, 0x00, 0x0B, 0x06, (byte) 0xD0, 0x00, 0x00, 0x12, 0x34, 0x00});
                    s.getOutputStream().flush();
                } catch (Exception ignored) {
                }
            });

            Thread invalidThread = Thread.ofVirtual().start(() -> {
                try (java.net.Socket s = invalidProto.accept()) {
                    s.getOutputStream().write("HTTP/1.1 200 OK\r\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                    s.getOutputStream().flush();
                } catch (Exception ignored) {
                }
            });

            assertDoesNotThrow(() -> NewSessionDialog.probeRdpEndpoint("127.0.0.1", validRdp.getLocalPort(), 3000));
            assertThrows(java.io.IOException.class,
                    () -> NewSessionDialog.probeRdpEndpoint("127.0.0.1", invalidProto.getLocalPort(), 3000));

            validThread.join(2000);
            invalidThread.join(2000);
        }
    }

    @Test
    @DisplayName("验证 RDP 默认分辨率为 1600x1080 且仅在选择 RDP 时展示原生客户端依赖提示")
    void testRdpDefaultResolutionAndClientHintVisibility() throws Exception {
        assertEquals("1600x1080", new SessionConfig().getRdpResolution(),
                "SessionConfig 默认 RDP 分辨率应为 1600x1080");
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            NewSessionDialog dialog = new NewSessionDialog(null, null, null);
            try {
                Field protoField = NewSessionDialog.class.getDeclaredField("protocolSelectBtn");
                protoField.setAccessible(true);
                @SuppressWarnings("unchecked")
                DropdownSelectButton<String> protoBtn = (DropdownSelectButton<String>) protoField.get(dialog);

                Field resField = NewSessionDialog.class.getDeclaredField("desktopResolutionSelectBtn");
                resField.setAccessible(true);
                @SuppressWarnings("unchecked")
                DropdownSelectButton<String> resBtn = (DropdownSelectButton<String>) resField.get(dialog);

                Field hintPanelField = NewSessionDialog.class.getDeclaredField("rdpClientHintPanel");
                hintPanelField.setAccessible(true);
                JComponent hintPanel = (JComponent) hintPanelField.get(dialog);

                Field hintAreaField = NewSessionDialog.class.getDeclaredField("rdpClientHintArea");
                hintAreaField.setAccessible(true);
                JTextArea hintArea = (JTextArea) hintAreaField.get(dialog);

                // 默认 SSH 时隐藏提示
                assertFalse(hintPanel.isVisible(), "SSH 协议下不应显示 RDP 客户端提示");

                // 切换至 VNC 时隐藏提示
                protoBtn.setSelectedIndex(5);
                assertFalse(hintPanel.isVisible(), "VNC 协议下不应显示 RDP 客户端提示");

                // 切换至 RDP 时显示提示且默认分辨率为 1600x1080
                protoBtn.setSelectedIndex(6);
                assertTrue(hintPanel.isVisible(), "RDP 协议下必须显示原生客户端依赖提示");
                assertEquals("1600x1080", resBtn.getSelectedItem(), "新建 RDP 会话默认分辨率应选中 1600x1080");
                assertTrue(hintArea.getText().contains("Windows App"), "提示应包含 Windows App 说明");
                assertTrue(hintArea.getText().contains("FreeRDP"), "提示应包含 FreeRDP 说明");

                // 验证右侧贴边滚动容器配置及切换 RDP 时首行顶部间距不被挤压
                JScrollPane sp = dialog.getFormScrollPane();
                assertNotNull(sp, "表单区域应由贴边 JScrollPane 承载");
                assertEquals(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER, sp.getHorizontalScrollBarPolicy());
                assertEquals(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, sp.getVerticalScrollBarPolicy());
                assertTrue(sp.getViewport().getView() instanceof Scrollable);
                Scrollable scrollable = (Scrollable) sp.getViewport().getView();
                assertTrue(scrollable.getScrollableTracksViewportWidth());
                assertFalse(scrollable.getScrollableTracksViewportHeight());

                dialog.setSize(480, 510);
                Container cp = dialog.getContentPane();
                cp.setSize(480, 510);
                protoBtn.setSelectedIndex(0);
                layoutRecursively(cp);
                int sshProtoY = protoBtn.getY();

                protoBtn.setSelectedIndex(6);
                layoutRecursively(cp);
                int rdpProtoY = protoBtn.getY();
                assertEquals(sshProtoY, rdpProtoY, "切换至 RDP 后顶部行位置必须与 SSH 保持一致，严禁顶部被挤压");
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            } finally {
                dialog.dispose();
            }
        });
    }

    @Test
    @DisplayName("验证密码输入框内置眼睛图标按钮：默认掩码显示，点击切换明文/掩码且高度与普通文本框一致")
    void testPasswordRevealEyeToggle() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        SwingUtilities.invokeAndWait(() -> {
            SessionConfig existing = new SessionConfig();
            existing.setName("192.168.20.230");
            existing.setHost("192.168.20.230");
            existing.setPort(22);
            existing.setUsername("root");
            existing.setPassword("s3cr3tP@ss");

            NewSessionDialog dialog = new NewSessionDialog(null, existing, "default");
            try {
                JPasswordField pwdField = dialog.getPasswordField();
                JButton eyeBtn = dialog.getPasswordRevealBtn();
                assertNotNull(pwdField, "应当存在密码输入框");
                assertNotNull(eyeBtn, "应当存在密码显隐眼睛图标按钮");
                assertSame(eyeBtn, pwdField.getClientProperty(FlatClientProperties.TEXT_FIELD_TRAILING_COMPONENT),
                        "眼睛图标按钮应通过 FlatLaf TRAILING_COMPONENT 内嵌在密码输入框右侧");
                assertFalse(eyeBtn.isFocusable(), "眼睛图标按钮不应抢占输入框焦点");
                assertEquals("toolBarButton", eyeBtn.getClientProperty("JButton.buttonType"));
                assertTrue(eyeBtn.getInsets().right > eyeBtn.getInsets().left + 3,
                        "眼睛图标右侧内边距应明显大于左侧，避免图标紧贴密码框右边框: insets=" + eyeBtn.getInsets());
                assertTrue(eyeBtn.getInsets().right >= 10,
                        "眼睛图标距密码框右边缘应至少保留 10px 留白: insets=" + eyeBtn.getInsets());

                // 高度应与普通文本框完全一致
                assertEquals(dialog.getUsernameField().getPreferredSize().height,
                        pwdField.getPreferredSize().height,
                        "密码输入框挂载内嵌眼睛图标后高度应与普通文本框一致");

                // 初始状态为掩码隐藏
                char defaultEcho = pwdField.getEchoChar();
                assertNotEquals((char) 0, defaultEcho, "初始状态下密码应为掩码显示");
                assertEquals(I18nUtils.getString(I18nKeys.INDEX_DIALOG_PASSWORD_SHOW), eyeBtn.getToolTipText());
                assertEquals("s3cr3tP@ss", new String(pwdField.getPassword()));

                // 第一次点击：切换为明文可见
                eyeBtn.doClick();
                assertEquals((char) 0, pwdField.getEchoChar(), "点击眼睛图标后应切换为明文显示");
                assertEquals(I18nUtils.getString(I18nKeys.INDEX_DIALOG_PASSWORD_HIDE), eyeBtn.getToolTipText());
                assertEquals("s3cr3tP@ss", new String(pwdField.getPassword()));

                // 第二次点击：恢复为掩码隐藏
                eyeBtn.doClick();
                assertEquals(defaultEcho, pwdField.getEchoChar(), "再次点击眼睛图标后应恢复掩码显示");
                assertEquals(I18nUtils.getString(I18nKeys.INDEX_DIALOG_PASSWORD_SHOW), eyeBtn.getToolTipText());
            } finally {
                dialog.dispose();
            }
        });
    }

    @Test
    @DisplayName("验证私钥口令输入框仅在 SSH+私钥文件 模式下显示，支持回填与眼睛图标显隐切换")
    void testKeyPassphraseFieldVisibilityAndToggle() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        SwingUtilities.invokeAndWait(() -> {
            SessionConfig existing = new SessionConfig();
            existing.setName("GCP-VM");
            existing.setProtocol(SessionConfig.PROTOCOL_SSH);
            existing.setHost("127.0.0.1");
            existing.setPort(22);
            existing.setUsername("gcp-vm");
            existing.setPrivateKeyPath("/Users/test/.ssh/id_ed25519_gcp");
            existing.setPrivateKeyPassphrase("KeyPass#2026");

            NewSessionDialog dialog = new NewSessionDialog(null, existing, "default");
            try {
                JPasswordField kpField = dialog.getKeyPassphraseField();
                JButton kpEyeBtn = dialog.getKeyPassphraseRevealBtn();
                assertNotNull(kpField);
                assertNotNull(kpEyeBtn);

                // 私钥文件模式下显示并回填口令
                assertEquals(1, dialog.getAuthTypeSelectBtn().getSelectedIndex());
                assertTrue(kpField.isVisible(), "SSH 私钥文件模式下应展示私钥口令输入框");
                assertEquals("KeyPass#2026", new String(kpField.getPassword()));
                assertTrue(kpEyeBtn.getInsets().right >= 10,
                        "私钥口令眼睛图标距右边框应至少保留 10px 留白: insets=" + kpEyeBtn.getInsets());

                // 眼睛图标切换显隐
                char defaultEcho = kpField.getEchoChar();
                assertNotEquals((char) 0, defaultEcho);
                kpEyeBtn.doClick();
                assertEquals((char) 0, kpField.getEchoChar());
                kpEyeBtn.doClick();
                assertEquals(defaultEcho, kpField.getEchoChar());

                // 切回密码模式时隐藏私钥口令行
                dialog.getAuthTypeSelectBtn().setSelectedIndex(0);
                assertFalse(kpField.isVisible(), "切回密码认证模式后应隐藏私钥口令输入框");

                // 再切回私钥文件模式重新显示
                dialog.getAuthTypeSelectBtn().setSelectedIndex(1);
                assertTrue(kpField.isVisible());

                // 切换至本地终端协议时隐藏私钥口令行
                dialog.getProtocolSelectBtn().setSelectedIndex(1);
                assertFalse(kpField.isVisible(), "非 SSH 协议下应隐藏私钥口令输入框");
            } finally {
                dialog.dispose();
            }
        });
    }

    @Test
    @DisplayName("验证编辑会话「浏览...」菜单与 SSH 密钥管理联动：可直选托管密钥并自动回填路径与加密口令")
    void testBrowseMenuLinksWithKeyManager() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        SwingUtilities.invokeAndWait(() -> {
            NewSessionDialog dialog = new NewSessionDialog(null, null, "default");
            try {
                dialog.getAuthTypeSelectBtn().setSelectedIndex(1);

                KeyConfig k1 = new KeyConfig("测试", "/Users/demo/.ssh/id_ed25519_gcp");
                k1.setEncryptedPassphrase(PasswordCrypto.encrypt("ManagedKeyPass!1"));
                KeyConfig k2 = new KeyConfig("生产堡垒机", "/Users/demo/.ssh/id_rsa_prod");

                JPopupMenu menu = dialog.buildPrivateKeyBrowseMenu(java.util.List.of(k1, k2));
                // 结构：标题头 + 2 个托管密钥 + 分割线 + 从本地文件浏览
                assertEquals(5, menu.getComponentCount(), "联动菜单应包含标题、托管密钥项、分割线与本地浏览项");

                JMenuItem firstKeyItem = (JMenuItem) menu.getComponent(1);
                assertTrue(firstKeyItem.getText().contains("测试"));
                assertEquals("/Users/demo/.ssh/id_ed25519_gcp", firstKeyItem.getToolTipText());

                firstKeyItem.doClick();
                assertEquals("/Users/demo/.ssh/id_ed25519_gcp", dialog.getKeyFilePathField().getText());
                assertEquals("ManagedKeyPass!1", new String(dialog.getKeyPassphraseField().getPassword()));

                JMenuItem localBrowseItem = (JMenuItem) menu.getComponent(4);
                assertEquals(I18nUtils.getString(I18nKeys.INDEX_DIALOG_BROWSE_LOCAL_FILE), localBrowseItem.getText());
            } finally {
                dialog.dispose();
            }
        });
    }
}
