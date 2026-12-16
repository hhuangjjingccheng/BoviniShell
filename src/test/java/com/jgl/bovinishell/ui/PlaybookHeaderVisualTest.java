package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.playbook.JsonPlaybookRepository;
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.PlaybookExecutionEngine;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("运维剧本编排引擎顶部标题栏与分割线视觉规范测试")
public class PlaybookHeaderVisualTest {

    @Test
    void testPlaybookHeaderAlignmentWithNotificationAndMcp(@TempDir Path tempDir) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                ThemeUtils.initLookAndFeel();

                File storageFile = tempDir.resolve("playbooks.json").toFile();
                JsonPlaybookRepository repository = new JsonPlaybookRepository(storageFile);
                Playbook custom = new Playbook("Linux 服务器基准健康巡检", "系统基准巡检");
                custom.getSteps().add(new PlaybookStep("检查系统运行时间与负载", "uptime", "", ""));
                custom.getSteps().add(new PlaybookStep("CPU 物理拓扑与架构核验", "lscpu | head -n 20", "", ""));
                custom.getSteps().add(new PlaybookStep("内存使用率与交换分区核验", "free -h", "", ""));
                custom.getSteps().add(new PlaybookStep("磁盘空间与 Inode 占用核验", "df -hT && df -i", "", ""));
                repository.save(custom);

                PlaybookExecutionEngine engine = new PlaybookExecutionEngine();

                int panelWidth = 340;
                int panelHeight = 280;

                // 1. 通知面板 NotificationPanel
                NotificationPanel notifPanel = new NotificationPanel();
                notifPanel.setSize(panelWidth, panelHeight);
                notifPanel.doLayout();
                layoutAll(notifPanel);
                BufferedImage notifImg = renderComponent(notifPanel, panelWidth, panelHeight);
                saveImage(notifImg, "visual_header_notification.png");

                // 2. MCP 监视面板 McpMonitorPanel
                McpMonitorPanel mcpPanel = new McpMonitorPanel();
                mcpPanel.setSize(panelWidth, panelHeight);
                mcpPanel.doLayout();
                layoutAll(mcpPanel);
                BufferedImage mcpImg = renderComponent(mcpPanel, panelWidth, panelHeight);
                saveImage(mcpImg, "visual_header_mcp.png");

                // 3. 运维剧本编排面板 PlaybookPanel
                PlaybookPanel playbookPanel = new PlaybookPanel(null, repository, engine);
                playbookPanel.setSize(panelWidth, panelHeight);
                playbookPanel.doLayout();
                layoutAll(playbookPanel);
                BufferedImage playbookImg = renderComponent(playbookPanel, panelWidth, panelHeight);
                saveImage(playbookImg, "visual_header_playbook.png");

                // 4. 验证 PlaybookPanel 结构契约
                // (a) 不再存在任何 X 关闭按钮
                List<JButton> allButtons = findComponents(playbookPanel, JButton.class);
                for (JButton btn : allButtons) {
                    assertFalse("toolBarButton".equals(btn.getClientProperty("JButton.buttonType")) &&
                            btn.getParent() != null && btn.getParent().getBounds().y == 0 &&
                            btn.getIcon() != null && btn.getIcon().toString().contains("close"),
                            "PlaybookPanel 标题栏不应包含任何右上角关闭按钮");
                }

                // (b) 验证顶部 Header 高度为 30px 基准高度
                JComponent topHeader = (JComponent) findTopHeader(playbookPanel);
                assertNotNull(topHeader, "PlaybookPanel 必须包含独立的顶部标题栏 topHeader");
                assertEquals(ThemeUtils.getHeaderHeight(), topHeader.getPreferredSize().height, "标题栏基准高度应为 30px");
                assertNotNull(topHeader.getBorder(), "标题栏必须包含分割线边框");

                // (c) 验证编排步骤清单列表具备与搜索框一致的四边 1px 圆角灰线边框，以及与表头同色的每行水平分割线
                JScrollPane stepsScrollPane = playbookPanel.getStepsTableScrollPane();
                assertNotNull(stepsScrollPane, "PlaybookPanel 必须包含编排步骤清单滚动面板");
                assertNotNull(stepsScrollPane.getBorder(), "编排步骤清单列表必须保留四边圆角灰线边框");
                assertEquals(new Insets(1, 1, 1, 1), stepsScrollPane.getBorder().getBorderInsets(stepsScrollPane),
                        "编排步骤清单列表边框应为四边 1px 描边（不可被 ScrollBarUtils 覆盖清空）");
                JTable stepsTable = playbookPanel.getStepsTable();
                assertNotNull(stepsTable, "PlaybookPanel 必须包含编排步骤清单表格");
                assertTrue(stepsTable.getShowHorizontalLines(), "编排步骤清单每行数据必须启用水平分割线");
                assertTrue(stepsTable.getShowVerticalLines(), "编排步骤清单每列数据必须启用垂直分割线");
                assertEquals(new Dimension(1, 1), stepsTable.getIntercellSpacing(), "编排步骤清单数据单元格行列间距应为 1x1");
                assertEquals(ThemeUtils.getTableHeaderSeparatorColor(), stepsTable.getGridColor(),
                        "编排步骤清单数据行列分割线颜色必须与表头灰色分割线完全一致");

                // 5. 生成三者并排横向对比验证图
                int compW = panelWidth * 3 + 40;
                int compH = panelHeight + 60;
                BufferedImage comparison = new BufferedImage(compW, compH, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = comparison.createGraphics();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setColor(new Color(25, 26, 28));
                    g2.fillRect(0, 0, compW, compH);

                    // 绘制标题标签
                    g2.setColor(new Color(180, 185, 195));
                    g2.setFont(new Font("SansSerif", Font.BOLD, 13));
                    g2.drawString("1. 通知 (参考基准)", 15, 30);
                    g2.drawString("2. MCP 服务 (参考基准)", panelWidth + 25, 30);
                    g2.drawString("3. 可视化运维剧本编排引擎 (优化后)", panelWidth * 2 + 35, 30);

                    // 绘制组件位图
                    g2.drawImage(notifImg, 10, 45, null);
                    g2.drawImage(mcpImg, panelWidth + 20, 45, null);
                    g2.drawImage(playbookImg, panelWidth * 2 + 30, 45, null);

                    // 绘制贯穿三者的 30px 分割线参考辅助红线 (y = 45 + 30 = 75)
                    g2.setColor(new Color(255, 60, 60, 180));
                    g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10.0f, new float[]{4, 4}, 0.0f));
                    g2.drawLine(5, 75, compW - 5, 75);
                } finally {
                    g2.dispose();
                }

                saveImage(comparison, "visual_three_headers_comparison.png");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    void testPlaybookLayoutNarrowAndWideRenders(@TempDir Path tempDir) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                ThemeUtils.initLookAndFeel();

                File storageFile = tempDir.resolve("playbooks.json").toFile();
                JsonPlaybookRepository repository = new JsonPlaybookRepository(storageFile);
                Playbook custom = new Playbook("Linux 服务器基准健康巡检", "系统基准巡检");
                custom.getSteps().add(new PlaybookStep("检查系统运行时间与负载", "uptime", "", ""));
                custom.getSteps().add(new PlaybookStep("CPU 物理拓扑与架构核验", "lscpu | head -n 20", "", ""));
                repository.save(custom);

                PlaybookExecutionEngine engine = new PlaybookExecutionEngine();

                // 渲染 280px 窄宽度 (最小抽屉宽度)
                int narrowW = 280;
                int h = 260;
                PlaybookPanel narrowPanel = new PlaybookPanel(null, repository, engine);
                narrowPanel.setSize(narrowW, h);
                narrowPanel.doLayout();
                layoutAll(narrowPanel);
                BufferedImage narrowImg = renderComponent(narrowPanel, narrowW, h);

                // 渲染 340px 标准宽度 (默认抽屉宽度)
                int wideW = 340;
                PlaybookPanel widePanel = new PlaybookPanel(null, repository, engine);
                widePanel.setSize(wideW, h);
                widePanel.doLayout();
                layoutAll(widePanel);
                BufferedImage wideImg = renderComponent(widePanel, wideW, h);

                // 拼接对比图
                int compW = narrowW + wideW + 60;
                int compH = h + 70;
                BufferedImage comp = new BufferedImage(compW, compH, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = comp.createGraphics();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setColor(new Color(25, 26, 28));
                    g2.fillRect(0, 0, compW, compH);

                    g2.setColor(new Color(180, 185, 195));
                    g2.setFont(new Font("SansSerif", Font.BOLD, 13));
                    g2.drawString("最小抽屉宽度 (280px) - 无截断", 20, 28);
                    g2.drawString("标准抽屉宽度 (340px) - 宽阔自适应", narrowW + 40, 28);

                    g2.drawImage(narrowImg, 15, 45, null);
                    g2.drawImage(wideImg, narrowW + 35, 45, null);
                } finally {
                    g2.dispose();
                }

                saveImage(comp, "playbook_layout_optimized_comparison.png");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    private Component findTopHeader(Container root) {
        for (Component c : root.getComponents()) {
            if (c instanceof JPanel p) {
                if (p.getPreferredSize().height == ThemeUtils.getHeaderHeight() && p.getBorder() != null) {
                    return p;
                }
                Component nested = findTopHeader(p);
                if (nested != null) return nested;
            }
        }
        return null;
    }

    private <T extends Component> List<T> findComponents(Container root, Class<T> clazz) {
        List<T> list = new java.util.ArrayList<>();
        for (Component c : root.getComponents()) {
            if (clazz.isInstance(c)) {
                list.add(clazz.cast(c));
            }
            if (c instanceof Container container) {
                list.addAll(findComponents(container, clazz));
            }
        }
        return list;
    }

    private void layoutAll(Container container) {
        container.doLayout();
        for (Component c : container.getComponents()) {
            if (c instanceof Container child) {
                layoutAll(child);
            }
        }
    }

    private BufferedImage renderComponent(JComponent comp, int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            comp.paint(g2);
        } finally {
            g2.dispose();
        }
        return img;
    }

    private void saveImage(BufferedImage img, String filename) throws Exception {
        File out = new File("target/test-snapshots/" + filename);
        out.getParentFile().mkdirs();
        ImageIO.write(img, "png", out);
        System.out.println("Saved visual verification artifact: " + out.getAbsolutePath());
    }
}
