package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.components.TerminalTileCard;
import com.jgl.bovinishell.ui.components.TiledTerminalPanel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("平铺排版终端背景壁纸渲染与模式切换验证测试")
public class TiledWallpaperVerificationTest {

    private File tempWpFile;

    @BeforeEach
    void setUp() throws Exception {
        // 创建测试壁纸临时图片
        tempWpFile = File.createTempFile("tiled_wp_test_", ".png");
        BufferedImage testImg = new BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = testImg.createGraphics();
        g.setColor(new Color(180, 50, 80));
        g.fillRect(0, 0, 800, 600);
        g.setColor(Color.WHITE);
        g.drawString("WALLPAPER TEST", 300, 300);
        g.dispose();
        ImageIO.write(testImg, "png", tempWpFile);

        // 设置终端壁纸路径
        AppConfig config = AppContext.getService(ConfigRepository.class).loadConfig();
        config.getTerminal().setBackgroundImagePath(tempWpFile.getAbsolutePath());
        config.getTerminal().setBackgroundOpacity(0.5f);
        config.getTerminal().setBackgroundStyle("COVER");

        AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.TERMINAL);
        renderer.reloadWallpaperConfig();
        long start = System.currentTimeMillis();
        while (!renderer.hasWallpaper() && (System.currentTimeMillis() - start < 3000)) {
            Thread.sleep(30);
        }
        assertTrue(renderer.hasWallpaper(), "测试壁纸应加载成功");
    }

    @AfterEach
    void tearDown() {
        if (tempWpFile != null && tempWpFile.exists()) {
            tempWpFile.delete();
        }
    }

    private void layoutRecursively(Container container, int w, int h) {
        container.setSize(w, h);
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container c) {
                layoutRecursively(c, child.getWidth(), child.getHeight());
            }
        }
    }

    @Test
    @DisplayName("验证平铺模式下 tiledViewContainer 为 RoundedCardPanel 并具备完整的卡片基底与壁纸绘制能力")
    void testTiledViewContainerWallpaperRendering() throws Exception {
        TerminalAreaController controller = new TerminalAreaController(null);
        TerminalModel model = controller.getModel();
        TerminalSessionManager sessionMgr = controller.getSessionManager();

        String folder = "test-tiled-wp-folder";
        model.openFolder(folder);
        model.setCurrentFolder(folder);

        SessionConfig cfg1 = new SessionConfig();
        cfg1.setHost("10.0.0.1");
        cfg1.setFolderName(folder);
        SessionConfig cfg2 = new SessionConfig();
        cfg2.setHost("10.0.0.2");
        cfg2.setFolderName(folder);

        SwingTerminalPanel p1 = new SwingTerminalPanel(cfg1, null);
        SwingTerminalPanel p2 = new SwingTerminalPanel(cfg2, null);
        TerminalTab tab1 = new TerminalTab(1, "tab1", cfg1, p1);
        TerminalTab tab2 = new TerminalTab(2, "tab2", cfg2, p2);

        model.addTabToFolder(folder, tab1);
        model.addTabToFolder(folder, tab2);

        controller.switchFolder(folder);
        sessionMgr.switchFolder(folder);
        SwingUtilities.invokeAndWait(() -> {});

        // 切换至平铺模式
        controller.setTiledMode(true);
        SwingUtilities.invokeAndWait(() -> {});
        assertTrue(controller.isTiledMode(), "控制器应进入平铺模式");

        RoundedCardPanel tiledContainer = controller.getTiledViewContainer();
        assertNotNull(tiledContainer, "平铺视图容器必须存在");
        assertEquals(10, tiledContainer.getArc(), "平铺容器圆角弧度应为标准 10px");

        // 递归布局
        layoutRecursively(controller.getRootPanel(), 1000, 700);

        // 绘制至离屏缓冲并检测像素
        BufferedImage snapshot = new BufferedImage(1000, 700, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = snapshot.createGraphics();
        controller.getRootPanel().paint(g2);
        g2.dispose();

        // 验证多终端卡片内部及分割线区域均存在有效不透明像素，杜绝桌面透通漏底（alpha == 0）
        TiledTerminalPanel tiledPanel = controller.getTiledTerminalPanel();
        List<TerminalTileCard> cards = tiledPanel.getTileCards();
        assertEquals(2, cards.size(), "平铺模式下应生成两个终端小卡片");

        for (int i = 0; i < cards.size(); i++) {
            TerminalTileCard card = cards.get(i);
            Rectangle b = card.getBounds();
            assertTrue(b.width > 0 && b.height > 0, "卡片尺寸应正常布局");
            Point loc = SwingUtilities.convertPoint(card.getParent(), b.getLocation(), controller.getRootPanel());
            int px = snapshot.getRGB(loc.x + b.width / 2, loc.y + b.height / 2);
            int alpha = (px >> 24) & 0xff;
            assertEquals(255, alpha, "平铺卡片内部不应透通至桌面，Alpha 必须为 255");
        }

        // 验证分割线区域也透出容器层大壁纸而非桌面透明
        int splitPx = snapshot.getRGB(500, 300);
        int splitAlpha = (splitPx >> 24) & 0xff;
        assertEquals(255, splitAlpha, "平铺分割条间隙必须透出底层壁纸而非桌面，Alpha 必须为 255");
    }

    @Test
    @DisplayName("验证平铺模式与标签模式互相切换时壁纸透明度与面板生命周期恢复")
    void testToggleTiledModeRestoresPanelTransparencyAndWallpaper() throws Exception {
        TerminalAreaController controller = new TerminalAreaController(null);
        TerminalModel model = controller.getModel();
        TerminalSessionManager sessionMgr = controller.getSessionManager();

        String folder = "toggle-folder";
        model.openFolder(folder);
        model.setCurrentFolder(folder);

        SessionConfig cfg1 = new SessionConfig();
        cfg1.setHost("10.0.0.1");
        cfg1.setFolderName(folder);
        SessionConfig cfg2 = new SessionConfig();
        cfg2.setHost("10.0.0.2");
        cfg2.setFolderName(folder);

        SwingTerminalPanel p1 = new SwingTerminalPanel(cfg1, null);
        SwingTerminalPanel p2 = new SwingTerminalPanel(cfg2, null);
        TerminalTab tab1 = new TerminalTab(1, "tab1", cfg1, p1);
        TerminalTab tab2 = new TerminalTab(2, "tab2", cfg2, p2);

        model.addTabToFolder(folder, tab1);
        model.addTabToFolder(folder, tab2);

        controller.switchFolder(folder);
        sessionMgr.switchFolder(folder);
        SwingUtilities.invokeAndWait(() -> {});

        // 初始普通模式：壁纸开启下 p1/p2 应为透明背景
        assertFalse(controller.isTiledMode());
        assertFalse(p1.isOpaque(), "壁纸模式下终端面板应为非不透明");

        // 切换至平铺排版
        controller.setTiledMode(true);
        SwingUtilities.invokeAndWait(() -> {});
        assertTrue(controller.isTiledMode());
        assertFalse(p1.isOpaque(), "平铺模式下终端面板仍应保持非不透明以透出壁纸");

        // 还原至普通标签模式
        controller.setTiledMode(false);
        SwingUtilities.invokeAndWait(() -> {});
        assertFalse(controller.isTiledMode());
        assertFalse(p1.isOpaque(), "还原为普通模式后终端面板仍应保持透明");

        // 清理释放
        controller.getTiledTerminalPanel().clearCards();
    }
}
