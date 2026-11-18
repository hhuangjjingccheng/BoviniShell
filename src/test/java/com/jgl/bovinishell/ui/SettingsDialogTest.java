package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.utils.MacWindowUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

public class SettingsDialogTest {

    @BeforeAll
    static void setUp() {
        try {
            FlatMacDarkLaf.setup();
        } catch (Exception ignored) {
        }
    }

    @Test
    @DisplayName("验证 SettingsDialog 顶层样式、顶部标题栏与左侧侧边栏深色统合")
    void testSettingsDialogDarkModeAndLayout() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SettingsDialog dialog = new SettingsDialog(null);
        dialog.setSize(860, 560);

        JRootPane rootPane = dialog.getRootPane();
        assertNotNull(rootPane);

        // 1. 验证 macOS 原生全窗口内容与透明标题栏集成
        if (MacWindowUtils.isMac()) {
            assertEquals(Boolean.TRUE, rootPane.getClientProperty("apple.awt.fullWindowContent"),
                    "macOS 下应启用 fullWindowContent");
            assertEquals(Boolean.TRUE, rootPane.getClientProperty("apple.awt.transparentTitleBar"),
                    "macOS 下应启用 transparentTitleBar");
            assertEquals(Boolean.FALSE, rootPane.getClientProperty("apple.awt.windowTitleVisible"),
                    "macOS 下应隐藏原生窗口标题");
        }

        // 2. 验证 FlatLaf 标题栏与主体深色 100% 融合
        assertEquals(dialog.getContentPane().getBackground(),
                rootPane.getClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND),
                "标题栏背景色应与主体区域背景色一致");
        assertEquals(Boolean.FALSE, rootPane.getClientProperty(FlatClientProperties.TITLE_BAR_SHOW_TITLE),
                "应隐藏 FlatLaf 原生居中标题以采用左对齐自定义标题");

        // 3. 验证自定义顶部标题栏 titleBarPanel 及底部分割灰线
        JPanel titleBarPanel = dialog.getTitleBarPanel();
        assertNotNull(titleBarPanel, "应当存在自定义顶部标题栏");
        assertFalse(titleBarPanel.isOpaque(), "顶部标题栏应为透明以呈现主体纯深色背景");
        assertEquals(34, titleBarPanel.getPreferredSize().height, "顶部标题栏基准高度应为 34px");
        assertNotNull(titleBarPanel.getBorder(), "顶部标题栏应包含底部分割线边框");
        assertTrue(titleBarPanel.getBorder() instanceof javax.swing.border.CompoundBorder,
                "顶部标题栏边框应为包含分割线和内边距的 CompoundBorder");

        JLabel titleLabel = dialog.getTitleLabel();
        assertNotNull(titleLabel, "标题栏应包含标题标签");
        assertTrue(titleLabel.getFont().isBold(), "标题文本应为粗体");

        // 4. 验证左侧侧边栏改为主体区域深色
        JPanel leftSidebarPanel = dialog.getLeftSidebarPanel();
        assertNotNull(leftSidebarPanel, "应当存在左侧侧边栏");
        assertEquals(dialog.getContentPane().getBackground(), leftSidebarPanel.getBackground(),
                "左侧侧边栏背景色应与主体区域深色一致");

        // 5. 执行布局与渲染并输出快照验证
        Container contentPane = dialog.getContentPane();
        contentPane.setSize(860, 560);
        layoutRecursively(contentPane);

        BufferedImage img = new BufferedImage(860, 560, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        contentPane.paint(g2);
        g2.dispose();

        File outFile = new File("target/settings_dialog_snapshot.png");
        outFile.getParentFile().mkdirs();
        ImageIO.write(img, "png", outFile);
        assertTrue(outFile.exists() && outFile.length() > 0, "应成功生成 SettingsDialog 渲染快照");
        dialog.dispose();
    }

    @Test
    @DisplayName("验证导航树节点文字垂直绝对居中，无偏上问题")
    void testNavTreeRowVerticalCentering() throws Exception {
        if (GraphicsEnvironment.isHeadless()) return;
        SettingsDialog dialog = new SettingsDialog(null);
        dialog.setSize(900, 600);
        JTree navTree = dialog.getNavTree();

        // 验证 CellRenderer 的 Border 配置：不得包含任何导致文字被向上顶起的 bottom 内边距
        assertTrue(navTree.getCellRenderer() instanceof javax.swing.tree.DefaultTreeCellRenderer, "渲染器应为 DefaultTreeCellRenderer");
        javax.swing.tree.DefaultTreeCellRenderer renderer = (javax.swing.tree.DefaultTreeCellRenderer) navTree.getCellRenderer();
        if (renderer.getBorder() != null) {
            Insets insets = renderer.getBorder().getBorderInsets(renderer);
            assertEquals(0, insets.bottom, "渲染器底部边距必须为 0，杜绝将文字向上挤压的问题");
            assertTrue(insets.top <= 1, "渲染器顶部边距应小于等于 1 以保证完美居中");
        }

        // 选中第 0 行（外观与行为）
        navTree.setSelectionRow(0);

        // 渲染 JTree 到 BufferedImage
        BufferedImage img = new BufferedImage(300, 200, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        navTree.paint(g2);
        g2.dispose();

        File out = new File("/Users/hhuangjjingccheng/.gemini/antigravity/brain/18b7f468-fe8c-4970-ac74-e111d297128c/navtree_render.png");
        ImageIO.write(img, "png", out);
        dialog.dispose();
    }

    @Test
    @DisplayName("复现并验证终端设置折叠与点击收起行为")
    void testTerminalCollapseBug() throws Exception {
        if (GraphicsEnvironment.isHeadless()) return;
        SettingsDialog dialog = new SettingsDialog(null);
        dialog.setSize(900, 600);
        JTree navTree = dialog.getNavTree();

        // 找到终端设置节点
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) navTree.getModel().getRoot();
        DefaultMutableTreeNode terminalNode = null;
        for (int i = 0; i < root.getChildCount(); i++) {
            DefaultMutableTreeNode child = (DefaultMutableTreeNode) root.getChildAt(i);
            if (child.getUserObject() instanceof SettingsDialog.NavNodeUserObject uo) {
                if (uo.getTitle().contains("终端") || "card_terminal_display".equals(uo.getCardKey())) {
                    terminalNode = child;
                    break;
                }
            }
        }
        assertNotNull(terminalNode);

        // 选中第一个子节点（显示与字体）
        DefaultMutableTreeNode firstChild = (DefaultMutableTreeNode) terminalNode.getFirstChild();
        navTree.setSelectionPath(new TreePath(firstChild.getPath()));

        // 折叠终端设置父节点
        TreePath parentPath = new TreePath(terminalNode.getPath());
        navTree.collapsePath(parentPath);

        // 等待 invokeLater 执行
        SwingUtilities.invokeAndWait(() -> {});
        SwingUtilities.invokeAndWait(() -> {});

        // 验证收起后保持收起状态
        assertFalse(navTree.isExpanded(parentPath), "终端设置父节点折叠后必须保持折叠，不得被强制重新展开");

        // 模拟鼠标点击终端设置节点行（由于设置了 setToggleClickCount(1)，单击行即可切换展开/折叠）
        int row = navTree.getRowForPath(parentPath);
        assertTrue(row >= 0);
        Rectangle bounds = navTree.getRowBounds(row);
        java.awt.event.MouseEvent clickEvent = new java.awt.event.MouseEvent(
                navTree, java.awt.event.MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), 0,
                bounds.x + bounds.width / 2, bounds.y + bounds.height / 2, 1, false, java.awt.event.MouseEvent.BUTTON1);
        for (java.awt.event.MouseListener ml : navTree.getMouseListeners()) {
            ml.mousePressed(clickEvent);
        }
        SwingUtilities.invokeAndWait(() -> {});
        assertTrue(navTree.isExpanded(parentPath), "单击已收起的终端设置行，应自动展开子菜单");

        // 再次单击已展开的终端设置行，应自动收起子菜单
        for (java.awt.event.MouseListener ml : navTree.getMouseListeners()) {
            ml.mousePressed(clickEvent);
        }
        SwingUtilities.invokeAndWait(() -> {});
        assertFalse(navTree.isExpanded(parentPath), "再次单击已展开的终端设置行，应自动收起子菜单");

        dialog.dispose();
    }

    @Test
    @DisplayName("验证快捷键与导入导出树节点、卡片切换及组件排版")
    void testKeymapAndImportExportIntegration() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SettingsDialog dialog = new SettingsDialog(null);
        dialog.setSize(900, 600);

        JTree navTree = dialog.getNavTree();
        assertNotNull(navTree, "导航树不应为空");
        javax.swing.tree.TreeModel model = navTree.getModel();
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) model.getRoot();

        // 1. 验证树节点：快捷键 与 导入导出 均为顶级分类（与外观与行为同级，直接挂在 root 下）
        DefaultMutableTreeNode keymapNode = null;
        DefaultMutableTreeNode importExportNode = null;

        for (int i = 0; i < root.getChildCount(); i++) {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) root.getChildAt(i);
            if (node.getUserObject() instanceof SettingsDialog.NavNodeUserObject uo) {
                if ("card_keymap".equals(uo.getCardKey())) {
                    keymapNode = node;
                } else if ("card_import_export".equals(uo.getCardKey())) {
                    importExportNode = node;
                }
            }
        }

        assertNotNull(keymapNode, "快捷键节点应当作为一级顶级分类直接挂载在根节点下");
        assertSame(root, keymapNode.getParent(), "快捷键节点应与外观与行为同级（父节点为 root）");
        assertEquals(0, keymapNode.getChildCount(), "快捷键作为一级叶子节点不应有子分类");

        assertNotNull(importExportNode, "导入导出节点应当作为一级顶级分类直接挂载在根节点下");
        assertSame(root, importExportNode.getParent(), "导入导出节点应与外观与行为同级（父节点为 root）");
        assertEquals(0, importExportNode.getChildCount(), "导入导出作为一级叶子节点不应有子分类");

        // 2. 模拟切换至快捷键面板
        navTree.setSelectionPath(new javax.swing.tree.TreePath(keymapNode.getPath()));
        String breadcrumb = dialog.getBreadcrumbLabel().getText();
        assertFalse(breadcrumb.contains("›"), "快捷键作为一级分类，面包屑不应包含上一级分类箭头: " + breadcrumb);
        assertTrue(breadcrumb.contains("快捷键") || breadcrumb.contains("Keymap"),
                "面包屑导航应切换至快捷键: " + breadcrumb);

        // 导出快捷键一级分类视觉渲染快照
        BufferedImage keymapSnap = new BufferedImage(900, 600, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2Snap = keymapSnap.createGraphics();
        g2Snap.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2Snap.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        dialog.getContentPane().setSize(900, 600);
        layoutRecursively(dialog.getContentPane());
        dialog.getContentPane().paint(g2Snap);
        g2Snap.dispose();
        ImageIO.write(keymapSnap, "png", new File("target/settings_dialog_keymap_toplevel.png"));

        // 验证快捷键表格组件存在且行数 > 20
        java.util.List<JTable> tables = findComponents(dialog.getCardsPanel(), JTable.class);
        assertFalse(tables.isEmpty(), "快捷键卡片内应包含 JTable");
        JTable keymapTable = tables.getFirst();
        assertTrue(keymapTable.getRowCount() >= 20, "快捷键列表中应包含至少 20 项常用快捷键");

        // 验证渲染与绘制每一行无任何异常抛出（杜绝 FlatLaf 样式与边框解析崩溃）
        BufferedImage tableImg = new BufferedImage(800, 600, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = tableImg.createGraphics();
        assertDoesNotThrow(() -> {
            keymapTable.setSize(800, 600);
            keymapTable.paint(g2);
        }, "快捷键表格渲染过程中不应抛出任何异常");

        // 模拟鼠标滚轮滑动事件，验证滚动时不产生任何异常
        assertDoesNotThrow(() -> {
            java.awt.event.MouseWheelEvent wheelEvent = new java.awt.event.MouseWheelEvent(
                    keymapTable,
                    java.awt.event.MouseEvent.MOUSE_WHEEL,
                    System.currentTimeMillis(),
                    0,
                    100,
                    100,
                    1,
                    false,
                    java.awt.event.MouseWheelEvent.WHEEL_UNIT_SCROLL,
                    3,
                    3
            );
            for (java.awt.event.MouseWheelListener listener : keymapTable.getMouseWheelListeners()) {
                listener.mouseWheelMoved(wheelEvent);
            }
        }, "模拟鼠标滚轮滚动时不应抛出异常");
        g2.dispose();

        // 3. 模拟切换至导入导出面板
        navTree.setSelectionPath(new javax.swing.tree.TreePath(importExportNode.getPath()));
        breadcrumb = dialog.getBreadcrumbLabel().getText();
        assertFalse(breadcrumb.contains("›"), "导入导出作为一级分类，面包屑不应包含上一级分类箭头: " + breadcrumb);
        assertTrue(breadcrumb.contains("导入导出") || breadcrumb.contains("Import") || breadcrumb.contains("Export"),
                "面包屑导航应切换至导入导出: " + breadcrumb);

        // 验证导入导出卡片内包含 5 个核心配置文件的复选框
        java.util.List<JCheckBox> checkBoxes = findComponents(dialog.getCardsPanel(), JCheckBox.class);
        long jsonMatches = checkBoxes.stream()
                .filter(cb -> cb.getClientProperty("configFileType") instanceof com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType)
                .count();
        assertEquals(5, jsonMatches, "导入导出卡片内应包含 5 个核心 JSON 配置文件的选择框");

        // 验证包含覆盖与合并策略单选按钮
        java.util.List<JRadioButton> radioButtons = findComponents(dialog.getCardsPanel(), JRadioButton.class);
        assertEquals(2, radioButtons.size(), "导入导出卡片内应包含覆盖与增量合并 2 种策略单选");

        dialog.dispose();
    }

    @Test
    @DisplayName("验证终端文本选区效果控件联动、预设透明度与实时卡片渲染")
    void testTerminalSelectionSettingsAndPreview() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SettingsDialog dialog = new SettingsDialog(null);
        dialog.setSize(860, 600);
        layoutRecursively(dialog);

        assertNotNull(dialog.getSelectionModeSelectBtn(), "选区模式下拉应存在");
        assertNotNull(dialog.getSelectionColorBtn(), "选区颜色按钮应存在");
        assertNotNull(dialog.getSelectionOpacitySlider(), "选区透明度滑块应存在");
        assertNotNull(dialog.getSelectionPreviewCard(), "选区实时预览卡片应存在");

        // 1. 默认应为 AUTO 自适应模式，且滑块与颜色按钮保持始终可用（可随时点击交互，不再死锁灰显）
        assertEquals(0, dialog.getSelectionModeSelectBtn().getSelectedIndex());
        assertTrue(dialog.getSelectionColorBtn().isEnabled(), "选区颜色按钮应保持启用以响应点击");
        assertTrue(dialog.getSelectionOpacitySlider().isEnabled(), "选区透明度滑块应始终保持启用以响应点击与拖动");

        // 2. 切换到自定义模式 (index 4)
        dialog.getSelectionModeSelectBtn().setSelectedIndex(4);
        assertTrue(dialog.getSelectionColorBtn().isEnabled(), "自定义模式下颜色按钮应启用");
        assertTrue(dialog.getSelectionOpacitySlider().isEnabled(), "自定义模式下透明度滑块应启用");

        // 3. 切换到经典深天蓝 (index 1)
        dialog.getSelectionModeSelectBtn().setSelectedIndex(1);
        assertEquals(65, dialog.getSelectionOpacitySlider().getValue(), "IDEA 深天蓝默认透明度应为 65%");

        // 4. 切换到极简通透蓝 (index 2)
        dialog.getSelectionModeSelectBtn().setSelectedIndex(2);
        assertEquals(45, dialog.getSelectionOpacitySlider().getValue(), "通透蓝默认透明度应为 45%");

        // 5. 切换到冰霜灰白微光 (index 3)
        dialog.getSelectionModeSelectBtn().setSelectedIndex(3);
        assertEquals(22, dialog.getSelectionOpacitySlider().getValue(), "冰霜微光默认透明度应为 22%");

        // 5.1 验证在预设模式下用户主动拖拽滑块，自动平滑升级为自定义模式 (index 4)
        dialog.getSelectionOpacitySlider().setValue(80);
        assertEquals(4, dialog.getSelectionModeSelectBtn().getSelectedIndex(), "用户主动调节透明度应自动升级为自定义模式");
        assertEquals(80, dialog.getSelectionOpacitySlider().getValue());

        // 6. 验证预览卡片离屏绘制正常无异常
        JPanel previewCard = dialog.getSelectionPreviewCard();
        previewCard.setSize(380, 80);
        BufferedImage img = new BufferedImage(380, 80, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        assertDoesNotThrow(() -> previewCard.paint(g2));
        g2.dispose();

        dialog.dispose();
    }

    @Test
    @DisplayName("验证区域背景壁纸 1:1 窗口微缩布局图 (Mini-Map) 与左/中/右/下空间双向联动")
    void testAreaWallpaperMiniMapAndSpatialOrder() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SettingsDialog dialog = new SettingsDialog(null);
        try {
            dialog.setSize(860, 600);
            layoutRecursively(dialog);

            // 切换到「区域背景 › 主体」卡片，并验证「区域背景」下设「主体」「弹框」两个子节点
            JTree navTree = dialog.getNavTree();
            javax.swing.tree.DefaultMutableTreeNode root =
                    (javax.swing.tree.DefaultMutableTreeNode) navTree.getModel().getRoot();
            javax.swing.tree.DefaultMutableTreeNode mainNode = null;
            javax.swing.tree.DefaultMutableTreeNode dialogNode = null;
            java.util.Enumeration<javax.swing.tree.TreeNode> e = root.depthFirstEnumeration();
            while (e.hasMoreElements()) {
                javax.swing.tree.DefaultMutableTreeNode node =
                        (javax.swing.tree.DefaultMutableTreeNode) e.nextElement();
                if (node.getUserObject() instanceof SettingsDialog.NavNodeUserObject uo) {
                    if ("card_area_wallpapers".equals(uo.getCardKey()) && node.isLeaf()) {
                        mainNode = node;
                    } else if ("card_dialog_wallpaper".equals(uo.getCardKey())) {
                        dialogNode = node;
                    }
                }
            }
            assertNotNull(mainNode, "「区域背景 › 主体」叶子节点应存在");
            assertNotNull(dialogNode, "「区域背景 › 弹框」叶子节点应存在");
            assertSame(mainNode.getParent(), dialogNode.getParent(), "「主体」与「弹框」应挂载于同一父节点「区域背景」下");

            navTree.setSelectionPath(new javax.swing.tree.TreePath(mainNode.getPath()));
            layoutRecursively(dialog);
            assertTrue(dialog.getBreadcrumbLabel().getText().contains("区域背景")
                    || dialog.getBreadcrumbLabel().getText().contains("Area Background"));

            java.lang.reflect.Field previewF = SettingsDialog.class.getDeclaredField("areaWpPreviewCard");
            previewF.setAccessible(true);
            JPanel miniMap = (JPanel) previewF.get(dialog);
            assertNotNull(miniMap, "1:1 窗口微缩布局图应存在");

            java.lang.reflect.Field selectorF = SettingsDialog.class.getDeclaredField("areaSelectorBtn");
            selectorF.setAccessible(true);
            com.jgl.bovinishell.ui.components.DropdownSelectButton<?> selectorBtn =
                    (com.jgl.bovinishell.ui.components.DropdownSelectButton<?>) selectorF.get(dialog);
            assertNotNull(selectorBtn, "区域选择下拉框应存在");

            java.lang.reflect.Field curAreaF = SettingsDialog.class.getDeclaredField("currentSelectedArea");
            curAreaF.setAccessible(true);

            java.lang.reflect.Method computeZonesM = SettingsDialog.class.getDeclaredMethod(
                    "computeMiniMapZoneBounds", int.class, int.class);
            computeZonesM.setAccessible(true);

            miniMap.setSize(486, 218);
            @SuppressWarnings("unchecked")
            java.util.Map<com.jgl.bovinishell.model.AreaType, Rectangle> zones =
                    (java.util.Map<com.jgl.bovinishell.model.AreaType, Rectangle>) computeZonesM.invoke(
                            dialog, miniMap.getWidth(), miniMap.getHeight());

            // 依次模拟点击微缩图中的 左(EXPLORER) -> 中(TERMINAL) -> 右(SYSTEM_INFO) -> 下(SFTP)
            com.jgl.bovinishell.model.AreaType[] expectedOrder = {
                    com.jgl.bovinishell.model.AreaType.EXPLORER,
                    com.jgl.bovinishell.model.AreaType.TERMINAL,
                    com.jgl.bovinishell.model.AreaType.SYSTEM_INFO,
                    com.jgl.bovinishell.model.AreaType.SFTP
            };
            for (int i = 0; i < expectedOrder.length; i++) {
                com.jgl.bovinishell.model.AreaType target = expectedOrder[i];
                Rectangle r = zones.get(target);
                assertNotNull(r);
                int clickX = r.x + r.width / 2;
                int clickY = r.y + r.height / 2;
                java.awt.event.MouseEvent clickEvt = new java.awt.event.MouseEvent(
                        miniMap,
                        java.awt.event.MouseEvent.MOUSE_PRESSED,
                        System.currentTimeMillis(),
                        java.awt.event.InputEvent.BUTTON1_DOWN_MASK,
                        clickX,
                        clickY,
                        1,
                        false,
                        java.awt.event.MouseEvent.BUTTON1
                );
                for (java.awt.event.MouseListener ml : miniMap.getMouseListeners()) {
                    ml.mousePressed(clickEvt);
                }
                assertEquals(target, curAreaF.get(dialog), "点击微缩图区块后应立即切换当前区域为 " + target);
                assertEquals(i, selectorBtn.getSelectedIndex(), "下拉框选中项索引应按 左->中->右->下 同步更新");
            }

            // 选中「中间区域 · 终端与欢迎页」进行离屏渲染验证
            selectorBtn.setSelectedIndex(1);
            assertEquals(com.jgl.bovinishell.model.AreaType.TERMINAL, curAreaF.get(dialog));

            BufferedImage snap = new BufferedImage(860, 600, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = snap.createGraphics();
            dialog.getContentPane().paint(g2);
            g2.dispose();

            File outFile = new File("target/area_wallpaper_minimap_snapshot.png");
            javax.imageio.ImageIO.write(snap, "PNG", outFile);
            assertTrue(outFile.exists() && outFile.length() > 0);

            // 切换到「区域背景 › 弹框」卡片进行微缩区块点击交互与离屏渲染验证
            navTree.setSelectionPath(new javax.swing.tree.TreePath(dialogNode.getPath()));
            layoutRecursively(dialog);
            assertTrue(dialog.getBreadcrumbLabel().getText().contains("弹框")
                    || dialog.getBreadcrumbLabel().getText().contains("Dialogs"));

            java.lang.reflect.Field dlgSelectorField = SettingsDialog.class.getDeclaredField("dialogAreaSelectorBtn");
            dlgSelectorField.setAccessible(true);
            com.jgl.bovinishell.ui.components.DropdownSelectButton dlgSelectorBtn =
                    (com.jgl.bovinishell.ui.components.DropdownSelectButton) dlgSelectorField.get(dialog);
            assertNotNull(dlgSelectorBtn, "弹框设置页应包含配置区域下拉选择器");

            java.lang.reflect.Field dlgMiniMapField = SettingsDialog.class.getDeclaredField("dialogWpPreviewCard");
            dlgMiniMapField.setAccessible(true);
            JPanel dlgMiniMap = (JPanel) dlgMiniMapField.get(dialog);
            assertNotNull(dlgMiniMap);

            java.lang.reflect.Field curDlgAreaF = SettingsDialog.class.getDeclaredField("currentSelectedDialogArea");
            curDlgAreaF.setAccessible(true);

            java.lang.reflect.Method computeDlgZonesM = SettingsDialog.class.getDeclaredMethod(
                    "computeDialogMiniMapZoneBounds", int.class, int.class);
            computeDlgZonesM.setAccessible(true);

            dlgMiniMap.setSize(486, 200);
            @SuppressWarnings("unchecked")
            java.util.Map<com.jgl.bovinishell.model.AreaType, Rectangle> dlgZones =
                    (java.util.Map<com.jgl.bovinishell.model.AreaType, Rectangle>) computeDlgZonesM.invoke(
                            dialog, dlgMiniMap.getWidth(), dlgMiniMap.getHeight());

            // 依次模拟点击弹框微缩图中的 窗(DIALOG) -> 菜(POPUP_MENU) -> 浮(FLOATING_POPOVER)
            com.jgl.bovinishell.model.AreaType[] expectedDlgOrder = {
                    com.jgl.bovinishell.model.AreaType.DIALOG,
                    com.jgl.bovinishell.model.AreaType.POPUP_MENU,
                    com.jgl.bovinishell.model.AreaType.FLOATING_POPOVER
            };
            for (int i = 0; i < expectedDlgOrder.length; i++) {
                com.jgl.bovinishell.model.AreaType target = expectedDlgOrder[i];
                Rectangle r = dlgZones.get(target);
                assertNotNull(r);
                int clickX = r.x + r.width / 2;
                int clickY = r.y + r.height / 2;
                java.awt.event.MouseEvent clickEvt = new java.awt.event.MouseEvent(
                        dlgMiniMap,
                        java.awt.event.MouseEvent.MOUSE_PRESSED,
                        System.currentTimeMillis(),
                        java.awt.event.InputEvent.BUTTON1_DOWN_MASK,
                        clickX,
                        clickY,
                        1,
                        false,
                        java.awt.event.MouseEvent.BUTTON1
                );
                for (java.awt.event.MouseListener ml : dlgMiniMap.getMouseListeners()) {
                    ml.mousePressed(clickEvt);
                }
                assertEquals(target, curDlgAreaF.get(dialog), "点击弹框微缩图区块后应立即切换当前区域为 " + target);
                assertEquals(i, dlgSelectorBtn.getSelectedIndex(), "弹框下拉框选中项索引应按 窗->菜->浮 同步更新");
            }

            // 选中「[菜] 右键与下拉操作菜单」进行离屏渲染验证
            dlgSelectorBtn.setSelectedIndex(1);
            assertEquals(com.jgl.bovinishell.model.AreaType.POPUP_MENU, curDlgAreaF.get(dialog));

            BufferedImage dlgSnap = new BufferedImage(860, 600, BufferedImage.TYPE_INT_ARGB);
            Graphics2D dg2 = dlgSnap.createGraphics();
            dialog.getContentPane().paint(dg2);
            dg2.dispose();

            File dlgOutFile = new File("target/dialog_wallpaper_settings_snapshot.png");
            javax.imageio.ImageIO.write(dlgSnap, "PNG", dlgOutFile);
            assertTrue(dlgOutFile.exists() && dlgOutFile.length() > 0);
        } finally {
            dialog.dispose();
        }
    }

    @Test
    @DisplayName("验证壁纸选择器点击选中图片时右侧 Accessory 预览面板切换与缩略图渲染")
    void testImageHoverPreviewSupportInFileChooser() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        // 1. 生成一张临时测试图片 (640x360)
        File tempImgFile = File.createTempFile("bovini_select_preview_", ".png");
        tempImgFile.deleteOnExit();
        BufferedImage sample = new BufferedImage(640, 360, BufferedImage.TYPE_INT_RGB);
        Graphics2D sg = sample.createGraphics();
        sg.setPaint(new GradientPaint(0, 0, new Color(37, 99, 235), 640, 360, new Color(16, 185, 129)));
        sg.fillRect(0, 0, 640, 360);
        sg.dispose();
        ImageIO.write(sample, "png", tempImgFile);

        // 2. 验证 ImageHoverPreviewSupport 元数据解码与缩略图缩放
        assertTrue(com.jgl.bovinishell.ui.components.ImageHoverPreviewSupport.isImageFile(tempImgFile));
        com.jgl.bovinishell.ui.components.ImageHoverPreviewSupport.ImagePreviewMeta meta =
                com.jgl.bovinishell.ui.components.ImageHoverPreviewSupport.decodeThumbnailMeta(tempImgFile);
        assertNotNull(meta, "应成功解码图片预览元数据");
        assertEquals(640, meta.getOriginalWidth());
        assertEquals(360, meta.getOriginalHeight());
        assertTrue(meta.getThumbnail().getWidth() <= 480);

        // 3. 验证 createWallpaperFileChooser 挂载右侧实时预览 Accessory 面板，且点击选中文件触发预览切换
        JFileChooser chooser = com.jgl.bovinishell.ui.components.ImageHoverPreviewSupport.createWallpaperFileChooser(
                tempImgFile.getAbsolutePath());
        assertNotNull(chooser.getAccessory(), "JFileChooser 应挂载右侧照片预览面板");
        assertTrue(chooser.getAccessory() instanceof com.jgl.bovinishell.ui.components.ImageHoverPreviewSupport.PreviewCanvasPanel);

        com.jgl.bovinishell.ui.components.ImageHoverPreviewSupport.PreviewCanvasPanel canvas =
                (com.jgl.bovinishell.ui.components.ImageHoverPreviewSupport.PreviewCanvasPanel) chooser.getAccessory();
        chooser.setSelectedFile(tempImgFile);
        assertEquals(tempImgFile, canvas.getTargetFile(), "点击选中图片文件时右侧预览面板应切换至目标文件");

        // 4. 验证预览画板离屏渲染正常
        canvas.setSize(192, 220);
        canvas.showPreview(meta);
        BufferedImage previewSnap = new BufferedImage(192, 220, BufferedImage.TYPE_INT_ARGB);
        Graphics2D pg = previewSnap.createGraphics();
        assertDoesNotThrow(() -> canvas.paint(pg));
        pg.dispose();

        File previewOut = new File("target/wallpaper_hover_preview_snapshot.png");
        ImageIO.write(previewSnap, "PNG", previewOut);
        assertTrue(previewOut.exists() && previewOut.length() > 0);

        // 5. 验证 JFileChooser 弹窗在挂载 DialogWallpaperSupport 后布局尺寸正常（非 0x0），文件列表与预览面板均可正常渲染与交互
        JDialog fcDialog = new JDialog((Frame) null, "ChooserTest", true);
        try {
            fcDialog.getContentPane().setLayout(new BorderLayout());
            fcDialog.getContentPane().add(chooser, BorderLayout.CENTER);
            fcDialog.pack();
            com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.install(fcDialog);
            assertTrue(fcDialog.getContentPane() instanceof com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.DialogWallpaperContentPane);
            assertTrue(fcDialog.getContentPane().getWidth() > 0 && fcDialog.getContentPane().getHeight() > 0,
                    "挂载弹框壁纸画布后 JFileChooser 的 ContentPane 尺寸必须大于 0，确保文件列表与点击预览正常响应");
            assertTrue(chooser.getWidth() > 0 && chooser.getHeight() > 0,
                    "JFileChooser 组件自身布局宽高必须大于 0");
        } finally {
            fcDialog.dispose();
        }
    }

    @Test
    @DisplayName("验证全量弹框 5 级分类体系 (PopupCategory) 与弹框背景壁纸 (AreaType.DIALOG) 渲染")
    void testDialogTaxonomyAndDialogWallpaperRendering() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        // 1. 验证 5 级弹框分类与全量目录注册表
        assertEquals(5, com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.PopupCategory.values().length);
        assertFalse(com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.getDialogCatalog().isEmpty());

        SettingsDialog dialog = new SettingsDialog(null);
        JPopupMenu popupMenu = new JPopupMenu();
        popupMenu.add(new JMenuItem("新建本地终端"));
        popupMenu.add(new JMenuItem("设置"));
        com.jgl.bovinishell.ui.transfer.TransferProgressPopup transferPopup =
                new com.jgl.bovinishell.ui.transfer.TransferProgressPopup(null, new JButton());

        assertEquals(com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.PopupCategory.MODAL_WINDOW,
                com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.classifyComponent(dialog));
        assertEquals(com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.PopupCategory.CONTEXT_MENU,
                com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.classifyComponent(popupMenu));
        assertEquals(com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.PopupCategory.FLOATING_POPOVER,
                com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.classifyComponent(transferPopup));

        // 2. 验证 JDialog 已安装 DialogWallpaperContentPane
        assertTrue(dialog.getContentPane() instanceof com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.DialogWallpaperContentPane,
                "SettingsDialog 的 contentPane 应为支持弹框壁纸渲染的 DialogWallpaperContentPane");

        // 3. 验证 JPopupMenu 与 TransferProgressPopup 离屏渲染正常
        com.jgl.bovinishell.utils.ThemeUtils.configureGlobalArcStyles();
        popupMenu.updateUI();
        assertTrue(popupMenu.getUI() instanceof com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.WallpaperPopupMenuUI,
                "JPopupMenu 应使用支持弹框壁纸渲染的 WallpaperPopupMenuUI");

        popupMenu.setSize(180, 90);
        BufferedImage menuImg = new BufferedImage(180, 90, BufferedImage.TYPE_INT_ARGB);
        Graphics2D mg = menuImg.createGraphics();
        assertDoesNotThrow(() -> popupMenu.paint(mg));
        mg.dispose();

        BufferedImage cardImg = new BufferedImage(360, 220, BufferedImage.TYPE_INT_ARGB);
        Graphics2D cg = cardImg.createGraphics();
        assertDoesNotThrow(() -> com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport.paintPopupCardBackground(cg, 360, 220, 12, true));
        cg.dispose();

        transferPopup.dispose();
        dialog.dispose();
    }

    @SuppressWarnings("unchecked")
    private static <T extends Component> java.util.List<T> findComponents(Container parent, Class<T> clazz) {
        java.util.List<T> list = new java.util.ArrayList<>();
        for (Component c : parent.getComponents()) {
            if (clazz.isInstance(c)) {
                list.add((T) c);
            }
            if (c instanceof Container cc) {
                list.addAll(findComponents(cc, clazz));
            }
        }
        return list;
    }

    private static void layoutRecursively(Container c) {
        c.doLayout();
        for (Component child : c.getComponents()) {
            if (child instanceof Container cc) {
                layoutRecursively(cc);
            }
        }
    }
}
