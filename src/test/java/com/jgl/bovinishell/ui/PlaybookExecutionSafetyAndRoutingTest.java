package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.playbook.JsonPlaybookRepository;
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.PlaybookExecutionEngine;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("运维剧本前置会话检测拦截与目标路由机制测试")
public class PlaybookExecutionSafetyAndRoutingTest {

    @Test
    void testExecutionInterceptionWhenNoActiveSshSession(@TempDir Path tempDir) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                ThemeUtils.initLookAndFeel();

                File storageFile = tempDir.resolve("playbooks.json").toFile();
                JsonPlaybookRepository repo = new JsonPlaybookRepository(storageFile);
                Playbook pb = new Playbook("生产环境安全检测剧本", "安全核查");
                pb.getSteps().add(new PlaybookStep("检查当前登录账户", "whoami", "", ""));
                repo.save(pb);

                PlaybookExecutionEngine engine = new PlaybookExecutionEngine();
                // 此时 mainWindow 为 null，模拟没有任何打开的活跃 SSH 会话
                PlaybookPanel panel = new PlaybookPanel(null, repo, engine);
                panel.setSize(340, 600);
                panel.doLayout();

                // 目标环境默认选择为第 0 项: "当前焦点 SSH 会话"
                JComboBox<?> targetSelector = findFieldComponent(panel, "targetSelectorComboBox", JComboBox.class);
                assertNotNull(targetSelector, "应找到目标环境选择下拉框");
                assertEquals(0, targetSelector.getSelectedIndex(), "默认应选中「当前焦点 SSH 会话」");

                // 反射调用 runPlaybook 触发执行
                Method runMethod = PlaybookPanel.class.getDeclaredMethod("runPlaybook");
                runMethod.setAccessible(true);
                runMethod.invoke(panel);

                // 获取日志控制台内容
                JTextArea console = findFieldComponent(panel, "executionConsole", JTextArea.class);
                assertNotNull(console);
                String logText = console.getText();

                // 1. 验证被前置安全机制严格拦截，未静默偷跑本地代码
                assertTrue(logText.contains("🛑 剧本执行已被安全拦截！"), "应输出明显的安全拦截提示");
                assertTrue(logText.contains("未检测到任何处于连接状态的活跃远程终端"), "应明确诊断拦截原因为无活跃 SSH 终端");
                assertTrue(logText.contains("本地系统终端 (Local Shell)"), "应给出切换至本地 Shell 的解决指引");

                // 2. 验证运行状态未被错误置为 true
                Field isRunningField = PlaybookPanel.class.getDeclaredMethod("setRunningState", boolean.class).getDeclaringClass().getDeclaredField("isRunning");
                isRunningField.setAccessible(true);
                boolean isRunning = (boolean) isRunningField.get(panel);
                assertFalse(isRunning, "被拦截后不应进入运行中状态");

                // 3. 渲染并生成拦截生效的视觉证据图
                BufferedImage img = new BufferedImage(340, 600, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = img.createGraphics();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    panel.paint(g2);
                } finally {
                    g2.dispose();
                }

                File out = new File("/Users/hhuangjjingccheng/.gemini/antigravity/brain/1c0209dd-5ffd-4c0c-87be-546a57326f7b/playbook_no_ssh_intercepted_visual.png");
                ImageIO.write(img, "png", out);
                System.out.println("Saved interception visual artifact: " + out.getAbsolutePath());

            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    void testExecutionSucceedsWhenLocalShellExplicitlySelected(@TempDir Path tempDir) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        final PlaybookPanel[] panelRef = new PlaybookPanel[1];

        SwingUtilities.invokeAndWait(() -> {
            try {
                ThemeUtils.initLookAndFeel();

                File storageFile = tempDir.resolve("playbooks.json").toFile();
                JsonPlaybookRepository repo = new JsonPlaybookRepository(storageFile);
                Playbook pb = new Playbook("本地环境测试剧本", "本地测试");
                pb.getSteps().add(new PlaybookStep("本地回显测试", "echo 'Running on Local Shell'", "", ""));
                repo.save(pb);

                PlaybookExecutionEngine engine = new PlaybookExecutionEngine();
                PlaybookPanel panel = new PlaybookPanel(null, repo, engine);
                panel.setSize(340, 600);
                panel.doLayout();
                panelRef[0] = panel;

                // 选中新建的测试剧本
                Method selectMethod = PlaybookPanel.class.getDeclaredMethod("selectPlaybook", String.class);
                selectMethod.setAccessible(true);
                selectMethod.invoke(panel, pb.getId());

                // 显式将目标环境切换为第 1 项: "本地系统终端 (Local Shell)"
                JComboBox<?> targetSelector = findFieldComponent(panel, "targetSelectorComboBox", JComboBox.class);
                assertNotNull(targetSelector);
                targetSelector.setSelectedIndex(1);

                // 反射调用 runPlaybook 触发执行
                Method runMethod = PlaybookPanel.class.getDeclaredMethod("runPlaybook");
                runMethod.setAccessible(true);
                runMethod.invoke(panel);

            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        // 在 EDT 之外轮询等待后台虚拟线程完成执行及 EDT 事件回显
        PlaybookPanel panel = panelRef[0];
        assertNotNull(panel);
        JTextArea console = findFieldComponent(panel, "executionConsole", JTextArea.class);
        assertNotNull(console);

        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            String text = console.getText();
            if (text.contains("剧本全部执行完毕") || text.contains("步骤成功")) {
                break;
            }
            Thread.sleep(50);
        }

        String logText = console.getText();

        // 验证明确标识了本地执行目标，并在本地成功完成
        assertTrue(logText.contains("目标环境: 本地系统终端"), "应明确打印目标环境为本地系统终端");
        assertTrue(logText.contains("Running on Local Shell"), "应回显本地执行输出");
        assertTrue(logText.contains("剧本全部执行完毕") || logText.contains("步骤成功"), "本地合法调度应正常执行成功");
    }

    @Test
    void testRemoteExecResultRecord() {
        SshService.RemoteExecResult res = new SshService.RemoteExecResult(0, "Linux 6.1.0");
        assertEquals(0, res.exitCode());
        assertEquals("Linux 6.1.0", res.output());

        SshService.RemoteExecResult fail = new SshService.RemoteExecResult(127, "command not found");
        assertEquals(127, fail.exitCode());
        assertEquals("command not found", fail.output());
    }

    @SuppressWarnings("unchecked")
    private static <T> T findFieldComponent(Object target, String fieldName, Class<T> clazz) throws Exception {
        Field f = target.getClass().getDeclaredField(fieldName);
        f.setAccessible(true);
        return (T) f.get(target);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Component> T findComponent(Container root, Class<T> clazz, int index) {
        int count = 0;
        for (Component c : root.getComponents()) {
            if (clazz.isInstance(c)) {
                if (count == index) {
                    return (T) c;
                }
                count++;
            }
            if (c instanceof Container cont) {
                T found = findComponent(cont, clazz, index - count);
                if (found != null) return found;
            }
        }
        return null;
    }
}
