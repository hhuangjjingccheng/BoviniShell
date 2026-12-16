package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.repository.KeyRepository;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.table.JTableHeader;
import static org.junit.jupiter.api.Assertions.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class KeyTableVisualRegressionTest {

    private static class MockKeyRepo implements KeyRepository {
        private final List<KeyConfig> list;
        MockKeyRepo(List<KeyConfig> list) { this.list = list; }
        @Override public List<KeyConfig> findAll() { return new ArrayList<>(list); }
        @Override public Optional<KeyConfig> findByName(String name) { return Optional.empty(); }
        @Override public void saveAll(List<KeyConfig> keys) {}
        @Override public void addKey(KeyConfig key) {}
        @Override public void removeKey(KeyConfig key) {}
        @Override public void removeKeyByNameOrPath(String nameOrPath) {}
        @Override public void clearAll() {}
    }

    @Test
    void testRenderKeyManagerAndPlaybookTables() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        FlatMacDarkLaf.setup();

        List<KeyConfig> keys = new ArrayList<>();
        keys.add(new KeyConfig("测试", "/Users/hhuangjjingccheng/.ssh/id_rsa"));
        keys.add(new KeyConfig("生产环境Key", "/Users/hhuangjjingccheng/.ssh/id_ed25519"));

        KeyManagerPanel keyPanel = new KeyManagerPanel(new MockKeyRepo(keys));
        keyPanel.setSize(380, 560);
        layoutComponent(keyPanel);

        JTable panelTable = (JTable) findComponent(keyPanel, JTable.class);
        assertNotNull(panelTable, "KeyManagerPanel 必须包含密钥 JTable");
        assertTrue(panelTable.getShowHorizontalLines(), "KeyManagerPanel 数据行必须绘制与表头一致的灰色水平分割线");
        assertTrue(panelTable.getShowVerticalLines(), "KeyManagerPanel 数据列必须绘制与表头一致的灰色垂直分割线");
        assertEquals(new Dimension(1, 1), panelTable.getIntercellSpacing(), "KeyManagerPanel 数据单元格行列间距应为 1x1");
        assertEquals(ThemeUtils.getTableHeaderSeparatorColor(), panelTable.getGridColor(),
                "KeyManagerPanel 数据行列分割线颜色必须与表头灰线一致");
        assertEquals(-1, panelTable.getSelectedRow(), "初始加载时表格默认不选中任何行，所有数据行保持透明无灰色背景");

        JTableHeader panelHeader = panelTable.getTableHeader();
        assertNotNull(panelHeader, "KeyManagerPanel 必须包含表头");
        assertNotNull(panelHeader.getDefaultRenderer(), "KeyManagerPanel 表头必须配置自定义带垂直分割线与底部分割线的渲染器");

        // 渲染初始状态（无选中，全透明无灰块）
        BufferedImage keyImgUnselected = new BufferedImage(380, 560, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g1 = keyImgUnselected.createGraphics();
        keyPanel.paint(g1);
        g1.dispose();

        // 模拟用户点击选中第 2 行（索引 1），仅该行展现轻量毛玻璃半透明灰底
        panelTable.setRowSelectionInterval(1, 1);
        assertEquals(1, panelTable.getSelectedRow(), "用户点击后第 2 行处于选中状态");

        BufferedImage keyImgSelected = new BufferedImage(380, 560, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g1Sel = keyImgSelected.createGraphics();
        keyPanel.paint(g1Sel);
        g1Sel.dispose();

        File keyOut = new File("target/test-snapshots/key_panel_rendered_comparison.png");
        keyOut.getParentFile().mkdirs();
        ImageIO.write(keyImgSelected, "png", keyOut);
        System.out.println("KeyManagerPanel rendered to " + keyOut.getAbsolutePath());

        // 生成未选中 vs 选中对比图
        BufferedImage combined = new BufferedImage(760, 560, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gc = combined.createGraphics();
        gc.drawImage(keyImgUnselected, 0, 0, null);
        gc.drawImage(keyImgSelected, 380, 0, null);
        gc.dispose();
        ImageIO.write(combined, "png", new File("target/test-snapshots/key_selection_comparison.png"));

        // 2. PlaybookPanel
        PlaybookPanel playbookPanel = new PlaybookPanel();
        playbookPanel.setSize(380, 560);
        layoutComponent(playbookPanel);

        JTable playbookTable = (JTable) findComponent(playbookPanel, JTable.class);
        assertNotNull(playbookTable, "PlaybookPanel 必须包含步骤 JTable");
        assertTrue(playbookTable.getShowHorizontalLines(), "PlaybookPanel 数据行必须绘制与表头一致的灰色水平分割线");
        assertTrue(playbookTable.getShowVerticalLines(), "PlaybookPanel 数据列必须绘制与表头一致的灰色垂直分割线");
        assertEquals(new Dimension(1, 1), playbookTable.getIntercellSpacing(), "PlaybookPanel 数据单元格行列间距应为 1x1");
        assertEquals(ThemeUtils.getTableHeaderSeparatorColor(), playbookTable.getGridColor(),
                "PlaybookPanel 数据行列分割线颜色必须与表头灰线一致");
        assertEquals(playbookTable.getGridColor(), panelTable.getGridColor(),
                "KeyManagerPanel 与 PlaybookPanel 的数据行分割线颜色必须完全一致");
        assertEquals(playbookTable.getRowHeight(), panelTable.getRowHeight(),
                "KeyManagerPanel 表格行高必须与 PlaybookPanel 完全一致");
        assertEquals(playbookTable.getTableHeader().getPreferredSize().height,
                panelHeader.getPreferredSize().height,
                "KeyManagerPanel 表头高度必须与 PlaybookPanel 完全一致");

        BufferedImage pbImg = new BufferedImage(380, 560, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = pbImg.createGraphics();
        playbookPanel.paint(g2);
        g2.dispose();

        File pbOut = new File("target/test-snapshots/playbook_panel_rendered_comparison.png");
        ImageIO.write(pbImg, "png", pbOut);
        System.out.println("PlaybookPanel rendered to " + pbOut.getAbsolutePath());
    }

    private Component findComponent(Container parent, Class<?> clazz) {
        for (Component c : parent.getComponents()) {
            if (clazz.isInstance(c)) return c;
            if (c instanceof Container) {
                Component found = findComponent((Container) c, clazz);
                if (found != null) return found;
            }
        }
        return null;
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
