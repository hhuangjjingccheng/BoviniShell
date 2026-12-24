package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.repository.CommandRepository;
import com.jgl.bovinishell.repository.impl.JsonCommandRepository;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BadgeAndWelcomeButtonVisualTest {

    @TempDir
    Path tempDir;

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
        // 本用例断言深色主题下的浅色半透明卡片样式，显式固定深色主题，避免受其他用例遗留的主题状态影响
        ThemeUtils.setCurrentThemeOverride(AppConstants.THEME_DARK);
    }

    @AfterEach
    void tearDown() {
        ThemeUtils.resetThemeOverride();
    }

    @Test
    @DisplayName("验证终端欢迎页新建会话按钮和命令编辑器徽标按钮均为非实心浅色半透明卡片样式")
    void testButtonsCardStyleAndTransparency() throws Exception {
        Injector injector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bindConstant().annotatedWith(Names.named("app.data.dir")).to(tempDir.toString());
                bind(EventBusManager.class).asEagerSingleton();
                bind(DataStorageService.class).to(JsonFileDataStorageService.class).asEagerSingleton();
                bind(CommandRepository.class).to(JsonCommandRepository.class).asEagerSingleton();
            }
        });

        CommandRepository repository = injector.getInstance(CommandRepository.class);
        CommandEditorPanel editorPanel = new CommandEditorPanel();
        editorPanel.setRepository(repository);
        editorPanel.reloadData();
        editorPanel.setSize(400, 300);
        editorPanel.doLayout();

        List<JButton> badges = editorPanel.getBadgeButtonList();
        assertNotNull(badges);
        assertFalse(badges.isEmpty(), "应有命令徽标按钮");

        JButton badge0 = badges.get(0); // 选中态
        JButton badge1 = badges.get(1); // 未选中态

        // 验证非实心背景设置
        assertFalse(badge0.isOpaque(), "命令徽标按钮应为非不透明 setOpaque(false)");
        assertFalse(badge1.isOpaque(), "命令徽标按钮应为非不透明 setOpaque(false)");

        // 渲染测试命令编辑器徽标区域
        BufferedImage badgeImg = new BufferedImage(300, 80, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gBadge = badgeImg.createGraphics();
        // 绘制彩色背景模拟壁纸
        gBadge.setColor(new Color(25, 45, 80));
        gBadge.fillRect(0, 0, 300, 80);

        badge0.setBounds(10, 10, 80, 28);
        badge0.paint(gBadge.create(10, 10, 80, 28));

        badge1.setBounds(100, 10, 80, 28);
        badge1.paint(gBadge.create(100, 10, 80, 28));
        gBadge.dispose();

        // 验证未选中徽标背景没有覆盖为暗黑实心，而是透出了底层模拟壁纸
        Color sampledBadge1 = new Color(badgeImg.getRGB(120, 24), true);
        assertTrue(sampledBadge1.getBlue() > 60, "徽标按钮背景应半透明透出底层壁纸蓝色分量，实际为: " + sampledBadge1);

        // 验证终端欢迎页按钮
        TerminalAreaController tac = new TerminalAreaController(null);
        tac.showWelcomeView();
        java.lang.reflect.Field field = TerminalAreaController.class.getDeclaredField("welcomeView");
        field.setAccessible(true);
        JPanel welcomeView = (JPanel) field.get(tac);
        assertNotNull(welcomeView);
        welcomeView.setSize(600, 400);
        welcomeView.doLayout();

        JButton newSessionBtn = (JButton) welcomeView.getComponent(1);
        assertNotNull(newSessionBtn);
        assertFalse(newSessionBtn.isOpaque(), "新建会话按钮应为非不透明 setOpaque(false)");

        BufferedImage welcomeImg = new BufferedImage(300, 80, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gWel = welcomeImg.createGraphics();
        gWel.setColor(new Color(40, 30, 70));
        gWel.fillRect(0, 0, 300, 80);
        newSessionBtn.setBounds(10, 10, 200, 40);
        newSessionBtn.paint(gWel.create(10, 10, 200, 40));
        gWel.dispose();

        Color sampledNewSession = new Color(welcomeImg.getRGB(50, 30), true);
        assertTrue(sampledNewSession.getBlue() > 50, "新建会话按钮应半透明透出底层壁纸蓝色分量，实际为: " + sampledNewSession);

        // 保存离屏渲染快照至临时目录
        File snapshotFile = tempDir.resolve("light_card_button_snapshot.png").toFile();
        if (snapshotFile.getParentFile() != null) {
            snapshotFile.getParentFile().mkdirs();
        }
        BufferedImage combined = new BufferedImage(320, 180, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gComb = combined.createGraphics();
        gComb.setColor(new Color(20, 22, 28));
        gComb.fillRect(0, 0, 320, 180);
        gComb.drawImage(badgeImg, 10, 10, null);
        gComb.drawImage(welcomeImg, 10, 95, null);
        gComb.dispose();
        ImageIO.write(combined, "png", snapshotFile);
        assertTrue(snapshotFile.exists(), "应成功生成视觉效果快照文件");
    }
}
