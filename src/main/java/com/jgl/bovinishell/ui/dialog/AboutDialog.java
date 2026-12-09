package com.jgl.bovinishell.ui.dialog;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.beans.Beans;

/**
 * 现代化关于与第三方开源许可证声明对话框 (AboutDialog)
 * <p>
 * 展示 BoviniShell 品牌信息、软件版本、版权声明以及完整的第三方开源软件许可证 (Third-Party Licenses)。
 */
public class AboutDialog extends JDialog {

    private static final int DIALOG_WIDTH = 620;
    private static final int DIALOG_HEIGHT = 520;
    private static final float TITLE_FONT_SIZE = 26f;
    private static final float TEXT_FONT_SIZE = 13f;
    private static final float CODE_FONT_SIZE = 11.5f;

    private JLabel titleLabel;
    private JLabel versionLabel;
    private JLabel copyrightLabel;
    private JLabel licenseHeaderLabel;
    private JTextArea licenseTextArea;
    private JScrollPane licenseScrollPane;
    private JButton closeButton;

    public AboutDialog() {
        this(null);
    }

    public AboutDialog(Window owner) {
        super(WindowUtils.resolveDialogOwner(owner), I18nUtils.getString(I18nKeys.ABOUT_TITLE), ModalityType.APPLICATION_MODAL);
        initComponents();
        if (!Beans.isDesignTime()) {
            initData();
            initEvents();
        }
    }

    /**
     * 初始化 UI 布局组件
     */
    private void initComponents() {
        setSize(DIALOG_WIDTH, DIALOG_HEIGHT);
        setResizable(false);
        setLocationRelativeTo(getOwner());
        WindowUtils.installEscapeCloseOperation(this);
        getContentPane().setLayout(new BorderLayout());

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        JPanel mainPanel = new JPanel(new BorderLayout());
        mainPanel.setOpaque(false);
        mainPanel.setBackground(cardBg);
        mainPanel.setBorder(new EmptyBorder(24, 28, 20, 28));

        // 顶部与中部内容容器
        JPanel contentPanel = new JPanel(new GridBagLayout());
        contentPanel.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;

        // 1. 大标题 BoviniShell
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.insets = new Insets(0, 15, 8, 0);
        titleLabel = new JLabel("BoviniShell");
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, TITLE_FONT_SIZE));
        contentPanel.add(titleLabel, gbc);

        // 2. 版本号 Version: 1.0.0
        gbc.gridy = 1;
        gbc.insets = new Insets(2, 15, 4, 0);
        versionLabel = new JLabel(I18nUtils.getString(I18nKeys.ABOUT_VERSION, AppConstants.APP_VERSION));
        versionLabel.setFont(FontUtils.getUIFont(Font.PLAIN, TEXT_FONT_SIZE));
        contentPanel.add(versionLabel, gbc);

        // 3. 版权信息 Copyright © 2026. All rights reserved.
        gbc.gridy = 2;
        gbc.insets = new Insets(2, 15, 18, 0);
        copyrightLabel = new JLabel("Copyright © 2026. All rights reserved.");
        copyrightLabel.setFont(FontUtils.getUIFont(Font.PLAIN, TEXT_FONT_SIZE));
        contentPanel.add(copyrightLabel, gbc);

        // 4. 开源声明小标题 Third-Party Open Source Licenses:
        gbc.gridy = 3;
        gbc.insets = new Insets(4, 15, 8, 0);
        licenseHeaderLabel = new JLabel(I18nUtils.getString(I18nKeys.ABOUT_LICENSES_HEADER));
        licenseHeaderLabel.setFont(FontUtils.getUIFont(Font.PLAIN, TEXT_FONT_SIZE));
        contentPanel.add(licenseHeaderLabel, gbc);

        // 5. 开源许可协议多行文本滚动框
        gbc.gridy = 4;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        gbc.insets = new Insets(0, 0, 12, 0);

        licenseTextArea = new JTextArea();
        licenseTextArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, CODE_FONT_SIZE));
        licenseTextArea.setEditable(false);
        licenseTextArea.setOpaque(false);
        licenseTextArea.setLineWrap(true);
        licenseTextArea.setWrapStyleWord(true);
        licenseTextArea.setMargin(new Insets(10, 12, 10, 12));

        licenseScrollPane = new JScrollPane(licenseTextArea) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    if (hasWp) {
                        g2.setColor(ThemeUtils.getGlassCardBackground());
                        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    }
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        licenseScrollPane.setOpaque(false);
        licenseScrollPane.getViewport().setOpaque(false);
        licenseScrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        licenseScrollPane.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true),
                new EmptyBorder(2, 2, 2, 2)
        ));
        ScrollBarUtils.applyIdeaScrollBar(licenseScrollPane);
        contentPanel.add(licenseScrollPane, gbc);

        mainPanel.add(contentPanel, BorderLayout.CENTER);

        // 底部关闭按钮栏
        JPanel bottomBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        bottomBar.setOpaque(false);

        closeButton = new JButton(I18nUtils.getString(I18nKeys.ABOUT_CLOSE));
        closeButton.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        closeButton.setPreferredSize(new Dimension(84, 30));
        closeButton.setFocusable(false);
        bottomBar.add(closeButton);

        mainPanel.add(bottomBar, BorderLayout.SOUTH);

        getContentPane().add(mainPanel, BorderLayout.CENTER);
        DialogWallpaperSupport.install(this);
    }

    /**
     * 数据填充
     */
    private void initData() {
        licenseTextArea.setText(AppConstants.THIRD_PARTY_LICENSES);
        licenseTextArea.setCaretPosition(0);
    }

    /**
     * 事件监听绑定
     */
    private void initEvents() {
        closeButton.addActionListener(e -> dispose());
    }

    /**
     * 打开关于弹窗静态便捷方法
     */
    public static void showDialog(Window owner) {
        AboutDialog dialog = new AboutDialog(owner);
        dialog.setVisible(true);
    }
}
