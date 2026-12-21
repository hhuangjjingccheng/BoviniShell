package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.playbook.JsonPlaybookRepository;
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.PlaybookExecutionEngine;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.ui.PlaybookPanel;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("运维剧本起始步骤选择弹窗与断点续跑引擎测试")
public class PlaybookStartStepDialogTest {

    @AfterEach
    void restoreLocale() {
        I18nUtils.setLocale(Locale.of("zh", "CN"));
    }

    @Test
    @DisplayName("引擎支持从指定步骤开始执行并保持原始步骤序号")
    void testEngineExecuteFromSpecificStepIndex() {
        PlaybookExecutionEngine engine = new PlaybookExecutionEngine();
        Playbook pb = createFourStepPlaybook();

        List<String> executed = new ArrayList<>();
        List<Integer> reportedIndexes = new ArrayList<>();

        PlaybookExecutionEngine.CommandRunner runner = (cmd, timeout) -> {
            executed.add(cmd);
            return new PlaybookExecutionEngine.StepExecutionResult(0, "ok:" + cmd);
        };

        boolean passed = engine.executeAsync(pb, 2, runner, new PlaybookExecutionEngine.PlaybookExecutionListener() {
            @Override public void onPlaybookStart(Playbook playbook, int totalSteps) {
                assertEquals(4, totalSteps);
            }
            @Override public void onStepStart(PlaybookStep step, int stepIndex, int totalSteps) {
                reportedIndexes.add(stepIndex);
                assertEquals(4, totalSteps);
            }
            @Override public void onStepOutput(PlaybookStep step, String outputChunk) {}
            @Override public void onStepSuccess(PlaybookStep step, int stepIndex, long durationMs) {}
            @Override public void onStepFail(PlaybookStep step, int stepIndex, String reason, long durationMs) {}
            @Override public void onPlaybookComplete(Playbook playbook, boolean allPassed, long totalDurationMs) {}
            @Override public void onPlaybookAbort(Playbook playbook, String reason) {}
        }).join();

        assertTrue(passed);
        assertEquals(List.of("echo step3", "echo step4"), executed);
        assertEquals(List.of(3, 4), reportedIndexes);
    }

    @Test
    @DisplayName("引擎对越界起始步骤索引执行安全钳制")
    void testEngineClampsOutOfRangeStartStepIndex() {
        PlaybookExecutionEngine engine = new PlaybookExecutionEngine();
        Playbook pb = createFourStepPlaybook();

        List<String> negativeExecuted = new ArrayList<>();
        assertTrue(engine.executeAsync(pb, -5, (cmd, t) -> {
            negativeExecuted.add(cmd);
            return new PlaybookExecutionEngine.StepExecutionResult(0, "ok");
        }, null).join());
        assertEquals(4, negativeExecuted.size(), "负数起始索引应钳制为第 1 步");

        List<String> overflowExecuted = new ArrayList<>();
        assertTrue(engine.executeAsync(pb, 99, (cmd, t) -> {
            overflowExecuted.add(cmd);
            return new PlaybookExecutionEngine.StepExecutionResult(0, "ok");
        }, null).join());
        assertEquals(List.of("echo step4"), overflowExecuted, "超出总步数的索引应钳制为最后一步");
    }

    @Test
    @DisplayName("起始步骤弹窗默认选中第 1 步，切换步骤实时更新摘要与命令预览")
    void testStartStepDialogDefaultsAndSelection() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JDialog");

        SwingUtilities.invokeAndWait(() -> {
            try {
                ThemeUtils.initLookAndFeel();
                I18nUtils.setLocale(Locale.of("zh", "CN"));
                Playbook pb = createFourStepPlaybook();

                PlaybookStartStepDialog dialog = new PlaybookStartStepDialog(null, pb, 0);
                try {
                    assertEquals(0, dialog.getStepComboBox().getSelectedIndex(), "默认应选中第 1 步");
                    assertEquals(4, dialog.getStepComboBox().getItemCount());
                    assertTrue(dialog.getSummaryLabel().getText().contains("第 1 步"), "默认摘要应提示从第 1 步执行全部步骤");
                    assertEquals("echo step1", dialog.getCommandPreviewArea().getText());

                    // 切换到第 3 步（索引 2）
                    dialog.getStepComboBox().setSelectedIndex(2);
                    assertTrue(dialog.getSummaryLabel().getText().contains("跳过前 2 步"), "切换步骤后应实时展示跳过步数");
                    assertTrue(dialog.getSummaryLabel().getText().contains("#3 ~ #4"), "应展示剩余执行区间");
                    assertEquals("echo step3", dialog.getCommandPreviewArea().getText());

                    assertDoesNotThrow(dialog::refreshTheme);

                    // 确认执行
                    Method onConfirm = PlaybookStartStepDialog.class.getDeclaredMethod("onConfirm");
                    onConfirm.setAccessible(true);
                    onConfirm.invoke(dialog);
                    assertEquals(2, dialog.getSelectedStepIndex(), "确认后应返回所选 0-based 步骤索引");

                    // 取消执行
                    Method onCancel = PlaybookStartStepDialog.class.getDeclaredMethod("onCancel");
                    onCancel.setAccessible(true);
                    onCancel.invoke(dialog);
                    assertEquals(-1, dialog.getSelectedStepIndex(), "取消后应返回 -1");
                } finally {
                    dialog.dispose();
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    @DisplayName("PlaybookPanel 指定起始步骤在本地终端跳过前序步骤执行")
    void testPlaybookPanelRunFromSelectedStepLocally(@TempDir Path tempDir) throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment skips Swing visual panel test");

        final PlaybookPanel[] panelRef = new PlaybookPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                ThemeUtils.initLookAndFeel();
                I18nUtils.setLocale(Locale.of("zh", "CN"));

                File storageFile = tempDir.resolve("playbooks.json").toFile();
                JsonPlaybookRepository repo = new JsonPlaybookRepository(storageFile);
                Playbook pb = new Playbook("多步骤断点续跑测试", "跳过前序步骤");
                pb.getSteps().add(new PlaybookStep("步骤一", "echo MARK_STEP_ONE", "", ""));
                pb.getSteps().add(new PlaybookStep("步骤二", "echo MARK_STEP_TWO", "", ""));
                pb.getSteps().add(new PlaybookStep("步骤三", "echo MARK_STEP_THREE", "", ""));
                repo.save(pb);

                PlaybookPanel panel = new PlaybookPanel(null, repo, new PlaybookExecutionEngine());
                panel.setSize(340, 600);
                panel.doLayout();
                panelRef[0] = panel;

                Method selectMethod = PlaybookPanel.class.getDeclaredMethod("selectPlaybook", String.class);
                selectMethod.setAccessible(true);
                selectMethod.invoke(panel, pb.getId());

                JComboBox<?> targetSelector = findFieldComponent(panel, "targetSelectorComboBox", JComboBox.class);
                assertNotNull(targetSelector);
                targetSelector.setSelectedIndex(1);

                Method runFromStep = PlaybookPanel.class.getDeclaredMethod("runPlaybook", int.class);
                runFromStep.setAccessible(true);
                runFromStep.invoke(panel, 1);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        PlaybookPanel panel = panelRef[0];
        assertNotNull(panel);
        JTextArea console = findFieldComponent(panel, "executionConsole", JTextArea.class);
        assertNotNull(console);

        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            if (console.getText().contains("剧本全部执行完毕")) {
                break;
            }
            Thread.sleep(50);
        }

        String logText = console.getText();
        assertTrue(logText.contains("从第 2 步开始"), "控制台应明确打印起始步骤与跳过步数");
        assertFalse(logText.contains("MARK_STEP_ONE"), "第 1 步应被跳过，不应出现其输出");
        assertTrue(logText.contains("MARK_STEP_TWO"), "第 2 步应正常执行并回显输出");
        assertTrue(logText.contains("MARK_STEP_THREE"), "第 3 步应正常执行并回显输出");
    }

    private static Playbook createFourStepPlaybook() {
        Playbook pb = new Playbook("Docker 部署剧本", "Ubuntu 26");
        pb.getSteps().add(new PlaybookStep("步骤一 检查环境", "echo step1", "", ""));
        pb.getSteps().add(new PlaybookStep("步骤二 清理旧包", "echo step2", "", ""));
        pb.getSteps().add(new PlaybookStep("步骤三 安装引擎", "echo step3", "", ""));
        pb.getSteps().add(new PlaybookStep("步骤四 验证版本", "echo step4", "", ""));
        return pb;
    }

    private static <T> T findFieldComponent(Object target, String fieldName, Class<T> clazz) throws Exception {
        Field f = target.getClass().getDeclaredField(fieldName);
        f.setAccessible(true);
        return clazz.cast(f.get(target));
    }
}
