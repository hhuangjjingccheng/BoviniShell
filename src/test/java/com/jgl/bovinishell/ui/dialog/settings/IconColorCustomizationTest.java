package com.jgl.bovinishell.ui.dialog.settings;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.formdev.flatlaf.themes.FlatMacLightLaf;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.ui.CommandEditorPanel;
import com.jgl.bovinishell.ui.FarLeftBarPanel;
import com.jgl.bovinishell.ui.TopBarPanel;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.utils.IconUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class IconColorCustomizationTest {

    @BeforeAll
    static void initLaf() {
        try {
            FlatDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    @AfterEach
    void cleanupRuntimeState() {
        IconUtils.resetCustomIconColors();
        ThemeUtils.resetThemeOverride();
        try {
            FlatDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    @Test
    @DisplayName("验证全量 SVG 图标盘点完整性：60 个独立 SVG 均存在对应资源文件、分类与双语标签，且别名键归一化一致")
    void testSvgIconInventoryCompletenessAndAliasNormalization() {
        List<AppIcons> distinct = AppIcons.getDistinctSvgIcons();
        assertEquals(60, distinct.size(), "AppIcons 去重后应完整覆盖 60 个独立 SVG 矢量图标");
        assertEquals(62, AppIcons.values().length, "AppIcons 枚举总数应为 62（含 CLOSE_SMALL / GIT_COMMIT 别名）");

        for (AppIcons icon : distinct) {
            assertNotNull(icon.getCategory(), icon.name() + " 缺少分类");
            assertFalse(icon.getDisplayLabel(false).isBlank(), icon.name() + " 缺少中文标签");
            assertFalse(icon.getDisplayLabel(true).isBlank(), icon.name() + " 缺少英文标签");
            assertNotNull(getClass().getClassLoader().getResource(icon.getResourcePath()),
                    "缺失 SVG 资源文件: " + icon.getResourcePath());
        }

        assertEquals("git-commit.svg", AppIcons.normalizeColorKey("CLOUD_SYNC"));
        assertEquals("git-commit.svg", AppIcons.normalizeColorKey("GIT_COMMIT"));
        assertEquals("close-rounded.svg", AppIcons.normalizeColorKey("CLOSE_ROUNDED"));
        assertEquals("close-rounded.svg", AppIcons.normalizeColorKey("CLOSE_SMALL"));
    }

    @Test
    @DisplayName("验证三层动态 SVG 图标着色管道（单图标自定义 > 全局自定义 > 主题默认）及实时无重建热刷新")
    void testThreeTierDynamicIconColorPipelineAndLiveRefresh() {
        // 预先获取缓存中的 Icon 实例，验证后续改色无需重建 Icon 对象即可实时生效
        Icon folderIcon = AppIcons.FOLDER.get(AppIcons.SIZE_MEDIUM);
        Icon terminalIcon = AppIcons.TERMINAL.get(AppIcons.SIZE_MEDIUM);
        Icon cloudSyncIcon = AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_MEDIUM);
        Icon semanticDangerIcon = AppIcons.ARRANGE.get(AppIcons.SIZE_MEDIUM, Color.decode("#EF4444"));

        // 1. 深色主题默认 -> 纯白
        FlatMacDarkLaf.setup();
        ThemeUtils.setCurrentThemeOverride(AppConstants.THEME_DARK);
        IconUtils.resetCustomIconColors();
        assertIconColorMatches(folderIcon, Color.WHITE, "深色主题默认文件夹图标应为纯白");
        assertIconColorMatches(terminalIcon, Color.WHITE, "深色主题默认终端图标应为纯白");

        // 2. 浅色主题默认 -> 纯黑 (#000000)
        FlatMacLightLaf.setup();
        ThemeUtils.setCurrentThemeOverride(AppConstants.THEME_LIGHT);
        Color expectedLightDefault = ThemeUtils.getDefaultIconColor();
        assertEquals(Color.BLACK, expectedLightDefault, "浅色主题默认图标色应为纯黑 (#000000)");
        assertIconColorMatches(folderIcon, expectedLightDefault, "浅色主题默认文件夹图标应为纯黑");
        assertIconColorMatches(terminalIcon, expectedLightDefault, "浅色主题默认终端图标应为纯黑");

        // 3. 配置全局自定义色 (#3574F0) + 单图标自定义色 (folder.svg -> #F59E0B, GIT_COMMIT -> #30D158)
        AppConfig cfg = new AppConfig();
        cfg.setIconColor("#3574F0");
        Map<String, String> overrides = new LinkedHashMap<>();
        overrides.put("FOLDER", "#F59E0B");
        overrides.put("GIT_COMMIT", "#30D158");
        cfg.setCustomIconColors(overrides);
        IconUtils.applyIconColorConfig(cfg);

        assertIconColorMatches(terminalIcon, Color.decode("#3574F0"), "未单独定制的图标应实时变为全局自定义蓝");
        assertIconColorMatches(folderIcon, Color.decode("#F59E0B"), "单图标自定义应覆盖全局颜色");
        assertIconColorMatches(cloudSyncIcon, Color.decode("#30D158"), "共享 git-commit.svg 的 CLOUD_SYNC 别名应同步生效");
        assertIconColorMatches(semanticDangerIcon, Color.decode("#EF4444"), "显式传入的语义状态色不应被全局/单图标配置覆盖");

        // 4. 验证侧边栏、顶栏与命令编辑器组件上的图标同步响应自定义配色
        FarLeftBarPanel leftBar = new FarLeftBarPanel();
        TopBarPanel topBar = new TopBarPanel();
        CommandEditorPanel cmdEditor = new CommandEditorPanel();
        assertIconColorMatches(leftBar.getExplorerIcon().getIcon(), Color.decode("#F59E0B"), "左侧栏 FOLDER 图标应使用单图标配色");
        assertIconColorMatches(topBar.getLocalTerminalBtn().getIcon(), Color.decode("#3574F0"), "顶栏 TERMINAL 图标应使用全局配色");
        assertIconColorMatches(cmdEditor.getSearchToggleBtn().getIcon(), Color.decode("#3574F0"), "命令编辑器搜索图标应使用全局配色");

        // 5. 恢复默认后，原有 Icon 引用立即回到浅色主题纯黑
        IconUtils.resetCustomIconColors();
        assertIconColorMatches(folderIcon, expectedLightDefault, "恢复默认后文件夹图标应即时回到浅色默认纯黑");
        assertIconColorMatches(terminalIcon, expectedLightDefault, "恢复默认后终端图标应即时回到浅色默认纯黑");
    }

    @Test
    @DisplayName("验证 IconColorSettingsSection 的 60 图标画廊加载、搜索过滤、全局/单图标配色回写与重置")
    void testIconColorSettingsSectionUiAndConfigRoundTrip() {
        IconColorSettingsSection section = new IconColorSettingsSection(null, () -> true, () -> {});
        JPanel form = new JPanel(new GridBagLayout());
        section.appendToForm(
                form,
                0,
                320,
                JLabel::new,
                init -> new JSpinner(new SpinnerNumberModel((int) init, 0, 255, 1)),
                new TitledSeparator("SVG 图标颜色自定义")
        );

        assertEquals(60, section.getTotalDistinctIconTileCount(), "图标画廊应渲染全部 60 个独立 SVG 图标");
        assertEquals(60, section.getVisibleIconTileCount(), "初始无筛选时应全部展示 60 个图标");

        // 搜索过滤验证
        section.getGallerySearchField().setText("folder");
        int filteredCount = section.getVisibleIconTileCount();
        assertTrue(filteredCount >= 3 && filteredCount < 60, "搜索 folder 应命中所有文件夹类 SVG 图标 (实际=" + filteredCount + ")");
        section.getGallerySearchField().setText("");
        assertEquals(60, section.getVisibleIconTileCount(), "清空搜索框后应恢复全部 60 个图标");

        // 全局与单图标自定义颜色写入 & 实时预览生效验证
        section.setGlobalIconColorHex("#A855F7", true);
        section.setSingleIconColorHex(AppIcons.SFTP, "#30D158", true);

        assertEquals(Color.decode("#A855F7"), IconUtils.getGlobalCustomIconColor());
        assertEquals(Color.decode("#30D158"), IconUtils.getCustomIconColor(AppIcons.SFTP));

        AppConfig exported = new AppConfig();
        section.populateConfig(exported);
        assertEquals("#A855F7", exported.getIconColor());
        assertEquals("#30D158", exported.getCustomIconColors().get("sftp.svg"));

        // 重置默认验证
        section.resetDefaults();
        assertEquals("", section.getCurrentGlobalIconColorHex());
        assertTrue(section.getCurrentCustomIconColors().isEmpty());
        assertNull(IconUtils.getGlobalCustomIconColor());
    }

    @Test
    @DisplayName("验证 SettingsDialog 外观卡片集成图标颜色自定义区块并正确参与脏状态检测与对齐")
    void testSettingsDialogAppearanceIntegrationAndDirtyTracking() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            SettingsDialog dialog = new SettingsDialog(null);
            try {
                dialog.pack();
                dialog.setSize(860, 960);
                dialog.validate();
                dialog.selectCard("card_appearance");

                IconColorSettingsSection section = dialog.getIconColorSettingsSection();
                assertNotNull(section, "外观面板必须挂载 IconColorSettingsSection");
                assertEquals(60, section.getTotalDistinctIconTileCount());
                assertFalse(dialog.hasUnsavedChangesForCard("card_appearance"), "初始打开设置页不应标记为未保存");

                section.setGlobalIconColorHex("#3574F0", true);
                assertTrue(dialog.hasUnsavedChangesForCard("card_appearance"), "修改全局图标颜色后应触发外观卡片未保存检测");

                section.resetDefaults();
            } finally {
                dialog.dispose();
            }
        });
    }

    @Test
    @DisplayName("回归验证：外观面板向下滚动至图标自定义区域后，上方选中预览卡棋盘格不得越界穿透绘制到顶部面包屑栏")
    void testScrolledGlobalSelectionPreviewCardDoesNotBleedIntoBreadcrumbBar() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            FlatMacLightLaf.setup();
            ThemeUtils.setCurrentThemeOverride(AppConstants.THEME_LIGHT);
            SettingsDialog dialog = new SettingsDialog(null);
            try {
                dialog.pack();
                dialog.setSize(860, 620);
                dialog.validate();
                dialog.selectCard("card_appearance");

                JPanel previewCard = dialog.getGlobalSelectionPreviewCard();
                assertNotNull(previewCard, "外观面板必须包含 globalSelectionPreviewCard");
                JScrollPane scrollPane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, previewCard);
                assertNotNull(scrollPane, "外观面板应包裹在 JScrollPane 中");

                // 将滚动视口滚至 globalSelectionPreviewCard 恰好跨越视口顶部边缘的位置（复现截图场景）
                Point cardInView = SwingUtilities.convertPoint(previewCard, 0, 0, scrollPane.getViewport().getView());
                int scrollY = Math.max(0, cardInView.y + previewCard.getHeight() - 10);
                scrollPane.getViewport().setViewPosition(new Point(0, scrollY));
                dialog.validate();

                Container content = dialog.getContentPane();
                BufferedImage img = new BufferedImage(content.getWidth(), content.getHeight(), BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = img.createGraphics();
                try {
                    content.paint(g2);
                } finally {
                    g2.dispose();
                }

                // 采样面包屑栏右侧空白区域（与滚动前 previewCard 同 X 范围），确认无棋盘格色块 (rgb 225,228,232) 穿透
                Point spInContent = SwingUtilities.convertPoint(scrollPane, 0, 0, content);
                int sampleY = Math.max(8, spInContent.y - 18);
                int sampleStartX = Math.min(content.getWidth() - 40, spInContent.x + 220);
                int sampleEndX = Math.min(content.getWidth() - 20, spInContent.x + 420);
                int baseRgb = img.getRGB(sampleStartX, sampleY);
                for (int x = sampleStartX; x < sampleEndX; x += 4) {
                    assertEquals(baseRgb, img.getRGB(x, sampleY),
                            "顶部面包屑栏空白区 (x=" + x + ", y=" + sampleY + ") 不应出现棋盘格像素穿透");
                }
            } finally {
                dialog.dispose();
            }
        });
    }

    private static void assertIconColorMatches(Icon icon, Color expected, String message) {
        assertNotNull(icon, message + " (icon 为空)");
        int w = Math.max(icon.getIconWidth(), 16);
        int h = Math.max(icon.getIconHeight(), 16);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            icon.paintIcon(new JLabel(), g2, 0, 0);
        } finally {
            g2.dispose();
        }
        int bestAlpha = 0;
        Color sample = null;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = img.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                if (a > bestAlpha) {
                    bestAlpha = a;
                    sample = new Color((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF);
                }
            }
        }
        assertNotNull(sample, message + " (未渲染出不透明像素)");
        assertTrue(bestAlpha >= 120, message + " (像素透明度过低: " + bestAlpha + ")");
        assertTrue(Math.abs(sample.getRed() - expected.getRed()) <= 3
                        && Math.abs(sample.getGreen() - expected.getGreen()) <= 3
                        && Math.abs(sample.getBlue() - expected.getBlue()) <= 3,
                message + " (expected=" + expected + ", actual=" + sample + ")");
    }
}
