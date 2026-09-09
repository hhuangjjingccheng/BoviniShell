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
