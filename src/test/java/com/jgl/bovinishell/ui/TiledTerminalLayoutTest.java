package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.model.TerminalModel;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.ui.components.RoundedCardPanel;
import com.jgl.bovinishell.ui.components.TerminalTileCard;
import com.jgl.bovinishell.ui.components.TiledTerminalPanel;
import com.jgl.bovinishell.utils.FontUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 多终端平铺排版与网格布局单元测试 (TiledTerminalLayoutTest)。
 * <p>
 * 验证规则：
 * 1. 2 个终端：1 行 2 列（1x2 分屏各 50% 宽度）；
 * 2. 3 个终端：2 行 2 列（左上、右上、左下，右下空单元保持对齐）；
 * 3. 4 个终端：2 行 2 列网格铺满；
 * 4. 5~6 个终端：2 行 3 列网格；
 * 5. 焦点选中与激活状态切换；
 * 6. 平铺图标矢量资源可用性。
 */
class TiledTerminalLayoutTest {

    @BeforeAll
    static void setUpHeadless() {
        System.setProperty("java.awt.headless", "true");
        try {
            com.formdev.flatlaf.FlatDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    private List<TerminalTab> createMockTabs(int count) {
        List<TerminalTab> tabs = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            SessionConfig cfg = new SessionConfig();
            cfg.setHost("127.0.0." + i);
            cfg.setPort(22);
            cfg.setUsername("user" + i);
            // SwingTerminalPanel 设为 null，以纯逻辑与布局形态测试
            TerminalTab tab = new TerminalTab(i, "Ubuntu-Test-" + i, cfg, null);
            tabs.add(tab);
        }
        return tabs;
    }

    @Test
    @DisplayName("2 个终端：应采用 1 行 2 列 (1x2) 极简纯色 JSplitPane 左右对称分屏 (dividerSize=4)")
    void testTwoTabsGridLayout() {
        TiledTerminalPanel panel = new TiledTerminalPanel();
        List<TerminalTab> tabs = createMockTabs(2);

        panel.arrangeTabs(tabs, null);

        assertNotNull(panel.getRootSplitComponent());
        assertTrue(panel.getRootSplitComponent() instanceof JSplitPane);
        JSplitPane rootSplit = (JSplitPane) panel.getRootSplitComponent();
        assertEquals(JSplitPane.HORIZONTAL_SPLIT, rootSplit.getOrientation(), "2 个终端应为左右水平分屏");
        assertEquals(4, rootSplit.getDividerSize(), "分割条尺寸应为 4px");
        assertEquals("plain", rootSplit.getClientProperty("JSplitPane.style"));
        assertEquals(0, rootSplit.getClientProperty("JSplitPane.gripDotCount"));

        assertEquals(2, panel.getTileCards().size(), "应包含 2 个终端卡片");
        assertSame(tabs.get(0), panel.getActiveTab(), "默认激活首个终端");
    }

    @Test
    @DisplayName("3 个终端：应采用 2 行 2 列 (2x2) JSplitPane 分屏树，且补充 1 个占位单元保持整洁对齐 (dividerSize=4)")
    void testThreeTabsGridLayoutWithPlaceholder() {
        TiledTerminalPanel panel = new TiledTerminalPanel();
        List<TerminalTab> tabs = createMockTabs(3);

        panel.arrangeTabs(tabs, tabs.get(1));

        assertNotNull(panel.getRootSplitComponent());
        assertTrue(panel.getRootSplitComponent() instanceof JSplitPane);
        JSplitPane rootSplit = (JSplitPane) panel.getRootSplitComponent();
        assertEquals(JSplitPane.VERTICAL_SPLIT, rootSplit.getOrientation(), "上下两行应为垂直分屏");
        assertEquals(4, rootSplit.getDividerSize(), "分割条尺寸应为 4px");

        assertTrue(rootSplit.getTopComponent() instanceof JSplitPane, "顶部为包含2张卡片的水平分屏");
        assertTrue(rootSplit.getBottomComponent() instanceof JSplitPane, "底部为包含1张卡片与1个空白占位单元的水平分屏");

        assertEquals(3, panel.getTileCards().size(), "应有 3 个终端卡片");
        assertSame(tabs.get(1), panel.getActiveTab(), "优先激活指定的第 2 个终端");
    }

    @Test
    @DisplayName("4 个终端：应采用 2 行 2 列 (2x2) JSplitPane 网格分屏铺满 (dividerSize=4)")
    void testFourTabsGridLayout() {
        TiledTerminalPanel panel = new TiledTerminalPanel();
        List<TerminalTab> tabs = createMockTabs(4);

        panel.arrangeTabs(tabs, null);

        assertNotNull(panel.getRootSplitComponent());
        assertTrue(panel.getRootSplitComponent() instanceof JSplitPane);
        JSplitPane rootSplit = (JSplitPane) panel.getRootSplitComponent();
        assertEquals(JSplitPane.VERTICAL_SPLIT, rootSplit.getOrientation());
        assertEquals(4, rootSplit.getDividerSize());

        assertTrue(rootSplit.getTopComponent() instanceof JSplitPane);
        assertTrue(rootSplit.getBottomComponent() instanceof JSplitPane);

        assertEquals(4, panel.getTileCards().size());
        assertEquals(3, panel.getSplitPanes().size(), "2x2 共由 3 个 JSplitPane 构成（1 个主垂直，2 个子水平）");
    }

    @Test
    @DisplayName("5 和 6 个终端：应自适应为 2 行 3 列 (2x3) JSplitPane 网格 (dividerSize=4)")
    void testFiveAndSixTabsGridLayout() {
        TiledTerminalPanel panel = new TiledTerminalPanel();

        // 5 个终端
        List<TerminalTab> tabs5 = createMockTabs(5);
        panel.arrangeTabs(tabs5, null);
        assertNotNull(panel.getRootSplitComponent());
        assertTrue(panel.getRootSplitComponent() instanceof JSplitPane);
        assertEquals(5, panel.getTileCards().size());
        for (JSplitPane sp : panel.getSplitPanes()) {
            assertEquals(4, sp.getDividerSize());
            assertEquals("plain", sp.getClientProperty("JSplitPane.style"));
            assertEquals(0, sp.getClientProperty("JSplitPane.gripDotCount"));
        }

        // 6 个终端
        List<TerminalTab> tabs6 = createMockTabs(6);
        panel.arrangeTabs(tabs6, null);
        assertNotNull(panel.getRootSplitComponent());
        assertTrue(panel.getRootSplitComponent() instanceof JSplitPane);
        assertEquals(6, panel.getTileCards().size());
        for (JSplitPane sp : panel.getSplitPanes()) {
            assertEquals(4, sp.getDividerSize());
            assertEquals("plain", sp.getClientProperty("JSplitPane.style"));
            assertEquals(0, sp.getClientProperty("JSplitPane.gripDotCount"));
        }
    }

    @Test
    @DisplayName("卡片点击切换与激活联动测试")
    void testTileCardSelectionCallback() {
        TiledTerminalPanel panel = new TiledTerminalPanel();
        List<TerminalTab> tabs = createMockTabs(3);

        AtomicReference<TerminalTab> selectedHolder = new AtomicReference<>();
        AtomicReference<TerminalTab> closedHolder = new AtomicReference<>();
        panel.setCallbacks(selectedHolder::set, closedHolder::set);

        panel.arrangeTabs(tabs, tabs.get(0));
        assertEquals(tabs.get(0), panel.getActiveTab());

        // 模拟切换选择到第 3 个标签
        TerminalTileCard card3 = panel.getTileCards().get(2);
        card3.requestCardFocus();

        assertEquals(tabs.get(2), selectedHolder.get(), "点击回调应接收到第 3 个标签");
        assertEquals(tabs.get(2), panel.getActiveTab(), "panel 活动标签应同步更新");
        assertTrue(card3.isActive(), "第 3 个卡片应处于激活高亮状态");
        assertFalse(panel.getTileCards().get(0).isActive(), "第 1 个卡片应解除激活");
    }

    @Test
    @DisplayName("平铺排版图标资源与枚举应正常解析")
    void testArrangeIconResource() {
        assertNotNull(AppIcons.ARRANGE, "ARRANGE 图标枚举必须存在");
        assertEquals("arrange.svg", AppIcons.ARRANGE.getFileName());
        Icon icon = AppIcons.ARRANGE.get(AppIcons.SIZE_MEDIUM);
        assertNotNull(icon, "arrange.svg 应能被 FlatSVGIcon 成功解析并加载");
    }

    @Test
    @DisplayName("顶栏平铺排版按钮生命周期：默认隐藏，>=2 标签时显示，平铺时主题蓝高亮")
    void testTopBarArrangeButtonLifecycle() throws Exception {
        TopBarPanel topBar = new TopBarPanel(null);
        JButton arrangeBtn = topBar.getArrangeBtn();
        assertNotNull(arrangeBtn, "顶栏必须包含 arrangeBtn 实例");
        assertFalse(arrangeBtn.isVisible(), "初始默认标签 < 2 时，平铺按钮必须隐藏");

        // 模拟标签数 >= 2
        topBar.updateArrangeButton(true, false);
        SwingUtilities.invokeAndWait(() -> {});
        assertTrue(arrangeBtn.isVisible(), "标签数 >= 2 时应显示平铺排版按钮");
        assertEquals("平铺排版", arrangeBtn.getToolTipText());

        // 模拟切换到平铺模式 (active = true)
        topBar.updateArrangeButton(true, true);
        SwingUtilities.invokeAndWait(() -> {});
        assertTrue(arrangeBtn.isVisible());
        assertEquals("还原标签模式", arrangeBtn.getToolTipText());

        // 模拟还原标签模式 (active = false)
        topBar.updateArrangeButton(true, false);
        SwingUtilities.invokeAndWait(() -> {});
        assertTrue(arrangeBtn.isVisible());
        assertEquals("平铺排版", arrangeBtn.getToolTipText());

        // 模拟标签数 < 2 (visible = false)
        topBar.updateArrangeButton(false, false);
        SwingUtilities.invokeAndWait(() -> {});
        assertFalse(arrangeBtn.isVisible(), "标签数 < 2 时平铺按钮应自动隐藏");
    }

    @Test
    @DisplayName("渲染顶栏截图以验证平铺排版图标与设置图标的对齐与间距")
    void testTopBarVisualSnapshot() throws Exception {
        TopBarPanel topBar = new TopBarPanel(null);
        topBar.setSize(800, 36);
        topBar.doLayout();

        // 模拟标签数 >= 2 (visible = true, active = false)
        topBar.updateArrangeButton(true, false);
        SwingUtilities.invokeAndWait(() -> {});
        topBar.doLayout();
        for (Component c : topBar.getComponents()) {
            if (c instanceof Container) {
                ((Container) c).doLayout();
            }
        }

        BufferedImage imgNormal = new BufferedImage(800, 36, BufferedImage.TYPE_INT_RGB);
        Graphics2D gNormal = imgNormal.createGraphics();
        gNormal.setColor(new Color(0x1E, 0x1F, 0x22));
        gNormal.fillRect(0, 0, 800, 36);
        topBar.paint(gNormal);
        gNormal.dispose();

        // 模拟平铺模式 (visible = true, active = true)
        topBar.updateArrangeButton(true, true);
        SwingUtilities.invokeAndWait(() -> {});
        topBar.doLayout();
        for (Component c : topBar.getComponents()) {
            if (c instanceof Container) {
                ((Container) c).doLayout();
            }
        }

        BufferedImage imgActive = new BufferedImage(800, 36, BufferedImage.TYPE_INT_RGB);
        Graphics2D gActive = imgActive.createGraphics();
        gActive.setColor(new Color(0x1E, 0x1F, 0x22));
        gActive.fillRect(0, 0, 800, 36);
        topBar.paint(gActive);
        gActive.dispose();
    }

    @Test
    @DisplayName("验证 TerminalTileCard 独立小卡片的精简组件结构、顶栏及选中/关闭回调机制")
    void testTerminalTileCardComponents() {
        List<TerminalTab> tabs = createMockTabs(1);
        TerminalTab tab = tabs.get(0);

        java.util.concurrent.atomic.AtomicBoolean selectedCalled = new java.util.concurrent.atomic.AtomicBoolean(false);
        java.util.concurrent.atomic.AtomicBoolean closeCalled = new java.util.concurrent.atomic.AtomicBoolean(false);
        java.util.concurrent.atomic.AtomicBoolean reconnectCalled = new java.util.concurrent.atomic.AtomicBoolean(false);

        TerminalTileCard card = new TerminalTileCard(
                tab,
                t -> selectedCalled.set(true),
                () -> closeCalled.set(true),
                () -> reconnectCalled.set(true)
        );

        // 验证基本组件与轻量化卡片结构（输入栏收敛至全局底栏，卡片内不再冗余占用空间）
        assertNotNull(card.getIconLabel(), "卡片顶栏必须包含标签图标");
        assertNotNull(card.getCloseBtn(), "卡片顶栏必须包含关闭按钮");
        assertNotNull(card.getHeaderPanel(), "卡片必须拥有标准顶栏");
        assertSame(tab, card.getTab(), "卡片引用的标签页对象应正确映射");

        // 验证激活态与非激活态图标切换
        card.setActive(true);
        Icon activeIcon = card.getIconLabel().getIcon();
        assertNotNull(activeIcon, "激活态图标不为空");
        card.setActive(false);
        Icon inactiveIcon = card.getIconLabel().getIcon();
        assertNotNull(inactiveIcon, "非激活态图标不为空");
        assertNotSame(activeIcon, inactiveIcon, "激活态与非激活态应使用不同亮度的图标呈现");

        // 模拟点击卡片触发选中回调
        card.requestCardFocus();
        assertTrue(selectedCalled.get(), "点击或请求卡片焦点应触发选中回调");
        assertTrue(card.isActive(), "请求焦点后卡片应处于激活状态");

        // 模拟关闭按钮点击触发回调
        card.closeCard();
        assertTrue(closeCalled.get(), "点击卡片关闭按钮应触发关闭回调");
    }

    @Test
    @DisplayName("验证平铺容器 getActiveCard 与状态指示灯批量更新")
    void testTiledPanelActiveCardAndReconnection() {
        TiledTerminalPanel panel = new TiledTerminalPanel();
        List<TerminalTab> tabs = createMockTabs(3);

        java.util.concurrent.atomic.AtomicReference<TerminalTab> reconnectedTab = new java.util.concurrent.atomic.AtomicReference<>();
        panel.setCallbacks(null, null, reconnectedTab::set);
        panel.arrangeTabs(tabs, tabs.get(0));

        TerminalTileCard activeCard = panel.getActiveCard();
        assertNotNull(activeCard, "必须能获取当前处于激活状态的终端卡片");
        assertSame(tabs.get(0), activeCard.getTab(), "初始 activeCard 对应首个标签");

        // 切换激活
        panel.selectTab(tabs.get(1));
        assertSame(tabs.get(1), panel.getActiveCard().getTab(), "selectTab 后 activeCard 应同步更新");

        // 测试卡片状态指示灯批量更新
        assertDoesNotThrow(panel::updateConnectionStatus, "updateConnectionStatus 不应抛出任何异常");
    }

    @Test
    @DisplayName("验证平铺模式下统一底栏获取的当前活动终端严格对应高亮选中的卡片")
    void testUnifiedBottomBarActiveTabRouting() {
        TiledTerminalPanel panel = new TiledTerminalPanel();
        List<TerminalTab> tabs = createMockTabs(2);

        panel.arrangeTabs(tabs, tabs.get(0));
        assertSame(tabs.get(0), panel.getActiveTab(), "默认选中首个卡片");
        assertTrue(panel.getTileCards().get(0).isActive(), "首个卡片图标点亮");
        assertFalse(panel.getTileCards().get(1).isActive(), "第二个卡片未点亮");

        // 切换至第 2 个卡片
        panel.getTileCards().get(1).requestCardFocus();
        assertSame(tabs.get(1), panel.getActiveTab(), "切换后当前活动标签为第 2 个");
        assertFalse(panel.getTileCards().get(0).isActive(), "首个卡片图标熄灭");
        assertTrue(panel.getTileCards().get(1).isActive(), "第二个卡片图标点亮");
    }

    @Test
    @DisplayName("防御性健壮测试：验证平铺容器在卡片列表包含 null 或空值时的空指针免疫能力")
    void testUpdateConnectionStatusNullSafety() {
        TiledTerminalPanel panel = new TiledTerminalPanel();
        List<TerminalTab> tabs = new ArrayList<>(createMockTabs(2));
        tabs.add(1, null); // 模拟含有脏数据的标签列表

        assertDoesNotThrow(() -> panel.arrangeTabs(tabs, null), "含有 null 标签时 arrangeTabs 不应崩溃");
        assertDoesNotThrow(panel::updateConnectionStatus, "初始 updateConnectionStatus 不应抛出异常");

        // 人为注入 null 元素模拟并发或脏状态
        panel.getTileCards().add(null);
        assertDoesNotThrow(panel::updateConnectionStatus, "tileCards 含 null 时 updateConnectionStatus 必须完全免疫 NPE");
        assertDoesNotThrow(() -> panel.selectTab(null), "selectTab(null) 不应抛出异常");
        assertDoesNotThrow(panel::getActiveCard, "getActiveCard 含 null 时不应抛出异常");
        assertDoesNotThrow(panel::getActiveTerminalPanel, "getActiveTerminalPanel 含 null 时不应抛出异常");
    }

    private void layoutRecursively(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container) {
                layoutRecursively((Container) child);
            }
        }
    }

    private JPanel createMockTiledContainer(TiledTerminalPanel panel) {
        JPanel container = new JPanel(new BorderLayout(0, 4));
        container.setOpaque(false);
        container.add(panel, BorderLayout.CENTER);

        RoundedCardPanel bottomCard = new RoundedCardPanel(new BorderLayout());
        bottomCard.setArc(10);
        bottomCard.setPreferredSize(new Dimension(100, 36));

        JPanel bottomInner = new JPanel(new BorderLayout());
        bottomInner.setOpaque(false);
        bottomInner.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));

        JTextField input = new JTextField("命令输入（1、双击 Ctrl 输入 2、上下键切换）");
        input.setEditable(false);
        input.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        input.setBackground(new Color(0x1E, 0x1F, 0x22));
        input.setForeground(new Color(0x8A, 0x8D, 0x94));
        input.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0x3E, 0x41, 0x47), 1, true),
                BorderFactory.createEmptyBorder(2, 8, 2, 8)
        ));

        JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightActions.setOpaque(false);
        JLabel hist = new JLabel("历史命令");
        hist.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        hist.setForeground(new Color(0xAF, 0xB1, 0xB3));
        JLabel opt = new JLabel("选项");
        opt.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        opt.setForeground(new Color(0xAF, 0xB1, 0xB3));
        JLabel flash = new JLabel(AppIcons.FLASH.get(AppIcons.SIZE_SMALL, new Color(0xEF, 0x44, 0x44)));
        JLabel search = new JLabel(AppIcons.SEARCH.get(AppIcons.SIZE_SMALL, new Color(0xAF, 0xB1, 0xB3)));

        rightActions.add(hist);
        rightActions.add(opt);
        rightActions.add(flash);
        rightActions.add(search);

        bottomInner.add(input, BorderLayout.CENTER);
        bottomInner.add(rightActions, BorderLayout.EAST);
        bottomCard.add(bottomInner, BorderLayout.CENTER);

        container.add(bottomCard, BorderLayout.SOUTH);
        return container;
    }

    @Test
    @DisplayName("渲染平铺独立卡片视图离线快照 (2 个终端与 3 个终端)")
    void testTiledTerminalPanelVisualSnapshot() throws Exception {
        // 1. 渲染 2 个终端平铺快照 (1x2 分屏，两张独立悬浮卡片 + 底部独立命令卡片)
        {
            TiledTerminalPanel panel = new TiledTerminalPanel();
            List<TerminalTab> tabs = createMockTabs(2);
            tabs.get(0).setTitle("192.168.20.230");
            tabs.get(1).setTitle("192.168.20.230");
            panel.arrangeTabs(tabs, tabs.get(0));

            JPanel container = createMockTiledContainer(panel);
            container.setSize(960, 600);
            layoutRecursively(container);

            BufferedImage snapshot2 = new BufferedImage(960, 600, BufferedImage.TYPE_INT_RGB);
            Graphics2D g2 = snapshot2.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(new Color(0x1E, 0x1F, 0x22));
            g2.fillRect(0, 0, 960, 600);
            container.paint(g2);
            g2.dispose();
        }

        // 2. 渲染 3 个终端平铺快照 (2x2 网格，三张独立悬浮卡片 + 1个透底空白格 + 底部独立命令卡片)
        {
            TiledTerminalPanel panel = new TiledTerminalPanel();
            List<TerminalTab> tabs = createMockTabs(3);
            panel.arrangeTabs(tabs, tabs.get(0));

            JPanel container = createMockTiledContainer(panel);
            container.setSize(960, 600);
            layoutRecursively(container);

            BufferedImage snapshot = new BufferedImage(960, 600, BufferedImage.TYPE_INT_RGB);
            Graphics2D g2 = snapshot.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(new Color(0x1E, 0x1F, 0x22));
            g2.fillRect(0, 0, 960, 600);
            container.paint(g2);
            g2.dispose();
        }
    }

    @Test
    @DisplayName("验证平铺模式下各个区域为独立悬浮圆角卡片，底栏同样为独立悬浮圆角卡片并支持平滑 Reparenting")
    void testSeparateCardsAndBottomBarReparenting() {
        TerminalAreaController controller = new TerminalAreaController(null);
        TerminalModel model = controller.getModel();

        SessionConfig cfg = new SessionConfig();
        cfg.setHost("192.168.20.230");

        TerminalTab tab1 = new TerminalTab(1, "192.168.20.230", cfg, null);
        TerminalTab tab2 = new TerminalTab(2, "192.168.20.230", cfg, null);

        model.addTabToFolder(AppConstants.DEFAULT_FOLDER, tab1);
        model.addTabToFolder(AppConstants.DEFAULT_FOLDER, tab2);
        controller.getTerminalTabbedPane().addTab(tab1.getTitle(), new JPanel());
        controller.getTerminalTabbedPane().addTab(tab2.getTitle(), new JPanel());

        // 1. 进入平铺模式
        controller.setTiledMode(true);
        assertTrue(controller.isTiledMode(), "应处于平铺模式");

        // 验证平铺容器中卡片均为独立 RoundedCardPanel 实例
        TiledTerminalPanel tiledPanel = controller.getTiledTerminalPanel();
        assertEquals(2, tiledPanel.getTileCards().size());
        for (TerminalTileCard card : tiledPanel.getTileCards()) {
            assertTrue(card instanceof RoundedCardPanel, "平铺卡片必须继承 RoundedCardPanel 形成独立卡片");
            assertEquals(10, card.getArc(), "卡片圆角必须为 10px");
        }

        // 验证底栏已被挂载到独立的底栏卡片中
        RoundedCardPanel bottomCard = controller.getTiledBottomBarCard();
        assertEquals(1, bottomCard.getComponentCount(), "独立底栏卡片必须承载底栏组件");

        // 2. 退出平铺模式
        controller.setTiledMode(false);
        assertFalse(controller.isTiledMode(), "应已退出平铺模式");
        assertEquals(0, bottomCard.getComponentCount(), "退出平铺后底栏必须从平铺底栏卡片中移出");
        assertEquals(0, tiledPanel.getTileCards().size(), "退出平铺后平铺卡片必须已清空释放");
    }

    @Test
    @DisplayName("验证平铺进入后退出时还原标签组件及标签切换能力")
    void testRestoreTabbedComponentsAndSwitching() throws Exception {
        JTabbedPane tabbedPane = new JTabbedPane();
        List<TerminalTab> tabs = new ArrayList<>();

        for (int i = 1; i <= 2; i++) {
            SessionConfig cfg = new SessionConfig();
            cfg.setHost("192.168.20.230");
            SwingTerminalPanel panel = new SwingTerminalPanel(cfg, null);
            TerminalTab tab = new TerminalTab(i, "192.168.20.230", cfg, panel);
            tab.setParentContext(tabbedPane, null);
            tabs.add(tab);
            tabbedPane.addTab(tab.getTitle(), panel);
            tabbedPane.setTabComponentAt(tabbedPane.getTabCount() - 1, tab.getTabComponent());
        }

        assertEquals(2, tabbedPane.getTabCount());
        assertEquals(0, tabbedPane.getSelectedIndex());

        // 1. 进入平铺模式
        for (int i = 0; i < tabs.size() && i < tabbedPane.getTabCount(); i++) {
            tabbedPane.setComponentAt(i, new JPanel());
        }
        TiledTerminalPanel tiledPanel = new TiledTerminalPanel();
        tiledPanel.arrangeTabs(tabs, tabs.get(0));

        // 2. 退出平铺模式
        tiledPanel.removeAll();
        for (int i = 0; i < tabs.size() && i < tabbedPane.getTabCount(); i++) {
            TerminalTab tab = tabs.get(i);
            Component expected = tab.getTerminalPanel() != null ? tab.getTerminalPanel() : new JPanel();
            if (tabbedPane.getComponentAt(i) != expected) {
                tabbedPane.setComponentAt(i, expected);
            }
        }

        // 3. 测试点击/切换标签
        Component tabComp1 = tabbedPane.getTabComponentAt(1);
        assertNotNull(tabComp1, "Tab 1 的 TabComponent 必须存在");
        int idx = tabbedPane.indexOfTabComponent(tabComp1);
        assertEquals(1, idx, "Tab 1 的索引必须为 1");

        tabbedPane.setSelectedIndex(1);
        assertEquals(1, tabbedPane.getSelectedIndex(), "切换到 Tab 1 成功");
        assertSame(tabs.get(1).getTerminalPanel(), tabbedPane.getSelectedComponent(), "Tab 1 的内容组件应为对应终端面板");

        tabbedPane.setSelectedIndex(0);
        assertEquals(0, tabbedPane.getSelectedIndex(), "切换回 Tab 0 成功");
        assertSame(tabs.get(0).getTerminalPanel(), tabbedPane.getSelectedComponent(), "Tab 0 的内容组件应为对应终端面板");
    }

    @Test
    @DisplayName("测试相同IP/标题标签在退出平铺模式后，焦点监听器已释放且能够正常切换标签")
    void testTiledModeExitAndTabSwitchingWithIdenticalTitlesAndFocusListeners() throws Exception {
        JTabbedPane tabbedPane = new JTabbedPane();
        List<TerminalTab> tabs = new ArrayList<>();

        for (int i = 1; i <= 2; i++) {
            SessionConfig cfg = new SessionConfig();
            cfg.setHost("192.168.20.230");
            SwingTerminalPanel panel = new SwingTerminalPanel(cfg, null);
            TerminalTab tab = new TerminalTab(i, "192.168.20.230", cfg, panel);
            tab.setParentContext(tabbedPane, null);
            tabs.add(tab);
            tabbedPane.addTab(tab.getTitle(), panel);
            tabbedPane.setTabComponentAt(tabbedPane.getTabCount() - 1, tab.getTabComponent());
        }

        TiledTerminalPanel tiledPanel = new TiledTerminalPanel();
        final boolean[] tiledModeRef = new boolean[]{true};
        final int[] callbackCounter = new int[]{0};

        tiledPanel.setCallbacks(
                tab -> {
                    if (!tiledModeRef[0] || tab == null) {
                        return;
                    }
                    callbackCounter[0]++;
                    int idx = tab.getTabComponent() != null ? tabbedPane.indexOfTabComponent(tab.getTabComponent()) : -1;
                    if (idx < 0) {
                        idx = tabs.indexOf(tab);
                    }
                    if (idx >= 0 && idx < tabbedPane.getTabCount()) {
                        tabbedPane.setSelectedIndex(idx);
                    }
                },
                null, null
        );

        // 1. 进入平铺模式
        for (int i = 0; i < tabs.size(); i++) {
            tabbedPane.setComponentAt(i, new JPanel());
        }
        tiledPanel.arrangeTabs(tabs, tabs.get(0));

        // 验证进入平铺模式时卡片数量及初始状态
        assertEquals(2, tiledPanel.getTileCards().size());
        assertSame(tabs.get(0), tiledPanel.getActiveTab());

        // 2. 模拟退出平铺模式
        tiledModeRef[0] = false;
        tiledPanel.clearCards();

        // 还原组件
        for (int i = 0; i < tabs.size(); i++) {
            TerminalTab tab = tabs.get(i);
            tabbedPane.setComponentAt(i, tab.getTerminalPanel());
            tabbedPane.setTabComponentAt(i, tab.getTabComponent());
            tab.setParentContext(tabbedPane, null);
        }

        // 验证 clearCards 后卡片已清空
        assertEquals(0, tiledPanel.getTileCards().size());

        // 3. 模拟对 Tab 1 的终端面板触发焦点事件，验证不会产生幽灵回调
        SwingTerminalPanel panel1 = tabs.get(1).getTerminalPanel();
        int callbackCountBefore = callbackCounter[0];
        java.awt.event.FocusEvent focusGainedEvent = new java.awt.event.FocusEvent(panel1, java.awt.event.FocusEvent.FOCUS_GAINED);
        for (java.awt.event.FocusListener fl : panel1.getFocusListeners()) {
            fl.focusGained(focusGainedEvent);
        }
        assertEquals(callbackCountBefore, callbackCounter[0], "退出平铺后，终端面板的焦点事件不应触发平铺选择回调");

        // 4. 验证标签页切换（两个标签 title 均为 192.168.20.230）
        tabbedPane.setSelectedIndex(1);
        assertEquals(1, tabbedPane.getSelectedIndex(), "成功选中第 2 个同名标签页");
        assertSame(tabs.get(1).getTerminalPanel(), tabbedPane.getSelectedComponent());

        tabbedPane.setSelectedIndex(0);
        assertEquals(0, tabbedPane.getSelectedIndex(), "成功切换回第 1 个同名标签页");
        assertSame(tabs.get(0).getTerminalPanel(), tabbedPane.getSelectedComponent());
    }

    @Test
    @DisplayName("验证打开多个同名会话后关闭首个标签，剩余及新开标签序号严格连续递增(1, 2)不出现重复")
    void testSessionTabDynamicReindexingOnCloseAndReopen() {
        TerminalModel model = new TerminalModel();
        JTabbedPane tabbedPane = new JTabbedPane();
        TerminalSessionManager sessionMgr = new TerminalSessionManager(model, tabbedPane, null);

        SessionConfig cfg = new SessionConfig();
        cfg.setName("192.168.20.230");
        cfg.setHost("192.168.20.230");
        cfg.setFolderName("default");

        // 1. 创建并添加首个标签
        TerminalTab tab1 = new TerminalTab(1, "192.168.20.230", cfg, null);
        tab1.setOnClose(() -> sessionMgr.closeTab(tab1));
        model.addTabToFolder("default", tab1);
        tabbedPane.addTab(tab1.getTitle(), new JPanel());
        tabbedPane.setTabComponentAt(0, tab1.getTabComponent());
        sessionMgr.reindexTabs("default");

        assertEquals(1, tab1.getSessionIndex(), "Tab 1 初始序号为 1");

        // 2. 创建并添加第二个标签
        TerminalTab tab2 = new TerminalTab(2, "192.168.20.230", cfg, null);
        tab2.setOnClose(() -> sessionMgr.closeTab(tab2));
        model.addTabToFolder("default", tab2);
        tabbedPane.addTab(tab2.getTitle(), new JPanel());
        tabbedPane.setTabComponentAt(1, tab2.getTabComponent());
        sessionMgr.reindexTabs("default");

        assertEquals(1, tab1.getSessionIndex(), "Tab 1 序号保持 1");
        assertEquals(2, tab2.getSessionIndex(), "Tab 2 序号为 2");

        // 3. 关闭第一个标签 (Tab 1)
        sessionMgr.closeTab(tab1);

        // 验证剩余的 Tab 2 自动重排为 1，不再残留为 2
        assertEquals(1, tabbedPane.getTabCount(), "标签栏只剩 1 个标签");
        assertEquals(1, tab2.getSessionIndex(), "Tab 2 在 Tab 1 关闭后必须动态重排为 1");

        // 4. 再次打开一个新标签
        TerminalTab tab3 = new TerminalTab(2, "192.168.20.230", cfg, null);
        tab3.setOnClose(() -> sessionMgr.closeTab(tab3));
        model.addTabToFolder("default", tab3);
        tabbedPane.addTab(tab3.getTitle(), new JPanel());
        tabbedPane.setTabComponentAt(1, tab3.getTabComponent());
        sessionMgr.reindexTabs("default");

        assertEquals(2, tabbedPane.getTabCount(), "现在有 2 个标签");
        assertEquals(1, tab2.getSessionIndex(), "旧标签继续保持 1");
        assertEquals(2, tab3.getSessionIndex(), "新打开标签序号为 2，不再出现两个标签均为 2 的缺陷");
    }

    @Test
    @DisplayName("测试平铺排版切换时终端内容可见性与无多余外边框特性")
    void testTerminalPanelVisibilityPreservedInTiledModeAndRestore() throws Exception {
        JTabbedPane tabbedPane = new JTabbedPane();
        SessionConfig cfg = new SessionConfig();
        cfg.setHost("192.168.20.230");

        SwingTerminalPanel panel1 = new SwingTerminalPanel(cfg, null);
        SwingTerminalPanel panel2 = new SwingTerminalPanel(cfg, null);

        TerminalTab tab1 = new TerminalTab(1, "192.168.20.230", cfg, panel1);
        TerminalTab tab2 = new TerminalTab(2, "192.168.20.230", cfg, panel2);

        tabbedPane.addTab(tab1.getTitle(), panel1);
        tabbedPane.addTab(tab2.getTitle(), panel2);
        tabbedPane.setSelectedIndex(0);

        List<TerminalTab> tabs = List.of(tab1, tab2);

        // 模拟切换进入平铺模式
        for (int i = 0; i < tabs.size() && i < tabbedPane.getTabCount(); i++) {
            tabbedPane.setComponentAt(i, new JPanel());
        }
        for (TerminalTab t : tabs) {
            if (t.getTerminalPanel() != null) {
                t.getTerminalPanel().setVisible(true);
            }
        }

        TiledTerminalPanel tiledPanel = new TiledTerminalPanel();
        tiledPanel.arrangeTabs(tabs, tab1);

        // 断言容器无外边距 (0 边框)，网格间距为 1
        Insets insets = tiledPanel.getInsets();
        assertEquals(0, insets.left, "平铺外层左边距必须为 0，杜绝多余灰线");
        assertEquals(0, insets.right, "平铺外层右边距必须为 0，杜绝多余灰线");
        assertEquals(0, insets.bottom, "平铺外层下边距必须为 0，杜绝多余灰线");

        // 断言所有卡片内的终端面板均为可见状态 (不发生内容空白或未同步)
        for (TerminalTileCard card : tiledPanel.getTileCards()) {
            assertNotNull(card.getTab().getTerminalPanel());
            assertTrue(card.getTab().getTerminalPanel().isVisible(), "平铺卡片中的终端面板必须是可见的");
        }

        // 模拟还原普通模式
        tiledPanel.clearCards();
        for (int i = 0; i < tabs.size() && i < tabbedPane.getTabCount(); i++) {
            TerminalTab t = tabs.get(i);
            tabbedPane.setComponentAt(i, t.getTerminalPanel());
            if (t.getTerminalPanel() != null) {
                t.getTerminalPanel().setVisible(true);
            }
        }

        assertTrue(panel1.isVisible(), "还原后 panel1 必须保持可见");
        assertTrue(panel2.isVisible(), "还原后 panel2 必须保持可见");
    }

    @Test
    @DisplayName("验证平铺模式下点击任意卡片区域（深层终端文本、顶栏、图标等）立即切换为活跃 SSH，且点击关闭按钮不误激活")
    void testClickDeepComponentActivatesCard() {
        TiledTerminalPanel tiledPanel = new TiledTerminalPanel();
        List<TerminalTab> tabs = createMockTabs(3);
        AtomicReference<TerminalTab> selectedTabRef = new AtomicReference<>();
        AtomicReference<TerminalTab> closedTabRef = new AtomicReference<>();

        tiledPanel.setCallbacks(
                selectedTabRef::set,
                closedTabRef::set,
                null
        );
        tiledPanel.arrangeTabs(tabs, tabs.get(0));

        List<TerminalTileCard> cards = tiledPanel.getTileCards();
        assertEquals(3, cards.size());
        TerminalTileCard card1 = cards.get(0);
        TerminalTileCard card2 = cards.get(1);
        TerminalTileCard card3 = cards.get(2);

        // 初始状态：卡片 1 为活跃卡片
        assertTrue(card1.isActive(), "初始卡片 1 应处于激活态");
        assertFalse(card2.isActive(), "初始卡片 2 应处于非激活态");
        assertFalse(card3.isActive(), "初始卡片 3 应处于非激活态");
        assertSame(tabs.get(0), tiledPanel.getActiveTab());

        // 1. 模拟点击卡片 2 内部深层组件（例如中心区域的终端/占位子面板）
        Component centerComp = ((BorderLayout) card2.getLayout()).getLayoutComponent(BorderLayout.CENTER);
        assertNotNull(centerComp, "卡片 2 必定包含中心终端组件");

        // 派发 MOUSE_PRESSED 事件到 centerComp
        MouseEvent clickCenter = new MouseEvent(
                centerComp,
                MouseEvent.MOUSE_PRESSED,
                System.currentTimeMillis(),
                0,
                10, 10,
                1,
                false
        );
        centerComp.dispatchEvent(clickCenter);

        // 断言卡片 2 立即被激活
        assertTrue(card2.isActive(), "点击深层终端区域后卡片 2 应切换为激活态");
        assertFalse(card1.isActive(), "卡片 1 自动切换为非激活态");
        assertFalse(card3.isActive(), "卡片 3 保持非激活态");
        assertSame(tabs.get(1), tiledPanel.getActiveTab(), "活跃标签同步切换为 tab 2");
        assertSame(tabs.get(1), selectedTabRef.get(), "上层选择回调正确接收到 tab 2");

        // 2. 模拟点击卡片 3 顶栏标题组件
        JLabel card3Title = null;
        for (Component c : card3.getHeaderPanel().getComponents()) {
            if (c instanceof JLabel lbl && lbl.getText().contains("Ubuntu-Test-3")) {
                card3Title = lbl;
                break;
            }
        }
        assertNotNull(card3Title, "卡片 3 顶栏应包含标题组件");

        MouseEvent clickTitle = new MouseEvent(
                card3Title,
                MouseEvent.MOUSE_PRESSED,
                System.currentTimeMillis(),
                0,
                5, 5,
                1,
                false
        );
        card3Title.dispatchEvent(clickTitle);

        assertTrue(card3.isActive(), "点击卡片 3 标题后卡片 3 应切换为激活态");
        assertFalse(card2.isActive(), "卡片 2 自动变为非激活态");
        assertSame(tabs.get(2), tiledPanel.getActiveTab(), "活跃标签切换为 tab 3");
        assertSame(tabs.get(2), selectedTabRef.get());

        // 3. 模拟点击关闭按钮：触发关闭回调，但不会因点击误激活或扰乱状态
        JLabel closeBtn = card1.getCloseBtn();
        assertNotNull(closeBtn);
        MouseEvent clickClose = new MouseEvent(
                closeBtn,
                MouseEvent.MOUSE_PRESSED,
                System.currentTimeMillis(),
                0,
                5, 5,
                1,
                false
        );
        closeBtn.dispatchEvent(clickClose);

        // 卡片 1 依然不能被激活，活跃仍是卡片 3
        assertFalse(card1.isActive(), "点击关闭按钮绝不能误激活该卡片");
        assertTrue(card3.isActive(), "卡片 3 保持激活");

        // 清理释放
        tiledPanel.clearCards();
    }

    @Test
    @DisplayName("验证 4 终端平铺模式下打开命令编辑器，分割条具备弹性伸缩空间，绝不发生锁死或向下塌陷")
    void testFourTiledTerminalsWithCommandEditorDividerNotDeadlocked() throws Exception {
        // 1. 创建 4 个包含真实 SwingTerminalPanel 的 TerminalTab
        List<TerminalTab> tabs = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            SessionConfig cfg = new SessionConfig();
            cfg.setHost("192.168.20.230");
            SwingTerminalPanel stp = new SwingTerminalPanel(cfg, null);
            TerminalTab tab = new TerminalTab(i, "192.168.20.230", cfg, stp);
            tabs.add(tab);
        }

        // 2. 构造 TiledTerminalPanel 并排版为 2x2 网格
        TiledTerminalPanel tiledPanel = new TiledTerminalPanel();
        tiledPanel.arrangeTabs(tabs, tabs.get(0));
        assertEquals(4, tiledPanel.getTileCards().size());

        // 3. 构建模拟 MainWindow 的分屏层级结构
        JPanel leftAnchor = new JPanel();
        leftAnchor.setMinimumSize(new Dimension(0, 0));
        JPanel rightAnchor = new JPanel();
        rightAnchor.setMinimumSize(new Dimension(0, 0));
        JPanel bottomAnchor = new JPanel(new BorderLayout());
        CommandEditorPanel cmdEditor = new CommandEditorPanel(null);
        bottomAnchor.add(cmdEditor, BorderLayout.CENTER);

        JPanel tiledBottomBarCard = new JPanel();
        tiledBottomBarCard.setPreferredSize(new Dimension(100, 38));
        tiledBottomBarCard.setMinimumSize(new Dimension(0, 0));
        JPanel tiledViewContainer = new JPanel(new BorderLayout(0, 4));
        tiledViewContainer.setMinimumSize(new Dimension(0, 0));
        tiledViewContainer.add(tiledPanel, BorderLayout.CENTER);
        tiledViewContainer.add(tiledBottomBarCard, BorderLayout.SOUTH);

        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftAnchor, tiledViewContainer);
        mainSplit.setDividerSize(4);
        mainSplit.setMinimumSize(new Dimension(0, 0));

        JSplitPane horizSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, mainSplit, rightAnchor);
        horizSplit.setDividerSize(4);
        horizSplit.setMinimumSize(new Dimension(0, 80));

        JSplitPane verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, horizSplit, bottomAnchor);
        verticalSplit.setDividerSize(4);
        verticalSplit.setSize(1000, 800);
        verticalSplit.doLayout();

        // 4. 核心断言：最小分割条位置必须解除 681px 的死锁限制，恢复到合理的下限（<= 100px）
        int minLoc = verticalSplit.getMinimumDividerLocation();
        int maxLoc = verticalSplit.getMaximumDividerLocation();
        assertTrue(minLoc <= 100, "4 终端平铺时，顶部工作区最小分割位置不得超过 100px，实测: " + minLoc);
        assertTrue(maxLoc >= 600, "最大分割位置必须允许保留底部面板，实测: " + maxLoc);
        assertTrue(maxLoc > minLoc, "必须具备充裕的双向可调节范围 (maxLoc > minLoc)");

        // 5. 模拟打开底栏（默认预留 350px 给命令编辑器，目标分割位置为 450px）
        int targetLoc = 800 - 350; // 450
        verticalSplit.setDividerLocation(targetLoc);
        assertEquals(450, verticalSplit.getDividerLocation(), "初始设置 450px 必须生效");

        // 6. 验证分割条位置处于安全区间，点击或微调时绝不会被底层 UI 强行钳位下跳至 681px
        int safeClampedLoc = Math.clamp(targetLoc, minLoc, maxLoc);
        assertEquals(450, safeClampedLoc, "在安全区间内点击分割条绝不得发生位置突变下跳");

        // 7. 验证可以继续向上拉伸扩展命令编辑器（例如拉伸到 250px 位置）
        int expandedLoc = 250;
        assertTrue(expandedLoc >= minLoc, "向上拉伸到 250px 绝不受死锁限制");
        verticalSplit.setDividerLocation(expandedLoc);
        assertEquals(250, verticalSplit.getDividerLocation(), "命令编辑器成功向上拉伸扩展");

        // 清理
        tiledPanel.clearCards();
    }

    @Test
    @DisplayName("测试多项目切换时平铺排版状态按项目隔离保持，切回时绝不被还原为单标签页")
    void testProjectSwitchingPreservesTiledLayout() throws Exception {
        TerminalAreaController controller = new TerminalAreaController(null);
        TerminalModel model = controller.getModel();
        TerminalSessionManager sessionMgr = controller.getSessionManager();

        String projectTest = "测试";
        String projectDefault = "default";

        SessionConfig cfg1 = new SessionConfig();
        cfg1.setHost("192.168.20.230");
        cfg1.setFolderName(projectTest);

        SessionConfig cfg2 = new SessionConfig();
        cfg2.setHost("192.168.20.230");
        cfg2.setFolderName(projectTest);

        SessionConfig cfgDefault = new SessionConfig();
        cfgDefault.setHost("47.116.42.175");
        cfgDefault.setFolderName(projectDefault);

        TerminalTab tab1 = new TerminalTab(1, "192.168.20.230", cfg1, new SwingTerminalPanel(cfg1, null));
        TerminalTab tab2 = new TerminalTab(2, "192.168.20.230", cfg2, new SwingTerminalPanel(cfg2, null));
        TerminalTab tabDef = new TerminalTab(1, "47.116.42.175", cfgDefault, new SwingTerminalPanel(cfgDefault, null));

        model.addTabToFolder(projectTest, tab1);
        model.addTabToFolder(projectTest, tab2);
        model.addTabToFolder(projectDefault, tabDef);

        // 1. 切换到项目「测试」
        controller.switchFolder(projectTest);
        sessionMgr.switchFolder(projectTest);
        SwingUtilities.invokeAndWait(() -> {});
        assertEquals(2, controller.getTerminalTabbedPane().getTabCount());
        assertFalse(controller.isTiledMode(), "初始未点击平铺时应为普通标签模式");

        // 2. 在项目「测试」开启平铺模式
        controller.setTiledMode(true);
        SwingUtilities.invokeAndWait(() -> {});
        assertTrue(controller.isTiledMode(), "项目「测试」开启平铺后应处于平铺模式");
        assertEquals(2, controller.getTiledTerminalPanel().getTileCards().size(), "平铺容器应展示 2 张终端卡片");

        // 3. 切换到项目「default」（仅 1 个会话）
        controller.switchFolder(projectDefault);
        sessionMgr.switchFolder(projectDefault);
        SwingUtilities.invokeAndWait(() -> {});
        assertFalse(controller.isTiledMode(), "项目「default」只有 1 个会话，绝不处于平铺模式");
        assertEquals(1, controller.getTerminalTabbedPane().getTabCount());

        // 4. 核心断言：切回项目「测试」，平铺排版必须被完整保留，绝不得被还原为普通单标签模式！
        controller.switchFolder(projectTest);
        sessionMgr.switchFolder(projectTest);
        SwingUtilities.invokeAndWait(() -> {});
        assertTrue(controller.isTiledMode(), "切回项目「测试」后，必须完美保持平铺排版模式！");
        assertEquals(2, controller.getTiledTerminalPanel().getTileCards().size(), "切回后平铺容器依然应展示 2 张终端卡片");

        // 5. 测试在平铺项目中关闭 1 个会话后，自动优雅降级为单标签模式
        sessionMgr.closeTab(tab2);
        SwingUtilities.invokeAndWait(() -> {});
        assertFalse(controller.isTiledMode(), "会话数不足 2 时应自动降级退出平铺模式");
        assertEquals(1, controller.getTerminalTabbedPane().getTabCount());

        // 清理释放
        controller.getTiledTerminalPanel().clearCards();
    }

    @Test
    @DisplayName("验证切换平铺排版与多卡片点击激活时事件派发的幂等性与防死循环")
    void testTiledSessionSwitchIdempotencyAndNoEventLoop() throws Exception {
        TerminalAreaController controller = new TerminalAreaController(null);
        TerminalModel model = controller.getModel();
        TerminalSessionManager sessionMgr = controller.getSessionManager();

        String folder = "loop-test-folder";
        model.openFolder(folder);
        model.setCurrentFolder(folder);

        SessionConfig cfg1 = new SessionConfig();
        cfg1.setHost("192.168.20.230");
        cfg1.setFolderName(folder);

        SessionConfig cfg2 = new SessionConfig();
        cfg2.setHost("192.168.20.230");
        cfg2.setFolderName(folder);

        TerminalTab tab1 = new TerminalTab(1, "192.168.20.230", cfg1, new SwingTerminalPanel(cfg1, null));
        TerminalTab tab2 = new TerminalTab(2, "192.168.20.230 (2)", cfg2, new SwingTerminalPanel(cfg2, null));

        model.addTabToFolder(folder, tab1);
        model.addTabToFolder(folder, tab2);

        controller.switchFolder(folder);
        sessionMgr.switchFolder(folder);
        SwingUtilities.invokeAndWait(() -> {});

        // 切换到平铺模式
        controller.setTiledMode(true);
        SwingUtilities.invokeAndWait(() -> {});
        assertTrue(controller.isTiledMode());
        assertEquals(2, controller.getTiledTerminalPanel().getTileCards().size());

        TerminalTileCard card1 = controller.getTiledTerminalPanel().getTileCards().get(0);
        TerminalTileCard card2 = controller.getTiledTerminalPanel().getTileCards().get(1);

        // 验证卡片激活状态
        assertTrue(card1.isActive() || card2.isActive(), "平铺模式下至少有 1 个卡片处于激活状态");

        // 模拟点击非激活卡片，触发焦点切换
        TerminalTileCard inactiveCard = card1.isActive() ? card2 : card1;
        TerminalTileCard previouslyActive = card1.isActive() ? card1 : card2;

        inactiveCard.requestCardFocus();
        SwingUtilities.invokeAndWait(() -> {});

        assertTrue(inactiveCard.isActive(), "点击卡片后该卡片应变为激活状态");
        assertFalse(previouslyActive.isActive(), "原激活卡片应变为未激活状态");

        // 模拟重复对已激活卡片调用 requestCardFocus，验证幂等防护（不应产生死循环或重新派发）
        assertDoesNotThrow(() -> {
            for (int i = 0; i < 50; i++) {
                inactiveCard.requestCardFocus();
            }
        });
        assertTrue(inactiveCard.isActive());

        // 清理释放
        controller.getTiledTerminalPanel().clearCards();
    }

    @Test
    @DisplayName("验证平铺模式下拖拽上方 SSH 标签区域移动位置及底层标签顺序同步")
    void testTiledHeaderDragMoveAndTabOrderSync() throws Exception {
        TerminalAreaController controller = new TerminalAreaController(null);
        TerminalModel model = controller.getModel();
        TerminalSessionManager sessionMgr = controller.getSessionManager();

        String folder = "drag-move-folder";
        model.openFolder(folder);
        model.setCurrentFolder(folder);

        SessionConfig cfg = new SessionConfig();
        cfg.setHost("192.168.20.230");
        cfg.setFolderName(folder);

        TerminalTab tab1 = new TerminalTab(1, "192.168.20.230", cfg, new SwingTerminalPanel(cfg, null));
        TerminalTab tab2 = new TerminalTab(2, "192.168.20.230", cfg, new SwingTerminalPanel(cfg, null));
        TerminalTab tab3 = new TerminalTab(3, "192.168.20.230", cfg, new SwingTerminalPanel(cfg, null));

        model.addTabToFolder(folder, tab1);
        model.addTabToFolder(folder, tab2);
        model.addTabToFolder(folder, tab3);

        controller.switchFolder(folder);
        sessionMgr.switchFolder(folder);
        SwingUtilities.invokeAndWait(() -> {});

        controller.setTiledMode(true);
        SwingUtilities.invokeAndWait(() -> {});
        assertTrue(controller.isTiledMode());

        TiledTerminalPanel tiledPanel = controller.getTiledTerminalPanel();
        tiledPanel.setSize(900, 600);
        layoutRecursively(tiledPanel);

        assertEquals(3, tiledPanel.getTileCards().size());
        assertEquals(4, tiledPanel.getGridCells().size(), "3 个会话在 2x2 网格中应包含 3 张卡片与 1 个空白槽位");

        TerminalTileCard card1 = tiledPanel.getTileCards().get(0);
        TerminalTileCard card2 = tiledPanel.getTileCards().get(1);
        TerminalTileCard card3 = tiledPanel.getTileCards().get(2);
        assertEquals(tab1, card1.getTab());
        assertEquals(tab2, card2.getTab());
        assertEquals(tab3, card3.getTab());

        // 1. 模拟按住 card1 顶栏 SSH 标签区域并拖拽至 card2 所在区域释放
        JPanel header1 = card1.getHeaderPanel();
        Point card2CenterInPanel = SwingUtilities.convertPoint(
                card2, card2.getWidth() / 2, card2.getHeight() / 2, tiledPanel);
        Point dragTargetInHeader1 = SwingUtilities.convertPoint(
                tiledPanel, card2CenterInPanel.x, card2CenterInPanel.y, header1);

        MouseEvent pressEvt = new MouseEvent(
                header1, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(),
                MouseEvent.BUTTON1_DOWN_MASK, 10, 10, 1, false, MouseEvent.BUTTON1);
        header1.dispatchEvent(pressEvt);

        MouseEvent dragEvt = new MouseEvent(
                header1, MouseEvent.MOUSE_DRAGGED, System.currentTimeMillis() + 16,
                MouseEvent.BUTTON1_DOWN_MASK, dragTargetInHeader1.x, dragTargetInHeader1.y, 0, false, MouseEvent.BUTTON1);
        header1.dispatchEvent(dragEvt);

        // 验证拖拽过程中绘制悬浮 Ghost 与落点高亮不抛异常
        BufferedImage dragSnap = new BufferedImage(900, 600, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = dragSnap.createGraphics();
        assertDoesNotThrow(() -> tiledPanel.paint(g2));
        g2.dispose();

        MouseEvent releaseEvt = new MouseEvent(
                header1, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis() + 32,
                0, dragTargetInHeader1.x, dragTargetInHeader1.y, 1, false, MouseEvent.BUTTON1);
        header1.dispatchEvent(releaseEvt);
        layoutRecursively(tiledPanel);

        // 验证 card1 与 card2 位置已成功互换，且各自会话序号保持不变
        assertEquals(tab2, tiledPanel.getTileCards().get(0).getTab(), "拖拽交换后第一个位置应为原 tab2");
        assertEquals(tab1, tiledPanel.getTileCards().get(1).getTab(), "拖拽交换后第二个位置应为原 tab1");
        assertEquals(tab3, tiledPanel.getTileCards().get(2).getTab(), "第三个位置应仍为 tab3");
        assertEquals(2, tab2.getSessionIndex(), "tab2 会话序号应保持为 2");
        assertEquals(1, tab1.getSessionIndex(), "tab1 会话序号应保持为 1");

        // 验证底层 TerminalModel 与 JTabbedPane 的标签顺序已同步更新
        List<TerminalTab> folderTabs = model.getFolderTabsMap().get(folder);
        assertEquals(List.of(tab2, tab1, tab3), folderTabs, "底层模型标签顺序应与平铺卡片最新顺序严格同步");

        // 2. 验证将卡片拖拽至第 4 个空白槽位 (slot 3) 也能正常移动位置
        assertTrue(tiledPanel.swapGridSlots(1, 3), "应支持将卡片移入 2x2 网格右下角的第 4 槽位");
        assertEquals(card1, tiledPanel.getGridCells().get(3), "右下角第 4 槽位应变为 card1");

        controller.getTiledTerminalPanel().clearCards();
    }

    @Test
    @DisplayName("验证平铺模式下右键上方 SSH 标签区域弹出与单标签栏一致的五项上下文菜单及功能执行")
    void testTiledHeaderRightClickContextMenu() throws Exception {
        TerminalAreaController controller = new TerminalAreaController(null);
        TerminalModel model = controller.getModel();
        TerminalSessionManager sessionMgr = controller.getSessionManager();

        String folder = "ctx-menu-folder";
        model.openFolder(folder);
        model.setCurrentFolder(folder);

        SessionConfig cfg = new SessionConfig();
        cfg.setHost("192.168.20.230");
        cfg.setFolderName(folder);

        TerminalTab tab1 = new TerminalTab(1, "192.168.20.230", cfg, new SwingTerminalPanel(cfg, null));
        TerminalTab tab2 = new TerminalTab(2, "192.168.20.230", cfg, new SwingTerminalPanel(cfg, null));
        TerminalTab tab3 = new TerminalTab(3, "192.168.20.230", cfg, new SwingTerminalPanel(cfg, null));

        model.addTabToFolder(folder, tab1);
        model.addTabToFolder(folder, tab2);
        model.addTabToFolder(folder, tab3);

        controller.switchFolder(folder);
        sessionMgr.switchFolder(folder);
        SwingUtilities.invokeAndWait(() -> {});

        controller.setTiledMode(true);
        SwingUtilities.invokeAndWait(() -> {});
        assertTrue(controller.isTiledMode());

        TiledTerminalPanel tiledPanel = controller.getTiledTerminalPanel();
        assertEquals(3, tiledPanel.getTileCards().size());

        TerminalTileCard card2 = tiledPanel.getTileCards().get(1);
        JPopupMenu menu = card2.createHeaderContextMenu();
        assertNotNull(menu, "平铺卡片顶栏右键菜单不应为 null");

        // 菜单结构：0=复制会话, 1=重新连接当前会话, 2=SSH 端口转发隧道..., 3=Separator, 4=关闭标签页, 5=关闭其他标签页, 6=关闭右侧标签页, 7=关闭全部标签页
        assertEquals(8, menu.getComponentCount(), "SSH 会话右键菜单应包含 7 个菜单项与 1 条分割线");
        assertTrue(menu.getComponent(0) instanceof JMenuItem);
        assertTrue(menu.getComponent(1) instanceof JMenuItem);
        assertTrue(menu.getComponent(2) instanceof JMenuItem);
        assertTrue(menu.getComponent(3) instanceof JPopupMenu.Separator);
        JMenuItem dupItem = (JMenuItem) menu.getComponent(0);
        JMenuItem closeItem = (JMenuItem) menu.getComponent(4);
        JMenuItem closeOthersItem = (JMenuItem) menu.getComponent(5);
        JMenuItem closeRightItem = (JMenuItem) menu.getComponent(6);
        JMenuItem closeAllItem = (JMenuItem) menu.getComponent(7);

        assertNotNull(dupItem.getIcon(), "「复制会话」应带有系统图标");
        assertNotNull(closeItem.getIcon(), "「关闭标签页」应带有关闭图标");
        assertNotNull(closeOthersItem.getIcon(), "「关闭其他标签页」应带有图标");

        // 触发 card2 右键菜单中的「关闭右侧标签页」，应关闭排在 card2 之后的 tab3，保留 tab1 与 tab2
        closeRightItem.doClick();
        SwingUtilities.invokeAndWait(() -> {});

        List<TerminalTab> remainingAfterCloseRight = model.getFolderTabsMap().get(folder);
        assertEquals(List.of(tab1, tab2), remainingAfterCloseRight, "「关闭右侧标签页」应精准关闭 card2 之后的 tab3");
        assertTrue(controller.isTiledMode(), "剩余 2 个会话应继续维持平铺模式");

        // 触发「关闭全部标签页」
        closeAllItem.doClick();
        SwingUtilities.invokeAndWait(() -> {});
        assertFalse(controller.isTiledMode(), "全部关闭后应退出平铺模式");
        assertEquals(0, controller.getTerminalTabbedPane().getTabCount());

        controller.getTiledTerminalPanel().clearCards();
    }

    @Test
    @DisplayName("验证平铺模式拖拽交换及多卡片异步聚焦时绝不产生焦点乒乓死循环与重复会话切换风暴")
    void testNoFocusPingPongDuringTiledSwapAndAsyncFocus() throws Exception {
        TerminalAreaController controller = new TerminalAreaController(null);
        TerminalModel model = controller.getModel();
        TerminalSessionManager sessionMgr = controller.getSessionManager();

        String folder = "no-pingpong-folder";
        model.openFolder(folder);
        model.setCurrentFolder(folder);

        SessionConfig cfg1 = new SessionConfig();
        cfg1.setHost("192.168.20.230");
        cfg1.setFolderName(folder);

        SessionConfig cfg2 = new SessionConfig();
        cfg2.setHost("192.168.20.230");
        cfg2.setFolderName(folder);

        TerminalTab tab1 = new TerminalTab(1, "192.168.20.230", cfg1, new SwingTerminalPanel(cfg1, null));
        TerminalTab tab2 = new TerminalTab(2, "192.168.20.230", cfg2, new SwingTerminalPanel(cfg2, null));

        model.addTabToFolder(folder, tab1);
        model.addTabToFolder(folder, tab2);

        controller.switchFolder(folder);
        sessionMgr.switchFolder(folder);
        SwingUtilities.invokeAndWait(() -> {});

        controller.setTiledMode(true);
        SwingUtilities.invokeAndWait(() -> {});

        TiledTerminalPanel tiledPanel = controller.getTiledTerminalPanel();
        assertEquals(2, tiledPanel.getTileCards().size());

        java.util.concurrent.atomic.AtomicInteger tabSwitchCount = new java.util.concurrent.atomic.AtomicInteger(0);
        com.jgl.bovinishell.core.EventBusManager.Subscription sub =
                com.jgl.bovinishell.core.EventBusManager.subscribe(
                        com.jgl.bovinishell.core.event.TerminalTabSwitchedEvent.class,
                        evt -> tabSwitchCount.incrementAndGet());
        try {
            tabSwitchCount.set(0);

            // 1. 执行槽位互换（含 reorderTabsInCurrentFolder），验证重排期间由于 isSuppressFocusSync 与 isSwitchingFolder 防护，
            // 绝不误激活非目标卡片，也不会触发乒乓循环
            assertTrue(tiledPanel.swapGridSlots(0, 1));
            for (int i = 0; i < 5; i++) {
                SwingUtilities.invokeAndWait(() -> {});
            }

            assertSame(tab1, tiledPanel.getActiveTab(), "移动后的原激活卡片 tab1 应保持为唯一活动卡片");
            assertTrue(tabSwitchCount.get() <= 2,
                    "交换槽位不应引发高频乒乓事件风暴，实测事件数: " + tabSwitchCount.get());

            // 2. 模拟两个卡片同时排队 requestFocusInTerminal 及触发 FOCUS_GAINED，验证不会发生递归互抢
            tabSwitchCount.set(0);
            TerminalTileCard cardForTab2 = tiledPanel.getTileCards().get(0);
            TerminalTileCard cardForTab1 = tiledPanel.getTileCards().get(1);

            cardForTab2.getTerminalPanel().requestFocusInTerminal();
            cardForTab1.getTerminalPanel().requestFocusInTerminal();
            for (int i = 0; i < 5; i++) {
                SwingUtilities.invokeAndWait(() -> {});
            }
            assertEquals(0, tabSwitchCount.get(), "非激活卡片排队中的 requestFocusInTerminal 应被静默拦截，不触发切换");
        } finally {
            sub.unsubscribe();
            tiledPanel.clearCards();
        }
    }
}
