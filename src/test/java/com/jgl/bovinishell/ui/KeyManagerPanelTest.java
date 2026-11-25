package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.repository.KeyRepository;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

public class KeyManagerPanelTest {

    @BeforeAll
    static void setUp() {
        try {
            FlatMacDarkLaf.setup();
        } catch (Throwable ignored) {
        }
    }

    private static class InMemoryKeyRepository implements KeyRepository {
        private List<KeyConfig> list = new ArrayList<>();

        public InMemoryKeyRepository(List<KeyConfig> initial) {
            if (initial != null) {
                this.list.addAll(initial);
            }
        }

        @Override
        public List<KeyConfig> findAll() {
            return new ArrayList<>(list);
        }

        @Override
        public java.util.Optional<KeyConfig> findByName(String name) {
            return list.stream().filter(k -> name.equals(k.getName())).findFirst();
        }

        @Override
        public void saveAll(List<KeyConfig> keys) {
            this.list = new ArrayList<>(keys);
        }

        @Override
        public void addKey(KeyConfig key) {
            this.list.add(key);
        }

        @Override
        public void removeKey(KeyConfig key) {
            this.list.remove(key);
        }

        @Override
        public void removeKeyByNameOrPath(String nameOrPath) {
            this.list.removeIf(k -> nameOrPath.equals(k.getName()) || nameOrPath.equals(k.getPath()));
        }

        @Override
        public void clearAll() {
            this.list.clear();
        }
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
    @DisplayName("验证 KeyManagerPanel 嵌入式侧边栏组件初始化与核心规范")
    void testKeyManagerPanelInitializationAndComponents() {
        KeyManagerPanel panel = new KeyManagerPanel(new InMemoryKeyRepository(List.of()));
        panel.setSize(280, 500);

        // 1. 验证标题栏组件
        JLabel titleLabel = panel.getTitleLabel();
        assertNotNull(titleLabel);
        assertEquals(I18nUtils.getString(I18nKeys.KEYMANAGER_TITLE), titleLabel.getText());

        JLabel countBadgeLabel = panel.getCountBadgeLabel();
        assertNotNull(countBadgeLabel);
        assertTrue(countBadgeLabel.getText().contains("0"));

        JButton closeBtn = panel.getCloseBtn();
        assertNotNull(closeBtn);
        assertEquals("toolBarButton", closeBtn.getClientProperty("JButton.buttonType"));
        assertEquals(Cursor.HAND_CURSOR, closeBtn.getCursor().getType());

        // 2. 验证搜索输入框
        JTextField searchField = panel.getSearchField();
        assertNotNull(searchField);
        assertEquals(Boolean.TRUE, searchField.getClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON));
        assertNotNull(searchField.getClientProperty(FlatClientProperties.STYLE));
        assertTrue(searchField.getClientProperty(FlatClientProperties.STYLE).toString().contains("arc: " + ThemeUtils.getCardArc()));

        // 3. 验证密钥表格与视口透明度（支持壁纸穿透，无黑块遮挡）
        JTable keyTable = panel.getKeyTable();
        assertNotNull(keyTable);
        assertFalse(keyTable.isOpaque(), "表格本身必须设为透明");
        assertFalse(panel.getTableScrollPane().isOpaque(), "表格滚动面板必须设为透明");
        assertFalse(panel.getTableScrollPane().getViewport().isOpaque(), "表格视口必须设为透明");
        if (panel.getTableScrollPane().getColumnHeader() != null) {
            assertFalse(panel.getTableScrollPane().getColumnHeader().isOpaque(), "表格表头视口必须透明");
        }
        assertEquals(2, keyTable.getColumnCount(), "必须包含名称和路径两列");
        assertEquals(28, keyTable.getRowHeight(), "紧凑行高规范为 28px");
        assertFalse(keyTable.getShowHorizontalLines(), "数据行不应绘制额外水平分割线（与编排引擎保持一致）");
        assertFalse(keyTable.getShowVerticalLines(), "数据行不应绘制垂直分割线");
        assertEquals(0, keyTable.getIntercellSpacing().height, "数据行垂直间距应为 0");
        assertEquals(ListSelectionModel.SINGLE_SELECTION, keyTable.getSelectionModel().getSelectionMode());

        // 4. 验证公钥预览区
        JTextArea pubArea = panel.getPublicKeyArea();
        assertNotNull(pubArea);
        assertFalse(pubArea.isEditable(), "公钥展示区应为只读");
        assertTrue(pubArea.getLineWrap(), "公钥展示区应自动换行");
        assertFalse(pubArea.isOpaque(), "公钥展示区应透明");

        // 5. 验证操作按钮栏 (4个操作按钮全为 toolBarButton 且具备手型光标)
        JButton importBtn = panel.getImportBtn();
        JButton generateBtn = panel.getGenerateBtn();
        JButton copyPubBtn = panel.getCopyPubBtn();
        JButton removeBtn = panel.getRemoveBtn();

        assertNotNull(importBtn);
        assertNotNull(generateBtn);
        assertNotNull(copyPubBtn);
        assertNotNull(removeBtn);

        assertEquals("toolBarButton", importBtn.getClientProperty("JButton.buttonType"));
        assertEquals("toolBarButton", generateBtn.getClientProperty("JButton.buttonType"));
        assertEquals("toolBarButton", copyPubBtn.getClientProperty("JButton.buttonType"));
        assertEquals("toolBarButton", removeBtn.getClientProperty("JButton.buttonType"));

        assertEquals(Cursor.HAND_CURSOR, importBtn.getCursor().getType());
        assertEquals(Cursor.HAND_CURSOR, generateBtn.getCursor().getType());
        assertEquals(Cursor.HAND_CURSOR, copyPubBtn.getCursor().getType());
        assertEquals(Cursor.HAND_CURSOR, removeBtn.getCursor().getType());

        // 空列表状态下复制和移除应禁用
        assertFalse(copyPubBtn.isEnabled(), "无选中密钥时复制按钮应禁用");
        assertFalse(removeBtn.isEnabled(), "无选中密钥时移除按钮应禁用");
    }

    @Test
    @DisplayName("验证 KeyManagerPanel 数据加载、选中状态与搜索过滤能力")
    void testKeyManagerPanelDataAndFiltering() {
        KeyConfig k1 = new KeyConfig();
        k1.setName("prod-server");
        k1.setPath("/Users/test/.ssh/id_rsa_prod");

        KeyConfig k2 = new KeyConfig();
        k2.setName("bastion-gateway");
        k2.setPath("/Users/test/.ssh/id_ed25519_bastion");

        KeyConfig k3 = new KeyConfig();
        k3.setName("staging-node");
        k3.setPath("/Users/test/.ssh/id_ecdsa_staging");

        InMemoryKeyRepository repo = new InMemoryKeyRepository(List.of(k1, k2, k3));
        KeyManagerPanel panel = new KeyManagerPanel(repo);

        assertEquals(3, panel.getCurrentDisplayList().size());
        assertEquals(3, panel.getKeyTable().getRowCount());
        assertTrue(panel.getCountBadgeLabel().getText().contains("3"));
        assertFalse(panel.getCopyPubBtn().isEnabled(), "初始未点击选中行时复制按钮应处于禁用状态");
        assertFalse(panel.getRemoveBtn().isEnabled(), "初始未点击选中行时移除按钮应处于禁用状态");

        // 点击选中第一行后启用操作按钮
        panel.getKeyTable().setRowSelectionInterval(0, 0);
        assertTrue(panel.getCopyPubBtn().isEnabled(), "点击选中第一行后复制按钮应处于启用状态");
        assertTrue(panel.getRemoveBtn().isEnabled(), "点击选中第一行后移除按钮应处于启用状态");

        // 搜索过滤：输入 "bastion"
        panel.getSearchField().setText("bastion");
        assertEquals(1, panel.getCurrentDisplayList().size());
        assertEquals(1, panel.getKeyTable().getRowCount());
        assertEquals("bastion-gateway", panel.getCurrentDisplayList().get(0).getName());

        // 搜索过滤：路径关键字 "staging"
        panel.getSearchField().setText("staging");
        assertEquals(1, panel.getCurrentDisplayList().size());
        assertEquals("staging-node", panel.getCurrentDisplayList().get(0).getName());

        // 搜索重置
        panel.getSearchField().setText("");
        assertEquals(3, panel.getCurrentDisplayList().size());
        assertEquals(3, panel.getKeyTable().getRowCount());
    }

    @Test
    @DisplayName("验证 KeyManagerPanel 公钥文件内容解析展示")
    void testPublicKeyDisplayFromFile() throws Exception {
        Path tempPriv = Files.createTempFile("test_key_", "");
        Path tempPub = Path.of(tempPriv.toString() + ".pub");
        String fakePubKey = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIGoV1234567890abcdef user@test";
        Files.writeString(tempPub, fakePubKey);

        try {
            KeyConfig key = new KeyConfig();
            key.setName("my-test-key");
            key.setPath(tempPriv.toString());

            InMemoryKeyRepository repo = new InMemoryKeyRepository(List.of(key));
            KeyManagerPanel panel = new KeyManagerPanel(repo);

            panel.getKeyTable().setRowSelectionInterval(0, 0);
            assertEquals(fakePubKey, panel.getPublicKeyArea().getText().trim());
        } finally {
            Files.deleteIfExists(tempPriv);
            Files.deleteIfExists(tempPub);
        }
    }

    @Test
    @DisplayName("验证关闭按钮触发 ToggleToolWindowEvent('KeyManager') 事件")
    void testCloseButtonTogglesKeyManager() throws Exception {
        KeyManagerPanel panel = new KeyManagerPanel(new InMemoryKeyRepository(List.of()));
        AtomicBoolean eventFired = new AtomicBoolean(false);

        EventBusManager.Subscription sub = EventBusManager.subscribe(ToggleToolWindowEvent.class, event -> {
            if ("KeyManager".equals(event.getToolWindowId())) {
                eventFired.set(true);
            }
        }, EventBusManager.ThreadMode.BACKGROUND);

        try {
            panel.getCloseBtn().doClick();
            assertTrue(eventFired.get(), "点击关闭按钮应触发 ToggleToolWindowEvent('KeyManager')");
        } finally {
            sub.unsubscribe();
        }
    }

    @Test
    @DisplayName("验证 KeyManagerPanel 在右侧栏尺寸下的离屏渲染与无黑块渲染快照")
    void testWallpaperRenderingSnapshot() throws Exception {
        KeyConfig k1 = new KeyConfig();
        k1.setName("测试密钥");
        k1.setPath("/Users/hhuangjjingccheng/Desktop/k8s/miyao.pem");

        KeyManagerPanel panel = new KeyManagerPanel(new InMemoryKeyRepository(List.of(k1)));
        panel.setSize(280, 520);
        layoutRecursively(panel);

        BufferedImage img = new BufferedImage(280, 520, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        panel.paint(g2);
        g2.dispose();

        File outFile = new File("target/key_manager_panel_snapshot.png");
        outFile.getParentFile().mkdirs();
        ImageIO.write(img, "png", outFile);
        assertTrue(outFile.exists() && outFile.length() > 0, "快照文件生成成功且内容有效");
    }
}
