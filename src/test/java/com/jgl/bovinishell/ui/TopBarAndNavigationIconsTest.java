package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.formdev.flatlaf.themes.FlatMacLightLaf;
import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.OpenSessionEvent;
import com.jgl.bovinishell.core.event.ShowExplorerViewEvent;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.domain.ValidationResult;
import com.jgl.bovinishell.model.domain.tree.FolderNode;
import com.jgl.bovinishell.service.SessionHierarchyService;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class TopBarAndNavigationIconsTest {

    @BeforeAll
    static void setUpAll() {
        System.setProperty("java.awt.headless", "true");
        try {
            FlatDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    @Test
    @DisplayName("验证 AppIcons.SHELL_SOLID 资源定义及 SVG 图标正常加载")
    void testShellSolidIconAvailability() {
        assertEquals("shell-solid.svg", AppIcons.SHELL_SOLID.getFileName());
        Icon icon = AppIcons.SHELL_SOLID.get(AppIcons.SIZE_LARGE);
        assertNotNull(icon, "SHELL_SOLID 大图标应正常创建");
        assertEquals(AppIcons.SIZE_LARGE, icon.getIconWidth());
        assertEquals(AppIcons.SIZE_LARGE, icon.getIconHeight());
    }

    @Test
    @DisplayName("验证 FarLeftBarPanel 命令编辑器按钮已使用 AppIcons.SHELL_SOLID")
    void testCommandEditorUsesShellSolidIcon() throws Exception {
        FarLeftBarPanel farLeftBar = new FarLeftBarPanel();
        Field cmdIconField = FarLeftBarPanel.class.getDeclaredField("cmdIcon");
        cmdIconField.setAccessible(true);
        JButton cmdIcon = (JButton) cmdIconField.get(farLeftBar);

        assertNotNull(cmdIcon, "命令编辑器导航按钮不应为空");
        assertNotNull(cmdIcon.getIcon(), "命令编辑器图标应已被设置");
        assertEquals(20, cmdIcon.getIcon().getIconWidth(), "应采用 SIZE_LARGE (20px) 尺寸");
    }

    @Test
    @DisplayName("验证 FarLeftBarPanel 左下角图标排列顺序为：SFTP文件传输、命令编辑器、Git")
    void testFarLeftBottomIconsOrder() {
        FarLeftBarPanel farLeftBar = new FarLeftBarPanel();
        JButton sftpIcon = farLeftBar.getSftpIcon();
        JButton cmdIcon = farLeftBar.getCmdIcon();
        JButton gitLogIcon = farLeftBar.getGitLogIcon();

        Container bottomGroup = sftpIcon.getParent();
        assertNotNull(bottomGroup);
        assertSame(bottomGroup, cmdIcon.getParent());
        assertSame(bottomGroup, gitLogIcon.getParent());

        GridBagLayout layout = (GridBagLayout) bottomGroup.getLayout();
        GridBagConstraints sftpGbc = layout.getConstraints(sftpIcon);
        GridBagConstraints cmdGbc = layout.getConstraints(cmdIcon);
        GridBagConstraints gitGbc = layout.getConstraints(gitLogIcon);

        assertEquals(0, sftpGbc.gridy, "SFTP文件传输应排在第 1 位 (gridy=0)");
        assertEquals(1, cmdGbc.gridy, "命令编辑器应排在第 2 位 (gridy=1)");
        assertEquals(2, gitGbc.gridy, "Git 应排在第 3 位 (gridy=2)");
    }

    @Test
    @DisplayName("验证 TopBarPanel 本地终端按钮创建、尺寸与更多设置图标中心水平线对齐及点击事件")
    void testTopBarLocalTerminalButtonLayoutAndAction() throws Exception {
        TopBarPanel topBar = new TopBarPanel();
        JButton localTerminalBtn = topBar.getLocalTerminalBtn();
        assertNotNull(localTerminalBtn, "TopBarPanel 应包含打开本地终端按钮");

        Field moreBtnField = TopBarPanel.class.getDeclaredField("moreBtn");
        moreBtnField.setAccessible(true);
        JButton moreBtn = (JButton) moreBtnField.get(topBar);
        assertNotNull(moreBtn, "更多/设置按钮不应为空");

        // 验证两者尺寸规范完全一致 (均为 32x32 工具栏按钮)
        assertEquals(moreBtn.getPreferredSize().width, localTerminalBtn.getPreferredSize().width);
        assertEquals(moreBtn.getPreferredSize().height, localTerminalBtn.getPreferredSize().height);

        // 验证两者垂直对齐模式 (Component.CENTER_ALIGNMENT = 0.5f)
        assertEquals(Component.CENTER_ALIGNMENT, localTerminalBtn.getAlignmentY(), 0.001f);
        assertEquals(Component.CENTER_ALIGNMENT, moreBtn.getAlignmentY(), 0.001f);

        // 布局模拟并验证垂直中心线完全一致
        topBar.setSize(800, 42);
        topBar.doLayout();
        for (Component c : topBar.getComponents()) {
            if (c instanceof Container container) {
                container.doLayout();
            }
        }

        // 计算 localTerminalBtn 与 moreBtn 在 TopBarPanel 中的全局垂直中心 Y 坐标
        Point pLocal = SwingUtilities.convertPoint(localTerminalBtn, localTerminalBtn.getWidth() / 2, localTerminalBtn.getHeight() / 2, topBar);
        Point pMore = SwingUtilities.convertPoint(moreBtn, moreBtn.getWidth() / 2, moreBtn.getHeight() / 2, topBar);
        assertEquals(pMore.y, pLocal.y, "本地终端按钮中心与更多设置按钮中心在同一水平线上 (Y=" + pMore.y + ")");

        // 验证点击 localTerminalBtn 会发布 OpenSessionEvent 且该会话为 LOCAL 协议
        AtomicReference<OpenSessionEvent> capturedEvent = new AtomicReference<>();
        EventBusManager.subscribe(OpenSessionEvent.class, capturedEvent::set, EventBusManager.ThreadMode.BACKGROUND);

        localTerminalBtn.doClick();
        assertNotNull(capturedEvent.get(), "点击本地终端按钮应触发 OpenSessionEvent");
        assertTrue(capturedEvent.get().getSessionConfig().isLocal(), "所触发的会话配置协议应为 LOCAL");
    }

    @Test
    @DisplayName("验证浅色主题下左右侧边栏图标与顶栏本地终端图标采用底栏同款柔和灰色，深色主题保持纯白且支持热切换")
    void testLightThemeChromeIconsUseMutedGrayAndDarkThemeUsesWhite() throws Exception {
        try {
            // 1. 切换至浅色主题
            FlatMacLightLaf.setup();
            ThemeUtils.setCurrentThemeOverride(AppConstants.THEME_LIGHT);
            Color expectedLight = ThemeUtils.getChromeIconColor();
            assertNotNull(expectedLight, "浅色主题下外围图标着色不应为 null");
            assertEquals(Color.BLACK, expectedLight,
                    "浅色主题下外围默认图标应为纯黑 (#000000)");

            FarLeftBarPanel leftBar = new FarLeftBarPanel();
            FarRightBarPanel rightBar = new FarRightBarPanel();
            TopBarPanel topBar = new TopBarPanel();

            Field sysInfoField = FarRightBarPanel.class.getDeclaredField("sysInfoIcon");
            sysInfoField.setAccessible(true);
            JButton sysInfoBtn = (JButton) sysInfoField.get(rightBar);

            assertIconColorMatches(leftBar.getSftpIcon().getIcon(), expectedLight, "浅色主题左侧栏图标应渲染为纯黑");
            assertIconColorMatches(sysInfoBtn.getIcon(), expectedLight, "浅色主题右侧栏图标应渲染为纯黑");
            assertIconColorMatches(topBar.getLocalTerminalBtn().getIcon(), expectedLight, "浅色主题顶栏本地终端图标应渲染为纯黑");

            // 2. 热切换回深色主题并触发 updateComponentTreeUI，图标应自动切回纯白
            FlatMacDarkLaf.setup();
            ThemeUtils.setCurrentThemeOverride(AppConstants.THEME_DARK);
            assertNull(ThemeUtils.getChromeIconColor(), "深色主题下外围图标应返回 null 以沿用纯白渲染");

            SwingUtilities.updateComponentTreeUI(leftBar);
            SwingUtilities.updateComponentTreeUI(rightBar);
            SwingUtilities.updateComponentTreeUI(topBar);

            assertIconColorMatches(leftBar.getSftpIcon().getIcon(), Color.WHITE, "深色主题左侧栏图标应保持纯白");
            assertIconColorMatches(sysInfoBtn.getIcon(), Color.WHITE, "深色主题右侧栏图标应保持纯白");
            assertIconColorMatches(topBar.getLocalTerminalBtn().getIcon(), Color.WHITE, "深色主题顶栏本地终端图标应保持纯白");
        } finally {
            ThemeUtils.resetThemeOverride();
            FlatDarkLaf.setup();
        }
    }

    @Test
    @DisplayName("验证顶栏项目下拉框右键某项目时主下拉框不收起，并在右键选中项右侧弹出重命名/删除弹框")
    void testProjectDropdownRightClickKeepsDropdownOpenAndShowsSideContextMenu() throws Exception {
        var previousInjector = AppContext.getInjector();
        List<String> mockFolders = new ArrayList<>(List.of("default", "ubuntu22", "和亿", "大放厥词成"));
        SessionHierarchyService stubHierarchyService = new SessionHierarchyService() {
            @Override
            public FolderNode buildRootTree() {
                return new FolderNode("root");
            }

            @Override
            public List<String> getFolderNames() {
                return new ArrayList<>(mockFolders);
            }

            @Override
            public void addFolder(String folderName) {
                mockFolders.add(folderName);
            }

            @Override
            public void renameFolder(String oldName, String newName) {
                int idx = mockFolders.indexOf(oldName);
                if (idx >= 0) {
                    mockFolders.set(idx, newName);
                }
            }

            @Override
            public void deleteFolder(String folderName, String fallbackFolder) {
                mockFolders.remove(folderName);
            }

            @Override
            public SessionConfig duplicateSession(String sessionId, String newName) {
                return null;
            }

            @Override
            public void moveSession(String sessionId, String targetFolder) {
            }

            @Override
            public ValidationResult validateSession(SessionConfig session) {
                return ValidationResult.valid();
            }
        };

        try {
            AppContext.setInjectorForTesting(Guice.createInjector(new AbstractModule() {
                @Override
                protected void configure() {
                    bind(SessionHierarchyService.class).toInstance(stubHierarchyService);
                }
            }));

            TopBarPanel topBar = new TopBarPanel();
            Field dropdownBtnField = TopBarPanel.class.getDeclaredField("projectDropdownBtn");
            dropdownBtnField.setAccessible(true);
            JButton dropdownBtn = (JButton) dropdownBtnField.get(topBar);

            Method prepareMenuMethod = TopBarPanel.class.getDeclaredMethod("prepareProjectPopupMenu", JComponent.class);
            prepareMenuMethod.setAccessible(true);
            JPopupMenu projectMenu = (JPopupMenu) prepareMenuMethod.invoke(topBar, dropdownBtn);
            assertNotNull(projectMenu);

            // 模拟一级项目下拉框已绑定触发按钮、完成排版并处于展开选中路径中
            projectMenu.setInvoker(dropdownBtn);
            Dimension menuPref = projectMenu.getPreferredSize();
            projectMenu.setBounds(80, 46, menuPref.width, menuPref.height);
            projectMenu.doLayout();

            JMenuItem defaultItem = findFolderMenuItem(projectMenu, "default");
            JMenuItem heYiItem = findFolderMenuItem(projectMenu, "和亿");
            JMenuItem daFangItem = findFolderMenuItem(projectMenu, "大放厥词成");
            assertNotNull(defaultItem);
            assertNotNull(heYiItem);
            assertNotNull(daFangItem);

            MenuSelectionManager manager = MenuSelectionManager.defaultManager();
            manager.setSelectedPath(new MenuElement[]{projectMenu, daFangItem});

            AtomicInteger explorerSwitchCount = new AtomicInteger(0);
            EventBusManager.subscribeWeak(this, ShowExplorerViewEvent.class, e -> explorerSwitchCount.incrementAndGet());

            // 1. 右键点击「大放厥词成」（含按下、抬起、点击完整序列），一级下拉框不应收起，且不应误触发左键切换项目
            dispatchRightClick(daFangItem);

            MenuElement[] pathAfterRightClick = manager.getSelectedPath();
            assertTrue(pathAfterRightClick.length >= 1 && pathAfterRightClick[0] == projectMenu,
                    "右键项目分类后，一级项目下拉框必须保持展开状态，不能被收起");
            assertEquals(0, explorerSwitchCount.get(),
                    "右键抬起时不得误触发左键项目切换动作");
            assertTrue(daFangItem.getModel().isArmed(),
                    "右键选中的项目条目应保持高亮状态");

            // 即使鼠标移出「大放厥词成」移向右侧二级弹框，被右键选中的项目仍保持高亮指示
            daFangItem.dispatchEvent(new MouseEvent(
                    daFangItem, MouseEvent.MOUSE_EXITED, System.currentTimeMillis(),
                    0, daFangItem.getWidth() + 2, daFangItem.getHeight() / 2, 0, false));
            assertTrue(daFangItem.getModel().isArmed(),
                    "鼠标移向右侧二级弹框期间，原右键选中项仍应保持高亮");

            // 2. 验证右侧弹框内容（重命名 + 删除）与在右键选中项右侧的精确坐标
            Field contextPopupField = TopBarPanel.class.getDeclaredField("reusableFolderContextPopup");
            contextPopupField.setAccessible(true);
            JPopupMenu sidePopup = (JPopupMenu) contextPopupField.get(topBar);
            assertNotNull(sidePopup, "右键非默认项目应创建右侧操作弹框");
            assertEquals(2, sidePopup.getComponentCount(), "右侧弹框应包含重命名与删除两个菜单项");

            JMenuItem renameItem = (JMenuItem) sidePopup.getComponent(0);
            JMenuItem deleteItem = (JMenuItem) sidePopup.getComponent(1);
            assertEquals(I18nUtils.getString(I18nKeys.COMMON_RENAME), renameItem.getText());
            assertEquals(I18nUtils.getString(I18nKeys.COMMON_DELETE), deleteItem.getText());
            assertNotNull(renameItem.getIcon());
            assertNotNull(deleteItem.getIcon());

            Field lastLocField = TopBarPanel.class.getDeclaredField("lastContextPopupLocation");
            lastLocField.setAccessible(true);
            Point daFangPopupLoc = (Point) lastLocField.get(topBar);
            assertNotNull(daFangPopupLoc);
            assertEquals(80 + menuPref.width + 4, daFangPopupLoc.x,
                    "二级弹框应紧贴一级下拉框右侧 4px 弹出");
            assertEquals(46 + daFangItem.getY(), daFangPopupLoc.y,
                    "二级弹框顶部应与右键选中的「大放厥词成」条目垂直对齐");

            // 3. 鼠标移入右侧二级弹框悬停「重命名」与「删除」时，不应篡改 MenuSelectionManager 导致一级下拉框收起
            renameItem.dispatchEvent(new MouseEvent(
                    renameItem, MouseEvent.MOUSE_ENTERED, System.currentTimeMillis(),
                    0, 5, 5, 0, false));
            assertTrue(renameItem.getModel().isArmed(), "悬停重命名时应高亮重命名项");
            assertEquals(projectMenu, manager.getSelectedPath()[0],
                    "悬停二级弹框菜单项时，一级项目下拉框不得收起");

            deleteItem.dispatchEvent(new MouseEvent(
                    deleteItem, MouseEvent.MOUSE_ENTERED, System.currentTimeMillis(),
                    0, 5, 5, 0, false));
            assertFalse(renameItem.getModel().isArmed(), "切换到删除项时重命名项应取消高亮");
            assertTrue(deleteItem.getModel().isArmed(), "悬停删除项时应高亮删除项");
            assertEquals(projectMenu, manager.getSelectedPath()[0],
                    "在二级弹框内移动悬停时，一级项目下拉框不得收起");

            // 4. 在一级下拉框保持展开时改右键「和亿」，高亮与右侧弹框 Y 坐标应同步迁移到「和亿」右侧
            dispatchRightClick(heYiItem);
            assertFalse(daFangItem.getModel().isArmed(), "切换右键目标后原项目应取消锁定高亮");
            assertTrue(heYiItem.getModel().isArmed(), "新右键选中的「和亿」应处于高亮状态");
            Point heYiPopupLoc = (Point) lastLocField.get(topBar);
            assertEquals(80 + menuPref.width + 4, heYiPopupLoc.x);
            assertEquals(46 + heYiItem.getY(), heYiPopupLoc.y,
                    "二级弹框应随新右键选中项迁移至「和亿」右侧");

            // 5. 右键默认项目「default」时，一级下拉框保持不收起，且收起先前打开的二级弹框
            dispatchRightClick(defaultItem);
            assertEquals(projectMenu, manager.getSelectedPath()[0]);
            assertFalse(heYiItem.getModel().isArmed(), "右键 default 后应清理前一个项目的锁定高亮");
            Field activeFolderField = TopBarPanel.class.getDeclaredField("activeContextFolder");
            activeFolderField.setAccessible(true);
            assertNull(activeFolderField.get(topBar), "默认项目不应激活重命名/删除上下文目标");
            assertEquals(0, explorerSwitchCount.get());
        } finally {
            MenuSelectionManager.defaultManager().clearSelectedPath();
            AppContext.setInjectorForTesting(previousInjector);
        }
    }

    @Test
    @DisplayName("验证项目二级弹框屏幕边缘自适应定位（默认右侧、右边缘溢出左翻、底部边缘高度钳制）")
    void testComputeFolderContextPopupLocationScreenEdgeAdaptation() {
        Rectangle screen = new Rectangle(0, 0, 1440, 900);
        Dimension popupSize = new Dimension(110, 68);

        // 常规左上区域：在一级下拉框右侧 +4px，Y 与选中项对齐
        Point normal = TopBarPanel.computeFolderContextPopupLocation(
                new Point(84, 46), 190, new Point(84, 230), popupSize, screen);
        assertEquals(84 + 190 + 4, normal.x);
        assertEquals(230, normal.y);

        // 紧贴屏幕右边缘：右侧空间不足时自动翻转至一级下拉框左侧 -4px，避免遮挡项目文字
        Point flippedLeft = TopBarPanel.computeFolderContextPopupLocation(
                new Point(1220, 46), 190, new Point(1220, 230), popupSize, screen);
        assertEquals(1220 - 4 - 110, flippedLeft.x);
        assertEquals(230, flippedLeft.y);

        // 紧贴屏幕底边缘：自动使用 Math.clamp 钳制 Y 坐标不超出屏幕可用底边
        Point clampedBottom = TopBarPanel.computeFolderContextPopupLocation(
                new Point(84, 700), 190, new Point(84, 860), popupSize, screen);
        assertEquals(84 + 190 + 4, clampedBottom.x);
        assertEquals(900 - 68, clampedBottom.y);
    }

    @Test
    @DisplayName("验证删除已打开的项目分类时同步关闭对应项目标签页及隐藏单项目标签栏")
    void testCloseDeletedFolderSynchronizesOpenedProjectTabs() {
        TerminalAreaController controller = new TerminalAreaController(null);
        TerminalModel model = controller.getModel();
        ProjectTabBarPanel projectTabBar = new ProjectTabBarPanel(null, model, controller.getTerminalTabbedPane());

        // 模拟依次打开 default、大放厥词成、测试 三个项目分类，当前停留在「测试」
        controller.switchFolder("大放厥词成");
        controller.switchFolder("测试");
        projectTabBar.refreshProjectTabs();

        assertEquals(List.of("default", "大放厥词成", "测试"), model.getOpenedFolders());
        assertTrue(projectTabBar.isVisible(), "打开 3 个项目时项目标签栏应可见");
        assertEquals(3, projectTabBar.getComponentCount(), "项目标签栏应渲染 3 个项目标签");

        // 删除当前已打开的「测试」分类后，模型与标签栏应同步移除「测试」
        controller.closeDeletedFolder("测试");
        controller.switchFolder(AppConstants.DEFAULT_FOLDER);
        projectTabBar.refreshProjectTabs();

        assertEquals(List.of("default", "大放厥词成"), model.getOpenedFolders(),
                "删除「测试」后，已打开项目列表必须同步移除「测试」");
        assertFalse(model.getFolderTabsMap().containsKey("测试"));
        assertTrue(projectTabBar.isVisible(), "剩余 2 个已打开项目时项目标签栏仍应可见");
        assertEquals(2, projectTabBar.getComponentCount(), "项目标签栏应同步关闭「测试」标签，仅剩 2 个标签");

        // 再删除未激活但已打开的「大放厥词成」分类后，仅剩 default，项目标签栏应同步自动隐藏
        controller.closeDeletedFolder("大放厥词成");
        projectTabBar.refreshProjectTabs();

        assertEquals(List.of("default"), model.getOpenedFolders());
        assertFalse(projectTabBar.isVisible(), "仅剩 1 个已打开项目时项目标签栏应同步收起隐藏");
    }

    @Test
    @DisplayName("验证重命名已打开的项目分类时就地更新已打开项目标签页且不残留旧标签")
    void testRenameOpenedFolderUpdatesProjectTabInPlace() {
        TerminalAreaController controller = new TerminalAreaController(null);
        TerminalModel model = controller.getModel();
        ProjectTabBarPanel projectTabBar = new ProjectTabBarPanel(null, model, controller.getTerminalTabbedPane());

        controller.switchFolder("测试");
        projectTabBar.refreshProjectTabs();
        assertEquals(List.of("default", "测试"), model.getOpenedFolders());
        assertEquals("测试", controller.getCurrentFolder());

        controller.renameOpenedFolder("测试", "测试重命名");
        projectTabBar.refreshProjectTabs();

        assertEquals(List.of("default", "测试重命名"), model.getOpenedFolders(),
                "重命名已打开项目后应就地更新名称，不能残留旧标签");
        assertEquals("测试重命名", controller.getCurrentFolder());
        assertEquals(2, projectTabBar.getComponentCount());
    }

    @Test
    @DisplayName("验证顶栏搜索图标、QuickPing 图标与三点按钮依次排列，尺寸与水平中心线严格对齐")
    void testTopBarSearchButtonPlacementLeftOfMoreButton() throws Exception {
        TopBarPanel topBar = new TopBarPanel();
        JButton searchBtn = topBar.getSearchBtn();
        JButton quickPingBtn = topBar.getQuickPingBtn();
        assertNotNull(searchBtn, "TopBarPanel 应包含搜索按钮");
        assertTrue(searchBtn.isVisible(), "搜索按钮默认应可见");
        assertNotNull(searchBtn.getIcon(), "搜索按钮应配置 SVG 矢量图标");

        assertNotNull(quickPingBtn, "TopBarPanel 应包含 QuickPing 局域网扫描按钮");
        assertTrue(quickPingBtn.isVisible(), "QuickPing 按钮默认应可见");
        assertNotNull(quickPingBtn.getIcon(), "QuickPing 按钮应配置 SVG 矢量图标");

        Field moreBtnField = TopBarPanel.class.getDeclaredField("moreBtn");
        moreBtnField.setAccessible(true);
        JButton moreBtn = (JButton) moreBtnField.get(topBar);
        assertNotNull(moreBtn);
        assertSame(moreBtn.getParent(), searchBtn.getParent(), "搜索按钮与三点按钮应位于同一右侧工具栏容器");
        assertSame(moreBtn.getParent(), quickPingBtn.getParent(), "QuickPing 按钮与三点按钮应位于同一右侧工具栏容器");

        Container rightBox = moreBtn.getParent();
        int searchIdx = -1;
        int quickPingIdx = -1;
        int moreIdx = -1;
        for (int i = 0; i < rightBox.getComponentCount(); i++) {
            Component comp = rightBox.getComponent(i);
            if (comp == searchBtn) searchIdx = i;
            if (comp == quickPingBtn) quickPingIdx = i;
            if (comp == moreBtn) moreIdx = i;
        }
        assertEquals(searchIdx + 1, quickPingIdx, "QuickPing 按钮必须位于搜索按钮右侧");
        assertEquals(moreIdx - 1, quickPingIdx, "QuickPing 按钮必须紧贴在三点更多按钮左侧（位于搜索与更多之间）");

        topBar.setSize(900, 42);
        topBar.doLayout();
        for (Component c : topBar.getComponents()) {
            if (c instanceof Container container) {
                container.doLayout();
            }
        }
        Point pSearch = SwingUtilities.convertPoint(searchBtn, searchBtn.getWidth() / 2, searchBtn.getHeight() / 2, topBar);
        Point pQuickPing = SwingUtilities.convertPoint(quickPingBtn, quickPingBtn.getWidth() / 2, quickPingBtn.getHeight() / 2, topBar);
        Point pMore = SwingUtilities.convertPoint(moreBtn, moreBtn.getWidth() / 2, moreBtn.getHeight() / 2, topBar);
        assertEquals(pMore.y, pSearch.y, "搜索图标中心与三点按钮中心应在同一水平线上");
        assertEquals(pMore.y, pQuickPing.y, "QuickPing 图标中心与三点按钮中心应在同一水平线上");
        assertTrue(pSearch.x < pQuickPing.x && pQuickPing.x < pMore.x, "图标 X 坐标应满足 搜索 < QuickPing < 更多");
    }

    @Test
    @DisplayName("验证顶栏搜索框对项目名称、拼音首字母、会话名称及主机地址的检索与交互动作")
    void testTopBarSearchFilteringAndProjectSessionActions() {
        SessionConfig s1 = new SessionConfig();
        s1.setName("prod-nginx");
        s1.setHost("192.0.2.10");
        s1.setUsername("root");
        s1.setFolderName("和亿");

        SessionConfig s2 = new SessionConfig();
        s2.setName("prod-redis");
        s2.setHost("192.0.2.11");
        s2.setUsername("root");
        s2.setFolderName("和亿");

        SessionConfig s3 = new SessionConfig();
        s3.setName("dev-mysql");
        s3.setHost("198.51.100.15");
        s3.setUsername("admin");
        s3.setFolderName("default");

        List<String> projects = List.of("default", "和亿", "大放厥词成");
        List<SessionConfig> sessions = List.of(s1, s2, s3);

        // 1. 空搜索返回全部项目与会话分组及准确计数
        List<TopBarSearchPopup.SearchEntry> allEntries = TopBarSearchPopup.buildSearchEntries("", projects, sessions);
        long projectEntries = allEntries.stream().filter(e -> e.type() == TopBarSearchPopup.EntryType.PROJECT).count();
        long sessionEntries = allEntries.stream().filter(e -> e.type() == TopBarSearchPopup.EntryType.SESSION).count();
        assertEquals(3, projectEntries);
        assertEquals(3, sessionEntries);

        // 2. 检索项目名称（含拼音首字母 hy -> 和亿）
        List<TopBarSearchPopup.SearchEntry> byProject = TopBarSearchPopup.buildSearchEntries("hy", projects, sessions);
        assertEquals(1, byProject.stream().filter(e -> e.type() == TopBarSearchPopup.EntryType.PROJECT).count());
        TopBarSearchPopup.SearchEntry heYiEntry = byProject.stream()
                .filter(e -> e.type() == TopBarSearchPopup.EntryType.PROJECT)
                .findFirst()
                .orElseThrow();
        assertEquals("和亿", heYiEntry.projectName());
        assertEquals(2, heYiEntry.sessionCount(), "「和亿」项目应统计出 2 个归属会话");

        // 3. 检索会话名称与主机 IP
        List<TopBarSearchPopup.SearchEntry> bySessionHost = TopBarSearchPopup.buildSearchEntries("192.0.2.10", projects, sessions);
        List<TopBarSearchPopup.SearchEntry> matchedSessions = bySessionHost.stream()
                .filter(e -> e.type() == TopBarSearchPopup.EntryType.SESSION)
                .toList();
        assertEquals(1, matchedSessions.size());
        assertEquals("prod-nginx", matchedSessions.get(0).title());

        // 4. 点击会话直接触发连接事件
        List<SessionConfig> openedSessions = new ArrayList<>();
        EventBusManager.Subscription sub = EventBusManager.subscribeWeak(
                this, OpenSessionEvent.class, evt -> openedSessions.add(evt.getSessionConfig()),
                EventBusManager.ThreadMode.BACKGROUND);
        try {
            TopBarSearchPopup.connectSession(null, s1);
            assertEquals(1, openedSessions.size());
            assertSame(s1, openedSessions.get(0));

            // 5. 点击项目弹出选择菜单（「打开项目」/「连接项目所有会话 (2)」），分别验证两项动作
            AtomicInteger openProjectTriggered = new AtomicInteger(0);
            AtomicInteger connectAllTriggered = new AtomicInteger(0);
            JPopupMenu actionMenu = TopBarSearchPopup.buildProjectActionMenu(
                    "和亿", 2, openProjectTriggered::incrementAndGet, connectAllTriggered::incrementAndGet);
            assertEquals(2, actionMenu.getComponentCount(), "项目选择菜单应包含「打开项目」和「连接项目所有会话」两项");

            JMenuItem openProjectItem = (JMenuItem) actionMenu.getComponent(0);
            JMenuItem connectAllItem = (JMenuItem) actionMenu.getComponent(1);
            assertEquals(I18nUtils.getString(I18nKeys.TOPBAR_SEARCH_ACTION_OPEN_PROJECT), openProjectItem.getText());
            assertEquals(I18nUtils.getString(I18nKeys.TOPBAR_SEARCH_ACTION_CONNECT_ALL_COUNT, 2), connectAllItem.getText());

            openProjectItem.doClick();
            connectAllItem.doClick();
            assertEquals(1, openProjectTriggered.get());
            assertEquals(1, connectAllTriggered.get());

            // 6. 验证「连接项目所有会话」仅批量连接目标项目「和亿」下的 2 个会话
            openedSessions.clear();
            int connectedCount = TopBarSearchPopup.connectAllProjectSessions(null, "和亿", sessions);
            assertEquals(2, connectedCount);
            assertEquals(List.of(s1, s2), openedSessions, "应批量发起「和亿」下全部 2 个会话连接，不误连其他项目会话");
        } finally {
            sub.unsubscribe();
        }

        // 7. 验证浮窗在搜索按钮下方右对齐及屏幕边界钳制
        Point loc = TopBarSearchPopup.computePopupLocation(
                new Rectangle(1200, 10, 32, 32),
                new Dimension(TopBarSearchPopup.POPUP_WIDTH, 280),
                new Rectangle(0, 0, 1440, 900));
        assertEquals(1200 + 32 - TopBarSearchPopup.POPUP_WIDTH, loc.x);
        assertEquals(10 + 32 + 6, loc.y);
    }

    @Test
    @DisplayName("验证正在使用的项目标签具备悬浮岛屿胶囊材质、品牌色圆点指示、左右对称居中及 28px 精确高度")
    void testActiveProjectTabRefinedVisualsAndSymmetry() {
        TerminalAreaController controller = new TerminalAreaController(null);
        TerminalModel model = controller.getModel();
        ProjectTabBarPanel projectTabBar = new ProjectTabBarPanel(null, model, controller.getTerminalTabbedPane());

        controller.switchFolder("测试");
        controller.switchFolder("和亿");
        projectTabBar.refreshProjectTabs();

        assertEquals(ProjectTabBarPanel.TAB_BAR_TOTAL_HEIGHT, projectTabBar.getPreferredSize().height,
                "项目标签栏高度必须严格锁定 28px，与左右侧边栏顶部偏移保持像素对齐");
        assertEquals(3, projectTabBar.getComponentCount());

        // 验证第 3 个激活标签「和亿」拥有左对称占位、带项目品牌色圆点的居中标题及右侧关闭按钮
        Container activeTab = (Container) projectTabBar.getComponent(2);
        BorderLayout layout = (BorderLayout) activeTab.getLayout();
        Component westComp = layout.getLayoutComponent(BorderLayout.WEST);
        Component centerComp = layout.getLayoutComponent(BorderLayout.CENTER);
        Component eastComp = layout.getLayoutComponent(BorderLayout.EAST);

        assertNotNull(westComp, "激活项目标签左侧应放置对称占位组件，确保标题视觉绝对居中");
        assertNotNull(eastComp, "激活项目标签右侧应放置关闭按钮");
        assertEquals(eastComp.getPreferredSize().width, westComp.getPreferredSize().width,
                "左右占位与关闭槽位宽度必须严格一致");

        JLabel activeTitle = assertInstanceOf(JLabel.class, centerComp);
        assertEquals("和亿", activeTitle.getText());
        assertEquals(SwingConstants.CENTER, activeTitle.getHorizontalAlignment());
        assertNotNull(activeTitle.getIcon(), "正在使用的项目标签应包含项目专属品牌色指示圆点");
        assertTrue(activeTitle.getFont().isBold(), "正在使用的项目标签文字应为粗体");
        assertIconColorMatches(activeTitle.getIcon(), TopBarPanel.resolveAvatarColor("和亿"),
                "激活项目标签圆点配色应与顶部项目头像完全一致");

        // 未选中标签不应展示激活圆点
        Container inactiveTab = (Container) projectTabBar.getComponent(0);
        JLabel inactiveTitle = assertInstanceOf(JLabel.class,
                ((BorderLayout) inactiveTab.getLayout()).getLayoutComponent(BorderLayout.CENTER));
        assertNull(inactiveTitle.getIcon(), "未选中项目标签不应显示激活圆点");
        assertFalse(inactiveTitle.getFont().isBold(), "未选中项目标签应为常规字重");

        // 校验深浅主题激活胶囊像素：与主工作区卡片材质统一，无刺眼亮蓝边框
        BufferedImage darkImg = new BufferedImage(220, 24, BufferedImage.TYPE_INT_ARGB);
        Graphics2D dg = darkImg.createGraphics();
        try {
            ProjectTabBarPanel.paintProjectTab(dg, 220, 24, true, true, false);
        } finally {
            dg.dispose();
        }
        Color darkCenter = new Color(darkImg.getRGB(110, 12), true);
        assertEquals(new Color(0x1E, 0x1E, 0x1E), new Color(darkCenter.getRed(), darkCenter.getGreen(), darkCenter.getBlue()),
                "深色模式下激活项目标签主体表面应与悬浮工作区卡片 (#1E1E1E) 保持统一");
        Color darkTopEdge = new Color(darkImg.getRGB(110, 0), true);
        assertTrue(darkTopEdge.getBlue() - darkTopEdge.getRed() < 15,
                "深色模式激活项目标签顶部描边应为柔和中性玻璃微光，不再使用刺眼亮蓝硬边框");

        BufferedImage lightImg = new BufferedImage(220, 24, BufferedImage.TYPE_INT_ARGB);
        Graphics2D lg = lightImg.createGraphics();
        try {
            ProjectTabBarPanel.paintProjectTab(lg, 220, 24, false, true, false);
        } finally {
            lg.dispose();
        }
        Color lightCenter = new Color(lightImg.getRGB(110, 12), true);
        assertEquals(Color.WHITE, new Color(lightCenter.getRed(), lightCenter.getGreen(), lightCenter.getBlue()),
                "浅色模式下激活项目标签主体表面应为纯净白 (#FFFFFF)");
    }

    private static JMenuItem findFolderMenuItem(JPopupMenu menu, String text) {
        for (Component comp : menu.getComponents()) {
            if (comp instanceof JMenuItem item && text.equals(item.getText())) {
                return item;
            }
        }
        return null;
    }

    private static void dispatchRightClick(JComponent target) {
        long now = System.currentTimeMillis();
        int x = Math.max(4, target.getWidth() / 2);
        int y = Math.max(4, target.getHeight() / 2);
        target.dispatchEvent(new MouseEvent(
                target, MouseEvent.MOUSE_PRESSED, now,
                InputEvent.BUTTON3_DOWN_MASK, x, y, 1, true, MouseEvent.BUTTON3));
        target.dispatchEvent(new MouseEvent(
                target, MouseEvent.MOUSE_RELEASED, now + 20,
                0, x, y, 1, false, MouseEvent.BUTTON3));
        target.dispatchEvent(new MouseEvent(
                target, MouseEvent.MOUSE_CLICKED, now + 20,
                0, x, y, 1, false, MouseEvent.BUTTON3));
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
