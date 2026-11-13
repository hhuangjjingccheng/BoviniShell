package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;

import static org.junit.jupiter.api.Assertions.assertTrue;

public class ColorChooserDialogAutoPackTest {

    @Test
    @DisplayName("验证拾色器弹窗由全局钩子注入标题栏后自动执行 pack()，杜绝窗口坍塌为 80x66 小方块")
    void testColorChooserAutoPack() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        System.setProperty("apple.awt.application.appearance", "NSAppearanceNameDarkAqua");
        ThemeUtils.initLookAndFeel();
        DialogWallpaperSupport.initGlobalSupport();

        SwingUtilities.invokeAndWait(() -> {
            JDialog parentDialog = new JDialog((Frame) null, "父级设置弹窗", true);
            parentDialog.setSize(860, 640);
            parentDialog.setLocationRelativeTo(null);

            JColorChooser chooser = new JColorChooser(new Color(43, 45, 48));
            // 模拟 JColorChooser.showDialog 内部创建过程，不显式调用 pack()
            JDialog colorDialog = JColorChooser.createDialog(parentDialog, "选择四边底色", false, chooser, null, null);

            try {
                System.out.println("colorDialog size directly after createDialog: " + colorDialog.getSize());
                assertTrue(colorDialog.getWidth() >= 600, "拾色器弹窗宽度必须自适应展开至 >= 600px，当前为: " + colorDialog.getWidth());
                assertTrue(colorDialog.getHeight() >= 400, "拾色器弹窗高度必须自适应展开至 >= 400px，当前为: " + colorDialog.getHeight());
            } finally {
                colorDialog.dispose();
                parentDialog.dispose();
            }
        });
    }
}
