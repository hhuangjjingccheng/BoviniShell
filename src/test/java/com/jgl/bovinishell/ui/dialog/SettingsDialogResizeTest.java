package com.jgl.bovinishell.ui.dialog;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.lang.reflect.Field;

class SettingsDialogResizeTest {

    @Test
    @DisplayName("诊断在最小窗口尺寸 (760x480) 下区域背景各组件 bounds")
    void testDiagnoseBounds() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                SettingsDialog dialog = new SettingsDialog(null);
                dialog.pack();
                dialog.setSize(760, 480);
                dialog.validate();

                dialog.selectCard("card_dialog_wallpaper");

                Field fPath = SettingsDialog.class.getDeclaredField("dialogWpPathField");
                fPath.setAccessible(true);
                JTextField pathField = (JTextField) fPath.get(dialog);
                JPanel wpRow = (JPanel) pathField.getParent();
                JPanel form = (JPanel) wpRow.getParent();

                System.out.println("=== DIALOG WALLPAPER PANEL ===");
                System.out.println("Form size: " + form.getSize() + ", pref: " + form.getPreferredSize());
                System.out.println("wpRow bounds: " + wpRow.getBounds() + ", pref: " + wpRow.getPreferredSize());
                for (Component c : wpRow.getComponents()) {
                    System.out.println("   wpRow child: " + c.getClass().getSimpleName() + " bounds=" + c.getBounds());
                }

                System.out.println("Form size: " + form.getSize() + ", pref: " + form.getPreferredSize());
                System.out.println("Form parent (wrapper) size: " + form.getParent().getSize() + ", bounds: " + form.getParent().getBounds());
                Container viewport = form.getParent().getParent();
                System.out.println("Viewport size: " + viewport.getSize() + ", extent: " + ((JViewport) viewport).getExtentSize());
                JScrollPane sp = (JScrollPane) viewport.getParent();
                System.out.println("JScrollPane size: " + sp.getSize() + ", vbar visible: " + sp.getVerticalScrollBar().isVisible());

                GridBagLayout gbl = (GridBagLayout) form.getLayout();
                int[][] dims = gbl.getLayoutDimensions();
                System.out.print("GBL Col widths: ");
                for (int w : dims[0]) System.out.print(w + " ");
                System.out.println();
                System.out.print("GBL Row heights: ");
                for (int h : dims[1]) System.out.print(h + " ");
                System.out.println();

                for (int i = 0; i < form.getComponentCount(); i++) {
                    Component c = form.getComponent(i);
                    System.out.println("  form[" + i + "] " + c.getClass().getSimpleName() + " bounds=" + c.getBounds() + " pref=" + c.getPreferredSize());
                }

                dialog.dispose();
            } catch (Exception e) {
                throw new RuntimeException("SettingsDialogResizeTest failed", e);
            }
        });
    }
}
