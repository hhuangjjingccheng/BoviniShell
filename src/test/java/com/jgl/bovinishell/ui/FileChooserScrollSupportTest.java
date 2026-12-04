package com.jgl.bovinishell.ui;

import com.google.gson.Gson;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.ui.components.FileChooserScrollSupport;
import com.jgl.bovinishell.ui.dialog.settings.SystemGeneralSettingsPanel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.JFileChooser;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import java.awt.Dimension;
import java.awt.event.InputEvent;
import java.awt.event.MouseWheelEvent;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("文件/文件夹选择器水平滚动速度控制与设置面板测试")
class FileChooserScrollSupportTest {

    @Test
    @DisplayName("验证 AppConfig 默认水平滚动速度为 50%（1%~100% 满量程中点）、边界裁剪与旧版配置兼容")
    void testAppConfigDefaultsAndClamping() {
        AppConfig cfg = new AppConfig();
        assertEquals(50, cfg.getFileChooserHorizontalScrollSpeed(), "默认应为 50%（原速 1/2）");

        cfg.setFileChooserHorizontalScrollSpeed(1);
        assertEquals(1, cfg.getFileChooserHorizontalScrollSpeed(), "下限应支持 1%");

        cfg.setFileChooserHorizontalScrollSpeed(350);
        assertEquals(100, cfg.getFileChooserHorizontalScrollSpeed(), "高于上限应裁剪至 100%");

        cfg.setFileChooserHorizontalScrollSpeed(0);
        assertEquals(50, cfg.getFileChooserHorizontalScrollSpeed(), "非正数应回退默认 50%");

        cfg.setFileChooserHorizontalScrollSpeed(75);
        assertEquals(75, cfg.getFileChooserHorizontalScrollSpeed());

        // 模拟旧版 config.json 不含该字段的反序列化场景
        AppConfig legacy = new Gson().fromJson("{\"theme\":\"dark\"}", AppConfig.class);
        assertEquals(50, legacy.getFileChooserHorizontalScrollSpeed(), "旧版配置缺失字段时必须自动默认为 50%");
    }

    @Test
    @DisplayName("验证水平滚轮按配置比例精确缩放（50% 为原速 1/2、25% 为 1/4、触控板微步平滑累积且不重复滚动）")
    void testHorizontalScrollScalingAndTrackpadPrecision() {
        AtomicInteger speedPercent = new AtomicInteger(100);
        JScrollPane sp = createHorizontalListLikeScrollPane(100, 600);

        // 重复安装两次，验证幂等性，不会产生双重滚轮监听
        FileChooserScrollSupport.installOnScrollPane(sp, speedPercent::get);
        FileChooserScrollSupport.installOnScrollPane(sp, speedPercent::get);
        assertEquals(1, sp.getMouseWheelListeners().length, "应由单个包装监听器接管，避免与默认监听器双重滚动");

        JScrollBar hbar = sp.getHorizontalScrollBar();

        // 1. 100% 原速：1 格滚轮 (scrollAmount=3, unitIncrement=100 -> 300px)
        hbar.setValue(0);
        dispatchWheel(sp, 0, 1.0, 3, 1000L);
        int delta100 = hbar.getValue();
        assertEquals(300, delta100);

        // 2. 默认 50%（原速 1/2）：同样事件精确移动 150px
        speedPercent.set(50);
        hbar.setValue(0);
        dispatchWheel(sp, 0, 1.0, 3, 2000L);
        int delta50 = hbar.getValue();
        assertEquals(150, delta50, "默认 50% 速度下水平位移必须严格等于原速的 1/2");

        // 3. 25%（原速 1/4）：精确移动 75px
        speedPercent.set(25);
        hbar.setValue(0);
        dispatchWheel(sp, 0, 1.0, 3, 3000L);
        assertEquals(75, hbar.getValue());

        // 4. 10%（原速 1/10）：精确移动 30px
        speedPercent.set(10);
        hbar.setValue(0);
        dispatchWheel(sp, 0, 1.0, 3, 4000L);
        assertEquals(30, hbar.getValue());

        // 5. macOS 触控板小数微步累积（preciseWheelRotation = 0.05, scrollAmount=1, unit=10 -> raw=0.5, 50% -> 0.25px/次）
        JScrollPane microSp = createHorizontalListLikeScrollPane(10, 600);
        FileChooserScrollSupport.installOnScrollPane(microSp, () -> 50);
        JScrollBar microHbar = microSp.getHorizontalScrollBar();
        microHbar.setValue(0);
        for (int i = 0; i < 8; i++) {
            dispatchWheel(microSp, 0, 0.05, 1, 5000L + i * 16L);
        }
        assertEquals(2, microHbar.getValue(), "8 次 0.25px 触控板微步应精确累积移动 2px，不丢步");
    }

    @Test
    @DisplayName("验证细节视图中垂直滚动保持原生委派、Shift 横向滚动按配置速度缩放")
    void testDetailsViewVerticalUntouchedAndShiftHorizontalScaled() {
        JPanel content = new JPanel();
        content.setPreferredSize(new Dimension(4000, 2000));
        JScrollPane sp = new JScrollPane(content);
        sp.setSize(600, 320);
        sp.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_ALWAYS);
        sp.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_ALWAYS);
        sp.doLayout();
        sp.getHorizontalScrollBar().setVisible(true);
        sp.getHorizontalScrollBar().setValues(0, 600, 0, 4000);
        sp.getHorizontalScrollBar().setUnitIncrement(100);
        sp.getHorizontalScrollBar().setBlockIncrement(600);
        sp.getVerticalScrollBar().setVisible(true);
        sp.getVerticalScrollBar().setValues(0, 300, 0, 2000);
        sp.getVerticalScrollBar().setUnitIncrement(20);

        FileChooserScrollSupport.installOnScrollPane(sp, () -> 50);

        // 普通垂直滚轮：应交给原生监听器滚动垂直条，水平条不变
        sp.getHorizontalScrollBar().setValue(0);
        sp.getVerticalScrollBar().setValue(0);
        dispatchWheel(sp, 0, 1.0, 3, 1000L);
        assertEquals(0, sp.getHorizontalScrollBar().getValue(), "细节视图普通垂直滚动不应触发水平滚动");
        assertTrue(sp.getVerticalScrollBar().getValue() > 0, "细节视图垂直滚动应保持原生正常移动");

        // Shift + 滚轮（含 macOS 双指左右滑）：应缩放水平滚动条，垂直条不变
        int vBefore = sp.getVerticalScrollBar().getValue();
        dispatchWheel(sp, InputEvent.SHIFT_DOWN_MASK, 1.0, 3, 2000L);
        assertEquals(150, sp.getHorizontalScrollBar().getValue(), "Shift 横向滚动应按 50% 精确缩放");
        assertEquals(vBefore, sp.getVerticalScrollBar().getValue(), "Shift 横向滚动不应影响垂直滚动位置");
    }

    @Test
    @DisplayName("验证 JFileChooser 内部 ScrollPane 自动挂载与 SystemGeneralSettingsPanel 双向绑定")
    void testFileChooserTreeInstallAndSettingsPanelBinding() {
        JFileChooser chooser = new JFileChooser();
        FileChooserScrollSupport.install(chooser, () -> 50);

        JScrollPane internalSp = findFirstScrollPane(chooser);
        assertNotNull(internalSp, "JFileChooser 内部应存在文件列表 JScrollPane");
        assertEquals(1, internalSp.getMouseWheelListeners().length, "JFileChooser 内部 JScrollPane 应已挂载调速包装监听器");

        SystemGeneralSettingsPanel panel = new SystemGeneralSettingsPanel();
        assertNotNull(panel.getFileChooserScrollSpeedSlider());
        assertEquals(1, panel.getFileChooserScrollSpeedSlider().getMinimum());
        assertEquals(100, panel.getFileChooserScrollSpeedSlider().getMaximum());
        assertEquals(50, panel.getFileChooserScrollSpeedSlider().getValue());

        AppConfig cfg = new AppConfig();
        cfg.setFileChooserHorizontalScrollSpeed(80);
        panel.loadFromConfig(cfg);
        assertEquals(80, panel.getFileChooserScrollSpeedSlider().getValue());

        panel.getFileChooserScrollSpeedSlider().setValue(35);

        AppConfig saved = new AppConfig();
        panel.applyToConfig(saved);
        assertEquals(35, saved.getFileChooserHorizontalScrollSpeed());

        panel.resetDefaults();
        assertEquals(50, panel.getFileChooserScrollSpeedSlider().getValue());
    }

    @Test
    @DisplayName("验证 VERTICAL_WRAP 列表跨列边界匀速滑动（消除 JList.getScrollableUnitIncrement 导致的顿挫抖动）")
    void testVerticalWrapListConstantVelocityAcrossColumnBoundaries() {
        String[] items = new String[120];
        for (int i = 0; i < items.length; i++) {
            items[i] = "file_item_" + i + ".txt";
        }
        JList<String> list = new JList<>(items);
        list.setLayoutOrientation(JList.VERTICAL_WRAP);
        list.setVisibleRowCount(8);
        list.setFixedCellWidth(260);
        list.setFixedCellHeight(24);

        JScrollPane sp = new JScrollPane(list);
        sp.setSize(560, 220);
        sp.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_ALWAYS);
        sp.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        sp.doLayout();
        sp.getHorizontalScrollBar().setVisible(true);
        sp.getHorizontalScrollBar().setValues(0, 560, 0, 3900);
        sp.getVerticalScrollBar().setVisible(false);

        FileChooserScrollSupport.installOnScrollPane(sp, () -> 50);
        JScrollBar hbar = sp.getHorizontalScrollBar();
        hbar.setValue(0);

        // 连续 30 帧相同触控板微步跨越多个 260px 列边界，每帧步进必须完全恒定（无列尾骤降再猛跳）
        int expectedStep = -1;
        for (int i = 0; i < 30; i++) {
            int before = hbar.getValue();
            dispatchWheel(sp, InputEvent.SHIFT_DOWN_MASK, 0.2, 1, 1000L + i * 16L);
            int delta = hbar.getValue() - before;
            if (expectedStep < 0) {
                expectedStep = delta;
                assertTrue(expectedStep > 0, "首步应正向移动");
            } else {
                assertEquals(expectedStep, delta,
                        "第 " + i + " 帧跨列边界步进必须保持恒定，不得随位置震荡抖动");
            }
        }
        assertTrue(hbar.getValue() > 260, "累计位移应已平滑跨越至少一整列宽度");
    }

    @Test
    @DisplayName("验证 macOS 触控板双指横滑期间自动抑制反向纵向微颤，杜绝左右回弹抖动")
    void testMacOsDualAxisTrackpadWobbleSuppression() {
        JScrollPane sp = createHorizontalListLikeScrollPane(100, 600);
        FileChooserScrollSupport.installOnScrollPane(sp, () -> 50);
        JScrollBar hbar = sp.getHorizontalScrollBar();
        hbar.setValue(0);

        // 模拟 macOS 双指横滑（Shift +0.4）中夹杂反向纵向手指微颤（!Shift -0.3）
        long t = 10_000L;
        for (int i = 0; i < 6; i++) {
            int before = hbar.getValue();
            dispatchWheel(sp, InputEvent.SHIFT_DOWN_MASK, 0.4, 1, t);
            int afterHoriz = hbar.getValue();
            assertTrue(afterHoriz > before, "主动横滑应正向推进");

            // 4ms 后伴生的非 Shift 反向微颤必须被抑制，绝不能把滚动条往回拉
            dispatchWheel(sp, 0, -0.3, 1, t + 4L);
            assertEquals(afterHoriz, hbar.getValue(), "横滑锁定期间的非 Shift 反向微颤不得造成左右回弹抖动");
            t += 16L;
        }

        // 静默超过 350ms 锁定窗口后，纯鼠标纵向滚轮仍可正常驱动水平滚动
        int beforeVertical = hbar.getValue();
        dispatchWheel(sp, 0, 1.0, 1, t + 500L);
        assertTrue(hbar.getValue() > beforeVertical, "锁定过期后普通纵向滚轮仍应正常水平滚动");
    }

    private static JScrollPane createHorizontalListLikeScrollPane(int unitInc, int blockInc) {
        JPanel content = new JPanel();
        content.setPreferredSize(new Dimension(4000, 300));
        JScrollPane sp = new JScrollPane(content);
        sp.setSize(600, 320);
        sp.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_ALWAYS);
        sp.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        sp.doLayout();

        JScrollBar hbar = sp.getHorizontalScrollBar();
        hbar.setVisible(true);
        hbar.setValues(0, 600, 0, 4000);
        hbar.setUnitIncrement(unitInc);
        hbar.setBlockIncrement(blockInc);
        sp.getVerticalScrollBar().setVisible(false);
        return sp;
    }

    private static void dispatchWheel(JScrollPane sp, int modifiers, double preciseRotation, int scrollAmount, long when) {
        MouseWheelEvent event = new MouseWheelEvent(
                sp,
                MouseWheelEvent.MOUSE_WHEEL,
                when,
                modifiers,
                100,
                100,
                100,
                100,
                0,
                false,
                MouseWheelEvent.WHEEL_UNIT_SCROLL,
                scrollAmount,
                (int) Math.round(preciseRotation),
                preciseRotation
        );
        for (var listener : sp.getMouseWheelListeners()) {
            listener.mouseWheelMoved(event);
        }
    }

    private static JScrollPane findFirstScrollPane(java.awt.Container root) {
        for (java.awt.Component c : root.getComponents()) {
            if (c instanceof JScrollPane sp) {
                return sp;
            }
            if (c instanceof java.awt.Container sub) {
                JScrollPane found = findFirstScrollPane(sub);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
