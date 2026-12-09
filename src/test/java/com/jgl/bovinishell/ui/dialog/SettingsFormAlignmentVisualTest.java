package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.ui.sync.CloudSyncSettingsPanel;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

public class SettingsFormAlignmentVisualTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void tearDown() {
        I18nUtils.setLocale(Locale.of("zh", "CN"));
    }

    @Test
    public void testRenderSettingsPanelsVisuals() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                I18nUtils.setLocale(Locale.of("zh", "CN"));
                ThemeUtils.initLookAndFeel();
                SettingsDialog dialog = new SettingsDialog(null);
                dialog.pack();
                int w = 860;
                int h = 960;
                dialog.setSize(w, h);
                dialog.validate();

                // 1. 外观面板
                dialog.selectCard("card_appearance");
                renderAndSave(dialog, "settings_appearance_aligned.png");
                verifyAppearanceAlignment(dialog);

                // 2. 区域背景面板
                dialog.selectCard("card_area_wallpapers");
                renderAndSave(dialog, "settings_area_wallpapers_aligned.png");
                verifyAreaWallpapersAlignment(dialog);

                // 2.1 弹框背景面板
                dialog.selectCard("card_dialog_wallpaper");
                renderAndSave(dialog, "settings_dialog_wallpaper_aligned.png");
                verifyDialogWallpaperAlignment(dialog);

                // 3. MCP 服务面板
                dialog.selectCard("card_mcp_server");
                renderAndSave(dialog, "settings_mcp_server_aligned.png");
                verifyMcpServerAlignment(dialog);

                // 4. 终端外观面板
                dialog.selectCard("card_terminal_display");
                renderAndSave(dialog, "settings_terminal_display_aligned.png");
                verifyTerminalDisplayAlignment(dialog);

                // 5. 云端同步面板
                dialog.selectCard("card_cloud_sync");
                renderAndSave(dialog, "settings_cloud_sync_aligned.png");
                verifyCloudSyncAlignment(dialog);

                // 6. 脚本与剧本策略面板
                dialog.selectCard("card_script_editor");
                renderAndSave(dialog, "settings_script_editor_playbook_policy.png");

                // 7. 快捷键面板
                dialog.selectCard("card_keymap");
                renderAndSave(dialog, "settings_keymap_aligned.png");
                verifyKeymapAlignment(dialog);

                dialog.dispose();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    private void verifyAppearanceAlignment(SettingsDialog dialog) throws Exception {
        Component theme = getField(dialog, "themeSelectBtn");
        Component lang = getField(dialog, "langSelectBtn");
        Component font = getField(dialog, "uiFontSelectBtn");
        Component fontSize = getField(dialog, "uiFontSizeSelectBtn");
        Component slider = getField(dialog, "frameTransparencySlider");
        Component colorBtn = getField(dialog, "frameColorBtn");

        Point ptTheme = SwingUtilities.convertPoint(theme, 0, 0, dialog);
        Point ptLang = SwingUtilities.convertPoint(lang, 0, 0, dialog);
        Point ptFont = SwingUtilities.convertPoint(font, 0, 0, dialog);
        Point ptFontSize = SwingUtilities.convertPoint(fontSize, 0, 0, dialog);
        Point ptSlider = SwingUtilities.convertPoint(slider, 0, 0, dialog);
        Point ptColorBtn = SwingUtilities.convertPoint(colorBtn, 0, 0, dialog);

        System.out.println("=== AppearancePanel Alignment ===");
        System.out.println("themeSelectBtn X: " + ptTheme.x);
        System.out.println("langSelectBtn X: " + ptLang.x);
        System.out.println("uiFontSelectBtn X: " + ptFont.x);
        System.out.println("uiFontSizeSelectBtn X: " + ptFontSize.x);
        System.out.println("frameTransparencySlider: (" + ptSlider.x + ", " + ptSlider.y + ") size: " + slider.getSize());
        System.out.println("frameColorBtn: (" + ptColorBtn.x + ", " + ptColorBtn.y + ") size: " + colorBtn.getSize());
        System.out.println("frameColorBtn bounds: " + colorBtn.getBounds());
        System.out.println("frameColorBtn prefSize: " + colorBtn.getPreferredSize());
        System.out.println("frameColorBtn minSize: " + colorBtn.getMinimumSize());
        System.out.println("frameColorBtn maxSize: " + colorBtn.getMaximumSize());

        assertEquals(ptTheme.x, ptLang.x, "theme 与 lang 必须左对齐");
        assertEquals(ptTheme.x, ptFont.x, "theme 与 font 必须左对齐");
        assertEquals(ptTheme.x, ptFontSize.x, "theme 与 fontSize 必须左对齐");
        assertEquals(ptTheme.x, ptSlider.x, "theme 与 四边半透明度滑块 必须左对齐");
        assertEquals(ptTheme.x, ptColorBtn.x, "theme 与 四边 RGB 色块 必须左对齐");
    }

    private void verifyAreaWallpapersAlignment(SettingsDialog dialog) throws Exception {
        Component areaSel = getField(dialog, "areaSelectorBtn");
        Component styleSel = getField(dialog, "areaWpStyleSelectBtn");
        Component wpField = getField(dialog, "areaWpPathField");
        Component opacitySlider = getField(dialog, "areaWpOpacitySlider");
        Component frameSlider = getField(dialog, "frameTransparencySlider");
        Component frameColor = getField(dialog, "frameColorBtn");

        Point ptArea = SwingUtilities.convertPoint(areaSel, 0, 0, dialog);
        Point ptStyle = SwingUtilities.convertPoint(styleSel, 0, 0, dialog);
        Point ptField = SwingUtilities.convertPoint(wpField, 0, 0, dialog);
        Point ptOpacity = SwingUtilities.convertPoint(opacitySlider, 0, 0, dialog);
        Point ptFrameSlider = SwingUtilities.convertPoint(frameSlider, 0, 0, dialog);
        Point ptFrameColor = SwingUtilities.convertPoint(frameColor, 0, 0, dialog);

        Component clearBtn = getField(dialog, "areaWpClearBtn");
        Component blueSpinner = getField(dialog, "frameBlueSpinner");

        Point ptClear = SwingUtilities.convertPoint(clearBtn, 0, 0, dialog);
        Point ptBlue = SwingUtilities.convertPoint(blueSpinner, 0, 0, dialog);

        System.out.println("=== AreaWallpapersPanel Alignment ===");
        System.out.println("areaSelectorBtn X: " + ptArea.x + ", Width: " + areaSel.getWidth());
        System.out.println("areaWpPathField X: " + ptField.x);
        System.out.println("areaWpClearBtn Right: " + (ptClear.x + clearBtn.getWidth()));
        System.out.println("areaWpStyleSelectBtn X: " + ptStyle.x + ", Width: " + styleSel.getWidth());
        System.out.println("areaWpOpacitySlider: (" + ptOpacity.x + ", " + ptOpacity.y + ") size: " + opacitySlider.getSize());
        System.out.println("frameTransparencySlider: (" + ptFrameSlider.x + ", " + ptFrameSlider.y + ") size: " + frameSlider.getSize());
        System.out.println("frameColorBtn: (" + ptFrameColor.x + ", " + ptFrameColor.y + ") size: " + frameColor.getSize());
        System.out.println("frameBlueSpinner Right: " + (ptBlue.x + blueSpinner.getWidth()));

        int expectedRight = ptArea.x + areaSel.getWidth();

        Component areaCard = getField(dialog, "areaWpPreviewCard");
        Point ptAreaCard = SwingUtilities.convertPoint(areaCard, 0, 0, dialog);
        System.out.println("areaWpPreviewCard: (" + ptAreaCard.x + ", " + ptAreaCard.y + ") size: " + areaCard.getSize() + " Right: " + (ptAreaCard.x + areaCard.getWidth()));

        assertEquals(ptArea.x, ptStyle.x, "areaSelectorBtn 与 areaWpStyleSelectBtn 的左边缘必须完全对齐");
        assertEquals(ptArea.x, ptField.x, "areaWpPathField 的左边缘必须与下拉框完全对齐");
        assertEquals(areaSel.getWidth(), styleSel.getWidth(), "areaSelectorBtn 与 areaWpStyleSelectBtn 的宽度必须完全一致 (320px)");
        assertEquals(ptArea.x, ptOpacity.x, "areaSelectorBtn 与 areaWpOpacitySlider 必须左对齐");
        assertEquals(ptArea.x, ptFrameSlider.x, "areaSelectorBtn 与 frameTransparencySlider 必须左对齐");
        assertEquals(ptArea.x, ptFrameColor.x, "areaSelectorBtn 与 frameColorBtn 必须左对齐");

        assertEquals(expectedRight, ptClear.x + clearBtn.getWidth(), "areaWpClearBtn 必须右对齐 (698px)");
        assertEquals(expectedRight, ptOpacity.x + opacitySlider.getWidth(), "areaWpOpacitySlider 必须右对齐 (698px)");
        assertEquals(expectedRight, ptFrameSlider.x + frameSlider.getWidth(), "frameTransparencySlider 必须右对齐 (698px)");
        assertEquals(expectedRight, ptBlue.x + blueSpinner.getWidth(), "frameBlueSpinner 必须右对齐 (698px)");

        Component redSpinner = getField(dialog, "frameRedSpinner");
        Component greenSpinner = getField(dialog, "frameGreenSpinner");
        assertEquals(frameColor.getHeight(), redSpinner.getHeight(), "R Spinner 高度必须与左侧正方形一致 (26px)");
        assertEquals(frameColor.getHeight(), greenSpinner.getHeight(), "G Spinner 高度必须与左侧正方形一致 (26px)");
        assertEquals(frameColor.getHeight(), blueSpinner.getHeight(), "B Spinner 高度必须与左侧正方形一致 (26px)");

        Component browseBtn = getField(dialog, "areaWpBrowseBtn");
        assertEquals(wpField.getHeight(), browseBtn.getHeight(), "areaWpBrowseBtn 高度必须与左侧输入框完全一致 (30px)");
        assertEquals(wpField.getHeight(), clearBtn.getHeight(), "areaWpClearBtn 高度必须与左侧输入框完全一致 (30px)");
        assertEquals(30, browseBtn.getHeight(), "areaWpBrowseBtn 高度必须为 30px");
        assertEquals(30, clearBtn.getHeight(), "areaWpClearBtn 高度必须为 30px");
    }

    private void verifyDialogWallpaperAlignment(SettingsDialog dialog) throws Exception {
        Component dlgWpField = getField(dialog, "dialogWpPathField");
        Component dlgWpBrowse = getField(dialog, "dialogWpBrowseBtn");
        Component dlgWpClear = getField(dialog, "dialogWpClearBtn");
        assertEquals(dlgWpField.getHeight(), dlgWpBrowse.getHeight(), "dialogWpBrowseBtn 高度必须与左侧输入框完全一致 (30px)");
        assertEquals(dlgWpField.getHeight(), dlgWpClear.getHeight(), "dialogWpClearBtn 高度必须与左侧输入框完全一致 (30px)");
        assertEquals(30, dlgWpBrowse.getHeight(), "dialogWpBrowseBtn 高度必须为 30px");
        assertEquals(30, dlgWpClear.getHeight(), "dialogWpClearBtn 高度必须为 30px");
    }

    private void verifyMcpServerAlignment(SettingsDialog dialog) throws Exception {
        Component port = getField(dialog, "mcpPortField");
        Component token = getField(dialog, "mcpAuthTokenField");
        Component copyBtn = getField(dialog, "mcpCopyConfigBtn");
        Component policy = getField(dialog, "mcpPolicySelectBtn");
        Component timeout = getField(dialog, "mcpTimeoutSelectBtn");
        Component maxOut = getField(dialog, "mcpMaxOutputSelectBtn");

        Point ptPort = SwingUtilities.convertPoint(port, 0, 0, dialog);
        Point ptToken = SwingUtilities.convertPoint(token, 0, 0, dialog);
        Point ptCopy = SwingUtilities.convertPoint(copyBtn, 0, 0, dialog);
        Point ptPolicy = SwingUtilities.convertPoint(policy, 0, 0, dialog);
        Point ptTimeout = SwingUtilities.convertPoint(timeout, 0, 0, dialog);
        Point ptMaxOut = SwingUtilities.convertPoint(maxOut, 0, 0, dialog);

        System.out.println("=== McpServerPanel Alignment ===");
        System.out.println("mcpPortField X: " + ptPort.x);
        System.out.println("mcpAuthTokenField X: " + ptToken.x);
        System.out.println("mcpCopyConfigBtn X: " + ptCopy.x);
        System.out.println("mcpPolicySelectBtn X: " + ptPolicy.x);
        System.out.println("mcpTimeoutSelectBtn X: " + ptTimeout.x);
        System.out.println("mcpMaxOutputSelectBtn X: " + ptMaxOut.x);

        assertEquals(ptPort.x, ptToken.x, "Port 输入框与 Token 输入框左边缘必须完全对齐");
        assertEquals(ptPort.x, ptCopy.x, "复制客户端配置按钮左边缘必须与输入框完全对齐 (不再悬浮孤立)");
        assertEquals(ptPort.x, ptPolicy.x, "安全策略下拉框左边缘必须与输入框完全对齐");
        assertEquals(ptPort.x, ptTimeout.x, "超时下拉框左边缘必须与输入框完全对齐");
        assertEquals(ptPort.x, ptMaxOut.x, "最大字符下拉框左边缘必须与输入框完全对齐");
    }

    private void verifyTerminalDisplayAlignment(SettingsDialog dialog) throws Exception {
        Component termFont = getField(dialog, "termFontSelectBtn");
        Component termFontSize = getField(dialog, "termFontSizeSelectBtn");
        Component selMode = getField(dialog, "selectionModeSelectBtn");
        Component selColor = getField(dialog, "selectionColorBtn");
        Component selOpacity = getField(dialog, "selectionOpacitySlider");
        Component selCard = getField(dialog, "selectionPreviewCard");
        Component wpCard = getField(dialog, "wallpaperPreviewCard");

        Point ptTermFont = SwingUtilities.convertPoint(termFont, 0, 0, dialog);
        Point ptTermFontSize = SwingUtilities.convertPoint(termFontSize, 0, 0, dialog);
        Point ptSelMode = SwingUtilities.convertPoint(selMode, 0, 0, dialog);
        Point ptSelColor = SwingUtilities.convertPoint(selColor, 0, 0, dialog);
        Point ptSelOpacity = SwingUtilities.convertPoint(selOpacity, 0, 0, dialog);
        Point ptSelCard = SwingUtilities.convertPoint(selCard, 0, 0, dialog);
        Point ptWpCard = SwingUtilities.convertPoint(wpCard, 0, 0, dialog);

        System.out.println("=== TerminalDisplayPanel Alignment ===");
        System.out.println("termFontSelectBtn X: " + ptTermFont.x);
        System.out.println("termFontSizeSelectBtn X: " + ptTermFontSize.x);
        System.out.println("selectionModeSelectBtn X: " + ptSelMode.x);
        System.out.println("selectionColorBtn: (" + ptSelColor.x + ", " + ptSelColor.y + ") size: " + selColor.getSize());
        System.out.println("selectionOpacitySlider: (" + ptSelOpacity.x + ", " + ptSelOpacity.y + ") size: " + selOpacity.getSize());
        System.out.println("selectionPreviewCard: (" + ptSelCard.x + ", " + ptSelCard.y + ") size: " + selCard.getSize());
        System.out.println("wallpaperPreviewCard: (" + ptWpCard.x + ", " + ptWpCard.y + ") size: " + wpCard.getSize());

        assertEquals(ptTermFont.x, ptTermFontSize.x, "termFont 与 termFontSize 必须左对齐");
        assertEquals(ptTermFont.x, ptSelMode.x, "termFont 与 selectionMode 必须左对齐");
        assertEquals(ptTermFont.x, ptSelColor.x, "termFont 与 selectionColorBtn 必须左对齐");
        assertEquals(ptTermFont.x, ptSelOpacity.x, "termFont 与 selectionOpacitySlider 必须左对齐");

        int expectedTerminalRight = ptSelOpacity.x + selOpacity.getWidth();
        int actualSelCardRight = ptSelCard.x + selCard.getWidth();
        int actualWpCardRight = ptWpCard.x + wpCard.getWidth();
        System.out.println("selectionPreviewCard Right: " + actualSelCardRight + " (expected: " + expectedTerminalRight + ")");
        System.out.println("wallpaperPreviewCard Right: " + actualWpCardRight + " (expected: " + expectedTerminalRight + ")");

        assertEquals(expectedTerminalRight, actualSelCardRight, "selectionPreviewCard 右边缘必须与上方控件完全右对齐");
        assertEquals(expectedTerminalRight, actualWpCardRight, "wallpaperPreviewCard 右边缘必须与上方控件完全右对齐");

        Component termWpField = getField(dialog, "wallpaperPathField");
        Component termWpBrowse = getField(dialog, "wallpaperBrowseBtn");
        Component termWpClear = getField(dialog, "wallpaperClearBtn");
        assertEquals(termWpField.getHeight(), termWpBrowse.getHeight(), "wallpaperBrowseBtn 高度必须与左侧输入框完全一致 (30px)");
        assertEquals(termWpField.getHeight(), termWpClear.getHeight(), "wallpaperClearBtn 高度必须与左侧输入框完全一致 (30px)");
        assertEquals(30, termWpBrowse.getHeight(), "wallpaperBrowseBtn 高度必须为 30px");
        assertEquals(30, termWpClear.getHeight(), "wallpaperClearBtn 高度必须为 30px");
    }

    private void verifyCloudSyncAlignment(SettingsDialog dialog) throws Exception {
        Field fSync = SettingsDialog.class.getDeclaredField("cloudSyncSettingsPanel");
        fSync.setAccessible(true);
        CloudSyncSettingsPanel syncPanel = (CloudSyncSettingsPanel) fSync.get(dialog);
        assertNotNull(syncPanel);

        // 验证 Scrollable 视口宽度锁定与卡片左右间隙严格对称 (16px)
        assertEquals(syncPanel.getParent().getWidth(), syncPanel.getWidth(), "syncPanel 宽度必须与视口宽度严格一致");
        Component child = syncPanel.getComponent(0);
        assertEquals(16, child.getX(), "syncPanel 内容左边距必须为 16px");
        assertEquals(syncPanel.getWidth() - 16, child.getX() + child.getWidth(), "syncPanel 内容右边距必须严格为 16px (左右间隙完全一致并闭合卡片)");

        Component providerSel = getField(syncPanel, "providerSelectBtn");
        Component gistToken = getField(syncPanel, "gistTokenField");
        Component gistId = getField(syncPanel, "gistIdField");
        Component gitExec = getField(syncPanel, "gitExecPathField");
        Component masterPwd = getField(syncPanel, "masterPasswordField");
        Component deviceName = getField(syncPanel, "deviceNameField");
        Component cipher = getField(syncPanel, "cipherSuiteSelectBtn");

        Point ptProv = SwingUtilities.convertPoint(providerSel, 0, 0, dialog);
        Point ptToken = SwingUtilities.convertPoint(gistToken, 0, 0, dialog);
        Point ptId = SwingUtilities.convertPoint(gistId, 0, 0, dialog);
        Point ptExec = SwingUtilities.convertPoint(gitExec, 0, 0, dialog);
        Point ptPwd = SwingUtilities.convertPoint(masterPwd, 0, 0, dialog);
        Point ptDev = SwingUtilities.convertPoint(deviceName, 0, 0, dialog);
        Point ptCipher = SwingUtilities.convertPoint(cipher, 0, 0, dialog);

        System.out.println("=== CloudSyncSettingsPanel Alignment ===");
        System.out.println("providerSelectBtn X: " + ptProv.x);
        System.out.println("gistToken X: " + ptToken.x);
        System.out.println("gistIdField X: " + ptId.x);
        System.out.println("gitExec X: " + ptExec.x);
        System.out.println("masterPwd X: " + ptPwd.x);
        System.out.println("deviceNameField X: " + ptDev.x);
        System.out.println("cipherSuiteSelectBtn X: " + ptCipher.x);

        assertEquals(ptProv.x, ptToken.x, "providerSelectBtn 与 个人访问令牌 容器必须对齐");
        assertEquals(ptProv.x, ptId.x, "providerSelectBtn 与 Gist ID 输入框必须对齐");
        assertEquals(ptProv.x, ptExec.x, "Git 可执行路径 必须与后端选择框对齐");
        assertEquals(ptProv.x, ptPwd.x, "同步主密码 必须与后端选择框对齐");
        assertEquals(ptProv.x, ptDev.x, "本机设备标识 必须与后端选择框对齐");
        assertEquals(ptProv.x, ptCipher.x, "加密套件选择 必须与后端选择框对齐");
    }

    private void verifyKeymapAlignment(SettingsDialog dialog) throws Exception {
        java.util.List<SettingsDialog.KeymapEntry> entries = com.jgl.bovinishell.ui.ShortcutManager.getAllKeymapEntries();
        for (SettingsDialog.KeymapEntry entry : entries) {
            if (com.jgl.bovinishell.config.I18nKeys.KEYMAP_ACTION_NEXT_TAB.equals(entry.getActionKey())) {
                assertEquals("⌘ ]", entry.getMacShortcut(), "切换下一标签 Mac 快捷键应仅保留 ⌘ ]");
            } else if (com.jgl.bovinishell.config.I18nKeys.KEYMAP_ACTION_PREV_TAB.equals(entry.getActionKey())) {
                assertEquals("⌘ [", entry.getMacShortcut(), "切换上一标签 Mac 快捷键应仅保留 ⌘ [");
            } else if (com.jgl.bovinishell.config.I18nKeys.KEYMAP_ACTION_SFTP_REFRESH.equals(entry.getActionKey())) {
                assertEquals("⌘ R", entry.getMacShortcut(), "SFTP 刷新 Mac 快捷键应仅保留 ⌘ R");
                assertEquals("Ctrl + R", entry.getWinShortcut(), "SFTP 刷新 Win 快捷键应仅保留 Ctrl + R");
            } else if (com.jgl.bovinishell.config.I18nKeys.KEYMAP_ACTION_SFTP_DELETE.equals(entry.getActionKey())) {
                assertEquals("⌘ ⌫", entry.getMacShortcut(), "SFTP 删除 Mac 快捷键应仅保留 ⌘ ⌫");
            } else if (com.jgl.bovinishell.config.I18nKeys.KEYMAP_ACTION_FONT_ZOOM_IN.equals(entry.getActionKey())) {
                assertEquals("⌘ =", entry.getMacShortcut(), "放大字号 Mac 快捷键应仅保留 ⌘ =");
                assertEquals("Ctrl + =", entry.getWinShortcut(), "放大字号 Win 快捷键应仅保留 Ctrl + =");
            } else if (com.jgl.bovinishell.config.I18nKeys.KEYMAP_ACTION_FIND_NEXT.equals(entry.getActionKey())) {
                assertEquals("↓", entry.getMacShortcut(), "查找下一处 Mac 快捷键应仅保留 ↓");
            } else if (com.jgl.bovinishell.config.I18nKeys.KEYMAP_ACTION_FIND_PREV.equals(entry.getActionKey())) {
                assertEquals("↑", entry.getMacShortcut(), "查找上一处 Mac 快捷键应仅保留 ↑");
            } else if (com.jgl.bovinishell.config.I18nKeys.KEYMAP_ACTION_EDITOR_UNDO_REDO.equals(entry.getActionKey())) {
                assertEquals("⌘ Z", entry.getMacShortcut(), "编辑器撤销/重做 Mac 快捷键应仅保留 ⌘ Z");
                assertEquals("Ctrl + Z", entry.getWinShortcut(), "编辑器撤销/重做 Win 快捷键应仅保留 Ctrl + Z");
            }
        }
    }

    private Component getField(Object obj, String fieldName) throws Exception {
        Class<?> clazz = obj.getClass();
        while (clazz != null) {
            try {
                Field f = clazz.getDeclaredField(fieldName);
                f.setAccessible(true);
                return (Component) f.get(obj);
            } catch (NoSuchFieldException e) {
                clazz = clazz.getSuperclass();
            }
        }
        throw new NoSuchFieldException(fieldName);
    }

    private void renderAndSave(SettingsDialog dialog, String fileName) throws Exception {
        dialog.validate();
        dialog.doLayout();
        layoutRecursively(dialog);

        System.out.println("renderAndSave [" + fileName + "] topImportThemeBtn bounds: " + dialog.getTopImportThemeBtn().getBounds());

        int w = dialog.getWidth();
        int h = dialog.getHeight();

        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = image.createGraphics();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            dialog.getRootPane().paint(g2);
        } finally {
            g2.dispose();
        }

        File out = tempDir.resolve(fileName).toFile();
        ImageIO.write(image, "png", out);
    }

    private static void layoutRecursively(Container c) {
        c.doLayout();
        for (Component child : c.getComponents()) {
            if (child instanceof Container cc) {
                layoutRecursively(cc);
            }
        }
    }
}
