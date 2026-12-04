package com.jgl.bovinishell.ui.dialog.settings;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.ui.components.AlignedSliderUI;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;

/**
 * 系统与常规设置配置面板 (SystemGeneralSettingsPanel)。
 * <p>
 * 管理启动恢复活动会话、退出二次确认、文件/文件夹选择器水平滚动速度及本地应用数据存储目录引导。
 */
public class SystemGeneralSettingsPanel extends JPanel implements SettingsSection {

    private static final Logger log = LoggerFactory.getLogger(SystemGeneralSettingsPanel.class);
    public static final String CARD_KEY = "card_system";

    private static final float LABEL_FONT_SIZE = 12.5f;

    private JCheckBox restoreSessionsCheckBox;
    private JCheckBox confirmExitCheckBox;
    private JSlider fileChooserScrollSpeedSlider;
    private JLabel dataPathValueLabel;

    public SystemGeneralSettingsPanel() {
        setLayout(new BorderLayout());
        setOpaque(false);
        add(createComponent(), BorderLayout.CENTER);
    }

    @Override
    public String getCardKey() {
        return CARD_KEY;
    }

    @Override
    public JComponent createComponent() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 0, 6, 12);
        gbc.anchor = GridBagConstraints.WEST;

        // 1. 启动与退出
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_STARTUP_EXIT)), gbc);

        gbc.gridy = 1;
        gbc.insets = new Insets(4, 0, 6, 12);
        restoreSessionsCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_RESTORE_SESSIONS));
        restoreSessionsCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        restoreSessionsCheckBox.setOpaque(false);
        form.add(restoreSessionsCheckBox, gbc);

        gbc.gridy = 2;
        gbc.insets = new Insets(4, 0, 6, 12);
        confirmExitCheckBox = new JCheckBox(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_CONFIRM_EXIT));
        confirmExitCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        confirmExitCheckBox.setOpaque(false);
        form.add(confirmExitCheckBox, gbc);

        // 2. 文件与文件夹选择器
        gbc.gridy = 3;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_FILE_CHOOSER)), gbc);

        gbc.gridy = 4;
        gbc.insets = new Insets(4, 0, 2, 12);
        JPanel scrollRow = new JPanel();
        scrollRow.setLayout(new BoxLayout(scrollRow, BoxLayout.X_AXIS));
        scrollRow.setOpaque(false);

        JLabel scrollSpeedLbl = new JLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_FILE_CHOOSER_HSCROLL_SPEED));
        scrollSpeedLbl.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));

        fileChooserScrollSpeedSlider = new JSlider(
                AppConfig.MIN_FILE_CHOOSER_HSCROLL_SPEED,
                AppConfig.MAX_FILE_CHOOSER_HSCROLL_SPEED,
                AppConfig.DEFAULT_FILE_CHOOSER_HSCROLL_SPEED
        );
        fileChooserScrollSpeedSlider.setUI(new AlignedSliderUI(true));
        fileChooserScrollSpeedSlider.setOpaque(false);
        fileChooserScrollSpeedSlider.setMajorTickSpacing(25);
        fileChooserScrollSpeedSlider.setMinorTickSpacing(5);
        fileChooserScrollSpeedSlider.setPreferredSize(new Dimension(320, 30));
        fileChooserScrollSpeedSlider.setMinimumSize(new Dimension(240, 30));
        fileChooserScrollSpeedSlider.setMaximumSize(new Dimension(320, 30));
        fileChooserScrollSpeedSlider.addChangeListener(e -> fileChooserScrollSpeedSlider.repaint());

        scrollRow.add(scrollSpeedLbl);
        scrollRow.add(Box.createHorizontalStrut(10));
        scrollRow.add(fileChooserScrollSpeedSlider);
        scrollRow.add(Box.createHorizontalGlue());
        form.add(scrollRow, gbc);

        gbc.gridy = 5;
        gbc.insets = new Insets(0, 0, 6, 12);
        JLabel scrollHintLbl = new JLabel(I18nUtils.getString(I18nKeys.SETTINGS_HINT_FILE_CHOOSER_HSCROLL_SPEED));
        scrollHintLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        scrollHintLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
        form.add(scrollHintLbl, gbc);

        // 3. 数据与工作区
        gbc.gridy = 6;
        gbc.insets = new Insets(18, 0, 8, 0);
        form.add(new TitledSeparator(I18nUtils.getString(I18nKeys.SETTINGS_SECTION_DATA_STORAGE)), gbc);

        gbc.gridy = 7;
        gbc.insets = new Insets(4, 0, 6, 12);
        JPanel pathRow = new JPanel();
        pathRow.setLayout(new BoxLayout(pathRow, BoxLayout.X_AXIS));
        pathRow.setOpaque(false);
        JLabel pLbl = new JLabel(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_DATA_PATH));
        pLbl.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        File configDir = new File(AppConstants.APP_DATA_DIR);
        dataPathValueLabel = new JLabel(configDir.getAbsolutePath());
        dataPathValueLabel.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        dataPathValueLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        dataPathValueLabel.setToolTipText(configDir.getAbsolutePath());
        dataPathValueLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        dataPathValueLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                try {
                    if (!configDir.exists() && !configDir.mkdirs()) {
                        log.debug("Failed to create data directory: {}", configDir.getAbsolutePath());
                    }
                    Desktop.getDesktop().open(configDir);
                } catch (Exception ex) {
                    log.warn("Failed to open data directory: {}", ex.getMessage());
                }
            }
        });
        pathRow.add(pLbl);
        pathRow.add(Box.createHorizontalStrut(6));
        pathRow.add(dataPathValueLabel);
        form.add(pathRow, gbc);

        // 底部垂直弹性填充，吸收多余高度，避免表单垂直居中
        gbc.gridx = 0;
        gbc.gridy = 8;
        gbc.gridwidth = 2;
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        form.add(Box.createGlue(), gbc);

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.setBorder(new EmptyBorder(4, 24, 16, 20));
        wrapper.add(form, BorderLayout.CENTER);
        return wrapper;
    }

    @Override
    public void loadFromConfig(AppConfig config) {
        if (config == null) {
            return;
        }
        if (restoreSessionsCheckBox != null) {
            restoreSessionsCheckBox.setSelected(config.isRestoreActiveSessions());
        }
        if (confirmExitCheckBox != null) {
            confirmExitCheckBox.setSelected(config.isConfirmExit());
        }
        if (fileChooserScrollSpeedSlider != null) {
            fileChooserScrollSpeedSlider.setValue(config.getFileChooserHorizontalScrollSpeed());
        }
    }

    @Override
    public void applyToConfig(AppConfig config) {
        if (config == null) {
            return;
        }
        if (restoreSessionsCheckBox != null) {
            config.setRestoreActiveSessions(restoreSessionsCheckBox.isSelected());
        }
        if (confirmExitCheckBox != null) {
            config.setConfirmExit(confirmExitCheckBox.isSelected());
        }
        if (fileChooserScrollSpeedSlider != null) {
            config.setFileChooserHorizontalScrollSpeed(fileChooserScrollSpeedSlider.getValue());
        }
    }

    @Override
    public void resetDefaults() {
        if (restoreSessionsCheckBox != null) {
            restoreSessionsCheckBox.setSelected(true);
        }
        if (confirmExitCheckBox != null) {
            confirmExitCheckBox.setSelected(true);
        }
        if (fileChooserScrollSpeedSlider != null) {
            fileChooserScrollSpeedSlider.setValue(AppConfig.DEFAULT_FILE_CHOOSER_HSCROLL_SPEED);
        }
    }

    public JCheckBox getRestoreSessionsCheckBox() {
        return restoreSessionsCheckBox;
    }

    public JCheckBox getConfirmExitCheckBox() {
        return confirmExitCheckBox;
    }

    public JSlider getFileChooserScrollSpeedSlider() {
        return fileChooserScrollSpeedSlider;
    }

    public JLabel getDataPathValueLabel() {
        return dataPathValueLabel;
    }
}
