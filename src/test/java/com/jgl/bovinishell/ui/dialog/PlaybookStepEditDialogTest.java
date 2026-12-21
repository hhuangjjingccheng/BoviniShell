package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.playbook.JsonPlaybookRepository;
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.PlaybookExecutionEngine;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.ui.PlaybookPanel;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("运维剧本编排步骤编辑弹窗与双击交互测试")
public class PlaybookStepEditDialogTest {
    private static final Logger log = LoggerFactory.getLogger(PlaybookStepEditDialogTest.class);

    @Test
    void testPlaybookStepEditDialogVisualRender() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JDialog");

        SwingUtilities.invokeAndWait(() -> {
            try {
                ThemeUtils.initLookAndFeel();
                PlaybookStepEditDialog dialog = createSampleStepDialog();
                try {
                    renderVisualArtifacts(dialog);

                    // 验证核心组件绑定与初始状态
                    JTextField nameField = findFieldComponent(dialog, "nameField", JTextField.class);
                    assertNotNull(nameField);
                    assertEquals("CPU 物理拓扑与架构状态", nameField.getText());

                    JTextArea cmdArea = findFieldComponent(dialog, "commandArea", JTextArea.class);
                    assertNotNull(cmdArea);
                    assertEquals("lscpu | head -n 15 || top -bn1 | head -n 15", cmdArea.getText());
                    assertEquals(Boolean.TRUE, cmdArea.getClientProperty(FallbackTextAreaUI.PROPERTY_SYNTAX_SHELL),
                            "执行命令编辑区应启用 Shell 语法高亮");

                    JScrollPane cmdScroll = findFieldComponent(dialog, "commandScrollPane", JScrollPane.class);
                    assertNotNull(cmdScroll);
                    assertNotNull(cmdScroll.getRowHeader(), "执行命令编辑区应挂载行号边栏");
                    assertNotNull(cmdScroll.getRowHeader().getView(), "行号边栏视图不应为空");

                    JCheckBox wrapCb = findFieldComponent(dialog, "wordWrapCheckBox", JCheckBox.class);
                    assertNotNull(wrapCb);
                    assertTrue(wrapCb.isSelected(), "默认应开启自动换行");

                    JButton formatBtn = findFieldComponent(dialog, "formatCommandBtn", JButton.class);
                    assertNotNull(formatBtn, "应提供一键 Shell 格式化按钮");

                    assertDoesNotThrow(dialog::refreshTheme);

                    JSpinner timeoutSpinner = findFieldComponent(dialog, "timeoutSpinner", JSpinner.class);
                    assertNotNull(timeoutSpinner);
                    assertEquals(30, timeoutSpinner.getValue());
                    Object spinnerStyle = timeoutSpinner.getClientProperty(FlatClientProperties.STYLE);
                    assertNotNull(spinnerStyle);
                    assertTrue(spinnerStyle.toString().contains("buttonStyle: standard"), "超时限制微调框应采用一体化标准按钮样式");
                    assertTrue(spinnerStyle.toString().contains("arc: 6"), "超时限制微调框应带 6px 圆角");
                    assertInstanceOf(JSpinner.DefaultEditor.class, timeoutSpinner.getEditor());
                    assertEquals(JTextField.CENTER, ((JSpinner.DefaultEditor) timeoutSpinner.getEditor()).getTextField().getHorizontalAlignment(),
                            "超时限制数值应居中显示");
                } finally {
                    dialog.dispose();
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    private static PlaybookStepEditDialog createSampleStepDialog() {
        PlaybookStep step = new PlaybookStep(
                "CPU 物理拓扑与架构状态",
                "lscpu | head -n 15 || top -bn1 | head -n 15",
                "which lscpu && which top",
                "Architecture|CPU\\(s\\)"
        );
        step.setTimeoutSeconds(30);
        step.setIgnoreFailure(false);

        PlaybookStepEditDialog dialog = new PlaybookStepEditDialog(null, step, 2, 6, 2);
        dialog.pack();
        dialog.setSize(640, 540);
        dialog.doLayout();
        layoutAll(dialog.getContentPane());
        return dialog;
    }

    private static void renderVisualArtifacts(PlaybookStepEditDialog dialog) throws IOException {
        BufferedImage img = new BufferedImage(640, 540, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            dialog.getRootPane().paint(g2);
        } finally {
            g2.dispose();
        }

        Path outPath = Path.of("target/test-snapshots/playbook_step_edit_dialog_visual.png");
        Files.createDirectories(outPath.getParent());
        ImageIO.write(img, "png", outPath.toFile());
        log.debug("Saved visual verification artifact: {}", outPath.toAbsolutePath());

        // 生成与用户原图体验的对比验证图 (对比狭窄行内编辑 vs 现代化全量弹窗编辑)
        File userUploaded = new File("target/test-snapshots/.user_uploaded/media_1794622252600_5282aecb.jpg");
        if (userUploaded.exists()) {
            BufferedImage userImg = ImageIO.read(userUploaded);
            int compW = userImg.getWidth() + img.getWidth() + 40;
            int compH = Math.max(userImg.getHeight(), img.getHeight()) + 60;
            BufferedImage comp = new BufferedImage(compW, compH, BufferedImage.TYPE_INT_ARGB);
            Graphics2D cg2 = comp.createGraphics();
            try {
                cg2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                cg2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                cg2.setColor(new Color(25, 26, 28));
                cg2.fillRect(0, 0, compW, compH);

                cg2.setColor(new Color(220, 100, 100));
                cg2.setFont(new Font("SansSerif", Font.BOLD, 13));
                cg2.drawString("修复前：表格单元格狭窄行内编辑（长命令受阻与遮挡）", 20, 26);

                cg2.setColor(new Color(99, 179, 237));
                cg2.drawString("修复后：双击名称或命令弹出大屏可视化编辑弹窗（多行代码舒适编辑）", userImg.getWidth() + 30, 26);

                cg2.drawImage(userImg, 15, 40, null);
                cg2.drawImage(img, userImg.getWidth() + 25, 40, null);
            } finally {
                cg2.dispose();
            }
            Path compOut = Path.of("target/test-snapshots/playbook_step_edit_comparison.png");
            ImageIO.write(comp, "png", compOut.toFile());
            log.debug("Saved comparison artifact: {}", compOut.toAbsolutePath());
        }
    }

    @Test
    void testPlaybookTableDoubleClickAndCellNonEditable(@TempDir Path tempDir) throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment skips Swing visual panel test");

        SwingUtilities.invokeAndWait(() -> {
            try {
                ThemeUtils.initLookAndFeel();

                File storageFile = tempDir.resolve("playbooks.json").toFile();
                JsonPlaybookRepository repo = new JsonPlaybookRepository(storageFile);
                Playbook pb = new Playbook("测试剧本", "巡检");
                pb.getSteps().add(new PlaybookStep("检查系统运行时间与平均负载", "uptime", "", ""));
                pb.getSteps().add(new PlaybookStep("CPU 物理拓扑与架构状态", "lscpu | head -n 15 || top -bn1 | head -n 15", "", ""));
                repo.save(pb);

                PlaybookPanel panel = new PlaybookPanel(null, repo, new PlaybookExecutionEngine());
                panel.setSize(340, 600);
                panel.doLayout();

                JTable table = findComponent(panel, JTable.class);
                assertNotNull(table, "PlaybookPanel 应包含步骤清单表格");

                // 1. 验证单元格已禁用行内编辑，避免挤在小格子里输入
                assertFalse(table.isCellEditable(0, 0), "步骤序号列不应可编辑");
                assertFalse(table.isCellEditable(0, 1), "步骤名称列不应开启行内编辑，改为双击弹窗");
                assertFalse(table.isCellEditable(0, 2), "步骤命令列不应开启行内编辑，改为双击弹窗");
                assertFalse(table.isCellEditable(1, 1));
                assertFalse(table.isCellEditable(1, 2));

                // 2. 验证表格注册了 MouseListener 处理双击
                assertTrue(table.getRowCount() >= 2, "表格应包含至少 2 个步骤");
                assertTrue(table.getMouseListeners().length > 0, "表格必须注册鼠标监听器以捕获双击");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    void testPlaybookStepEditDialogSaveAndCancelLogic() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JDialog");
        PlaybookStep step = new PlaybookStep("原始名称", "echo 1", "", "");

        PlaybookStepEditDialog dialog = new PlaybookStepEditDialog(null, step, 1, 1, 1);
        try {
            JTextField nameField = findFieldComponent(dialog, "nameField", JTextField.class);
            JTextArea cmdArea = findFieldComponent(dialog, "commandArea", JTextArea.class);
            JSpinner timeoutSpinner = findFieldComponent(dialog, "timeoutSpinner", JSpinner.class);
            JCheckBox ignoreFailureCb = findFieldComponent(dialog, "ignoreFailureCheckBox", JCheckBox.class);

            // 修改表单值
            nameField.setText("更新后的名称");
            cmdArea.setText("updated_cmd -a");
            timeoutSpinner.setValue(120);
            ignoreFailureCb.setSelected(true);

            // 触发保存
            Method onSave = PlaybookStepEditDialog.class.getDeclaredMethod("onSave");
            onSave.setAccessible(true);
            onSave.invoke(dialog);

            // 验证 step 被正确更新
            assertEquals("更新后的名称", step.getName());
            assertEquals("updated_cmd -a", step.getCommand());
            assertEquals(120, step.getTimeoutSeconds());
            assertTrue(step.isIgnoreFailure());
        } finally {
            dialog.dispose();
        }
    }

    @Test
    @DisplayName("执行命令滚动时行号边栏高度与滚动偏移与文本区严格同步")
    void testLineNumberGutterFollowsTextAreaScroll() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JDialog");

        SwingUtilities.invokeAndWait(() -> {
            try {
                ThemeUtils.initLookAndFeel();
                StringBuilder multiLineCmd = new StringBuilder();
                for (int i = 1; i <= 30; i++) {
                    multiLineCmd.append("echo \"line ").append(i).append(" - verify gutter scroll sync\"\n");
                }
                PlaybookStep step = new PlaybookStep("长脚本滚动测试", multiLineCmd.toString().trim(), "", "");
                PlaybookStepEditDialog dialog = new PlaybookStepEditDialog(null, step, 1, 1, 2);
                try {
                    dialog.setSize(640, 540);
                    dialog.validate();
                    layoutAll(dialog.getContentPane());

                    JTextArea cmdArea = findFieldComponent(dialog, "commandArea", JTextArea.class);
                    JScrollPane cmdScroll = findFieldComponent(dialog, "commandScrollPane", JScrollPane.class);
                    Component gutter = cmdScroll.getRowHeader().getView();

                    assertTrue(cmdArea.getHeight() > cmdScroll.getViewport().getHeight(),
                            "30 行脚本高度应超过视口以触发垂直滚动");
                    assertTrue(gutter.getHeight() >= cmdArea.getHeight(),
                            "行号边栏高度必须不小于文本区高度，才能跟随同步滚动");

                    int targetY = Math.min(120, cmdArea.getHeight() - cmdScroll.getViewport().getHeight());
                    assertTrue(targetY > 0, "可滚动偏移量应大于 0");
                    cmdScroll.getViewport().setViewPosition(new Point(0, targetY));

                    assertEquals(targetY, cmdScroll.getViewport().getViewPosition().y);
                    assertEquals(targetY, cmdScroll.getRowHeader().getViewPosition().y,
                            "行号边栏垂直滚动位置必须与命令内容区完全一致");
                } finally {
                    dialog.dispose();
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    private static void layoutAll(Container c) {
        c.doLayout();
        for (Component child : c.getComponents()) {
            if (child instanceof Container cc) {
                layoutAll(cc);
            }
        }
    }

    private static <T> T findFieldComponent(Object target, String fieldName, Class<T> clazz) throws Exception {
        Field f = target.getClass().getDeclaredField(fieldName);
        f.setAccessible(true);
        return clazz.cast(f.get(target));
    }

    private static <T extends Component> T findComponent(Container root, Class<T> clazz) {
        for (Component c : root.getComponents()) {
            if (clazz.isInstance(c)) {
                return clazz.cast(c);
            }
            if (c instanceof Container cont) {
                T found = findComponent(cont, clazz);
                if (found != null) return found;
            }
        }
        return null;
    }
}
