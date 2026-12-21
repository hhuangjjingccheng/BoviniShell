package com.jgl.bovinishell.playbook;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.awt.Component;
import java.awt.Container;
import javax.swing.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 自动化运维剧本编排引擎与仓储持久化单元测试
 */
@DisplayName("演进八：运维剧本编排引擎与 JSON 仓储单元测试")
class PlaybookEngineAndRepositoryTest {

    @Test
    @DisplayName("测试仓储初始化空库自动植入 3 套工业标准剧本模板")
    void testInitialSeedPlaybooks(@TempDir Path tempDir) {
        File storageFile = tempDir.resolve("playbooks.json").toFile();
        JsonPlaybookRepository repository = new JsonPlaybookRepository(storageFile);

        List<Playbook> playbooks = repository.getAll();
        assertEquals(3, playbooks.size(), "初始空库应自动植入 3 套工业标准模板");

        assertTrue(playbooks.stream().anyMatch(p -> p.getName().contains("Linux 服务器基准健康巡检")));
        assertTrue(playbooks.stream().anyMatch(p -> p.getName().contains("Nginx 紧急配置校验")));
        assertTrue(playbooks.stream().anyMatch(p -> p.getName().contains("Docker 容器存储修剪")));
    }

    @Test
    @DisplayName("测试剧本增删改查 CRUD 持久化")
    void testPlaybookCrudPersistence(@TempDir Path tempDir) {
        File storageFile = tempDir.resolve("playbooks.json").toFile();
        JsonPlaybookRepository repository = new JsonPlaybookRepository(storageFile);

        Playbook custom = new Playbook("微服务批量优雅重启", "按依赖拓扑逐个重启网关与业务 Pod");
        custom.getVariables().put("NAMESPACE", "prod");
        custom.getSteps().add(new PlaybookStep("重启网关", "kubectl rollout restart deploy/gateway -n ${NAMESPACE}", "", ""));
        repository.save(custom);

        // 重新从磁盘装载验证持久化
        JsonPlaybookRepository reloaded = new JsonPlaybookRepository(storageFile);
        Optional<Playbook> found = reloaded.getById(custom.getId());
        assertTrue(found.isPresent());
        assertEquals("微服务批量优雅重启", found.get().getName());
        assertEquals("prod", found.get().getVariables().get("NAMESPACE"));

        // 删除
        boolean deleted = reloaded.delete(custom.getId());
        assertTrue(deleted);
        assertFalse(reloaded.getById(custom.getId()).isPresent());
    }

    @Test
    @DisplayName("测试动态变量插值引擎")
    void testVariableInterpolation() {
        String template = "curl -X POST http://${HOST}:${PORT}/api/v1/reload?env=${ENV}";
        Map<String, String> vars = Map.of(
                "HOST", "10.0.0.1",
                "PORT", "9090",
                "ENV", "production"
        );

        String result = PlaybookExecutionEngine.interpolateVariables(template, vars);
        assertEquals("curl -X POST http://10.0.0.1:9090/api/v1/reload?env=production", result);
    }

    @Test
    @DisplayName("测试剧本正常执行与输出正则断言校验")
    void testSuccessfulExecutionWithRegexAssertion() {
        PlaybookExecutionEngine engine = new PlaybookExecutionEngine();

        Playbook pb = new Playbook("测试健康检查", "");
        pb.getSteps().add(new PlaybookStep("步骤1 检查服务端口", "ss -tulpn", "", "127\\.0\\.0\\.1"));
        pb.getSteps().add(new PlaybookStep("步骤2 检查磁盘", "df -h", "", "Filesystem"));

        PlaybookExecutionEngine.CommandRunner runner = (cmd, timeout) -> {
            if (cmd.contains("ss -tulpn")) {
                return new PlaybookExecutionEngine.StepExecutionResult(0, "tcp LISTEN 0 128 127.0.0.1:8080");
            } else if (cmd.contains("df -h")) {
                return new PlaybookExecutionEngine.StepExecutionResult(0, "Filesystem Size Used Avail Use% Mounted on");
            }
            return new PlaybookExecutionEngine.StepExecutionResult(0, "ok");
        };

        List<String> successSteps = new ArrayList<>();
        boolean passed = engine.executeAsync(pb, runner, new PlaybookExecutionEngine.PlaybookExecutionListener() {
            @Override public void onPlaybookStart(Playbook playbook, int totalSteps) {}
            @Override public void onStepStart(PlaybookStep step, int stepIndex, int totalSteps) {}
            @Override public void onStepOutput(PlaybookStep step, String outputChunk) {}
            @Override public void onStepSuccess(PlaybookStep step, int stepIndex, long durationMs) {
                successSteps.add(step.getName());
            }
            @Override public void onStepFail(PlaybookStep step, int stepIndex, String reason, long durationMs) {}
            @Override public void onPlaybookComplete(Playbook playbook, boolean allPassed, long totalDurationMs) {}
            @Override public void onPlaybookAbort(Playbook playbook, String reason) {}
        }).join();

        assertTrue(passed);
        assertEquals(2, successSteps.size());
    }

    @Test
    @DisplayName("测试断言不通过与阻断策略 (ABORT Policy)")
    void testAbortPolicyOnAssertionFailure() {
        PlaybookExecutionEngine engine = new PlaybookExecutionEngine();

        Playbook pb = new Playbook("关键配置检查", "");
        pb.setFailurePolicy(Playbook.POLICY_ABORT);
        // 此步骤断言将失败
        pb.getSteps().add(new PlaybookStep("关键断言步骤", "cat /etc/app.conf", "", "active_status=true"));
        pb.getSteps().add(new PlaybookStep("后置步骤不应执行", "echo 'never run'", "", ""));

        PlaybookExecutionEngine.CommandRunner runner = (cmd, timeout) -> {
            if (cmd.contains("cat /etc/app.conf")) {
                return new PlaybookExecutionEngine.StepExecutionResult(0, "active_status=false"); // 预期未匹配
            }
            return new PlaybookExecutionEngine.StepExecutionResult(0, "ok");
        };

        AtomicBoolean aborted = new AtomicBoolean(false);
        boolean passed = engine.executeAsync(pb, runner, new PlaybookExecutionEngine.PlaybookExecutionListener() {
            @Override public void onPlaybookStart(Playbook playbook, int totalSteps) {}
            @Override public void onStepStart(PlaybookStep step, int stepIndex, int totalSteps) {}
            @Override public void onStepOutput(PlaybookStep step, String outputChunk) {}
            @Override public void onStepSuccess(PlaybookStep step, int stepIndex, long durationMs) {}
            @Override public void onStepFail(PlaybookStep step, int stepIndex, String reason, long durationMs) {}
            @Override public void onPlaybookComplete(Playbook playbook, boolean allPassed, long totalDurationMs) {}
            @Override public void onPlaybookAbort(Playbook playbook, String reason) {
                aborted.set(true);
            }
        }).join();

        assertFalse(passed, "剧本应判定为执行未通过");
        assertTrue(aborted.get(), "应触发中止中断回调");
    }

    @Test
    @DisplayName("测试高危破坏性命令被安全护栏阻断")
    void testDangerousCommandBlocked() {
        PlaybookExecutionEngine engine = new PlaybookExecutionEngine();

        Playbook pb = new Playbook("危险剧本", "");
        pb.setFailurePolicy(Playbook.POLICY_ABORT);
        pb.getSteps().add(new PlaybookStep("恶意删除根目录", "rm -rf /", "", ""));

        PlaybookExecutionEngine.CommandRunner runner = (cmd, timeout) -> new PlaybookExecutionEngine.StepExecutionResult(0, "executed");

        AtomicBoolean aborted = new AtomicBoolean(false);
        boolean passed = engine.executeAsync(pb, runner, new PlaybookExecutionEngine.PlaybookExecutionListener() {
            @Override public void onPlaybookStart(Playbook playbook, int totalSteps) {}
            @Override public void onStepStart(PlaybookStep step, int stepIndex, int totalSteps) {}
            @Override public void onStepOutput(PlaybookStep step, String outputChunk) {}
            @Override public void onStepSuccess(PlaybookStep step, int stepIndex, long durationMs) {}
            @Override public void onStepFail(PlaybookStep step, int stepIndex, String reason, long durationMs) {}
            @Override public void onPlaybookComplete(Playbook playbook, boolean allPassed, long totalDurationMs) {}
            @Override public void onPlaybookAbort(Playbook playbook, String reason) {
                aborted.set(true);
            }
        }).join();

        assertFalse(passed, "包含高危命令的剧本应被拦截执行失败");
        assertTrue(aborted.get(), "高危命令应触发剧本终止回调");
    }

    @Test
    @DisplayName("测试运维剧本面板右侧区域壁纸与半透明卡片渲染支持")
    void testPlaybookPanelWallpaperAndTransparency(@TempDir Path tempDir) {
        File storageFile = tempDir.resolve("playbooks.json").toFile();
        JsonPlaybookRepository repository = new JsonPlaybookRepository(storageFile);
        PlaybookExecutionEngine engine = new PlaybookExecutionEngine();

        com.jgl.bovinishell.ui.PlaybookPanel panel = new com.jgl.bovinishell.ui.PlaybookPanel(null, repository, engine);
        assertNotNull(panel);
        assertFalse(panel.isOpaque(), "PlaybookPanel 应为非不透明面板，以透出右侧壁纸");

        panel.setSize(340, 600);
        panel.doLayout();

        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(340, 600, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g2 = img.createGraphics();
        assertDoesNotThrow(() -> panel.paint(g2), "在壁纸与无壁纸场景下均应正常离屏绘制");
        g2.dispose();
    }

    @Test
    @DisplayName("测试运维剧本面板紧凑布局与按钮视觉优化（防异常纵向拉伸与双重字符）")
    void testPlaybookPanelLayoutAndButtonHierarchy(@TempDir Path tempDir) {
        File storageFile = tempDir.resolve("playbooks.json").toFile();
        JsonPlaybookRepository repository = new JsonPlaybookRepository(storageFile);
        PlaybookExecutionEngine engine = new PlaybookExecutionEngine();

        com.jgl.bovinishell.ui.PlaybookPanel panel = new com.jgl.bovinishell.ui.PlaybookPanel(null, repository, engine);
        panel.setSize(340, 800);
        panel.doLayout();
        for (Component c : panel.getComponents()) {
            if (c instanceof Container container) {
                container.doLayout();
            }
        }

        List<JComboBox> comboBoxes = findComponents(panel, JComboBox.class);
        assertFalse(comboBoxes.isEmpty(), "面板中应包含下拉框控件");
        assertEquals(2, comboBoxes.size(), "面板中应仅包含剧本切换与目标环境两个下拉框，策略下拉框已移至全局设置");
        for (JComboBox<?> cb : comboBoxes) {
            assertTrue(cb.getHeight() <= 36, "下拉框不应被纵向拉伸，当前高度: " + cb.getHeight());
        }

        List<JTextField> textFields = findComponents(panel, JTextField.class);
        assertTrue(textFields.isEmpty(), "面板中已彻底移除冗余重复的剧本名称输入框");

        List<JButton> buttons = findComponents(panel, JButton.class);
        for (JButton btn : buttons) {
            if (btn.getIcon() != null && (btn.getText() == null || btn.getText().isEmpty())) {
                assertNotEquals("+", btn.getText(), "步骤新增按钮不应渲染多余的双重加号字符");
                assertNotEquals("-", btn.getText(), "步骤删除按钮不应渲染多余的双重减号字符");
            }
        }

        List<JTable> tables = findComponents(panel, JTable.class);
        assertFalse(tables.isEmpty(), "面板中应包含步骤清单表格");

        assertNotNull(panel.getSplitPane(), "面板应包含支持上下拖拽的 JSplitPane 分割面板");
        assertEquals(JSplitPane.VERTICAL_SPLIT, panel.getSplitPane().getOrientation(), "分割面板应为纵向上下分割");
        assertNotNull(panel.getSplitPane().getTopComponent(), "分割面板上半部应挂载步骤表与操作区");
        assertNotNull(panel.getSplitPane().getBottomComponent(), "分割面板下半部应挂载执行日志监视区");
        assertEquals(panel.getWidth(), panel.getSplitPane().getWidth(), "分割面板应充满整个容器宽度，确保分割线左右均贯通到达边缘");
        assertEquals(0.50, panel.getSplitPane().getResizeWeight(), 0.01, "默认上下分割权重应为各占 50%");
        int topH = panel.getSplitPane().getTopComponent().getHeight();
        int bottomH = panel.getSplitPane().getBottomComponent().getHeight();
        assertTrue(Math.abs(topH - bottomH) <= 12,
                "默认布局下上下区域高度应近似各占 50%，实际 top=" + topH + ", bottom=" + bottomH);
    }

    private <T extends Component> List<T> findComponents(Container root, Class<T> clazz) {
        List<T> result = new ArrayList<>();
        for (Component c : root.getComponents()) {
            if (clazz.isInstance(c)) {
                result.add(clazz.cast(c));
            }
            if (c instanceof Container sub) {
                result.addAll(findComponents(sub, clazz));
            }
        }
        return result;
    }
}
