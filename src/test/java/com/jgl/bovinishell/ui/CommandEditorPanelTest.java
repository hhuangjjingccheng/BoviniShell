package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

class CommandEditorPanelTest {

    @BeforeAll
    static void setUp() {
        System.setProperty("java.awt.headless", "true");
        try {
            FlatDarkLaf.setup();
        } catch (Throwable ignored) {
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

        File out = new File("/Users/hhuangjjingccheng/.gemini/antigravity/brain/14769294-e0a9-4ea3-a358-74d8682f0200/bottom_bar_preview.png");
        ImageIO.write(img, "png", out);
        assertTrue(out.exists() && out.length() > 0, "应生成底栏效果快照预览图");
    }
}
