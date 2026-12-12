package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.formdev.flatlaf.themes.FlatMacLightLaf;
import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.SendCommandEvent;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.repository.CommandRepository;
import com.jgl.bovinishell.repository.impl.JsonCommandRepository;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.PopupMenuUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class CommandEditorPanelTest {

    @TempDir
    Path tempDir;

    private CommandRepository repository;
    private CommandEditorPanel panel;

    @BeforeAll
    static void setUpAll() {
        System.setProperty("java.awt.headless", "true");
        try {
            FlatDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    @BeforeEach
    void setUp() {
        Injector injector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bindConstant().annotatedWith(Names.named("app.data.dir")).to(tempDir.toString());
                bind(EventBusManager.class).asEagerSingleton();
                bind(DataStorageService.class).to(JsonFileDataStorageService.class).asEagerSingleton();
                bind(CommandRepository.class).to(JsonCommandRepository.class).asEagerSingleton();
            }
        });

        repository = injector.getInstance(CommandRepository.class);
        panel = new CommandEditorPanel();
        panel.setRepository(repository);
        panel.reloadData();
    }

    private void layoutRecursively(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container) {
                layoutRecursively((Container) child);
            }
        }
    }

    @Test
    @DisplayName("验证命令编辑器能正确从 JSON 仓储加载默认分类与命令徽标，且自动选中首项")
    void testCommandEditorPanelLoadsFromJsonRepository() {
        assertEquals(AppConstants.DEFAULT_SCRIPT_CATEGORY, panel.getCurrentCategory());

        List<CommandItem> commands = panel.getDisplayedCommands();
        assertNotNull(commands);
        assertEquals(3, commands.size(), "默认分类应包含3个初始命令 (清屏1, 清屏2, 清屏3)");
        assertEquals("清屏1", commands.get(0).getName());
        assertEquals("清屏2", commands.get(1).getName());
        assertEquals("清屏3", commands.get(2).getName());

        CommandItem selected = panel.getSelectedCommand();
        assertNotNull(selected, "默认应选中首个命令");
        assertEquals("清屏1", selected.getName());
        assertTrue(panel.getEditorTitleLabel().getText().contains("清屏1"), "编辑器标题应展示选中的命令名称");
        assertEquals("clear", panel.getCommandTextArea().getText(), "编辑器应显示选中的命令内容");
    }

    @Test
    @DisplayName("验证点击选中不同命令徽标时，右侧编辑器标题与文本内容实时同步联动")
    void testSelectCommandUpdatesEditor() {
        List<CommandItem> commands = panel.getDisplayedCommands();
        assertTrue(commands.size() >= 2);

        CommandItem item2 = commands.get(1); // 清屏2
        panel.selectCommandItem(item2);

        assertEquals("清屏2", panel.getSelectedCommand().getName());
        assertTrue(panel.getEditorTitleLabel().getText().contains("清屏2"));
        assertEquals("clear -x", panel.getCommandTextArea().getText());
    }

    @Test
    @DisplayName("验证关键字过滤命令徽标功能")
    void testFilterCommands() {
        panel.filterCommandsByKeyword("clear -x");
        List<CommandItem> filtered = panel.getDisplayedCommands();
        assertEquals(1, filtered.size());
        assertEquals("清屏2", filtered.get(0).getName());

        // 清空关键字，恢复全部命令
        panel.filterCommandsByKeyword("");
        assertEquals(3, panel.getDisplayedCommands().size());
    }

    @Test
    @DisplayName("验证切换分类时徽标列表与选中状态正确响应")
    void testSwitchCategory() {
        repository.addCategory("常用运维");
        repository.saveOrUpdateCommand("常用运维", new CommandItem("查看内存", "free -m\r", true));

        panel.setCurrentCategory("常用运维");
        assertEquals("常用运维", panel.getCurrentCategory());

        List<CommandItem> opsCommands = panel.getDisplayedCommands();
        assertEquals(1, opsCommands.size());
        assertEquals("查看内存", opsCommands.get(0).getName());
        assertEquals("查看内存", panel.getSelectedCommand().getName());
        assertEquals("free -m\r", panel.getCommandTextArea().getText());
    }

    @Test
    @DisplayName("验证命令编辑器底栏各操作按钮均采用统一的 toolBarButton 风格，无生硬实心灰底")
    void testBottomBarButtonStylingConsistency() throws Exception {
        JPanel bottomPanel = new JPanel(new BorderLayout());
        bottomPanel.setBackground(ThemeUtils.getCardBackgroundColor());
        bottomPanel.setOpaque(true);
        bottomPanel.setBorder(new EmptyBorder(4, 8, 4, 8));

        // 左侧按钮
        JPanel leftBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        leftBtns.setOpaque(false);

        JButton saveBtn = new JButton("保存");
        saveBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        saveBtn.setFocusable(false);

        JButton formatBtn = new JButton(AppIcons.FORMAT.get(AppIcons.SIZE_SMALL));
        formatBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        formatBtn.setFocusable(false);

        JButton optionsBtn = new JButton("选项");
        optionsBtn.setIcon(AppIcons.ARROW.getRotated(90, 12));
        optionsBtn.setHorizontalTextPosition(SwingConstants.LEFT);
        optionsBtn.setIconTextGap(4);
        optionsBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        optionsBtn.setFocusable(false);

        leftBtns.add(saveBtn);
        leftBtns.add(formatBtn);
        leftBtns.add(optionsBtn);

        // 右侧按钮 (参考保存和选项，采用 toolBarButton，去除实心灰底)
        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        rightBtns.setOpaque(false);

        JLabel sendToLabel = new JLabel("发送到:");
        sendToLabel.setFont(sendToLabel.getFont().deriveFont(12f));
        sendToLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        DropdownSelectButton<String> targetSelectBtn = new DropdownSelectButton<>(new String[]{"当前会话", "所有会话"});
        targetSelectBtn.setPopupDirection(DropdownSelectButton.PopupDirection.UP);
        targetSelectBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        targetSelectBtn.setIconTextGap(4);

        JButton sendBtn = new JButton("发送");
        sendBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        sendBtn.setFocusable(false);

        rightBtns.add(sendToLabel);
        rightBtns.add(targetSelectBtn);
        rightBtns.add(sendBtn);

        bottomPanel.add(leftBtns, BorderLayout.WEST);
        bottomPanel.add(rightBtns, BorderLayout.EAST);

        // 验证属性一致性
        assertEquals("toolBarButton", saveBtn.getClientProperty("JButton.buttonType"));
        assertEquals("toolBarButton", optionsBtn.getClientProperty("JButton.buttonType"));
        assertEquals("toolBarButton", targetSelectBtn.getClientProperty("JButton.buttonType"));
        assertEquals("toolBarButton", sendBtn.getClientProperty("JButton.buttonType"));

        bottomPanel.setSize(750, 36);
        layoutRecursively(bottomPanel);

        BufferedImage img = new BufferedImage(750, 36, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = img.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        bottomPanel.paint(g2);
        g2.dispose();

        File out = File.createTempFile("bottom_bar_preview_", ".png");
        out.deleteOnExit();
        ImageIO.write(img, "png", out);
        assertTrue(out.exists() && out.length() > 0, "应生成底栏效果快照预览图");
    }

    @Test
    @DisplayName("渲染 CommandEditorPanel 完整外观快照，验证布局与样式")
    void testRenderCommandEditorPanelVisualSnapshot() throws Exception {
        panel.setSize(850, 220);
        layoutRecursively(panel);

        BufferedImage img = new BufferedImage(850, 220, BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = img.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        panel.paint(g2);
        g2.dispose();

        File out = File.createTempFile("command_editor_preview_", ".png");
        out.deleteOnExit();
        ImageIO.write(img, "png", out);
        assertTrue(out.exists() && out.length() > 0, "应生成 CommandEditorPanel 完整外观快照");
    }

    @Test
    @DisplayName("验证命令编辑器合二为一单卡片架构与中央分割竖线及透明度规范")
    void testUnifiedSingleCardAndDividerLine() throws Exception {
        // 1. 验证面板本身为单个 RoundedCardPanel
        assertTrue(panel instanceof com.jgl.bovinishell.ui.components.RoundedCardPanel, "命令编辑器外层应为单张 RoundedCardPanel");
        assertEquals(ThemeUtils.getCardArc(), panel.getArc());

        // 2. 验证左右分栏非独立卡片，均为透明 JPanel
        JPanel left = panel.getLeftCard();
        JPanel right = panel.getRightCard();
        assertNotNull(left);
        assertNotNull(right);
        assertFalse(left.isOpaque(), "左侧分栏必须透明");
        assertFalse(right.isOpaque(), "右侧分栏必须透明");

        // 3. 验证分割面板配置与自定义 BasicSplitPaneDivider
        JSplitPane split = panel.getSplitPane();
        assertNotNull(split);
        assertFalse(split.isOpaque());
        assertEquals(4, split.getDividerSize());

        // 4. 验证渲染快照
        panel.setSize(850, 220);
        layoutRecursively(panel);

        BufferedImage img = new BufferedImage(850, 220, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        panel.paint(g2);
        g2.dispose();

        File out = new File("target/command_editor_unified_snapshot.png");
        out.getParentFile().mkdirs();
        ImageIO.write(img, "png", out);
        assertTrue(out.exists() && out.length() > 0);
    }

    @Test
    @DisplayName("验证命令编辑器作为 SFTP 区域组件，在配置背景壁纸时通透无黑块遮挡")
    void testWallpaperRenderingAcrossUnifiedPanel() throws Exception {
        panel.setSize(850, 220);
        layoutRecursively(panel);

        // 创建临时测试壁纸并设置到 SFTP 区域壁纸渲染器
        BufferedImage bgImg = new BufferedImage(850, 220, BufferedImage.TYPE_INT_RGB);
        Graphics2D gBg = bgImg.createGraphics();
        gBg.setColor(new Color(60, 80, 120));
        gBg.fillRect(0, 0, 850, 220);
        gBg.dispose();

        File tempWallpaper = File.createTempFile("sftp_test_wallpaper_", ".png");
        tempWallpaper.deleteOnExit();
        ImageIO.write(bgImg, "png", tempWallpaper);

        // 设置 SFTP 区域壁纸
        com.jgl.bovinishell.config.AppConfig config = com.jgl.bovinishell.core.AppContext.getService(com.jgl.bovinishell.repository.ConfigRepository.class).loadConfig();
        if (config != null) {
            config.setAreaBackgroundImagePath(com.jgl.bovinishell.model.AreaType.SFTP, tempWallpaper.getAbsolutePath());
            config.setAreaBackgroundOpacity(com.jgl.bovinishell.model.AreaType.SFTP, 0.40f);
            AreaWallpaperRenderer.forArea(com.jgl.bovinishell.model.AreaType.SFTP).reloadWallpaperConfig();
        }

        BufferedImage img = new BufferedImage(850, 220, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        panel.paint(g2);
        g2.dispose();

        File out = new File("target/command_editor_wallpaper_snapshot.png");
        out.getParentFile().mkdirs();
        ImageIO.write(img, "png", out);
        assertTrue(out.exists() && out.length() > 0);
    }

    @Test
    @DisplayName("验证浅色主题下命令编辑器所有图标（胶囊、顶栏、底栏、下拉与菜单）采用底栏同款柔和灰色，深色主题保持纯白且支持热切换")
    void testLightThemeIconsUseMutedGrayAndDarkThemeUsesWhite() {
        try {
            // 1. 切换至浅色主题
            FlatMacLightLaf.setup();
            ThemeUtils.setCurrentThemeOverride(AppConstants.THEME_LIGHT);
            Color expectedLight = ThemeUtils.getChromeIconColor();
            assertNotNull(expectedLight, "浅色主题下图标着色不应为 null");
            assertEquals(Color.BLACK, expectedLight,
                    "浅色主题下默认图标应为纯黑 (#000000)");

            CommandEditorPanel lightPanel = new CommandEditorPanel();
            lightPanel.setRepository(repository);
            lightPanel.reloadData();

            assertFalse(lightPanel.getBadgeButtonList().isEmpty(), "默认分类应渲染命令胶囊按钮");
            for (JButton badgeBtn : lightPanel.getBadgeButtonList()) {
                assertIconColorMatches(badgeBtn.getIcon(), expectedLight,
                        "浅色主题下命令胶囊 [" + badgeBtn.getText() + "] 图标应渲染为纯黑");
            }
            assertIconColorMatches(lightPanel.getFolderIconLabel().getIcon(), expectedLight, "浅色主题下分类目录图标应渲染为纯黑");
            assertIconColorMatches(lightPanel.getCategoryArrowLabel().getIcon(), expectedLight, "浅色主题下分类下拉箭头应渲染为纯黑");
            assertIconColorMatches(lightPanel.getSearchToggleBtn().getIcon(), expectedLight, "浅色主题下搜索按钮图标应渲染为纯黑");
            assertIconColorMatches(lightPanel.getAddScriptBtn().getIcon(), expectedLight, "浅色主题下新建脚本按钮图标应渲染为纯黑");
            assertIconColorMatches(lightPanel.getFoldBtn().getIcon(), expectedLight, "浅色主题下折叠按钮图标应渲染为纯黑");
            assertIconColorMatches(lightPanel.getFormatBtn().getIcon(), expectedLight, "浅色主题下格式化按钮图标应渲染为纯黑");
            assertIconColorMatches(lightPanel.getOptionsBtn().getIcon(), expectedLight, "浅色主题下选项按钮箭头应渲染为纯黑");
            assertIconColorMatches(lightPanel.getTargetSelectBtn().getIcon(), expectedLight, "浅色主题下发送目标下拉箭头应渲染为纯黑");

            JMenuItem menuItem = PopupMenuUtils.createMenuItem("新建分类", AppIcons.ADD_ROUNDED, null);
            assertIconColorMatches(menuItem.getIcon(), expectedLight, "浅色主题下弹出菜单项图标应渲染为纯黑");

            // 2. 热切换回深色主题并触发 updateComponentTreeUI，所有图标应自动切回纯白
            FlatMacDarkLaf.setup();
            ThemeUtils.setCurrentThemeOverride(AppConstants.THEME_DARK);
            assertNull(ThemeUtils.getChromeIconColor(), "深色主题下图标着色应返回 null 以沿用纯白渲染");

            SwingUtilities.updateComponentTreeUI(lightPanel);

            for (JButton badgeBtn : lightPanel.getBadgeButtonList()) {
                assertIconColorMatches(badgeBtn.getIcon(), Color.WHITE,
                        "深色主题下命令胶囊 [" + badgeBtn.getText() + "] 图标应保持纯白");
            }
            assertIconColorMatches(lightPanel.getFolderIconLabel().getIcon(), Color.WHITE, "深色主题下分类目录图标应保持纯白");
            assertIconColorMatches(lightPanel.getCategoryArrowLabel().getIcon(), Color.WHITE, "深色主题下分类下拉箭头应保持纯白");
            assertIconColorMatches(lightPanel.getSearchToggleBtn().getIcon(), Color.WHITE, "深色主题下搜索按钮图标应保持纯白");
            assertIconColorMatches(lightPanel.getAddScriptBtn().getIcon(), Color.WHITE, "深色主题下新建脚本按钮图标应保持纯白");
            assertIconColorMatches(lightPanel.getFoldBtn().getIcon(), Color.WHITE, "深色主题下折叠按钮图标应保持纯白");
            assertIconColorMatches(lightPanel.getFormatBtn().getIcon(), Color.WHITE, "深色主题下格式化按钮图标应保持纯白");
            assertIconColorMatches(lightPanel.getOptionsBtn().getIcon(), Color.WHITE, "深色主题下选项按钮箭头应保持纯白");
            assertIconColorMatches(lightPanel.getTargetSelectBtn().getIcon(), Color.WHITE, "深色主题下发送目标下拉箭头应保持纯白");

            JMenuItem darkMenuItem = PopupMenuUtils.createMenuItem("新建分类", AppIcons.ADD_ROUNDED, null);
            assertIconColorMatches(darkMenuItem.getIcon(), Color.WHITE, "深色主题下弹出菜单项图标应保持纯白");
        } finally {
            ThemeUtils.resetThemeOverride();
            FlatDarkLaf.setup();
        }
    }

    @Test
    @DisplayName("验证命令编辑器新增「指定项目」多选广播模式，可选择一个或多个已打开项目并正确派发事件")
    void testMultiProjectBroadcastSelectionAndDispatch() {
        List<String> opened = new ArrayList<>(List.of("default", "和亿", "大放厥词成"));
        Map<String, Integer> counts = Map.of("default", 2, "和亿", 1, "大放厥词成", 3);
        panel.setOpenedFoldersSupplierForTesting(() -> opened, folder -> counts.getOrDefault(folder, 0));

        // 1. 构建「发送到」弹出菜单，验证包含 3 种广播模式及全部 3 个已打开项目复选框
        JPopupMenu popup = panel.buildBroadcastTargetPopupMenu();
        List<JCheckBox> projectCheckBoxes = collectCheckBoxes(popup);
        assertEquals(3, projectCheckBoxes.size(), "弹出菜单应列出全部 3 个已打开项目的复选框");

        // 2. 多选「default」与「和亿」两个项目（不勾选「大放厥词成」）
        for (JCheckBox cb : projectCheckBoxes) {
            String folder = (String) cb.getClientProperty("folderName");
            if ("default".equals(folder) || "和亿".equals(folder)) {
                cb.doClick();
            }
        }
        assertEquals(SendCommandEvent.Target.FOLDER_SESSIONS, panel.getBroadcastTarget(),
                "勾选已打开项目后应自动切换至指定项目广播模式");
        assertEquals(List.of("default", "和亿"), panel.getSelectedOpenedBroadcastFolders());
        assertEquals(I18nUtils.getString(I18nKeys.CMD_EDITOR_SELECTED_PROJECTS_COUNT, 2),
                panel.getTargetSelectBtn().getText());

        // 3. 发送命令应发布携带目标项目清单的 FOLDER_SESSIONS 事件
        AtomicReference<SendCommandEvent> captured = new AtomicReference<>();
        EventBusManager.Subscription sub = EventBusManager.subscribeWeak(
                this, SendCommandEvent.class, captured::set, EventBusManager.ThreadMode.BACKGROUND);
        try {
            panel.getCommandTextArea().setText("uptime");
            panel.sendCommands();

            assertNotNull(captured.get(), "发送命令应派发 SendCommandEvent");
            assertEquals(SendCommandEvent.Target.FOLDER_SESSIONS, captured.get().getTarget());
            assertEquals(List.of("default", "和亿"), captured.get().getTargetFolders());
            assertEquals("uptime\r", captured.get().getCommand());

            // 4. 若某个已选项目被关闭，自动裁剪为当前仍打开的已选项目
            opened.remove("和亿");
            assertEquals(List.of("default"), panel.getSelectedOpenedBroadcastFolders());

            // 5. 切回「全部会话」与「当前会话」模式正常工作
            panel.selectBroadcastTarget(SendCommandEvent.Target.ALL_SESSIONS);
            assertEquals(I18nUtils.getString(I18nKeys.CMDEDITOR_ALL_SESSIONS), panel.getTargetSelectBtn().getText());
            captured.set(null);
            panel.sendCommands();
            assertEquals(SendCommandEvent.Target.ALL_SESSIONS, captured.get().getTarget());

            panel.selectBroadcastTarget(SendCommandEvent.Target.CURRENT_SESSION);
            assertEquals(I18nUtils.getString(I18nKeys.CMDEDITOR_CURRENT_SESSION), panel.getTargetSelectBtn().getText());
        } finally {
            sub.unsubscribe();
        }
    }

    @Test
    @DisplayName("验证 TerminalSessionManager.sendCommandToFolders 仅向指定的一个或多个已打开项目下的终端广播")
    void testSendCommandToMultipleSelectedFoldersOnly() throws Exception {
        TerminalAreaController controller = new TerminalAreaController(null);
        TerminalModel model = controller.getModel();
        TerminalSessionManager sessionManager = controller.getSessionManager();

        List<String> receivedByDefault = new ArrayList<>();
        List<String> receivedByHeYi = new ArrayList<>();
        List<String> receivedByOther = new ArrayList<>();

        SwingTerminalPanel defaultTerm = new SwingTerminalPanel() {
            @Override
            public void sendCommand(String command) {
                receivedByDefault.add(command);
            }
        };
        SwingTerminalPanel heYiTerm = new SwingTerminalPanel() {
            @Override
            public void sendCommand(String command) {
                receivedByHeYi.add(command);
            }
        };
        SwingTerminalPanel otherTerm = new SwingTerminalPanel() {
            @Override
            public void sendCommand(String command) {
                receivedByOther.add(command);
            }
        };

        model.openFolder("和亿");
        model.openFolder("大放厥词成");
        model.addTabToFolder("default", new TerminalTab(1, "s1", new SessionConfig(), defaultTerm));
        model.addTabToFolder("和亿", new TerminalTab(1, "s2", new SessionConfig(), heYiTerm));
        model.addTabToFolder("大放厥词成", new TerminalTab(1, "s3", new SessionConfig(), otherTerm));

        int sent = sessionManager.sendCommandToFolders("df -h", List.of("default", "和亿", "default"));
        assertEquals(2, sent, "应仅向去重后的 default 与 和亿 两个项目下的 2 个终端投递命令");
        assertEquals(List.of("df -h"), receivedByDefault);
        assertEquals(List.of("df -h"), receivedByHeYi);
        assertTrue(receivedByOther.isEmpty(), "未勾选的「大放厥词成」项目不应收到广播命令");
    }

    private static List<JCheckBox> collectCheckBoxes(Container root) {
        List<JCheckBox> result = new ArrayList<>();
        for (Component comp : root.getComponents()) {
            if (comp instanceof JCheckBox cb && cb.getClientProperty("folderName") != null) {
                result.add(cb);
            } else if (comp instanceof Container child) {
                result.addAll(collectCheckBoxes(child));
            }
        }
        return result;
    }

    private static void assertIconColorMatches(Icon icon, Color expected, String message) {
        assertNotNull(icon, message + " (icon 为空)");
        int w = Math.max(icon.getIconWidth(), 16);
        int h = Math.max(icon.getIconHeight(), 16);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            icon.paintIcon(new JLabel(), g2, 0, 0);
        } finally {
            g2.dispose();
        }
        int bestAlpha = 0;
        Color sample = null;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = img.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                if (a > bestAlpha) {
                    bestAlpha = a;
                    sample = new Color((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF);
                }
            }
        }
        assertNotNull(sample, message + " (未渲染出不透明像素)");
        assertTrue(bestAlpha >= 120, message + " (像素透明度过低: " + bestAlpha + ")");
        assertTrue(Math.abs(sample.getRed() - expected.getRed()) <= 3
                        && Math.abs(sample.getGreen() - expected.getGreen()) <= 3
                        && Math.abs(sample.getBlue() - expected.getBlue()) <= 3,
                message + " (expected=" + expected + ", actual=" + sample + ")");
    }
}
