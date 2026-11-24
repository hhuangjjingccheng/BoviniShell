package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.ai.TerminalErrorMatch;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitCommitRecord;
import com.jgl.bovinishell.ui.components.AlignedSliderUI;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.ui.components.MetricBar;
import com.jgl.bovinishell.ui.components.WrapLayout;
import com.jgl.bovinishell.ui.sync.CommitLogTableModel;
import com.jgl.bovinishell.ui.sync.GitGraphSubjectCellRenderer;
import com.jgl.bovinishell.ui.sync.HoverableList;
import com.jgl.bovinishell.ui.terminal.TerminalAiDiagnosticBadge;
import com.jgl.bovinishell.ui.terminal.TerminalAutocompleteController;
import com.jgl.bovinishell.utils.ComboBoxUtils;
import com.jgl.bovinishell.utils.IdeaScrollBarUI;
import com.jgl.bovinishell.utils.PopupMenuUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("UI 通用组件、Git 提交泳道模型、终端补全/AI 浮窗与样式工具全覆盖测试")
public class TerminalWidgetsAndUiComponentsTest {

    @Test
    @DisplayName("验证 MetricBar、WrapLayout、AlignedSliderUI、FallbackTextAreaUI 构造与渲染")
    void testCustomSwingComponents() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            MetricBar bar = new MetricBar(68, "68%", "4.1 GB / 6.0 GB");
            bar.setSize(220, 28);
            BufferedImage img = new BufferedImage(220, 28, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = img.createGraphics();
            try {
                bar.paint(g2);
            } finally {
                g2.dispose();
                img.flush();
            }

            JPanel wrapPanel = new JPanel(new WrapLayout(WrapLayout.LEFT, 6, 6));
            wrapPanel.setSize(120, 200);
            wrapPanel.add(new JButton("TagA"));
            wrapPanel.add(new JButton("TagB"));
            wrapPanel.add(new JButton("TagC"));
            Dimension pref = wrapPanel.getLayout().preferredLayoutSize(wrapPanel);
            assertTrue(pref.height > 0);

            JSlider slider = new JSlider(0, 100, 50);
            slider.setUI(new AlignedSliderUI(true));
            slider.setSize(200, 32);
            assertNotNull(slider.getUI());

            JTextArea area = new JTextArea("hello\nworld");
            area.setUI(new FallbackTextAreaUI());
            assertNotNull(area.getUI());
        });
    }

    @Test
    @DisplayName("验证 CommitLogTableModel 拓扑泳道计算、GitGraphSubjectCellRenderer 与 HoverableList")
    void testGitLogTableModelAndRenderers() throws Exception {
        CommitLogTableModel model = new CommitLogTableModel();
        GitCommitRecord c3 = new GitCommitRecord("aaa333", "aaa3", List.of("aaa222", "bbb111"), "Alice", "a@b.com",
                "2026-11-24T10:00:00Z", "2026-11-24", "Merge branch feat", "", List.of("HEAD -> main"));
        GitCommitRecord c2 = new GitCommitRecord("aaa222", "aaa2", List.of("aaa111"), "Alice", "a@b.com",
                "2026-11-23T10:00:00Z", "2026-11-23", "Update config", "", List.of());
        GitCommitRecord c1 = new GitCommitRecord("bbb111", "bbb1", List.of("aaa111"), "Bob", "b@b.com",
                "2026-11-22T10:00:00Z", "2026-11-22", "Feat commit", "", List.of("origin/feat"));
        model.setCommits(List.of(c3, c2, c1));

        assertEquals(3, model.getRowCount());
        assertEquals(3, model.getColumnCount());
        assertEquals("Alice", model.getValueAt(0, 1));
        assertEquals(0, model.getLaneAt(0));
        assertEquals(1, model.getLaneAt(2), "合并分支父提交应分配到独立泳道 1");

        SwingUtilities.invokeAndWait(() -> {
            JTable table = new JTable(model);
            GitGraphSubjectCellRenderer renderer = new GitGraphSubjectCellRenderer(model);
            Component cell = renderer.getTableCellRendererComponent(table, c3, false, false, 0, 0);
            assertNotNull(cell);

            DefaultListModel<String> lm = new DefaultListModel<>();
            lm.addElement("item1");
            lm.addElement("item2");
            HoverableList<String> list = new HoverableList<>(lm);
            assertEquals(-1, list.getHoveredIndex());
        });
    }

    @Test
    @DisplayName("验证 TerminalAiDiagnosticBadge 与 TerminalAutocompleteController 状态与绘制逻辑")
    void testTerminalOverlayControllers() {
        AtomicReference<String> draftCmd = new AtomicReference<>();
        TerminalAiDiagnosticBadge badge = new TerminalAiDiagnosticBadge(new TerminalAiDiagnosticBadge.Host() {
            @Override public Window getWindowAncestor() { return null; }
            @Override public void insertDraftCommand(String command) { draftCmd.set(command); }
            @Override public void repaint() {}
            @Override public void setCursor(Cursor cursor) {}
        });
        assertTrue(badge.isEnabled());
        badge.show(new TerminalErrorMatch("PERM", "Permission denied", "chmod +x script.sh", "权限不足", "Permission denied", "chmod +x script.sh"));
        BufferedImage img = new BufferedImage(600, 300, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            assertDoesNotThrow(() -> badge.paint(g2, 600, 300));
        } finally {
            g2.dispose();
            img.flush();
        }
        badge.setEnabled(false);
        assertFalse(badge.isEnabled());

        TerminalAutocompleteController ac = new TerminalAutocompleteController(new TerminalAutocompleteController.Host() {
            @Override public boolean isConnected() { return true; }
            @Override public boolean isReconnecting() { return false; }
            @Override public boolean isUsingAlternateBuffer() { return false; }
            @Override public void sendPayload(String payload) {}
            @Override public void dispatchBroadcastBytes(byte[] rawBytes) {}
            @Override public void repaint() {}
            @Override public void setCursor(Cursor cursor) {}
            @Override public void requestFocus() {}
            @Override public void recordExecutedCommand(String rawCmd) {}
        });
        assertTrue(ac.isEnabled());
        ac.setEnabled(false);
        assertFalse(ac.isEnabled());
    }

    @Test
    @DisplayName("验证 ComboBoxUtils、PopupMenuUtils、ScrollBarUtils 与 IdeaScrollBarUI 样式工具")
    void testUiStyleUtilities() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JComboBox<String> cb = new JComboBox<>(new String[]{"A", "B"});
            assertDoesNotThrow(() -> ComboBoxUtils.styleComboBox(cb));

            JPopupMenu menu = new JPopupMenu();
            JButton invoker = new JButton("Open");
            assertNotNull(PopupMenuUtils.createMenuItem("Test", (javax.swing.Icon) null, e -> {}));
            assertDoesNotThrow(() -> PopupMenuUtils.installToggleListener(menu, invoker));

            JScrollPane sp = new JScrollPane(new JTextArea("line1\nline2"));
            assertDoesNotThrow(() -> ScrollBarUtils.applyIdeaScrollBar(sp));
            assertInstanceOf(IdeaScrollBarUI.class, sp.getVerticalScrollBar().getUI());
        });
    }
}
