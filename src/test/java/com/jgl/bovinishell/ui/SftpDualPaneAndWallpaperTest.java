package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.TerminalConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 针对 SFTP 双栏文件浏览器与终端壁纸功能的专业单元测试与集成测试。
 */
public class SftpDualPaneAndWallpaperTest {

    private String originalWallpaperPath;
    private float originalWallpaperOpacity;
    private String originalWallpaperStyle;

    @BeforeEach
    public void setUp() {
        AppConfig config = AppConfigManager.loadConfig();
        originalWallpaperPath = config.getTerminalBackgroundImagePath();
        originalWallpaperOpacity = config.getTerminalBackgroundOpacity();
        originalWallpaperStyle = config.getTerminalBackgroundStyle();
        config.setTerminalBackgroundImagePath("");
        AppConfigManager.saveConfig(config);
        TerminalWallpaperRenderer.getInstance().reloadWallpaperConfig();
    }

    @AfterEach
    public void tearDown() {
        AppConfig config = AppConfigManager.loadConfig();
        config.setTerminalBackgroundImagePath(originalWallpaperPath);
        config.setTerminalBackgroundOpacity(originalWallpaperOpacity);
        config.setTerminalBackgroundStyle(originalWallpaperStyle);
        AppConfigManager.saveConfig(config);
        TerminalWallpaperRenderer.getInstance().reloadWallpaperConfig();
    }

    @Test
    public void testTerminalConfigWallpaperAttributes() {
        TerminalConfig config = new TerminalConfig();
        assertEquals("", config.getBackgroundImagePath());
        assertEquals(0.25f, config.getBackgroundOpacity(), 0.001f);
        assertEquals("COVER", config.getBackgroundStyle());

        config.setBackgroundImagePath("/path/to/test.png");
        config.setBackgroundOpacity(0.5f);
        config.setBackgroundStyle("CONTAIN");

        assertEquals("/path/to/test.png", config.getBackgroundImagePath());
        assertEquals(0.5f, config.getBackgroundOpacity(), 0.001f);
        assertEquals("CONTAIN", config.getBackgroundStyle());

        TerminalConfig copy = new TerminalConfig();
        copy.setBackgroundImagePath("/path/to/test.png");
        copy.setBackgroundOpacity(0.5f);
        copy.setBackgroundStyle("CONTAIN");

        assertEquals(config, copy);
        assertEquals(config.hashCode(), copy.hashCode());
    }

    @Test
    public void testAppConfigWallpaperDelegationAndPersistence() {
        AppConfig appConfig = AppConfigManager.loadConfig();
        appConfig.setTerminalBackgroundImagePath("/tmp/sample_wallpaper.jpg");
        appConfig.setTerminalBackgroundOpacity(0.4f);
        appConfig.setTerminalBackgroundStyle("STRETCH");

        AppConfigManager.saveConfig(appConfig);

        AppConfig reloaded = AppConfigManager.loadConfig();
        assertEquals("/tmp/sample_wallpaper.jpg", reloaded.getTerminalBackgroundImagePath());
        assertEquals(0.4f, reloaded.getTerminalBackgroundOpacity(), 0.001f);
        assertEquals("STRETCH", reloaded.getTerminalBackgroundStyle());
    }

    @Test
    public void testLocalFileBrowserWidgetDefaults() {
        LocalFileBrowserWidget widget = new LocalFileBrowserWidget();
        assertNotNull(widget.getCurrentDirectory());
        assertTrue(widget.getCurrentDirectory().exists());
        assertTrue(widget.getCurrentDirectory().isDirectory());

        // 默认应当定位到当前用户主目录
        String userHome = System.getProperty("user.home");
        assertEquals(new File(userHome).getAbsolutePath(), widget.getCurrentDirectory().getAbsolutePath());
    }

    @Test
    public void testSftpPanelWrapperDualPaneStructure() {
        SftpPanelWrapper wrapper = new SftpPanelWrapper(null);

        // 顶层容器继承自 RoundedCardPanel，布局为 BorderLayout
        assertTrue(wrapper.getLayout() instanceof BorderLayout);

        // 包含左栏本机文件浏览器
        assertNotNull(wrapper.getLocalBrowserWidget());
        assertEquals(new File(System.getProperty("user.home")).getAbsolutePath(),
                wrapper.getLocalBrowserWidget().getCurrentDirectory().getAbsolutePath());

        // 查找内部 JSplitPane
        Component centerComp = ((BorderLayout) wrapper.getLayout()).getLayoutComponent(BorderLayout.CENTER);
        assertNotNull(centerComp);
        assertTrue(centerComp instanceof JSplitPane, "SFTP 内容区域应使用 JSplitPane 水平一分为二分割");

        JSplitPane splitPane = (JSplitPane) centerComp;
        assertEquals(JSplitPane.HORIZONTAL_SPLIT, splitPane.getOrientation());
        assertEquals(wrapper.getLocalBrowserWidget(), splitPane.getLeftComponent(), "左栏应为本机文件浏览器");
        assertNotNull(splitPane.getRightComponent(), "右栏应为远程服务器容器");
    }

    @Test
    public void testSwingTerminalPanelWallpaperReloading() throws Exception {
        SwingTerminalPanel panel = new SwingTerminalPanel();

        // 默认无壁纸
        assertFalse(panel.hasWallpaper());

        // 创建临时测试图片文件
        File tempImage = File.createTempFile("test_wp_", ".png");
        tempImage.deleteOnExit();

        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(100, 100, java.awt.image.BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 100, 100);
        g.dispose();
        javax.imageio.ImageIO.write(img, "png", tempImage);

        // 设置壁纸配置并重新加载
        AppConfig config = AppConfigManager.loadConfig();
        config.setTerminalBackgroundImagePath(tempImage.getAbsolutePath());
        config.setTerminalBackgroundOpacity(0.35f);
        config.setTerminalBackgroundStyle("COVER");
        AppConfigManager.saveConfig(config);

        panel.reloadWallpaperConfig();

        // 等待异步 IO 加载完成
        long start = System.currentTimeMillis();
        while (!panel.hasWallpaper() && (System.currentTimeMillis() - start) < 3000) {
            Thread.sleep(50);
        }

        assertTrue(panel.hasWallpaper(), "终端面板应成功加载背景壁纸");
    }

    @Test
    public void testTerminalUnifiedWallpaperHierarchy() throws Exception {
        // 创建临时测试图片文件
        File tempImage = File.createTempFile("test_wp_unified_", ".png");
        tempImage.deleteOnExit();

        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(200, 200, java.awt.image.BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 200, 200);
        g.dispose();
        javax.imageio.ImageIO.write(img, "png", tempImage);

        // 设置壁纸配置
        AppConfig config = AppConfigManager.loadConfig();
        config.setTerminalBackgroundImagePath(tempImage.getAbsolutePath());
        config.setTerminalBackgroundOpacity(0.4f);
        config.setTerminalBackgroundStyle("COVER");
        AppConfigManager.saveConfig(config);

        TerminalWallpaperRenderer.getInstance().reloadWallpaperConfig();
        long start = System.currentTimeMillis();
        while (!TerminalWallpaperRenderer.getInstance().hasWallpaper() && (System.currentTimeMillis() - start) < 3000) {
            Thread.sleep(50);
        }
        assertTrue(TerminalWallpaperRenderer.getInstance().hasWallpaper(), "壁纸管理器应成功解析壁纸");

        // 验证 SwingTerminalPanel 在有壁纸时其组件为非不透明 (透出底层向上/向右/向下贯通大壁纸)
        SwingTerminalPanel panel = new SwingTerminalPanel();
        assertFalse(panel.isOpaque(), "SwingTerminalPanel 在壁纸模式下应为透明透通");
        assertNotNull(panel.getTerminalWidget());
        assertFalse(panel.getTerminalWidget().getComponent().isOpaque(), "JediTermWidget 在壁纸模式下应为透明透通");
        if (panel.getTerminalPanel() != null) {
            assertFalse(panel.getTerminalPanel().isOpaque(), "TerminalPanel 在壁纸模式下应为透明透通");
            assertEquals(new Color(0, 0, 0, 0), panel.getTerminalPanel().getBackground(), "TerminalPanel 背景色在壁纸模式下应为完全透明");
        }
    }
}
