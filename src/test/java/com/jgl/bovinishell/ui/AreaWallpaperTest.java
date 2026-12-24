package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.repository.ConfigRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 针对多工作区域背景壁纸（资源管理器、系统信息/通知、SFTP/命令编辑器、终端）的全面单元测试与集成测试。
 */
public class AreaWallpaperTest {

    private AppConfig backupConfig;

    @BeforeEach
    public void setUp() {
        // 区域壁纸的像素与对比度断言以默认深色主题为基准，显式固定主题，避免受其他用例遗留的主题状态影响
        com.jgl.bovinishell.utils.ThemeUtils.setCurrentThemeOverride(com.jgl.bovinishell.config.AppConstants.THEME_DARK);

        AppConfig config = AppContext.getService(ConfigRepository.class).loadConfig();
        // 备份配置
        backupConfig = new AppConfig();
        backupConfig.setExplorerBackgroundImagePath(config.getExplorerBackgroundImagePath());
        backupConfig.setExplorerBackgroundOpacity(config.getExplorerBackgroundOpacity());
        backupConfig.setExplorerBackgroundStyle(config.getExplorerBackgroundStyle());

        backupConfig.setSystemInfoBackgroundImagePath(config.getSystemInfoBackgroundImagePath());
        backupConfig.setSystemInfoBackgroundOpacity(config.getSystemInfoBackgroundOpacity());
        backupConfig.setSystemInfoBackgroundStyle(config.getSystemInfoBackgroundStyle());

        backupConfig.setSftpBackgroundImagePath(config.getSftpBackgroundImagePath());
        backupConfig.setSftpBackgroundOpacity(config.getSftpBackgroundOpacity());
        backupConfig.setSftpBackgroundStyle(config.getSftpBackgroundStyle());

        backupConfig.setTerminalBackgroundImagePath(config.getTerminalBackgroundImagePath());
        backupConfig.setTerminalBackgroundOpacity(config.getTerminalBackgroundOpacity());
        backupConfig.setTerminalBackgroundStyle(config.getTerminalBackgroundStyle());

        backupConfig.setDialogBackgroundImagePath(config.getDialogBackgroundImagePath());
        backupConfig.setDialogBackgroundOpacity(config.getDialogBackgroundOpacity());
        backupConfig.setDialogBackgroundStyle(config.getDialogBackgroundStyle());

        backupConfig.setPopupMenuBackgroundImagePath(config.getPopupMenuBackgroundImagePath());
        backupConfig.setPopupMenuBackgroundOpacity(config.getPopupMenuBackgroundOpacity());
        backupConfig.setPopupMenuBackgroundStyle(config.getPopupMenuBackgroundStyle());

        backupConfig.setFloatingPopoverBackgroundImagePath(config.getFloatingPopoverBackgroundImagePath());
        backupConfig.setFloatingPopoverBackgroundOpacity(config.getFloatingPopoverBackgroundOpacity());
        backupConfig.setFloatingPopoverBackgroundStyle(config.getFloatingPopoverBackgroundStyle());
    }

    @AfterEach
    public void tearDown() {
        if (backupConfig != null) {
            AppConfig config = AppContext.getService(ConfigRepository.class).loadConfig();
            for (AreaType area : AreaType.values()) {
                config.setAreaBackgroundImagePath(area, backupConfig.getAreaBackgroundImagePath(area));
                config.setAreaBackgroundOpacity(area, backupConfig.getAreaBackgroundOpacity(area));
                config.setAreaBackgroundStyle(area, backupConfig.getAreaBackgroundStyle(area));
                AreaWallpaperRenderer.forArea(area).reloadWallpaperConfig();
            }
            AppContext.getService(ConfigRepository.class).saveConfig(config);
        }
        com.jgl.bovinishell.utils.ThemeUtils.resetThemeOverride();
    }

    @Test
    public void testAllTableHeadersTransparency() throws Exception {
        com.jgl.bovinishell.utils.ThemeUtils.initLookAndFeel();
        SwingUtilities.invokeAndWait(() -> {
            // 1. 本地文件列表 (LocalFileBrowserWidget)
            LocalFileBrowserWidget localWidget = new LocalFileBrowserWidget();
            localWidget.setSize(600, 400);
            localWidget.doLayout();

            JScrollPane localSp = null;
            for (Component c : localWidget.getComponents()) {
                if (c instanceof JScrollPane) {
                    localSp = (JScrollPane) c;
                }
            }
            assertNotNull(localSp);
            assertNotNull(localSp.getColumnHeader());
            assertFalse(localSp.getColumnHeader().isOpaque(), "LocalFileBrowserWidget 的 columnHeader 必须是非不透明的");

            BufferedImage localImg = new BufferedImage(600, 400, BufferedImage.TYPE_INT_ARGB);
            Graphics2D gLocal = localImg.createGraphics();
            localWidget.paint(gLocal);
            gLocal.dispose();

            int headerY = localWidget.getComponent(0).getHeight() + 5;
            int localHeaderAlpha = (localImg.getRGB(50, headerY) >> 24) & 0xff;
            assertEquals(0, localHeaderAlpha, "LocalFileBrowserWidget 表头背景必须完全通透 (alpha == 0)");

            // 2. 远程 SFTP 文件列表 (SftpBrowserWidget)
            com.jgl.bovinishell.ssh.SftpBrowserWidget sftpWidget = new com.jgl.bovinishell.ssh.SftpBrowserWidget(null);
            sftpWidget.setSize(600, 400);
            sftpWidget.doLayout();

            JScrollPane sftpSp = null;
            for (Component c : sftpWidget.getComponents()) {
                if (c instanceof JScrollPane) {
                    sftpSp = (JScrollPane) c;
                }
            }
            assertNotNull(sftpSp);
            assertNotNull(sftpSp.getColumnHeader());
            assertFalse(sftpSp.getColumnHeader().isOpaque(), "SftpBrowserWidget 的 columnHeader 必须是非不透明的");

            BufferedImage sftpImg = new BufferedImage(600, 400, BufferedImage.TYPE_INT_ARGB);
            Graphics2D gSftp = sftpImg.createGraphics();
            sftpWidget.paint(gSftp);
            gSftp.dispose();

            int sftpHeaderY = sftpWidget.getComponent(0).getHeight() + 5;
            int sftpHeaderAlpha = (sftpImg.getRGB(50, sftpHeaderY) >> 24) & 0xff;
            assertEquals(0, sftpHeaderAlpha, "SftpBrowserWidget 表头背景必须完全通透 (alpha == 0)");

            // 3. 系统信息磁盘挂载表格 (SystemInfoPanel)
            SystemInfoPanel sysPanel = new SystemInfoPanel();
            sysPanel.setSize(300, 600);
            sysPanel.doLayout();

            JScrollPane diskScroll = null;
            try {
                java.lang.reflect.Field field = SystemInfoPanel.class.getDeclaredField("tableScroll");
                field.setAccessible(true);
                diskScroll = (JScrollPane) field.get(sysPanel);
            } catch (Exception ex) {
                fail("Failed to get tableScroll field from SystemInfoPanel: " + ex.getMessage());
            }
            assertNotNull(diskScroll);
            assertNotNull(diskScroll.getColumnHeader());
            assertFalse(diskScroll.getColumnHeader().isOpaque(), "SystemInfoPanel 磁盘表格的 columnHeader 必须是非不透明的");

            BufferedImage sysImg = new BufferedImage(300, 600, BufferedImage.TYPE_INT_ARGB);
            Graphics2D gSys = sysImg.createGraphics();
            diskScroll.paint(gSys);
            gSys.dispose();

            int sysHeaderAlpha = (sysImg.getRGB(50, 5) >> 24) & 0xff;
            assertEquals(0, sysHeaderAlpha, "SystemInfoPanel 磁盘表头背景必须完全通透 (alpha == 0)");
        });
    }

    @Test
    public void testAppConfigAreaAccessorsAndPersistence() {
        AppConfig config = AppContext.getService(ConfigRepository.class).loadConfig();

        // 1. 资源管理器
        config.setAreaBackgroundImagePath(AreaType.EXPLORER, "/tmp/explorer_bg.png");
        config.setAreaBackgroundOpacity(AreaType.EXPLORER, 0.35f);
        config.setAreaBackgroundStyle(AreaType.EXPLORER, "CONTAIN");

        // 2. 系统信息与通知
        config.setAreaBackgroundImagePath(AreaType.SYSTEM_INFO, "/tmp/system_bg.png");
        config.setAreaBackgroundOpacity(AreaType.SYSTEM_INFO, 0.45f);
        config.setAreaBackgroundStyle(AreaType.SYSTEM_INFO, "STRETCH");

        // 3. SFTP 与命令编辑器
        config.setAreaBackgroundImagePath(AreaType.SFTP, "/tmp/sftp_bg.png");
        config.setAreaBackgroundOpacity(AreaType.SFTP, 0.55f);
        config.setAreaBackgroundStyle(AreaType.SFTP, "CENTER");

        // 4. 终端
        config.setAreaBackgroundImagePath(AreaType.TERMINAL, "/tmp/term_bg.png");
        config.setAreaBackgroundOpacity(AreaType.TERMINAL, 0.65f);
        config.setAreaBackgroundStyle(AreaType.TERMINAL, "COVER");

        // 5. 弹框与菜单（独立对话框、右键/下拉菜单、悬浮卡片）
        config.setAreaBackgroundImagePath(AreaType.DIALOG, "/tmp/dialog_bg.png");
        config.setAreaBackgroundOpacity(AreaType.DIALOG, 0.40f);
        config.setAreaBackgroundStyle(AreaType.DIALOG, "COVER");

        config.setAreaBackgroundImagePath(AreaType.POPUP_MENU, "/tmp/popup_menu_bg.png");
        config.setAreaBackgroundOpacity(AreaType.POPUP_MENU, 0.30f);
        config.setAreaBackgroundStyle(AreaType.POPUP_MENU, "CONTAIN");

        config.setAreaBackgroundImagePath(AreaType.FLOATING_POPOVER, "/tmp/floating_popover_bg.png");
        config.setAreaBackgroundOpacity(AreaType.FLOATING_POPOVER, 0.50f);
        config.setAreaBackgroundStyle(AreaType.FLOATING_POPOVER, "STRETCH");

        AppContext.getService(ConfigRepository.class).saveConfig(config);

        // 重新加载并校验
        AppConfig reloaded = AppContext.getService(ConfigRepository.class).loadConfig();
        assertEquals("/tmp/explorer_bg.png", reloaded.getAreaBackgroundImagePath(AreaType.EXPLORER));
        assertEquals(0.35f, reloaded.getAreaBackgroundOpacity(AreaType.EXPLORER), 0.001f);
        assertEquals("CONTAIN", reloaded.getAreaBackgroundStyle(AreaType.EXPLORER));
        assertEquals("/tmp/explorer_bg.png", reloaded.getExplorerBackgroundImagePath());

        assertEquals("/tmp/system_bg.png", reloaded.getAreaBackgroundImagePath(AreaType.SYSTEM_INFO));
        assertEquals(0.45f, reloaded.getAreaBackgroundOpacity(AreaType.SYSTEM_INFO), 0.001f);
        assertEquals("STRETCH", reloaded.getAreaBackgroundStyle(AreaType.SYSTEM_INFO));
        assertEquals("/tmp/system_bg.png", reloaded.getSystemInfoBackgroundImagePath());

        assertEquals("/tmp/sftp_bg.png", reloaded.getAreaBackgroundImagePath(AreaType.SFTP));
        assertEquals(0.55f, reloaded.getAreaBackgroundOpacity(AreaType.SFTP), 0.001f);
        assertEquals("CENTER", reloaded.getAreaBackgroundStyle(AreaType.SFTP));
        assertEquals("/tmp/sftp_bg.png", reloaded.getSftpBackgroundImagePath());

        assertEquals("/tmp/term_bg.png", reloaded.getAreaBackgroundImagePath(AreaType.TERMINAL));
        assertEquals(0.65f, reloaded.getAreaBackgroundOpacity(AreaType.TERMINAL), 0.001f);
        assertEquals("COVER", reloaded.getAreaBackgroundStyle(AreaType.TERMINAL));
        assertEquals("/tmp/term_bg.png", reloaded.getTerminalBackgroundImagePath());

        assertEquals("/tmp/dialog_bg.png", reloaded.getAreaBackgroundImagePath(AreaType.DIALOG));
        assertEquals(0.40f, reloaded.getAreaBackgroundOpacity(AreaType.DIALOG), 0.001f);
        assertEquals("COVER", reloaded.getAreaBackgroundStyle(AreaType.DIALOG));
        assertEquals("/tmp/dialog_bg.png", reloaded.getDialogBackgroundImagePath());

        assertEquals("/tmp/popup_menu_bg.png", reloaded.getAreaBackgroundImagePath(AreaType.POPUP_MENU));
        assertEquals(0.30f, reloaded.getAreaBackgroundOpacity(AreaType.POPUP_MENU), 0.001f);
        assertEquals("CONTAIN", reloaded.getAreaBackgroundStyle(AreaType.POPUP_MENU));
        assertEquals("/tmp/popup_menu_bg.png", reloaded.getPopupMenuBackgroundImagePath());

        assertEquals("/tmp/floating_popover_bg.png", reloaded.getAreaBackgroundImagePath(AreaType.FLOATING_POPOVER));
        assertEquals(0.50f, reloaded.getAreaBackgroundOpacity(AreaType.FLOATING_POPOVER), 0.001f);
        assertEquals("STRETCH", reloaded.getAreaBackgroundStyle(AreaType.FLOATING_POPOVER));
        assertEquals("/tmp/floating_popover_bg.png", reloaded.getFloatingPopoverBackgroundImagePath());
    }

    @Test
    public void testAreaWallpaperRendererInstancesAndDelegation() {
        for (AreaType area : AreaType.values()) {
            AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(area);
            assertNotNull(renderer);
            assertEquals(area, renderer.getAreaType());
            assertSame(renderer, AreaWallpaperRenderer.forArea(area));
        }

        AreaWallpaperRenderer areaTermRenderer = AreaWallpaperRenderer.forArea(AreaType.TERMINAL);
        assertNotNull(areaTermRenderer.getWallpaperStyle());
    }

    @Test
    public void testAreaWallpaperChangeListenerAndReload() {
        AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.EXPLORER);
        AtomicBoolean called = new AtomicBoolean(false);
        Runnable listener = () -> called.set(true);

        renderer.addChangeListener(listener);
        try {
            renderer.reloadWallpaperConfig();
            // 等待 SwingUtilities.invokeLater 派发
            for (int i = 0; i < 20 && !called.get(); i++) {
                try {
                    Thread.sleep(50);
                } catch (InterruptedException ignored) {}
            }
            assertTrue(called.get(), "壁纸重新加载后应触发变更监听器回调");
        } finally {
            renderer.removeChangeListener(listener);
        }
    }

    @Test
    public void testPaintWallpaperRenderingModes() throws IOException {
        // 创建临时测试壁纸图片
        File tempImage = File.createTempFile("test_wp_", ".png");
        tempImage.deleteOnExit();

        BufferedImage testImg = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gImg = testImg.createGraphics();
        gImg.setColor(Color.BLUE);
        gImg.fillRect(0, 0, 100, 100);
        gImg.dispose();
        ImageIO.write(testImg, "png", tempImage);

        // 设置到 SFTP 区域
        AppConfig config = AppContext.getService(ConfigRepository.class).loadConfig();
        config.setAreaBackgroundImagePath(AreaType.SFTP, tempImage.getAbsolutePath());
        config.setAreaBackgroundOpacity(AreaType.SFTP, 0.4f);
        config.setAreaBackgroundStyle(AreaType.SFTP, "COVER");
        AppContext.getService(ConfigRepository.class).saveConfig(config);

        AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.SFTP);
        renderer.reloadWallpaperConfig();

        // 等待异步文件读取完成
        for (int i = 0; i < 30 && !renderer.hasWallpaper(); i++) {
            try {
                Thread.sleep(50);
            } catch (InterruptedException ignored) {}
        }

        assertTrue(renderer.hasWallpaper(), "SFTP 区域应成功加载并识别壁纸图片");

        // 测试各种模式下的绘制无异常
        BufferedImage targetCanvas = new BufferedImage(300, 200, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gTarget = targetCanvas.createGraphics();

        assertDoesNotThrow(() -> {
            renderer.paintWallpaper(gTarget, 300, 200, 8, true);
            renderer.paintWallpaper(gTarget, 300, 200, 8, false);
            renderer.paintWallpaper(gTarget, 300, 200, 0, true);
        });

        gTarget.dispose();
    }

    @Test
    public void testWelcomeViewTerminalWallpaperIntegration() throws Exception {
        com.jgl.bovinishell.utils.ThemeUtils.initLookAndFeel();

        // 1. 创建临时红色测试壁纸
        File tempImage = File.createTempFile("test_welcome_wp_", ".png");
        tempImage.deleteOnExit();

        BufferedImage testImg = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D gImg = testImg.createGraphics();
        gImg.setColor(new Color(220, 20, 60)); // 猩红色
        gImg.fillRect(0, 0, 200, 200);
        gImg.dispose();
        ImageIO.write(testImg, "png", tempImage);

        // 2. 将终端区域壁纸设为该测试图片
        AppConfig config = AppContext.getService(ConfigRepository.class).loadConfig();
        config.setAreaBackgroundImagePath(AreaType.TERMINAL, tempImage.getAbsolutePath());
        config.setAreaBackgroundOpacity(AreaType.TERMINAL, 0.5f);
        config.setAreaBackgroundStyle(AreaType.TERMINAL, "COVER");
        AppContext.getService(ConfigRepository.class).saveConfig(config);

        AreaWallpaperRenderer termRenderer = AreaWallpaperRenderer.forArea(AreaType.TERMINAL);
        termRenderer.reloadWallpaperConfig();

        for (int i = 0; i < 30 && !termRenderer.hasWallpaper(); i++) {
            Thread.sleep(50);
        }
        assertTrue(termRenderer.hasWallpaper(), "终端区域壁纸应成功异步加载");

        // 3. 在 EDT 上验证 WelcomeView 对壁纸的绘制与渲染响应
        SwingUtilities.invokeAndWait(() -> {
            TerminalAreaController tac = new TerminalAreaController(null);
            tac.showWelcomeView();

            JPanel welcomeView = null;
            try {
                java.lang.reflect.Field field = TerminalAreaController.class.getDeclaredField("welcomeView");
                field.setAccessible(true);
                welcomeView = (JPanel) field.get(tac);
            } catch (Exception ex) {
                fail("Failed to get welcomeView: " + ex.getMessage());
            }
            assertNotNull(welcomeView);
            welcomeView.setSize(600, 400);
            welcomeView.doLayout();

            // 绘制到画布上
            BufferedImage bi = new BufferedImage(600, 400, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = bi.createGraphics();
            welcomeView.paint(g);
            g.dispose();

            // 采样背景像素（避开中间文本和按钮区域，例如坐标 (30, 30)）
            int pixel = bi.getRGB(30, 30);
            Color sampleColor = new Color(pixel, true);
            // 猩红色混合暗色卡片背景后，红色分量 (Red) 应显著提升 (R > 60 且 R > B)
            assertTrue(sampleColor.getRed() > sampleColor.getBlue(),
                    "欢迎页背景应成功渲染终端壁纸颜色特征 (R > B), actual: " + sampleColor);

            // 验证 descLabel 的动态对比度前景色
            JLabel descLabel = (JLabel) welcomeView.getComponent(0);
            assertNotNull(descLabel);
            Color fg = descLabel.getForeground();
            assertTrue(fg.getRed() > 180, "有壁纸时 descLabel 应自动提升对比度，actual: " + fg);
        });
    }

    @Test
    public void testSchemeACrystalGlassControlsAndTitleBarInjection() throws Exception {
        com.jgl.bovinishell.utils.ThemeUtils.initLookAndFeel();
        com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.initGlobalSupport();

        File tempImage = File.createTempFile("test_dialog_glass_wp_", ".png");
        tempImage.deleteOnExit();

        BufferedImage testImg = new BufferedImage(120, 120, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gImg = testImg.createGraphics();
        gImg.setColor(new Color(40, 140, 240));
        gImg.fillRect(0, 0, 120, 120);
        gImg.dispose();
        ImageIO.write(testImg, "png", tempImage);

        // 1. 启用 DIALOG 区域壁纸
        AppConfig config = AppContext.getService(ConfigRepository.class).loadConfig();
        config.setAreaBackgroundImagePath(AreaType.DIALOG, tempImage.getAbsolutePath());
        config.setAreaBackgroundOpacity(AreaType.DIALOG, 0.35f);
        AppContext.getService(ConfigRepository.class).saveConfig(config);

        AreaWallpaperRenderer dialogRenderer = AreaWallpaperRenderer.forArea(AreaType.DIALOG);
        dialogRenderer.reloadWallpaperConfig();
        for (int i = 0; i < 30 && !dialogRenderer.hasWallpaper(); i++) {
            Thread.sleep(50);
        }
        assertTrue(dialogRenderer.hasWallpaper(), "DIALOG 区域壁纸应成功加载");
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JDialog");

        SwingUtilities.invokeAndWait(() -> {
            // 验证 JOptionPane 弹窗自动注入沉浸式 DialogTitleBarPanel 与方案A微透水晶玻璃控件样式
            JOptionPane optionPane = new JOptionPane("请输入脚本名称:", JOptionPane.PLAIN_MESSAGE, JOptionPane.OK_CANCEL_OPTION);
            optionPane.setWantsInput(true);
            JDialog dialog = optionPane.createDialog(null, "新建脚本");
            com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.install(dialog);

            boolean hasTitleBar = false;
            for (Component c : dialog.getContentPane().getComponents()) {
                if (c instanceof com.jgl.bovinishell.ui.dialog.DialogTitleBarPanel) {
                    hasTitleBar = true;
                    break;
                }
            }
            assertTrue(hasTitleBar, "JOptionPane 弹窗应自动注入沉浸式透明 DialogTitleBarPanel");

            JTextField inputField = findFirstComponent(dialog.getContentPane(), JTextField.class);
            assertNotNull(inputField, "JOptionPane 输入弹窗应包含 JTextField");
            assertFalse(inputField.isOpaque(), "方案A激活时输入框应设为非不透明以消除矩形底色黑边");
            String style = String.valueOf(inputField.getClientProperty(com.formdev.flatlaf.FlatClientProperties.STYLE));
            assertTrue(style.contains("#10121860") || style.contains("#FFFFFF96"),
                    "方案A激活时输入框应挂载微透水晶玻璃样式，实际: " + style);

            JButton button = findFirstComponent(dialog.getContentPane(), JButton.class);
            assertNotNull(button, "JOptionPane 应包含操作按钮");
            assertFalse(button.isOpaque(), "方案A激活时按钮应设为非不透明以消除实心底框");
            String btnStyle = String.valueOf(button.getClientProperty(com.formdev.flatlaf.FlatClientProperties.STYLE));
            assertTrue(btnStyle.contains("#FFFFFF1A") || btnStyle.contains("#FFFFFFA8"),
                    "壁纸模式下所有按钮应使用统一的浅色微透水晶玻璃底色，实际: " + btnStyle);
            assertTrue(btnStyle.contains("default.background: #FFFFFF1A") || btnStyle.contains("default.background: #FFFFFFA8"),
                    "壁纸模式下默认主按钮也应统一覆盖 default.background 为浅色微透玻璃，实际: " + btnStyle);
            assertFalse(btnStyle.contains("#2563EBCC"), "壁纸模式下不应再出现蓝色主按钮背景");

            // 校验按钮玻璃样式中的每一个样式键均为 FlatButtonUI 可识别的合法键，杜绝 UnknownStyleException
            if (button.getUI() instanceof com.formdev.flatlaf.ui.FlatButtonUI flatButtonUI) {
                java.util.Map<String, Class<?>> styleableInfos = flatButtonUI.getStyleableInfos(button);
                java.util.Map<String, Object> parsed = com.formdev.flatlaf.ui.FlatStylingSupport.parse(
                        com.jgl.bovinishell.utils.ThemeUtils.getGlassSecondaryButtonStyle());
                for (String key : parsed.keySet()) {
                    // background / foreground 属于 JComponent 通用属性，由 FlatLaf 回退为组件属性赋值，不在 StyleableInfos 中
                    boolean componentProperty = "background".equals(key) || "foreground".equals(key);
                    assertTrue(componentProperty || styleableInfos.containsKey(key),
                            "按钮玻璃样式包含 FlatLaf 无法识别的样式键: " + key);
                }
            }

            // 验证无边框内联 JTextField（如 TerminalAreaController.searchOverlay 内的 searchField）不会因缺少 StyleableObject 边框而抛 UnknownStyleException
            JPanel searchOverlay = new JPanel();
            JTextField borderlessSearchField = new JTextField();
            borderlessSearchField.setBorder(null);
            borderlessSearchField.setOpaque(false);
            searchOverlay.add(borderlessSearchField);
            assertDoesNotThrow(() -> com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.syncAreaGlassStyle(searchOverlay, AreaType.DIALOG));
            assertNull(borderlessSearchField.getBorder(), "无边框内联输入框应保持 null 边框");
            assertNull(borderlessSearchField.getClientProperty(com.formdev.flatlaf.FlatClientProperties.STYLE),
                    "无边框内联输入框不应被注入含 borderColor 的 FlatLaf 样式");

            dialog.dispose();
        });

        // 2. 清除 DIALOG 区域壁纸并验证恢复默认实心样式
        config.setAreaBackgroundImagePath(AreaType.DIALOG, "");
        AppContext.getService(ConfigRepository.class).saveConfig(config);
        dialogRenderer.reloadWallpaperConfig();
        assertFalse(dialogRenderer.hasWallpaper(), "清除路径后 DIALOG 壁纸应为未激活状态");
    }

    @Test
    public void testProjectDropdownWarmupAndPopupPerformance() throws Exception {
        com.jgl.bovinishell.utils.PinyinUtils.warmupAsync();
        assertEquals("DE", com.jgl.bovinishell.utils.PinyinUtils.getInitialLetters("default"));
        assertEquals("UB", com.jgl.bovinishell.utils.PinyinUtils.getInitialLetters("ubuntu22"));
        assertEquals("CS", com.jgl.bovinishell.utils.PinyinUtils.getInitialLetters("测试"));

        // 验证预热与缓存后重复提取汉字拼音首字母与环境检测具备极低耗时（毫秒级以内完成 1000 次调用）
        long startNs = System.nanoTime();
        for (int i = 0; i < 1000; i++) {
            assertEquals("CS", com.jgl.bovinishell.utils.PinyinUtils.getInitialLetters("测试"));
            assertTrue(com.jgl.bovinishell.config.AppConstants.isUnitTestEnvironment());
        }
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;
        assertTrue(elapsedMs < 100, "1000 次拼音首字母缓存读取与单测环境检测耗时应远小于 100ms，实际: " + elapsedMs + "ms");
    }

    @SuppressWarnings("unchecked")
    private static <T extends Component> T findFirstComponent(Container root, Class<T> type) {
        for (Component c : root.getComponents()) {
            if (type.isInstance(c)) {
                return (T) c;
            }
            if (c instanceof Container child) {
                T found = findFirstComponent(child, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
