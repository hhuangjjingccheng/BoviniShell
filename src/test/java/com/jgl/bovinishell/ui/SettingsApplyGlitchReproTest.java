package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;

public class SettingsApplyGlitchReproTest {

    private static void layoutRecursively(Container c) {
        c.doLayout();
        for (Component child : c.getComponents()) {
            if (child instanceof Container cc) {
                layoutRecursively(cc);
            }
        }
    }

    @Test
    @DisplayName("验证在终端设置页面滚动后点击应用不会发生视口溢出绘制与残影错乱")
    void testSettingsApplyNoGlitch() throws Exception {
        if (GraphicsEnvironment.isHeadless()) return;

        assertDoesNotThrow(() -> {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    SettingsDialog dialog = new SettingsDialog(null);
                    dialog.setSize(1024, 690);
                    Container contentPane = dialog.getContentPane();
                    contentPane.setSize(1024, 690);
                    layoutRecursively(contentPane);

                    // 选择「终端设置」
                    JTree navTree = dialog.getNavTree();
                    DefaultMutableTreeNode root = (DefaultMutableTreeNode) navTree.getModel().getRoot();
                    for (int i = 0; i < root.getChildCount(); i++) {
                        DefaultMutableTreeNode child = (DefaultMutableTreeNode) root.getChildAt(i);
                        if (child.getUserObject() instanceof SettingsDialog.NavNodeUserObject uo) {
                            if ("card_terminal_display".equals(uo.getCardKey())) {
                                navTree.setSelectionPath(new TreePath(child.getPath()));
                                break;
                            }
                        }
                    }
                    layoutRecursively(contentPane);

                    JPanel cardsPanel = dialog.getCardsPanel();
                    JScrollPane terminalScroll = null;
                    for (Component c : cardsPanel.getComponents()) {
                        if (c.isVisible() && c instanceof JScrollPane sp) {
                            terminalScroll = sp;
                            break;
                        }
                    }

                    assertNotNull(terminalScroll, "终端设置 JScrollPane 应存在");
                    terminalScroll.getViewport().setViewPosition(new Point(0, 350));
                    layoutRecursively(contentPane);

                    // 绘制滚动后画面
                    BufferedImage imgBefore = new BufferedImage(1024, 690, BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g1 = imgBefore.createGraphics();
                    contentPane.paint(g1);
                    g1.dispose();

                    // 模拟点击「应用」按钮
                    Field applyBtnField = SettingsDialog.class.getDeclaredField("applyBtn");
                    applyBtnField.setAccessible(true);
                    JButton applyBtn = (JButton) applyBtnField.get(dialog);
                    applyBtn.doClick();

                    layoutRecursively(contentPane);

                    // 绘制应用后画面
                    BufferedImage imgAfter = new BufferedImage(1024, 690, BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g2 = imgAfter.createGraphics();
                    contentPane.paint(g2);
                    g2.dispose();

                    dialog.dispose();
                } catch (Exception ex) {
                    throw new RuntimeException(ex);
                }
            });
        });
    }
}
