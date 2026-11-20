package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitChangeStatus;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitFileChange;
import com.jgl.bovinishell.ui.dialog.KeyManagerDialog;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.ui.sync.BranchTreeCellRenderer;
import com.jgl.bovinishell.ui.sync.CommitFileListCellRenderer;
import com.jgl.bovinishell.ui.sync.GitLogPanel;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import javax.swing.table.TableCellRenderer;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreeCellRenderer;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("全局统一选中效果与 RGB/透明度配置及渲染器架构测试")
public class GlobalSelectionUnifiedTest {

    @BeforeAll
    static void setUpAll() {
        I18nUtils.setLocale(java.util.Locale.SIMPLIFIED_CHINESE);
        ThemeUtils.initLookAndFeel();
    }

    @Test
    @DisplayName("测试 AppConfig 选中颜色与透明度字段的默认值、范围约束与 RGBA 计算")
    void testAppConfigSelectionProperties() {
        AppConfig config = new AppConfig();
        assertEquals("#2F64CA", config.getSelectionColor(), "默认选中颜色应为截图最亮蓝 #2F64CA");
        assertEquals(100, config.getSelectionOpacity(), "默认不透明度应为 100%");

        Color effective = config.getEffectiveSelectionColor();
        assertNotNull(effective);
        assertEquals(47, effective.getRed());
        assertEquals(100, effective.getGreen());
        assertEquals(202, effective.getBlue());
        assertEquals(255, effective.getAlpha(), "100% 不透明度对应 Alpha 255");

        // 修改为半透明红色
        config.setSelectionColor("#FF0000");
        config.setSelectionOpacity(50);
        Color redHalf = config.getEffectiveSelectionColor();
        assertEquals(255, redHalf.getRed());
        assertEquals(0, redHalf.getGreen());
        assertEquals(0, redHalf.getBlue());
        assertEquals(128, redHalf.getAlpha(), "50% 不透明度对应 Alpha 128");

        // 边界约束
        config.setSelectionOpacity(-20);
        assertEquals(0, config.getSelectionOpacity(), "不透明度下限应被 clamp 到 0");
        config.setSelectionOpacity(150);
        assertEquals(100, config.getSelectionOpacity(), "不透明度上限应被 clamp 到 100");

        // 空值回退安全
        config.setSelectionColor("");
        assertEquals("#2F64CA", config.getSelectionColor(), "空值应安全回退默认 #2F64CA");
    }

    @Test
    @DisplayName("测试 ThemeUtils.applySelectionColors 全局注入 UIManager 规范")
    void testThemeUtilsApplySelectionColors() {
        AppConfig config = new AppConfig();
        config.setSelectionColor("#3574F0");
        config.setSelectionOpacity(80);

        ThemeUtils.applySelectionColors(config);

        Color expectedColor = config.getEffectiveSelectionColor();
        assertEquals(expectedColor, UIManager.getColor("Tree.selectionBackground"));
        assertEquals(expectedColor, UIManager.getColor("Tree.selectionInactiveBackground"));
        assertEquals(Color.WHITE, UIManager.getColor("Tree.selectionForeground"));
        assertEquals(Color.WHITE, UIManager.getColor("Tree.selectionInactiveForeground"));
        assertEquals(6, UIManager.getInt("Tree.selectionArc"));

        assertEquals(expectedColor, UIManager.getColor("Table.selectionBackground"));
        assertEquals(expectedColor, UIManager.getColor("Table.selectionInactiveBackground"));
        assertEquals(Color.WHITE, UIManager.getColor("Table.selectionForeground"));
        assertEquals(Color.WHITE, UIManager.getColor("Table.selectionInactiveForeground"));
        assertEquals(6, UIManager.getInt("Table.selectionArc"));

        assertEquals(expectedColor, UIManager.getColor("List.selectionBackground"));
        assertEquals(expectedColor, UIManager.getColor("List.selectionInactiveBackground"));
        assertEquals(Color.WHITE, UIManager.getColor("List.selectionForeground"));
        assertEquals(Color.WHITE, UIManager.getColor("List.selectionInactiveForeground"));
        assertEquals(6, UIManager.getInt("List.selectionArc"));

        assertEquals(expectedColor, ThemeUtils.getSelectionBackground());
        assertEquals(Color.WHITE, ThemeUtils.getSelectionForeground());
    }

    @Test
    @DisplayName("测试 SettingsDialog 外观面板中全局选中控件的交互、联动与重置")
    void testSettingsDialogGlobalSelectionControls() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            SettingsDialog dialog = new SettingsDialog(null);
            dialog.pack();

            JSlider opacitySlider = dialog.getGlobalSelectionOpacitySlider();
            JButton colorBtn = dialog.getGlobalSelectionColorBtn();
            JLabel hexLabel = dialog.getGlobalSelectionColorHexLabel();
            JSpinner rSpinner = dialog.getGlobalSelectionRSpinner();
            JSpinner gSpinner = dialog.getGlobalSelectionGSpinner();
            JSpinner bSpinner = dialog.getGlobalSelectionBSpinner();
            JPanel previewCard = dialog.getGlobalSelectionPreviewCard();

            assertNotNull(opacitySlider, "选中不透明度滑块必须存在");
            assertNotNull(colorBtn, "选中颜色拾色按钮必须存在");
            assertNotNull(hexLabel, "选中颜色 Hex 标签必须存在");
            assertNotNull(rSpinner, "R 微调框必须存在");
            assertNotNull(gSpinner, "G 微调框必须存在");
            assertNotNull(bSpinner, "B 微调框必须存在");
            assertNotNull(previewCard, "微缩实时预览卡片必须存在");

            // 初始值验证
            assertEquals(100, opacitySlider.getValue(), "初始不透明度应为 100%");
            assertEquals("#2F64CA", hexLabel.getText(), "初始 Hex 应为 #2F64CA");
            assertEquals(47, ((Number) rSpinner.getValue()).intValue());
            assertEquals(100, ((Number) gSpinner.getValue()).intValue());
            assertEquals(202, ((Number) bSpinner.getValue()).intValue());

            // 联动调节透明度
            opacitySlider.setValue(60);
            assertEquals(60, dialog.getCurrentGlobalSelectionOpacity());

            // 联动调节 RGB
            rSpinner.setValue(10);
            gSpinner.setValue(20);
            bSpinner.setValue(30);
            assertEquals("#0A141E", hexLabel.getText());
            assertEquals("#0A141E", dialog.getCurrentGlobalSelectionColorHex());

            // 验证重置默认同步逻辑
            try {
                Field colorHexField = SettingsDialog.class.getDeclaredField("currentGlobalSelectionColorHex");
                colorHexField.setAccessible(true);
                colorHexField.set(dialog, "#2F64CA");

                Field opacityField = SettingsDialog.class.getDeclaredField("currentGlobalSelectionOpacity");
                opacityField.setAccessible(true);
                opacityField.set(dialog, 100);

                Method syncMethod = SettingsDialog.class.getDeclaredMethod("syncGlobalSelectionControls");
                syncMethod.setAccessible(true);
                syncMethod.invoke(dialog);

                assertEquals(100, opacitySlider.getValue(), "重置后不透明度应恢复为 100%");
                assertEquals("#2F64CA", hexLabel.getText(), "重置后 Hex 应恢复为 #2F64CA");
                assertEquals(47, ((Number) rSpinner.getValue()).intValue());
                assertEquals(100, ((Number) gSpinner.getValue()).intValue());
                assertEquals(202, ((Number) bSpinner.getValue()).intValue());
            } catch (Exception e) {
                fail("调用 syncGlobalSelectionControls 失败: " + e.getMessage());
            }

            dialog.dispose();
        });
    }

    @Test
    @DisplayName("测试 CommitFileListCellRenderer 渲染选中项时使用全局统一颜色与白字")
    void testCommitFileListCellRendererSelection() {
        AppConfig config = new AppConfig();
        config.setSelectionColor("#2F64CA");
        config.setSelectionOpacity(100);
        ThemeUtils.applySelectionColors(config);

        CommitFileListCellRenderer renderer = new CommitFileListCellRenderer();
        JList<GitFileChange> list = new JList<>();
        GitFileChange change = new GitFileChange("app_config.json",
                GitChangeStatus.MODIFIED, 12, 12);

        // 未选中态
        Component unselComp = renderer.getListCellRendererComponent(list, change, 0, false, false);
        assertNotNull(unselComp);

        // 选中态
        Component selComp = renderer.getListCellRendererComponent(list, change, 0, true, false);
        assertNotNull(selComp);

        // 验证绘制时不崩溃且能正常渲染
        BufferedImage img = new BufferedImage(300, 30, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        renderer.setSize(300, 30);
        renderer.paint(g2);
        g2.dispose();

        // 验证选中态绘制包含统一选中的像素色彩
        int pixelRgb = img.getRGB(150, 15);
        Color pixelColor = new Color(pixelRgb, true);
        assertEquals(47, pixelColor.getRed());
        assertEquals(100, pixelColor.getGreen());
        assertEquals(202, pixelColor.getBlue());
        assertEquals(255, pixelColor.getAlpha());
    }

    @Test
    @DisplayName("测试 BranchTreeCellRenderer 渲染选中项时使用全局统一颜色与白字")
    void testBranchTreeCellRendererSelection() {
        AppConfig config = new AppConfig();
        config.setSelectionColor("#2F64CA");
        config.setSelectionOpacity(100);
        ThemeUtils.applySelectionColors(config);

        BranchTreeCellRenderer renderer = new BranchTreeCellRenderer();
        JTree tree = new JTree();
        DefaultMutableTreeNode node = new DefaultMutableTreeNode("main");

        Component selComp = renderer.getTreeCellRendererComponent(tree, node, true, true, true, 0, true);
        assertNotNull(selComp);
        assertEquals(ThemeUtils.getSelectionForeground(), selComp.getForeground(), "选中态前景色应统一为白色");

        BufferedImage img = new BufferedImage(200, 26, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        renderer.setSize(200, 26);
        renderer.paint(g2);
        g2.dispose();

        int pixelRgb = img.getRGB(50, 13);
        Color pixelColor = new Color(pixelRgb, true);
        assertEquals(47, pixelColor.getRed());
        assertEquals(100, pixelColor.getGreen());
        assertEquals(202, pixelColor.getBlue());
    }

    @Test
    @DisplayName("测试 KeyManagerPanel 与 KeyManagerDialog 表格选中渲染")
    void testKeyManagerTableSelection() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            AppConfig config = new AppConfig();
            config.setSelectionColor("#2F64CA");
            config.setSelectionOpacity(100);
            ThemeUtils.applySelectionColors(config);

            KeyManagerPanel panel = new KeyManagerPanel(null);
            JTable table = panel.getKeyTable();
            assertNotNull(table);
            assertFalse(table.isOpaque());

            // 验证单元格渲染器选中时使用纯白前景色
            TableCellRenderer renderer0 = table.getColumnModel().getColumn(0).getCellRenderer();
            Component comp0 = renderer0.getTableCellRendererComponent(table, "测试密钥", true, false, 0, 0);
            assertEquals(ThemeUtils.getSelectionForeground(), comp0.getForeground(), "密钥名称选中时应为高对比白字");

            TableCellRenderer renderer1 = table.getColumnModel().getColumn(1).getCellRenderer();
            Component comp1 = renderer1.getTableCellRendererComponent(table, "/Users/test/key.pem", true, false, 0, 1);
            assertEquals(ThemeUtils.getSelectionForeground(), comp1.getForeground(), "密钥路径选中时应为高对比白字");

            // 验证 PlaybookPanel 步骤表格选中渲染与前景色
            PlaybookPanel playbookPanel = new PlaybookPanel();
            JTable stepsTable = null;
            try {
                Field tableField = PlaybookPanel.class.getDeclaredField("stepsTable");
                tableField.setAccessible(true);
                stepsTable = (JTable) tableField.get(playbookPanel);
            } catch (Exception e) {
                fail("获取 stepsTable 字段失败: " + e.getMessage());
            }
            assertNotNull(stepsTable, "Playbook stepsTable 必须存在");

            TableCellRenderer stepRenderer = stepsTable.getColumnModel().getColumn(1).getCellRenderer();
            Component stepComp = stepRenderer.getTableCellRendererComponent(stepsTable, "检查系统运行...", true, false, 0, 1);
            assertEquals(ThemeUtils.getSelectionForeground(), stepComp.getForeground(), "步骤名称选中时前景色应统一为纯白高对比度");
            assertFalse(stepComp.isOpaque(), "单元格渲染器自身应保持透明以便绘制底层圆角高亮");

            // 验证 stepsTable 选中行绘制统一选中背景色
            stepsTable.setSize(300, 100);
            stepsTable.setRowSelectionInterval(0, 0);
            BufferedImage stepImg = new BufferedImage(300, 100, BufferedImage.TYPE_INT_ARGB);
            Graphics2D gStep = stepImg.createGraphics();
            stepsTable.paint(gStep);
            gStep.dispose();
            int stepPixel = stepImg.getRGB(100, 12);
            Color stepColor = new Color(stepPixel, true);
            assertEquals(47, stepColor.getRed(), "步骤表格选中行 R 分量应为 47");
            assertEquals(100, stepColor.getGreen(), "步骤表格选中行 G 分量应为 100");
            assertEquals(202, stepColor.getBlue(), "步骤表格选中行 B 分量应为 202");
        });
    }

    @Test
    @DisplayName("生成 PlaybookPanel 步骤选中态高保真渲染图")
    void testPlaybookSelectionVisual() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                AppConfig config = new AppConfig();
                config.setSelectionColor("#2F64CA");
                config.setSelectionOpacity(100);
                ThemeUtils.applySelectionColors(config);

                PlaybookPanel panel = new PlaybookPanel();
                Field tableField = PlaybookPanel.class.getDeclaredField("stepsTable");
                tableField.setAccessible(true);
                JTable table = (JTable) tableField.get(panel);

                Field modelField = PlaybookPanel.class.getDeclaredField("stepsTableModel");
                modelField.setAccessible(true);
                javax.swing.table.DefaultTableModel model = (javax.swing.table.DefaultTableModel) modelField.get(panel);
                model.setRowCount(0);
                model.addRow(new Object[]{"1", "检查系统运行...", "uptime"});
                model.addRow(new Object[]{"2", "CPU 物理拓扑...", "lscpu | head -n 20"});
                model.addRow(new Object[]{"3", "内存使用率与...", "free -h"});
                model.addRow(new Object[]{"4", "磁盘分区与 I...", "df -hT && df -i"});

                int w = 340;
                int h = 420;
                panel.setSize(w, h);
                layoutComponent(panel);

                table.setRowSelectionInterval(2, 2); // 选中第 3 行，与用户截图完全一致

                BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = img.createGraphics();
                panel.paint(g2);
                g2.dispose();

                File out = new File("/Users/hhuangjjingccheng/.gemini/antigravity/brain/46b1e75e-a936-40ed-8afd-4512dd68cbb9/playbook_selection_verified.png");
                javax.imageio.ImageIO.write(img, "png", out);
            } catch (Exception e) {
                fail("生成 PlaybookPanel 视觉验证图失败: " + e.getMessage());
            }
        });
    }

    private void layoutComponent(Component c) {
        c.doLayout();
        if (c instanceof Container) {
            for (Component child : ((Container) c).getComponents()) {
                layoutComponent(child);
            }
        }
    }
}
