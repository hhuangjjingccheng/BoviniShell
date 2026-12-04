package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.TerminalConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ssh.SftpFileItem;
import com.jgl.bovinishell.utils.I18nUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 针对 SFTP 双栏文件浏览器与终端壁纸功能的专业单元测试与集成测试。
 */
public class SftpDualPaneAndWallpaperTest {

    private String originalWallpaperPath;
    private float originalWallpaperOpacity;
    private String originalWallpaperStyle;

    private static ConfigRepository configRepo() {
        return AppContext.getService(ConfigRepository.class);
    }

    @BeforeEach
    public void setUp() {
        AppConfig config = configRepo().loadConfig();
        originalWallpaperPath = config.getTerminalBackgroundImagePath();
        originalWallpaperOpacity = config.getTerminalBackgroundOpacity();
        originalWallpaperStyle = config.getTerminalBackgroundStyle();
        config.setTerminalBackgroundImagePath("");
        configRepo().saveConfig(config);
        AreaWallpaperRenderer.forArea(AreaType.TERMINAL).reloadWallpaperConfig();
    }

    @AfterEach
    public void tearDown() {
        AppConfig config = configRepo().loadConfig();
        config.setTerminalBackgroundImagePath(originalWallpaperPath);
        config.setTerminalBackgroundOpacity(originalWallpaperOpacity);
        config.setTerminalBackgroundStyle(originalWallpaperStyle);
        configRepo().saveConfig(config);
        AreaWallpaperRenderer.forArea(AreaType.TERMINAL).reloadWallpaperConfig();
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
        AppConfig appConfig = configRepo().loadConfig();
        appConfig.setTerminalBackgroundImagePath("/tmp/sample_wallpaper.jpg");
        appConfig.setTerminalBackgroundOpacity(0.4f);
        appConfig.setTerminalBackgroundStyle("STRETCH");

        configRepo().saveConfig(appConfig);

        AppConfig reloaded = configRepo().loadConfig();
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
        AppConfig config = configRepo().loadConfig();
        config.setTerminalBackgroundImagePath(tempImage.getAbsolutePath());
        config.setTerminalBackgroundOpacity(0.35f);
        config.setTerminalBackgroundStyle("COVER");
        configRepo().saveConfig(config);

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
        AppConfig config = configRepo().loadConfig();
        config.setTerminalBackgroundImagePath(tempImage.getAbsolutePath());
        config.setTerminalBackgroundOpacity(0.4f);
        config.setTerminalBackgroundStyle("COVER");
        configRepo().saveConfig(config);

        AreaWallpaperRenderer termRenderer = AreaWallpaperRenderer.forArea(AreaType.TERMINAL);
        termRenderer.reloadWallpaperConfig();
        long start = System.currentTimeMillis();
        while (!termRenderer.hasWallpaper() && (System.currentTimeMillis() - start) < 3000) {
            Thread.sleep(50);
        }
        assertTrue(termRenderer.hasWallpaper(), "壁纸管理器应成功解析壁纸");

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

    @Test
    public void testContextMenusIncludeCurrentDirNewFolderAndNewFile() {
        String newFolderLabel = I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FOLDER);
        String newFileLabel = I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FILE);
        String newFolderHereLabel = I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FOLDER_HERE);
        String newFileHereLabel = I18nUtils.getString(I18nKeys.SFTP_MENU_NEW_FILE_HERE);

        // 1. 远程 SFTP 文件浏览器
        SftpBrowserWidget remoteWidget = new SftpBrowserWidget(null, null, null);

        SftpFileItem normalDir = new SftpFileItem();
        normalDir.setFilename("lib");
        normalDir.setDirectory(true);
        JPopupMenu folderMenu = remoteWidget.buildFolderContextMenu(normalDir);
        List<String> folderLabels = extractMenuLabelsAndCheckSeparators(folderMenu);
        assertTrue(folderLabels.contains(newFolderHereLabel), "目录右键菜单应保留「在此新建文件夹...」");
        assertTrue(folderLabels.contains(newFileHereLabel), "目录右键菜单应保留「在此新建文件...」");
        assertTrue(folderLabels.contains(newFolderLabel), "目录右键菜单应包含当前目录「新建文件夹...」");
        assertTrue(folderLabels.contains(newFileLabel), "目录右键菜单应包含当前目录「新建文件...」");

        SftpFileItem parentDot = new SftpFileItem();
        parentDot.setFilename("..");
        parentDot.setDirectory(true);
        JPopupMenu dotMenu = remoteWidget.buildFolderContextMenu(parentDot);
        List<String> dotLabels = extractMenuLabelsAndCheckSeparators(dotMenu);
        assertFalse(dotLabels.contains(newFolderHereLabel), ".. 右键菜单不应包含「在此新建文件夹...」");
        assertTrue(dotLabels.contains(newFolderLabel), ".. 右键菜单应包含当前目录「新建文件夹...」");
        assertTrue(dotLabels.contains(newFileLabel), ".. 右键菜单应包含当前目录「新建文件...」");

        SftpFileItem regularFile = new SftpFileItem();
        regularFile.setFilename("nginx.conf");
        regularFile.setDirectory(false);
        JPopupMenu fileMenu = remoteWidget.buildFileContextMenu(regularFile);
        List<String> fileLabels = extractMenuLabelsAndCheckSeparators(fileMenu);
        assertTrue(fileLabels.contains(newFolderLabel), "文件右键菜单应包含当前目录「新建文件夹...」");
        assertTrue(fileLabels.contains(newFileLabel), "文件右键菜单应包含当前目录「新建文件...」");

        // 2. 本机文件浏览器
        LocalFileBrowserWidget localWidget = new LocalFileBrowserWidget();
        LocalFileBrowserWidget.LocalFileItem localFile = new LocalFileBrowserWidget.LocalFileItem();
        localFile.setName("demo.txt");
        localFile.setFile(new File(localWidget.getCurrentDirectory(), "demo.txt"));
        localFile.setDirectory(false);
        localFile.setUpFolder(false);
        JPopupMenu localItemMenu = localWidget.buildItemContextMenu(localFile);
        List<String> localItemLabels = extractMenuLabelsAndCheckSeparators(localItemMenu);
        assertTrue(localItemLabels.contains(newFolderLabel), "本地文件项右键菜单应包含当前目录「新建文件夹...」");
        assertTrue(localItemLabels.contains(newFileLabel), "本地文件项右键菜单应包含当前目录「新建文件...」");

        LocalFileBrowserWidget.LocalFileItem localUp = new LocalFileBrowserWidget.LocalFileItem();
        localUp.setName("..");
        localUp.setDirectory(true);
        localUp.setUpFolder(true);
        JPopupMenu localUpMenu = localWidget.buildItemContextMenu(localUp);
        List<String> localUpLabels = extractMenuLabelsAndCheckSeparators(localUpMenu);
        assertTrue(localUpLabels.contains(newFolderLabel), "本地 .. 右键菜单应包含当前目录「新建文件夹...」");
        assertTrue(localUpLabels.contains(newFileLabel), "本地 .. 右键菜单应包含当前目录「新建文件...」");
    }

    private static List<String> extractMenuLabelsAndCheckSeparators(JPopupMenu menu) {
        List<String> labels = new ArrayList<>();
        boolean prevWasSeparator = true;
        for (int i = 0; i < menu.getComponentCount(); i++) {
            Component comp = menu.getComponent(i);
            if (comp instanceof JSeparator) {
                assertFalse(prevWasSeparator, "右键菜单不应出现连续或首部冗余分割线");
                prevWasSeparator = true;
            } else if (comp instanceof JMenuItem item) {
                labels.add(item.getText());
                prevWasSeparator = false;
            }
        }
        assertFalse(prevWasSeparator, "右键菜单末尾不应存在多余分割线");
        return labels;
    }
}
