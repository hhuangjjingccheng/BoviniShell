package com.jgl.bovinishell.ui.rag;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.rag.model.KnowledgeChunk;
import com.jgl.bovinishell.rag.model.RagSearchHit;
import com.jgl.bovinishell.rag.model.RagSourceType;
import com.jgl.bovinishell.utils.I18nUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class KnowledgeBaseSidePanelLayoutTest {

    @Test
    @DisplayName("验证运维知识库侧边栏在窄视口(260px)与宽视口(680px)下内容自动折行、无空白拉伸且右下角动作按钮始终可见")
    void testAutoWrappingAndBottomRightActionButtonsAlwaysVisible(@TempDir Path tempDir) throws Exception {
        Path sourceMd = tempDir.resolve("linux-network-emfile.md");
        Files.writeString(sourceMd, "# Linux 网络排障\n```bash\ncat /proc/sys/fs/file-nr\n```\n", StandardCharsets.UTF_8);

        KnowledgeChunk actionableChunk = new KnowledgeChunk(
                "chunk-1",
                "runbook:linux-network-emfile.md",
                RagSourceType.RUNBOOK,
                "Linux 网络连接堆积 (TIME_WAIT / CLOSE_WAIT) 与文件句柄耗尽排障手册",
                "Linux 网络连接堆积 (TIME_WAIT / CLOSE_WAIT) 与文件句柄耗尽排障手册 > 2. Too many open files (EMFILE) 文件描述符耗尽",
                "当应用日志出现 Too many open files 时，分别检查操作系统全局句柄上限与目标进程 Max open files 限制",
                "cat /proc/sys/fs/file-nr && ls -l /proc/$(pgrep -f java | head -n 1)/fd | wc -l",
                sourceMd.toAbsolutePath().toString(),
                1,
                12,
                List.of("linux", "network"),
                System.currentTimeMillis()
        );

        KnowledgeChunk plainChunkWithoutButtons = new KnowledgeChunk(
                "chunk-2",
                "incident:baseline",
                RagSourceType.INCIDENT_LOG,
                "历史故障归档: Linux 服务器水位基线说明",
                "历史故障归档: Linux 服务器水位基线说明 > CPU 与磁盘水位基线说明",
                "用于每日例行检查服务器负载、内存余量与根分区挂载容量状态，不包含单条草稿命令或本地 Markdown 文件。",
                "",
                "",
                1,
                5,
                List.of("linux"),
                System.currentTimeMillis()
        );

        List<RagSearchHit> hits = List.of(
                new RagSearchHit(actionableChunk, 0.042, 6.2, 0.88, actionableChunk.content()),
                new RagSearchHit(plainChunkWithoutButtons, 0.031, 4.1, 0.72, plainChunkWithoutButtons.content())
        );

        SwingUtilities.invokeAndWait(() -> {
            KnowledgeBaseSidePanel panel = new KnowledgeBaseSidePanel();
            panel.renderHits(hits);

            // 1. 窄侧边栏模式 (260px，复现图1宽度)
            layoutRecursively(panel, 260, 640);

            // 1.1 验证顶部 Header：标题不带冗余图标，右侧刷新与打开目录按钮在其区域内垂直居中
            BorderLayout rootLayout = (BorderLayout) panel.getLayout();
            Container headerPanel = (Container) rootLayout.getLayoutComponent(BorderLayout.NORTH);
            BorderLayout headerLayout = (BorderLayout) headerPanel.getLayout();
            JLabel titleLabel = (JLabel) headerLayout.getLayoutComponent(BorderLayout.WEST);
            Container headerActions = (Container) headerLayout.getLayoutComponent(BorderLayout.EAST);
            assertNull(titleLabel.getIcon(), "运维知识库标题栏不应携带冗余图标");
            List<JButton> headerButtons = collectButtons(headerActions);
            assertEquals(3, headerButtons.size(), "顶栏右侧应依次保留重建索引、新增知识手册(+)、打开知识目录三个操作按钮");
            assertEquals(I18nUtils.getString(I18nKeys.RAG_BTN_REINDEX), headerButtons.get(0).getToolTipText());
            assertEquals(I18nUtils.getString(I18nKeys.RAG_BTN_NEW_RUNBOOK), headerButtons.get(1).getToolTipText(),
                    "新增(+)按钮必须位于重建索引与打开知识目录中间");
            assertEquals(I18nUtils.getString(I18nKeys.RAG_BTN_OPEN_FOLDER), headerButtons.get(2).getToolTipText());
            assertTrue(headerButtons.get(0).getX() < headerButtons.get(1).getX()
                    && headerButtons.get(1).getX() < headerButtons.get(2).getX(),
                    "三个顶栏按钮须按 重建索引 -> 新增(+) -> 打开目录 从左到右排列");
            double headerActionsMidY = headerActions.getHeight() / 2.0;
            for (JButton hBtn : headerButtons) {
                double btnMidY = hBtn.getY() + hBtn.getHeight() / 2.0;
                assertTrue(Math.abs(btnMidY - headerActionsMidY) <= 1.0,
                        "右侧三个操作按钮必须在标题栏区域内严格垂直居中");
            }

            JScrollPane scroll = panel.getScrollPaneForTest();
            JPanel listPanel = panel.getResultsListPanelForTest();
            assertEquals(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER, scroll.getHorizontalScrollBarPolicy());
            int narrowViewportW = scroll.getViewport().getWidth();
            assertTrue(narrowViewportW > 180 && narrowViewportW <= 260);
            assertEquals(narrowViewportW, listPanel.getWidth(), "列表容器必须严格锁定视口宽度，杜绝横向溢出");

            JPanel firstCard = (JPanel) listPanel.getComponent(0);
            JPanel secondCard = (JPanel) listPanel.getComponent(2); // index 1 为 8px 间距 Strut

            assertTrue(firstCard.getWidth() <= narrowViewportW, "卡片宽度不得超出窄视口");
            assertEquals(firstCard.getPreferredSize().height, firstCard.getHeight(), "卡片高度应紧凑贴合内容，禁止被 BoxLayout 拉伸留黑");

            BorderLayout cardLayout = (BorderLayout) firstCard.getLayout();
            Component titleComp = cardLayout.getLayoutComponent(BorderLayout.NORTH);
            Component snippetComp = cardLayout.getLayoutComponent(BorderLayout.CENTER);
            Container actionsComp = (Container) cardLayout.getLayoutComponent(BorderLayout.SOUTH);

            assertNotNull(titleComp);
            assertNotNull(snippetComp);
            assertNotNull(actionsComp, "包含命令与源文件的卡片必须在 SOUTH 挂载动作按钮栏");
            assertTrue(titleComp.getHeight() >= 30, "窄侧栏下超长标题必须自动折为多行");
            assertTrue(snippetComp.getHeight() >= 30, "窄侧栏下摘要正文必须自动折为多行");

            List<JButton> narrowButtons = collectButtons(actionsComp);
            assertEquals(2, narrowButtons.size(), "应同时包含『填入终端草稿』与『定位原文』两个按钮");
            for (JButton btn : narrowButtons) {
                assertTrue(btn.isVisible());
                assertTrue(btn.getWidth() > 0 && btn.getHeight() > 0);
                assertTrue(btn.getX() >= 0, "按钮左边界不得越界");
                assertTrue(btn.getX() + btn.getWidth() <= actionsComp.getWidth(),
                        "窄侧栏 (260px) 下右下角按钮必须完整落在卡片可视宽度内，严禁被裁切到右侧屏幕外");
            }
            // 右侧最后一个按钮应紧贴动作栏右边缘 (右下角对齐)，且卡片底部留白收紧为 4px
            JButton rightmostNarrowBtn = narrowButtons.get(narrowButtons.size() - 1);
            assertTrue(actionsComp.getWidth() - (rightmostNarrowBtn.getX() + rightmostNarrowBtn.getWidth()) <= 2,
                    "右下角动作按钮应精准右对齐贴边");
            assertEquals(4, firstCard.getInsets().bottom, "含动作按钮卡片的底部留白应为 4px（原 8px 的 1/2）");
            assertEquals(8, secondCard.getInsets().bottom, "无按钮卡片应保持 8px 对称底部留白");

            // 无按钮卡片不应渲染 SOUTH 区域
            BorderLayout plainCardLayout = (BorderLayout) secondCard.getLayout();
            assertNull(plainCardLayout.getLayoutComponent(BorderLayout.SOUTH), "无动作卡片不应渲染空按钮行");

            // 2. 拖拽拉宽至 680px (复现图2宽度)，再缩回 260px，验证单遍布局实时自适应不残留旧宽度
            int narrowTitleH = titleComp.getHeight();
            layoutRecursively(panel, 680, 640);
            assertTrue(titleComp.getHeight() < narrowTitleH, "拉宽至 680px 后标题折行行数应减少");

            layoutRecursively(panel, 260, 640);
            assertEquals(narrowTitleH, titleComp.getHeight(), "从 680px 缩回 260px 后必须单遍重算出完整多行高度，不得裁切");
            for (JButton btn : narrowButtons) {
                assertTrue(btn.getX() + btn.getWidth() <= actionsComp.getWidth());
            }
        });
    }

    private static void layoutRecursively(Container root, int width, int height) {
        root.setBounds(0, 0, width, height);
        validateTree(root);
        // JScrollPane -> JViewport -> Scrollable 子树再做一次确认布局，对齐真实 AWT 重绘周期
        validateTree(root);
    }

    private static void validateTree(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container sub) {
                validateTree(sub);
            }
        }
    }

    private static List<JButton> collectButtons(Container container) {
        List<JButton> out = new ArrayList<>();
        for (Component c : container.getComponents()) {
            if (c instanceof JButton b) {
                out.add(b);
            }
        }
        return out;
    }
}
