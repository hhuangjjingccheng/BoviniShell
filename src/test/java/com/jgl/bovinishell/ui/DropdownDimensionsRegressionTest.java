package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.ui.dialog.settings.McpSettingsPanel;
import com.jgl.bovinishell.ui.dialog.settings.ScriptEditorSettingsPanel;
import com.jgl.bovinishell.ui.dialog.settings.TerminalConnectionSettingsPanel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 设置对话框中所有下拉框尺寸及展开下拉菜单宽度的严苛架构一致性回归测试。
 * <p>
 * 需求验证覆盖：
 * 1. 所有的下拉框未展开时的长度和宽度必须与「显示语言 (langSelectBtn)」严格一致（320x30）。
 * 2. 下拉菜单展开时的弹窗宽度 (Popup width) 必须与按钮保持一致（至少 320px），
 *    消除字号大小展开过窄（80px 窄条）问题，确保字号大小下拉弹窗宽度同显示语言下拉弹窗完全一致。
 */
public class DropdownDimensionsRegressionTest {

    private static final int EXPECTED_WIDTH = 320;
    private static final int EXPECTED_HEIGHT = 30;

    @Test
    @DisplayName("需求1验证：设置中所有下拉框的长度和宽度必须同显示语言一致 (320x30)")
    public void testAllDropdownDimensionsConsistentWithLanguage() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JFrame/JDialog");
        SwingUtilities.invokeAndWait(() -> {
            try {
                JFrame dummy = new JFrame();
                SettingsDialog dialog = new SettingsDialog(dummy);
                dialog.pack();

                // 1. 获取基准组件：显示语言 (langSelectBtn)
                DropdownSelectButton<?> langSelectBtn = (DropdownSelectButton<?>) getField(dialog, "langSelectBtn");
                assertNotNull(langSelectBtn, "显示语言下拉框不能为空");
                assertEquals(EXPECTED_WIDTH, langSelectBtn.getPreferredSize().width, "显示语言标准宽度应为 320");
                assertEquals(EXPECTED_HEIGHT, langSelectBtn.getPreferredSize().height, "显示语言标准高度应为 30");

                // 2. 验证 SettingsDialog 主体各页签核心下拉框
                String[] mainDialogDropdownFields = {
                        "themeSelectBtn",
                        "uiFontSelectBtn",
                        "uiFontSizeSelectBtn",      // 字号大小 (原来为 COMPACT 140)
                        "areaSelectorBtn",
                        "areaWpStyleSelectBtn",
                        "dialogAreaSelectorBtn",
                        "dialogWpStyleSelectBtn",
                        "termFontSelectBtn",
                        "termFontSizeSelectBtn",    // 终端字号大小 (原来为 COMPACT 140)
                        "cursorShapeSelectBtn",     // 光标形状 (原来为 MEDIUM 200)
                        "wallpaperStyleSelectBtn",
                        "selectionModeSelectBtn"
                };

                for (String fieldName : mainDialogDropdownFields) {
                    DropdownSelectButton<?> btn = (DropdownSelectButton<?>) getField(dialog, fieldName);
                    assertNotNull(btn, "控件 [" + fieldName + "] 不能为空");
                    assertEquals(EXPECTED_WIDTH, btn.getPreferredSize().width,
                            String.format("控件 [%s] 宽度必须与显示语言一致 (%dpx), 实际为 %dpx",
                                    fieldName, EXPECTED_WIDTH, btn.getPreferredSize().width));
                    assertEquals(EXPECTED_HEIGHT, btn.getPreferredSize().height,
                            String.format("控件 [%s] 高度必须与显示语言一致 (%dpx), 实际为 %dpx",
                                    fieldName, EXPECTED_HEIGHT, btn.getPreferredSize().height));
                }

                // 3. 验证 TerminalConnectionSettingsPanel (终端网络与保活)
                TerminalConnectionSettingsPanel connPanel = (TerminalConnectionSettingsPanel) getField(dialog, "terminalConnectionSettingsPanel");
                assertNotNull(connPanel, "TerminalConnectionSettingsPanel 不能为空");
                String[] connDropdowns = {"timeoutSelectBtn", "keepAliveSelectBtn", "hostKeyPolicySelectBtn"};
                for (String fieldName : connDropdowns) {
                    DropdownSelectButton<?> btn = (DropdownSelectButton<?>) getField(connPanel, fieldName);
                    assertNotNull(btn, "连接面板控件 [" + fieldName + "] 不能为空");
                    assertEquals(EXPECTED_WIDTH, btn.getPreferredSize().width,
                            String.format("连接面板控件 [%s] 宽度必须为 %dpx", fieldName, EXPECTED_WIDTH));
                    assertEquals(EXPECTED_HEIGHT, btn.getPreferredSize().height,
                            String.format("连接面板控件 [%s] 高度必须为 %dpx", fieldName, EXPECTED_HEIGHT));
                }

                // 4. 验证 McpSettingsPanel (MCP 策略与选项)
                McpSettingsPanel mcpPanel = (McpSettingsPanel) getField(dialog, "mcpSettingsPanel");
                assertNotNull(mcpPanel, "McpSettingsPanel 不能为空");
                String[] mcpDropdowns = {"mcpPolicySelectBtn", "mcpTimeoutSelectBtn", "mcpMaxOutputSelectBtn"};
                for (String fieldName : mcpDropdowns) {
                    DropdownSelectButton<?> btn = (DropdownSelectButton<?>) getField(mcpPanel, fieldName);
                    assertNotNull(btn, "MCP 面板控件 [" + fieldName + "] 不能为空");
                    assertEquals(EXPECTED_WIDTH, btn.getPreferredSize().width,
                            String.format("MCP 面板控件 [%s] 宽度必须为 %dpx", fieldName, EXPECTED_WIDTH));
                    assertEquals(EXPECTED_HEIGHT, btn.getPreferredSize().height,
                            String.format("MCP 面板控件 [%s] 高度必须为 %dpx", fieldName, EXPECTED_HEIGHT));
                }

                // 5. 验证 ScriptEditorSettingsPanel (剧本失败策略)
                ScriptEditorSettingsPanel scriptPanel = (ScriptEditorSettingsPanel) getField(dialog, "scriptEditorSettingsPanel");
                assertNotNull(scriptPanel, "ScriptEditorSettingsPanel 不能为空");
                DropdownSelectButton<?> playbookPolicyBtn = (DropdownSelectButton<?>) getField(scriptPanel, "playbookPolicySelectBtn");
                assertNotNull(playbookPolicyBtn, "playbookPolicySelectBtn 不能为空");
                assertEquals(EXPECTED_WIDTH, playbookPolicyBtn.getPreferredSize().width,
                        String.format("剧本策略控件宽度必须为 %dpx", EXPECTED_WIDTH));
                assertEquals(EXPECTED_HEIGHT, playbookPolicyBtn.getPreferredSize().height,
                        String.format("剧本策略控件高度必须为 %dpx", EXPECTED_HEIGHT));

                dialog.dispose();
                dummy.dispose();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    @DisplayName("需求2验证：下拉菜单弹出时的宽度必须同显示语言一致 (保持与按钮等宽 320px)")
    public void testDropdownPopupWidthMatchesButtonWidthAndLanguagePopup() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JFrame/JPopupMenu");
        SwingUtilities.invokeAndWait(() -> {
            try {
                // 1. 创建显示语言下拉按钮
                DropdownSelectButton<String> langBtn = new DropdownSelectButton<>(new String[]{"简体中文", "English"});
                langBtn.setPreferredSize(new Dimension(EXPECTED_WIDTH, EXPECTED_HEIGHT));
                langBtn.setSize(EXPECTED_WIDTH, EXPECTED_HEIGHT);

                // 2. 创建字号大小下拉按钮 (条目文本极短，原来弹窗仅约 80px)
                DropdownSelectButton<Integer> fontSizeBtn = new DropdownSelectButton<>(new Integer[]{11, 12, 13, 14, 15, 16, 18});
                fontSizeBtn.setPreferredSize(new Dimension(EXPECTED_WIDTH, EXPECTED_HEIGHT));
                fontSizeBtn.setSize(EXPECTED_WIDTH, EXPECTED_HEIGHT);

                // 3. 触发 showDropdownMenu 并反射校验生成的 JPopupMenu 弹出尺寸
                JFrame frame = new JFrame();
                JPanel panel = new JPanel(new FlowLayout());
                panel.add(langBtn);
                panel.add(fontSizeBtn);
                frame.add(panel);
                frame.pack();
                frame.setVisible(true);

                // 模拟展开显示语言
                Method showMenuMethod = DropdownSelectButton.class.getDeclaredMethod("showDropdownMenu");
                showMenuMethod.setAccessible(true);

                showMenuMethod.invoke(langBtn);
                JPopupMenu langMenu = findActivePopupMenu();
                assertNotNull(langMenu, "显示语言展开时应生成 JPopupMenu");
                assertEquals(EXPECTED_WIDTH, langMenu.getPreferredSize().width,
                        "显示语言展开的下拉弹窗宽度必须等于按钮标准宽度 (320px)");
                langMenu.setVisible(false);

                // 模拟展开字号大小
                showMenuMethod.invoke(fontSizeBtn);
                JPopupMenu fontMenu = findActivePopupMenu();
                assertNotNull(fontMenu, "字号大小展开时应生成 JPopupMenu");
                assertEquals(EXPECTED_WIDTH, fontMenu.getPreferredSize().width,
                        "字号大小展开的下拉弹窗宽度必须与显示语言完全一致 (320px)，不可退化为 80px 窄条");
                assertEquals(langMenu.getPreferredSize().width, fontMenu.getPreferredSize().width,
                        "字号大小下拉弹窗宽度必须同显示语言下拉弹窗宽度 100% 一致");
                fontMenu.setVisible(false);

                // 4. 验证自定义 popupWidth 支持
                DropdownSelectButton<String> customBtn = new DropdownSelectButton<>(new String[]{"Option A", "Option B"});
                customBtn.setPreferredSize(new Dimension(200, 30));
                customBtn.setSize(200, 30);
                customBtn.setPopupWidth(400);
                panel.add(customBtn);
                panel.revalidate();

                showMenuMethod.invoke(customBtn);
                JPopupMenu customMenu = findActivePopupMenu();
                assertNotNull(customMenu);
                assertEquals(400, customMenu.getPreferredSize().width, "支持显式覆盖自定义 popupWidth");
                customMenu.setVisible(false);

                frame.dispose();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Test
    @DisplayName("验证选区不透明度滑块始终处于可点击启用状态，并支持点击与拖拽智能联动")
    public void testSelectionOpacitySliderAlwaysEnabledAndInteractive() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless CI environment cannot instantiate top-level JFrame/JDialog");
        SwingUtilities.invokeAndWait(() -> {
            try {
                JFrame dummy = new JFrame();
                SettingsDialog dialog = new SettingsDialog(dummy);
                dialog.pack();

                JSlider opacitySlider = dialog.getSelectionOpacitySlider();
                assertNotNull(opacitySlider, "选区不透明度滑块必须存在");
                assertTrue(opacitySlider.isEnabled(), "默认自适应模式下选区不透明度滑块必须为启用状态，支持点击与拖拽");

                // 模拟用户拖动滑块调节至 40%
                opacitySlider.setValue(40);
                assertEquals(40, opacitySlider.getValue());
                assertEquals(4, dialog.getSelectionModeSelectBtn().getSelectedIndex(),
                        "用户调整滑块后应智能平滑升级为自定义模式 (CUSTOM)");

                dialog.dispose();
                dummy.dispose();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    private JPopupMenu findActivePopupMenu() {
        MenuSelectionManager msm = MenuSelectionManager.defaultManager();
        MenuElement[] path = msm.getSelectedPath();
        for (MenuElement elem : path) {
            if (elem instanceof JPopupMenu popup && popup.isVisible()) {
                return popup;
            }
        }
        for (Window w : Window.getWindows()) {
            if (w.isVisible()) {
                for (Component comp : getAllComponents(w)) {
                    if (comp instanceof JPopupMenu popup && popup.isVisible()) {
                        return popup;
                    }
                }
            }
        }
        return null;
    }

    private List<Component> getAllComponents(Container c) {
        List<Component> list = new ArrayList<>();
        for (Component comp : c.getComponents()) {
            list.add(comp);
            if (comp instanceof Container child) {
                list.addAll(getAllComponents(child));
            }
        }
        return list;
    }

    private Object getField(Object target, String fieldName) throws Exception {
        Class<?> clazz = target.getClass();
        while (clazz != null) {
            try {
                Field f = clazz.getDeclaredField(fieldName);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException e) {
                clazz = clazz.getSuperclass();
            }
        }
        throw new NoSuchFieldException(fieldName);
    }
}
