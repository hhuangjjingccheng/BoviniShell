package com.jgl.bovinishell.ui.dialog.settings;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.WrapLayout;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.IconUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 外观设置 - SVG 图标颜色自定义区块 (IconColorSettingsSection)
 * <p>
 * 提供两层 SVG 矢量图标颜色自定义能力：
 * 1. 全局图标 RGB 颜色（支持拾色器、Hex 展示、R/G/B 精确微调、快捷预设与一键恢复跟随主题默认）；
 * 2. 全量 60 个独立 SVG 矢量图标实时检索、分类筛选与单图标独立着色（单图标自定义优先级高于全局色）。
 */
public class IconColorSettingsSection {
    private static final Color[] PRESET_COLORS = {
            new Color(0xFF, 0xFF, 0xFF), // 纯白
            new Color(0x6C, 0x70, 0x7E), // 柔和灰
            new Color(0x35, 0x74, 0xF0), // 极客蓝
            new Color(0x30, 0xD1, 0x58), // 翡翠绿
            new Color(0xF5, 0x9E, 0x0B), // 琥珀金
            new Color(0xEF, 0x44, 0x44), // 珊瑚红
            new Color(0xA8, 0x55, 0xF7)  // 紫罗兰
    };

    private final Component dialogOwner;
    private final Supplier<Boolean> isDarkPreviewSupplier;
    private final Runnable livePreviewChangedCallback;

    private String currentGlobalIconColorHex = "";
    private final Map<String, String> currentCustomIconColors = new LinkedHashMap<>();
    private boolean suppressSync = false;

    private JButton globalIconColorBtn;
    private JLabel globalIconColorHexLabel;
    private JSpinner globalIconRSpinner;
    private JSpinner globalIconGSpinner;
    private JSpinner globalIconBSpinner;
    private JButton resetDefaultBtn;

    private JTextField gallerySearchField;
    private DropdownSelectButton<String> galleryCategoryBtn;
    private JLabel galleryHintLabel;
    private JPanel galleryGridPanel;
    private JPanel galleryCardPanel;
    private final List<IconTileButton> allIconTiles = new ArrayList<>();

    public IconColorSettingsSection(Component dialogOwner,
                                    Supplier<Boolean> isDarkPreviewSupplier,
                                    Runnable livePreviewChangedCallback) {
        this.dialogOwner = dialogOwner;
        this.isDarkPreviewSupplier = isDarkPreviewSupplier != null ? isDarkPreviewSupplier : ThemeUtils::isDark;
        this.livePreviewChangedCallback = livePreviewChangedCallback;
    }

    /**
     * 将「SVG 图标颜色自定义」表单控件挂载到外观面板的 GridBagLayout 中，保持严格列对齐。
     */
    public void appendToForm(JPanel form,
                             int startRow,
                             int standardFieldWidth,
                             Function<String, JLabel> formLabelFactory,
                             Function<Integer, JSpinner> rgbSpinnerFactory,
                             JComponent separatorComponent) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = startRow;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(16, 0, 6, 0);
        form.add(separatorComponent, gbc);

        // 1. 全局图标 RGB 颜色行（与四边 RGB / 选中 RGB 严格对齐）
        gbc.gridy = startRow + 1;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(4, 0, 4, 12);
        form.add(formLabelFactory.apply(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_ICON_COLOR)), gbc);

        gbc.gridx = 1;
        JPanel rgbRow = new JPanel(new BorderLayout(8, 0));
        rgbRow.setOpaque(false);
        rgbRow.setPreferredSize(new Dimension(standardFieldWidth, 26));
        rgbRow.setMinimumSize(new Dimension(standardFieldWidth, 26));
        rgbRow.setMaximumSize(new Dimension(standardFieldWidth, 26));

        Color initColor = resolveEffectiveGlobalPreviewColor();
        globalIconColorBtn = new JButton() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color c = resolveEffectiveGlobalPreviewColor();
                    int w = getWidth();
                    int h = getHeight();
                    int size = Math.min(w, h);
                    int x = (w - size) / 2;
                    int y = (h - size) / 2;
                    g2.setColor(c);
                    g2.fillRoundRect(x + 1, y + 1, size - 2, size - 2, 4, 4);
                    g2.setColor(new Color(255, 255, 255, 45));
                    g2.drawRoundRect(x + 1, y + 1, size - 3, size - 3, 4, 4);
                    g2.setColor(new Color(0, 0, 0, 80));
                    g2.drawRoundRect(x, y, size - 1, size - 1, 4, 4);
                } finally {
                    g2.dispose();
                }
            }
        };
        globalIconColorBtn.setContentAreaFilled(false);
        globalIconColorBtn.setBorderPainted(false);
        globalIconColorBtn.setFocusPainted(false);
        globalIconColorBtn.setOpaque(false);
        Dimension swatchSize = new Dimension(26, 26);
        globalIconColorBtn.setPreferredSize(swatchSize);
        globalIconColorBtn.setMinimumSize(swatchSize);
        globalIconColorBtn.setMaximumSize(swatchSize);
        globalIconColorBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        globalIconColorBtn.setFocusable(false);
        globalIconColorBtn.setToolTipText(I18nUtils.getString(I18nKeys.SETTINGS_ICON_COLOR_CHOOSER_TITLE));
        globalIconColorBtn.addActionListener(e -> {
            Color initial = resolveEffectiveGlobalPreviewColor();
            Color chosen = JColorChooser.showDialog(dialogOwner,
                    I18nUtils.getString(I18nKeys.SETTINGS_ICON_COLOR_CHOOSER_TITLE), initial);
            if (chosen != null) {
                setGlobalIconColorHex(toHex(chosen), true);
            }
        });

        globalIconColorHexLabel = new JLabel(toHex(initColor));
        globalIconColorHexLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        globalIconColorHexLabel.setHorizontalAlignment(SwingConstants.CENTER);
        globalIconColorHexLabel.setPreferredSize(new Dimension(64, 26));

        JPanel leftBox = new JPanel();
        leftBox.setLayout(new BoxLayout(leftBox, BoxLayout.X_AXIS));
        leftBox.setOpaque(false);
        leftBox.add(globalIconColorBtn);
        leftBox.add(Box.createHorizontalStrut(6));
        leftBox.add(globalIconColorHexLabel);

        globalIconRSpinner = rgbSpinnerFactory.apply(initColor.getRed());
        globalIconGSpinner = rgbSpinnerFactory.apply(initColor.getGreen());
        globalIconBSpinner = rgbSpinnerFactory.apply(initColor.getBlue());

        javax.swing.event.ChangeListener rgbListener = e -> {
            if (suppressSync) {
                return;
            }
            int r = ((Number) globalIconRSpinner.getValue()).intValue();
            int gVal = ((Number) globalIconGSpinner.getValue()).intValue();
            int b = ((Number) globalIconBSpinner.getValue()).intValue();
            setGlobalIconColorHex(String.format("#%02X%02X%02X", r, gVal, b), true);
        };
        globalIconRSpinner.addChangeListener(rgbListener);
        globalIconGSpinner.addChangeListener(rgbListener);
        globalIconBSpinner.addChangeListener(rgbListener);

        JPanel rgbInputsPanel = new JPanel(new GridLayout(1, 3, 6, 0));
        rgbInputsPanel.setOpaque(false);
        rgbInputsPanel.add(createLabeledSpinner("R:", globalIconRSpinner));
        rgbInputsPanel.add(createLabeledSpinner("G:", globalIconGSpinner));
        rgbInputsPanel.add(createLabeledSpinner("B:", globalIconBSpinner));

        rgbRow.add(leftBox, BorderLayout.WEST);
        rgbRow.add(rgbInputsPanel, BorderLayout.CENTER);
        form.add(rgbRow, gbc);

        // 2. 快捷色板 + 恢复主题默认按钮行
        gbc.gridx = 1;
        gbc.gridy = startRow + 2;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(2, 0, 6, 12);

        JPanel presetRow = new JPanel(new BorderLayout(8, 0));
        presetRow.setOpaque(false);
        presetRow.setPreferredSize(new Dimension(standardFieldWidth, 26));
        presetRow.setMinimumSize(new Dimension(standardFieldWidth, 26));
        presetRow.setMaximumSize(new Dimension(standardFieldWidth, 26));

        JPanel swatchesPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        swatchesPanel.setOpaque(false);
        for (Color preset : PRESET_COLORS) {
            swatchesPanel.add(createPresetDotButton(preset));
        }

        resetDefaultBtn = new JButton(I18nUtils.getString(I18nKeys.SETTINGS_BTN_ICON_COLOR_RESET));
        resetDefaultBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        resetDefaultBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,8,2,8;");
        resetDefaultBtn.setFocusable(false);
        resetDefaultBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        resetDefaultBtn.setToolTipText(I18nUtils.getString(I18nKeys.SETTINGS_ICON_GALLERY_FOLLOW_DEFAULT));
        resetDefaultBtn.addActionListener(e -> resetDefaults());

        presetRow.add(swatchesPanel, BorderLayout.CENTER);
        presetRow.add(resetDefaultBtn, BorderLayout.EAST);
        form.add(presetRow, gbc);

        // 3. 全量 60 个独立 SVG 矢量图标实时预览与单图标定制画廊卡片
        gbc.gridx = 0;
        gbc.gridy = startRow + 3;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 12);
        galleryCardPanel = createSvgIconGalleryCard();
        form.add(galleryCardPanel, gbc);
    }

    private JPanel createLabeledSpinner(String labelText, JSpinner spinner) {
        JLabel label = new JLabel(labelText);
        label.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        JPanel p = new JPanel(new BorderLayout(2, 0));
        p.setOpaque(false);
        p.add(label, BorderLayout.WEST);
        p.add(spinner, BorderLayout.CENTER);
        return p;
    }

    private JButton createPresetDotButton(Color color) {
        JButton dot = new JButton() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int size = Math.min(getWidth(), getHeight());
                    int x = (getWidth() - size) / 2;
                    int y = (getHeight() - size) / 2;
                    g2.setColor(color);
                    g2.fillOval(x + 1, y + 1, size - 2, size - 2);
                    g2.setColor(new Color(0, 0, 0, 95));
                    g2.drawOval(x + 1, y + 1, size - 3, size - 3);
                } finally {
                    g2.dispose();
                }
            }
        };
        dot.setContentAreaFilled(false);
        dot.setBorderPainted(false);
        dot.setFocusPainted(false);
        dot.setOpaque(false);
        Dimension d = new Dimension(18, 18);
        dot.setPreferredSize(d);
        dot.setMinimumSize(d);
        dot.setMaximumSize(d);
        dot.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        dot.setFocusable(false);
        dot.setToolTipText(toHex(color));
        dot.addActionListener(e -> setGlobalIconColorHex(toHex(color), true));
        return dot;
    }

    private JPanel createSvgIconGalleryCard() {
        JPanel card = new JPanel(new BorderLayout(0, 6)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean dark = isPreviewDark();
                    g2.setColor(dark ? new Color(28, 30, 34) : new Color(246, 247, 249));
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    g2.setColor(ThemeUtils.getHeaderSeparatorColor());
                    g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 8, 8);
                } finally {
                    g2.dispose();
                }
            }
        };
        card.setOpaque(false);
        card.setBorder(new EmptyBorder(8, 10, 8, 10));

        // 顶部工具栏：搜索框 + 分类筛选
        JPanel topBar = new JPanel(new BorderLayout(8, 0));
        topBar.setOpaque(false);

        gallerySearchField = new JTextField();
        gallerySearchField.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        gallerySearchField.setPreferredSize(new Dimension(200, 26));
        gallerySearchField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT,
                I18nUtils.getString(I18nKeys.SETTINGS_ICON_GALLERY_SEARCH_PLACEHOLDER));
        gallerySearchField.putClientProperty("JTextField.showClearButton", true);
        gallerySearchField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        gallerySearchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                rebuildVisibleGalleryTiles();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                rebuildVisibleGalleryTiles();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                rebuildVisibleGalleryTiles();
            }
        });

        List<String> categoryLabels = new ArrayList<>();
        categoryLabels.add(I18nUtils.getString(I18nKeys.SETTINGS_ICON_GALLERY_ALL_CATEGORIES));
        for (AppIcons.IconCategory cat : AppIcons.IconCategory.values()) {
            categoryLabels.add(cat.getLabel());
        }
        galleryCategoryBtn = new DropdownSelectButton<>(categoryLabels.toArray(new String[0]));
        galleryCategoryBtn.setPreferredSize(new Dimension(136, 26));
        galleryCategoryBtn.setMinimumSize(new Dimension(120, 26));
        galleryCategoryBtn.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        galleryCategoryBtn.addSelectionListener(sel -> rebuildVisibleGalleryTiles());

        topBar.add(gallerySearchField, BorderLayout.CENTER);
        topBar.add(galleryCategoryBtn, BorderLayout.EAST);

        // 统计提示行
        galleryHintLabel = new JLabel();
        galleryHintLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        galleryHintLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        JPanel northWrap = new JPanel(new BorderLayout(0, 4));
        northWrap.setOpaque(false);
        northWrap.add(topBar, BorderLayout.NORTH);
        northWrap.add(galleryHintLabel, BorderLayout.SOUTH);
        card.add(northWrap, BorderLayout.NORTH);

        // 图标画廊网格
        galleryGridPanel = new JPanel(new WrapLayout(FlowLayout.LEFT, 6, 6));
        galleryGridPanel.setOpaque(false);
        galleryGridPanel.setBorder(new EmptyBorder(2, 0, 2, 0));

        allIconTiles.clear();
        for (AppIcons icon : AppIcons.getDistinctSvgIcons()) {
            allIconTiles.add(new IconTileButton(icon));
        }
        rebuildVisibleGalleryTiles();

        JScrollPane scrollPane = new JScrollPane(galleryGridPanel);
        scrollPane.setBorder(null);
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollPane.setPreferredSize(new Dimension(480, 210));
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);

        card.add(scrollPane, BorderLayout.CENTER);
        updateGalleryHintText();
        return card;
    }

    private void rebuildVisibleGalleryTiles() {
        if (galleryGridPanel == null) {
            return;
        }
        String query = gallerySearchField != null ? gallerySearchField.getText().trim().toLowerCase(Locale.ROOT) : "";
        int selectedCatIdx = galleryCategoryBtn != null ? galleryCategoryBtn.getSelectedIndex() : 0;
        AppIcons.IconCategory filterCategory = (selectedCatIdx > 0 && selectedCatIdx <= AppIcons.IconCategory.values().length)
                ? AppIcons.IconCategory.values()[selectedCatIdx - 1]
                : null;

        galleryGridPanel.removeAll();
        for (IconTileButton tile : allIconTiles) {
            AppIcons icon = tile.getAppIcon();
            if (filterCategory != null && icon.getCategory() != filterCategory) {
                continue;
            }
            if (!query.isEmpty()) {
                boolean matched = icon.getFileName().toLowerCase(Locale.ROOT).contains(query)
                        || icon.name().toLowerCase(Locale.ROOT).contains(query)
                        || icon.getDisplayLabel(false).toLowerCase(Locale.ROOT).contains(query)
                        || icon.getDisplayLabel(true).toLowerCase(Locale.ROOT).contains(query);
                if (!matched) {
                    continue;
                }
            }
            tile.refreshAppearance();
            galleryGridPanel.add(tile);
        }
        galleryGridPanel.revalidate();
        galleryGridPanel.repaint();
    }

    public void loadFromConfig(AppConfig config) {
        currentGlobalIconColorHex = config != null ? config.getIconColor() : "";
        currentCustomIconColors.clear();
        if (config != null && config.getCustomIconColors() != null) {
            for (Map.Entry<String, String> entry : config.getCustomIconColors().entrySet()) {
                String key = AppIcons.normalizeColorKey(entry.getKey());
                String val = entry.getValue() != null ? entry.getValue().trim() : "";
                if (!key.isEmpty() && !val.isEmpty()) {
                    currentCustomIconColors.put(key, val);
                }
            }
        }
        syncControls(false);
    }

    public void populateConfig(AppConfig config) {
        if (config == null) {
            return;
        }
        config.setIconColor(currentGlobalIconColorHex);
        config.setCustomIconColors(new LinkedHashMap<>(currentCustomIconColors));
    }

    public void resetDefaults() {
        currentGlobalIconColorHex = "";
        currentCustomIconColors.clear();
        syncControls(true);
    }

    public void refreshPreviewForTheme() {
        syncControls(false);
    }

    public void setGlobalIconColorHex(String hex, boolean applyLivePreview) {
        currentGlobalIconColorHex = hex != null ? hex.trim() : "";
        syncControls(applyLivePreview);
    }

    public void setSingleIconColorHex(AppIcons icon, String hex, boolean applyLivePreview) {
        if (icon == null) {
            return;
        }
        String key = icon.getColorKey();
        if (hex == null || hex.isBlank()) {
            currentCustomIconColors.remove(key);
        } else {
            currentCustomIconColors.put(key, hex.trim());
        }
        syncControls(applyLivePreview);
    }

    public String getCurrentGlobalIconColorHex() {
        return currentGlobalIconColorHex;
    }

    public Map<String, String> getCurrentCustomIconColors() {
        return Collections.unmodifiableMap(currentCustomIconColors);
    }

    public JButton getGlobalIconColorBtn() {
        return globalIconColorBtn;
    }

    public JButton getResetDefaultBtn() {
        return resetDefaultBtn;
    }

    public JTextField getGallerySearchField() {
        return gallerySearchField;
    }

    public int getTotalDistinctIconTileCount() {
        return allIconTiles.size();
    }

    public int getVisibleIconTileCount() {
        return galleryGridPanel != null ? galleryGridPanel.getComponentCount() : 0;
    }

    private boolean isPreviewDark() {
        return Boolean.TRUE.equals(isDarkPreviewSupplier.get());
    }

    private Color resolveThemeDefaultColorForPreview() {
        if (isPreviewDark()) {
            return Color.WHITE;
        }
        Color muted = UIManager.getColor("Label.disabledForeground");
        return muted != null ? muted : new Color(0x6C, 0x70, 0x7E);
    }

    private Color resolveEffectiveGlobalPreviewColor() {
        Color parsed = ThemeUtils.parseHexColor(currentGlobalIconColorHex, null);
        return parsed != null ? parsed : resolveThemeDefaultColorForPreview();
    }

    private Color resolveEffectiveTilePreviewColor(AppIcons icon) {
        String perHex = currentCustomIconColors.get(icon.getColorKey());
        Color parsedPer = ThemeUtils.parseHexColor(perHex, null);
        if (parsedPer != null) {
            return parsedPer;
        }
        return resolveEffectiveGlobalPreviewColor();
    }

    private void syncControls(boolean applyLivePreview) {
        suppressSync = true;
        try {
            Color globalPreview = resolveEffectiveGlobalPreviewColor();
            if (globalIconColorHexLabel != null) {
                globalIconColorHexLabel.setText(toHex(globalPreview));
            }
            if (globalIconColorBtn != null) {
                globalIconColorBtn.repaint();
            }
            if (globalIconRSpinner != null && !globalIconRSpinner.getValue().equals(globalPreview.getRed())) {
                globalIconRSpinner.setValue(globalPreview.getRed());
            }
            if (globalIconGSpinner != null && !globalIconGSpinner.getValue().equals(globalPreview.getGreen())) {
                globalIconGSpinner.setValue(globalPreview.getGreen());
            }
            if (globalIconBSpinner != null && !globalIconBSpinner.getValue().equals(globalPreview.getBlue())) {
                globalIconBSpinner.setValue(globalPreview.getBlue());
            }
            updateGalleryHintText();
            for (IconTileButton tile : allIconTiles) {
                tile.refreshAppearance();
            }
            if (galleryCardPanel != null) {
                galleryCardPanel.repaint();
            }
            if (applyLivePreview) {
                applyRuntimeLivePreview();
            }
        } finally {
            suppressSync = false;
        }
    }

    private void applyRuntimeLivePreview() {
        Color globalColor = ThemeUtils.parseHexColor(currentGlobalIconColorHex, null);
        Map<String, Color> perColors = new HashMap<>();
        for (Map.Entry<String, String> entry : currentCustomIconColors.entrySet()) {
            Color c = ThemeUtils.parseHexColor(entry.getValue(), null);
            if (c != null) {
                perColors.put(entry.getKey(), c);
            }
        }
        IconUtils.setCustomIconColors(globalColor, perColors);
        if (livePreviewChangedCallback != null) {
            livePreviewChangedCallback.run();
        }
    }

    private void updateGalleryHintText() {
        if (galleryHintLabel == null) {
            return;
        }
        int total = AppIcons.getDistinctSvgIcons().size();
        int customized = currentCustomIconColors.size();
        galleryHintLabel.setText(I18nUtils.getString(I18nKeys.SETTINGS_ICON_GALLERY_HINT, total, customized));
    }

    private static String toHex(Color c) {
        return String.format("#%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
    }

    /**
     * 单个 SVG 图标交互瓦片（支持悬停反馈、左键单图标拾色、右键清除单独配色、定制角标高亮）。
     */
    private class IconTileButton extends JPanel {
        private final AppIcons appIcon;
        private final JLabel iconLabel;
        private final JLabel nameLabel;
        private boolean hovered = false;

        IconTileButton(AppIcons appIcon) {
            super(new BorderLayout(0, 2));
            this.appIcon = appIcon;
            setOpaque(false);
            setPreferredSize(new Dimension(74, 52));
            setMinimumSize(new Dimension(74, 52));
            setMaximumSize(new Dimension(74, 52));
            setBorder(new EmptyBorder(6, 4, 4, 4));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            iconLabel = new JLabel();
            iconLabel.setHorizontalAlignment(SwingConstants.CENTER);
            iconLabel.setOpaque(false);

            nameLabel = new JLabel(appIcon.getDisplayLabel(), SwingConstants.CENTER);
            nameLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 10.5f));
            nameLabel.setOpaque(false);

            add(iconLabel, BorderLayout.CENTER);
            add(nameLabel, BorderLayout.SOUTH);

            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hovered = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovered = false;
                    repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        Color initial = resolveEffectiveTilePreviewColor(appIcon);
                        String title = I18nUtils.getString(I18nKeys.SETTINGS_ICON_SINGLE_CHOOSER_TITLE,
                                appIcon.getDisplayLabel() + " (" + appIcon.getFileName() + ")");
                        Color chosen = JColorChooser.showDialog(dialogOwner, title, initial);
                        if (chosen != null) {
                            setSingleIconColorHex(appIcon, toHex(chosen), true);
                        }
                    } else if (SwingUtilities.isRightMouseButton(e)) {
                        if (currentCustomIconColors.containsKey(appIcon.getColorKey())) {
                            setSingleIconColorHex(appIcon, null, true);
                        }
                    }
                }
            });
            refreshAppearance();
        }

        AppIcons getAppIcon() {
            return appIcon;
        }

        void refreshAppearance() {
            Color previewColor = resolveEffectiveTilePreviewColor(appIcon);
            iconLabel.setIcon(appIcon.get(18, previewColor));
            boolean dark = isPreviewDark();
            nameLabel.setForeground(dark ? new Color(210, 214, 222) : new Color(65, 70, 80));

            boolean isCustomized = currentCustomIconColors.containsKey(appIcon.getColorKey());
            String status = isCustomized
                    ? toHex(previewColor)
                    : (currentGlobalIconColorHex.isEmpty()
                    ? I18nUtils.getString(I18nKeys.SETTINGS_ICON_GALLERY_FOLLOW_DEFAULT)
                    : toHex(previewColor));
            setToolTipText(appIcon.getDisplayLabel() + " (" + appIcon.getFileName() + ") — " + status);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                boolean dark = isPreviewDark();
                boolean isCustomized = currentCustomIconColors.containsKey(appIcon.getColorKey());
                Color bg;
                Color border;
                if (isCustomized) {
                    bg = dark
                            ? (hovered ? new Color(53, 116, 240, 52) : new Color(53, 116, 240, 32))
                            : (hovered ? new Color(53, 116, 240, 34) : new Color(53, 116, 240, 20));
                    border = new Color(0x35, 0x74, 0xF0, 180);
                } else if (hovered) {
                    bg = dark ? new Color(255, 255, 255, 20) : new Color(0, 0, 0, 14);
                    border = dark ? new Color(255, 255, 255, 36) : new Color(0, 0, 0, 28);
                } else {
                    bg = dark ? new Color(255, 255, 255, 8) : new Color(255, 255, 255, 210);
                    border = dark ? new Color(255, 255, 255, 16) : new Color(0, 0, 0, 18);
                }
                int w = getWidth();
                int h = getHeight();
                g2.setColor(bg);
                g2.fillRoundRect(0, 0, w, h, 6, 6);
                g2.setColor(border);
                g2.drawRoundRect(0, 0, w - 1, h - 1, 6, 6);

                // 若该图标已单独定制配色，在右上角绘制微型色点指示器
                if (isCustomized) {
                    Color custom = resolveEffectiveTilePreviewColor(appIcon);
                    g2.setColor(custom);
                    g2.fillOval(w - 10, 4, 6, 6);
                    g2.setColor(new Color(0, 0, 0, 90));
                    g2.drawOval(w - 10, 4, 6, 6);
                }
            } finally {
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }
}
