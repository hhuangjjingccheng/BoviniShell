package com.jgl.bovinishell.ui.dialog.settings;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.service.ConfigImportExportService;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportStrategy;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Window;
import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 导入导出设置面板 (ImportExportSettingsPanel)。
 * <p>
 * 支持多模块单体与批量 ZIP 备份导出、冲突策略（覆盖/合并）导入及压缩包解包预检。
 */
public class ImportExportSettingsPanel extends JPanel implements SettingsSection {

    public static final String CARD_KEY = "import_export";

    private final Window parentWindow;

    public ImportExportSettingsPanel(Window parentWindow) {
        super(new BorderLayout());
        this.parentWindow = parentWindow;
        setOpaque(false);
        buildUI();
    }

    private void buildUI() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 0, 6, 12);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;

        ConfigImportExportService service = AppContext.getService(ConfigImportExportService.class);

        // 1. 分区：配置导出与备份
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.insets = new Insets(4, 0, 4, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_SECTION_EXPORT)), gbc);

        gbc.gridy = 1;
        gbc.insets = new Insets(0, 0, 8, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_DESC_EXPORT)), gbc);

        // 5 个配置项复选框列表卡片
        JPanel exportCard = new JPanel(new GridBagLayout());
        exportCard.setOpaque(false);
        exportCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                new EmptyBorder(8, 12, 8, 12)
        ));

        ConfigFileType[] allTypes = ConfigFileType.values();
        Map<ConfigFileType, JCheckBox> checkBoxes = new java.util.EnumMap<>(ConfigFileType.class);

        int row = 0;
        for (ConfigFileType type : allTypes) {
            GridBagConstraints rGbc = new GridBagConstraints();
            rGbc.gridx = 0;
            rGbc.gridy = row;
            rGbc.anchor = GridBagConstraints.WEST;
            rGbc.insets = new Insets(4, 0, 4, 8);

            JCheckBox cb = new JCheckBox(I18nUtils.getString(type.getNameKey()), true);
            cb.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
            cb.setOpaque(false);
            cb.putClientProperty("configFileType", type);
            checkBoxes.put(type, cb);
            exportCard.add(cb, rGbc);

            rGbc.gridx = 1;
            rGbc.weightx = 1.0;
            rGbc.fill = GridBagConstraints.HORIZONTAL;
            JLabel desc = new JLabel(I18nUtils.getString(type.getDescKey()));
            desc.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
            desc.setForeground(UIManager.getColor("Label.disabledForeground"));
            exportCard.add(desc, rGbc);

            rGbc.gridx = 2;
            rGbc.weightx = 0;
            rGbc.fill = GridBagConstraints.NONE;
            rGbc.anchor = GridBagConstraints.EAST;
            JButton exportSingleBtn = new JButton(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_BTN_EXPORT_JSON));
            exportSingleBtn.putClientProperty("JButton.buttonType", "toolBarButton");
            exportSingleBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,8,2,8;");
            exportSingleBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
            exportSingleBtn.setFocusable(false);
            exportSingleBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            exportSingleBtn.addActionListener(e -> {
                JFileChooser chooser = new JFileChooser();
                chooser.setDialogTitle(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_CHOOSER_EXPORT_JSON));
                chooser.setSelectedFile(new File(type.getFileName()));
                chooser.setFileFilter(new FileNameExtensionFilter("JSON (*.json)", "json"));
                if (chooser.showSaveDialog(parentWindow != null ? parentWindow : this) == JFileChooser.APPROVE_OPTION) {
                    File selected = chooser.getSelectedFile();
                    if (!selected.getName().toLowerCase().endsWith(".json")) {
                        selected = new File(selected.getAbsolutePath() + ".json");
                    }
                    ConfigImportExportService.ExportResult res = service.exportSingle(type, selected);
                    if (res.isSuccess()) {
                        ToastUtils.showSuccess(parentWindow != null ? parentWindow : this,
                                I18nUtils.getMessage(I18nKeys.IMPORT_EXPORT_SUCCESS_EXPORT, selected.getName()));
                    } else {
                        ToastUtils.showError(parentWindow != null ? parentWindow : this, res.getErrorMessage());
                    }
                }
            });
            exportCard.add(exportSingleBtn, rGbc);
            row++;
        }

        gbc.gridy = 2;
        gbc.insets = new Insets(2, 0, 8, 16);
        form.add(exportCard, gbc);

        // 导出操作按钮区（全选、全不选、导出全部 ZIP、导出所选 ZIP）
        gbc.gridy = 3;
        gbc.insets = new Insets(2, 0, 14, 16);
        JPanel exportActionBox = new JPanel(new BorderLayout());
        exportActionBox.setOpaque(false);

        JPanel selectToggleBox = new JPanel();
        selectToggleBox.setLayout(new BoxLayout(selectToggleBox, BoxLayout.X_AXIS));
        selectToggleBox.setOpaque(false);
        JButton selectAllBtn = new JButton(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_BTN_SELECT_ALL));
        selectAllBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        selectAllBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        selectAllBtn.setFocusable(false);
        selectAllBtn.addActionListener(e -> checkBoxes.values().forEach(c -> c.setSelected(true)));

        JButton deselectAllBtn = new JButton(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_BTN_DESELECT_ALL));
        deselectAllBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        deselectAllBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        deselectAllBtn.setFocusable(false);
        deselectAllBtn.addActionListener(e -> checkBoxes.values().forEach(c -> c.setSelected(false)));

        selectToggleBox.add(selectAllBtn);
        selectToggleBox.add(Box.createHorizontalStrut(8));
        selectToggleBox.add(deselectAllBtn);
        exportActionBox.add(selectToggleBox, BorderLayout.WEST);

        JPanel zipButtonsBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        zipButtonsBox.setOpaque(false);

        JButton exportSelectedZipBtn = new JButton(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_BTN_EXPORT_SELECTED_ZIP));
        exportSelectedZipBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        exportSelectedZipBtn.setFocusable(false);
        exportSelectedZipBtn.addActionListener(e -> {
            Set<ConfigFileType> selected = EnumSet.noneOf(ConfigFileType.class);
            for (Map.Entry<ConfigFileType, JCheckBox> entry : checkBoxes.entrySet()) {
                if (entry.getValue().isSelected()) selected.add(entry.getKey());
            }
            if (selected.isEmpty()) {
                ToastUtils.showWarning(parentWindow != null ? parentWindow : this,
                        I18nUtils.getString(I18nKeys.IMPORT_EXPORT_ERR_NO_SELECTION));
                return;
            }
            doExportZip(service, selected);
        });

        JButton exportAllZipBtn = new JButton("📦 " + I18nUtils.getString(I18nKeys.IMPORT_EXPORT_BTN_EXPORT_ALL_ZIP));
        exportAllZipBtn.putClientProperty("JButton.buttonType", "default");
        exportAllZipBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        exportAllZipBtn.setFocusable(false);
        exportAllZipBtn.addActionListener(e -> doExportZip(service, EnumSet.allOf(ConfigFileType.class)));

        zipButtonsBox.add(exportSelectedZipBtn);
        zipButtonsBox.add(exportAllZipBtn);
        exportActionBox.add(zipButtonsBox, BorderLayout.EAST);
        form.add(exportActionBox, gbc);

        // 2. 分区：配置导入与恢复
        gbc.gridy = 4;
        gbc.insets = new Insets(10, 0, 4, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_SECTION_IMPORT)), gbc);

        gbc.gridy = 5;
        gbc.insets = new Insets(0, 0, 8, 12);
        form.add(createDescriptionLabel(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_DESC_IMPORT)), gbc);

        // 导入策略选择
        gbc.gridy = 6;
        gbc.insets = new Insets(4, 0, 4, 16);
        JPanel strategyPanel = new JPanel(new GridLayout(2, 1, 0, 4));
        strategyPanel.setOpaque(false);

        JRadioButton overwriteRadio = new JRadioButton(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_OVERWRITE), true);
        overwriteRadio.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        overwriteRadio.setOpaque(false);

        JRadioButton mergeRadio = new JRadioButton(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_MERGE), false);
        mergeRadio.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        mergeRadio.setOpaque(false);

        ButtonGroup strategyGroup = new ButtonGroup();
        strategyGroup.add(overwriteRadio);
        strategyGroup.add(mergeRadio);

        JPanel overwriteRow = new JPanel();
        overwriteRow.setLayout(new BoxLayout(overwriteRow, BoxLayout.X_AXIS));
        overwriteRow.setOpaque(false);
        overwriteRow.add(overwriteRadio);
        overwriteRow.add(Box.createHorizontalStrut(4));
        overwriteRow.add(createDescriptionLabel("— " + I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_OVERWRITE_DESC)));

        JPanel mergeRow = new JPanel();
        mergeRow.setLayout(new BoxLayout(mergeRow, BoxLayout.X_AXIS));
        mergeRow.setOpaque(false);
        mergeRow.add(mergeRadio);
        mergeRow.add(Box.createHorizontalStrut(4));
        mergeRow.add(createDescriptionLabel("— " + I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_MERGE_DESC)));

        strategyPanel.add(overwriteRow);
        strategyPanel.add(mergeRow);
        form.add(strategyPanel, gbc);

        // 导入按钮区
        gbc.gridy = 7;
        gbc.insets = new Insets(12, 0, 8, 16);
        JPanel importButtonsBox = new JPanel();
        importButtonsBox.setLayout(new BoxLayout(importButtonsBox, BoxLayout.X_AXIS));
        importButtonsBox.setOpaque(false);

        JButton importZipBtn = new JButton("📦 " + I18nUtils.getString(I18nKeys.IMPORT_EXPORT_BTN_IMPORT_ZIP));
        importZipBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        importZipBtn.setPreferredSize(new Dimension(180, 32));
        importZipBtn.setFocusable(false);
        importZipBtn.addActionListener(e -> {
            ImportStrategy strategy = overwriteRadio.isSelected() ? ImportStrategy.OVERWRITE : ImportStrategy.MERGE;
            doImportZip(service, strategy);
        });

        JButton importJsonBtn = new JButton("📄 " + I18nUtils.getString(I18nKeys.IMPORT_EXPORT_BTN_IMPORT_JSON));
        importJsonBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        importJsonBtn.setPreferredSize(new Dimension(180, 32));
        importJsonBtn.setFocusable(false);
        importJsonBtn.addActionListener(e -> {
            ImportStrategy strategy = overwriteRadio.isSelected() ? ImportStrategy.OVERWRITE : ImportStrategy.MERGE;
            doImportJson(service, strategy);
        });

        importButtonsBox.add(importZipBtn);
        importButtonsBox.add(Box.createHorizontalStrut(10));
        importButtonsBox.add(importJsonBtn);
        form.add(importButtonsBox, gbc);

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.setBorder(new EmptyBorder(8, 20, 12, 20));
        wrapper.add(form, BorderLayout.NORTH);

        add(wrapper, BorderLayout.CENTER);
    }

    private void doExportZip(ConfigImportExportService service, Set<ConfigFileType> types) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_CHOOSER_EXPORT_ZIP));
        String defaultName = "BoviniShell_Backup_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".zip";
        chooser.setSelectedFile(new File(defaultName));
        chooser.setFileFilter(new FileNameExtensionFilter("ZIP Archive (*.zip)", "zip"));

        if (chooser.showSaveDialog(parentWindow != null ? parentWindow : this) == JFileChooser.APPROVE_OPTION) {
            File selected = chooser.getSelectedFile();
            if (!selected.getName().toLowerCase().endsWith(".zip")) {
                selected = new File(selected.getAbsolutePath() + ".zip");
            }
            ConfigImportExportService.ExportResult result = service.exportToZip(selected, types);
            if (result.isSuccess()) {
                ToastUtils.showSuccess(parentWindow != null ? parentWindow : this,
                        I18nUtils.getMessage(I18nKeys.IMPORT_EXPORT_SUCCESS_EXPORT, selected.getName()));
            } else {
                ToastUtils.showError(parentWindow != null ? parentWindow : this, result.getErrorMessage());
            }
        }
    }

    private void doImportZip(ConfigImportExportService service, ImportStrategy strategy) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_CHOOSER_IMPORT_ZIP));
        chooser.setFileFilter(new FileNameExtensionFilter("ZIP Archive (*.zip)", "zip"));

        if (chooser.showOpenDialog(parentWindow != null ? parentWindow : this) == JFileChooser.APPROVE_OPTION) {
            File selected = chooser.getSelectedFile();
            Map<ConfigFileType, Integer> inspected = service.inspectZip(selected);
            if (inspected.isEmpty()) {
                ToastUtils.showError(parentWindow != null ? parentWindow : this,
                        I18nUtils.getMessage(I18nKeys.IMPORT_EXPORT_ERR_INVALID_FILE, selected.getName()));
                return;
            }

            StringBuilder sb = new StringBuilder();
            for (Map.Entry<ConfigFileType, Integer> entry : inspected.entrySet()) {
                sb.append("• ").append(I18nUtils.getMessage(I18nKeys.IMPORT_EXPORT_SUMMARY,
                        I18nUtils.getString(entry.getKey().getNameKey()), entry.getValue())).append("\n");
            }

            String strategyText = strategy == ImportStrategy.OVERWRITE
                    ? I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_OVERWRITE)
                    : I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_MERGE);

            String confirmMsg = I18nUtils.getMessage(I18nKeys.IMPORT_EXPORT_CONFIRM_MSG, sb.toString(), strategyText);
            int opt = JOptionPane.showConfirmDialog(parentWindow != null ? parentWindow : this, confirmMsg,
                    I18nUtils.getString(I18nKeys.IMPORT_EXPORT_CONFIRM_TITLE), JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (opt == JOptionPane.YES_OPTION) {
                ConfigImportExportService.ImportResult result = service.importFromZip(selected, strategy);
                if (result.isSuccess()) {
                    ToastUtils.showSuccess(parentWindow != null ? parentWindow : this,
                            I18nUtils.getString(I18nKeys.IMPORT_EXPORT_SUCCESS_IMPORT));
                } else {
                    ToastUtils.showError(parentWindow != null ? parentWindow : this, result.getErrorMessage());
                }
            }
        }
    }

    private void doImportJson(ConfigImportExportService service, ImportStrategy strategy) {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(I18nUtils.getString(I18nKeys.IMPORT_EXPORT_CHOOSER_IMPORT_JSON));
        chooser.setFileFilter(new FileNameExtensionFilter("JSON (*.json)", "json"));

        if (chooser.showOpenDialog(parentWindow != null ? parentWindow : this) == JFileChooser.APPROVE_OPTION) {
            File selected = chooser.getSelectedFile();
            ConfigFileType detected = service.detectConfigFileType(selected);
            if (detected == null) {
                ToastUtils.showError(parentWindow != null ? parentWindow : this,
                        I18nUtils.getString(I18nKeys.IMPORT_EXPORT_ERR_UNKNOWN_TYPE));
                return;
            }

            int count = service.inspectSingleJson(detected, selected);
            String summary = "• " + I18nUtils.getMessage(I18nKeys.IMPORT_EXPORT_SUMMARY,
                    I18nUtils.getString(detected.getNameKey()), count);
            String strategyText = strategy == ImportStrategy.OVERWRITE
                    ? I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_OVERWRITE)
                    : I18nUtils.getString(I18nKeys.IMPORT_EXPORT_MODE_MERGE);

            String confirmMsg = I18nUtils.getMessage(I18nKeys.IMPORT_EXPORT_CONFIRM_MSG, summary, strategyText);
            int opt = JOptionPane.showConfirmDialog(parentWindow != null ? parentWindow : this, confirmMsg,
                    I18nUtils.getString(I18nKeys.IMPORT_EXPORT_CONFIRM_TITLE), JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (opt == JOptionPane.YES_OPTION) {
                ConfigImportExportService.ImportResult result = service.importSingle(detected, selected, strategy);
                if (result.isSuccess()) {
                    ToastUtils.showSuccess(parentWindow != null ? parentWindow : this,
                            I18nUtils.getString(I18nKeys.IMPORT_EXPORT_SUCCESS_IMPORT));
                } else {
                    ToastUtils.showError(parentWindow != null ? parentWindow : this, result.getErrorMessage());
                }
            }
        }
    }

    private JLabel createDescriptionLabel(String text) {
        JLabel label = new JLabel("  " + text);
        label.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        label.setForeground(UIManager.getColor("Label.disabledForeground"));
        return label;
    }

    @Override
    public String getCardKey() {
        return CARD_KEY;
    }

    @Override
    public JComponent createComponent() {
        return this;
    }

    @Override
    public void loadFromConfig(AppConfig config) {
        // 无持久化配置项
    }

    @Override
    public void applyToConfig(AppConfig config) {
        // 无持久化配置项
    }

    @Override
    public void resetDefaults() {
        // 无持久化配置项
    }
}
