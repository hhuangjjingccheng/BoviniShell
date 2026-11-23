package com.jgl.bovinishell.ui.dialog.settings;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.ui.components.TitledSeparator;
import com.jgl.bovinishell.updater.AutoUpdateService;
import com.jgl.bovinishell.updater.ReleaseInfo;
import com.jgl.bovinishell.updater.VersionComparator;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.io.File;
import java.net.URI;
import java.util.Locale;

/**
 * 关于与版本更新设置面板 (AboutSettingsPanel)。
 * <p>
 * 集成 GitHub Releases 版本检测、应用内流式下载、断点校验与一键重启自替换升级。
 */
public class AboutSettingsPanel extends JPanel implements SettingsSection {

    private static final Logger log = LoggerFactory.getLogger(AboutSettingsPanel.class);
    public static final String CARD_KEY = "about";

    private final Window parentWindow;

    private JLabel updateStatusLabel;
    private JButton checkUpdateBtn;
    private JButton downloadUpdateBtn;
    private JButton applyUpdateBtn;
    private JButton openReleasePageBtn;
    private JProgressBar updateProgressBar;
    private JTextArea releaseNotesArea;
    private JScrollPane releaseNotesScroll;
    private JCheckBox autoCheckUpdateCheckBox;

    private ReleaseInfo pendingReleaseInfo;
    private File downloadedUpdateFile;

    public AboutSettingsPanel(Window parentWindow) {
        super(new BorderLayout());
        this.parentWindow = parentWindow;
        setOpaque(false);
        buildUI();
    }

    private void buildUI() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;

        boolean isEn = I18nUtils.getCurrentLocale() != null
                && "en".equalsIgnoreCase(I18nUtils.getCurrentLocale().getLanguage());

        // 1. 大标题 BoviniShell
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.insets = new Insets(8, 0, 4, 12);
        JLabel appTitle = new JLabel("BoviniShell");
        appTitle.setFont(FontUtils.getUIFont(Font.BOLD, 24f));
        form.add(appTitle, gbc);

        // 2. 版本号与版权行
        gbc.gridy = 1;
        gbc.insets = new Insets(0, 0, 10, 12);
        JLabel versionLbl = new JLabel("Version: " + AppConstants.APP_VERSION + "   ·   Copyright © 2026. All rights reserved.");
        versionLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        versionLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
        form.add(versionLbl, gbc);

        // 3. 自动更新与版本升级區塊 (GitHub Releases 方案 B)
        gbc.gridy = 2;
        gbc.insets = new Insets(4, 0, 8, 0);
        form.add(new TitledSeparator(isEn ? "Software Update" : "版本更新与自动升级"), gbc);

        gbc.gridy = 3;
        gbc.insets = new Insets(2, 0, 6, 0);
        updateStatusLabel = new JLabel(isEn
                ? "Click \"Check for Updates\" to query the latest release from GitHub."
                : "点击「检查更新」获取 GitHub Releases 最新版本信息");
        updateStatusLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        form.add(updateStatusLabel, gbc);

        // 按钮操作栏
        gbc.gridy = 4;
        gbc.insets = new Insets(2, 0, 6, 0);
        JPanel updateBtnRow = new JPanel();
        updateBtnRow.setLayout(new BoxLayout(updateBtnRow, BoxLayout.X_AXIS));
        updateBtnRow.setOpaque(false);

        checkUpdateBtn = new JButton(isEn ? "Check for Updates" : "检查更新");
        checkUpdateBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        checkUpdateBtn.setFocusable(false);
        checkUpdateBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        checkUpdateBtn.addActionListener(e -> triggerManualUpdateCheck(isEn));

        downloadUpdateBtn = new JButton(isEn ? "Download Update" : "立即下载更新");
        downloadUpdateBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        downloadUpdateBtn.setFocusable(false);
        downloadUpdateBtn.setVisible(false);
        downloadUpdateBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        downloadUpdateBtn.putClientProperty(FlatClientProperties.STYLE, "background: #3574F0; foreground: #FFFFFF; borderColor: #3574F0;");
        downloadUpdateBtn.addActionListener(e -> triggerDownloadUpdate(isEn));

        applyUpdateBtn = new JButton(isEn ? "Restart & Update Now" : "立即重启并更新");
        applyUpdateBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        applyUpdateBtn.setFocusable(false);
        applyUpdateBtn.setVisible(false);
        applyUpdateBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        applyUpdateBtn.putClientProperty(FlatClientProperties.STYLE, "background: #28A745; foreground: #FFFFFF; borderColor: #28A745;");
        applyUpdateBtn.addActionListener(e -> triggerApplyUpdateAndRestart(isEn));

        openReleasePageBtn = new JButton(isEn ? "GitHub Releases ↗" : "前往 GitHub 发布页 ↗");
        openReleasePageBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        openReleasePageBtn.setFocusable(false);
        openReleasePageBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        openReleasePageBtn.addActionListener(e -> {
            String url = (pendingReleaseInfo != null && !pendingReleaseInfo.getHtmlUrl().isBlank())
                    ? pendingReleaseInfo.getHtmlUrl()
                    : AppConstants.GITHUB_RELEASES_HTML_URL;
            try {
                if (Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().browse(URI.create(url));
                }
            } catch (Exception ex) {
                log.warn("Failed to open browser for URL: {}", url, ex);
            }
        });

        updateBtnRow.add(checkUpdateBtn);
        updateBtnRow.add(Box.createHorizontalStrut(8));
        updateBtnRow.add(downloadUpdateBtn);
        updateBtnRow.add(Box.createHorizontalStrut(8));
        updateBtnRow.add(applyUpdateBtn);
        updateBtnRow.add(Box.createHorizontalStrut(8));
        updateBtnRow.add(openReleasePageBtn);
        form.add(updateBtnRow, gbc);

        // 下载进度条
        gbc.gridy = 5;
        gbc.insets = new Insets(2, 0, 6, 0);
        updateProgressBar = new JProgressBar(0, 100);
        updateProgressBar.setStringPainted(true);
        updateProgressBar.setPreferredSize(new Dimension(540, 18));
        updateProgressBar.setVisible(false);
        form.add(updateProgressBar, gbc);

        // Release Notes 更新日志展示框
        gbc.gridy = 6;
        gbc.insets = new Insets(2, 0, 8, 0);
        releaseNotesArea = new JTextArea();
        releaseNotesArea.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        releaseNotesArea.setEditable(false);
        releaseNotesArea.setOpaque(false);
        releaseNotesArea.setLineWrap(true);
        releaseNotesArea.setWrapStyleWord(true);
        releaseNotesArea.setMargin(new Insets(6, 8, 6, 8));

        releaseNotesScroll = new JScrollPane(releaseNotesArea);
        releaseNotesScroll.setPreferredSize(new Dimension(540, 96));
        releaseNotesScroll.setOpaque(false);
        releaseNotesScroll.getViewport().setOpaque(false);
        releaseNotesScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        releaseNotesScroll.setBorder(BorderFactory.createLineBorder(new Color(0x35, 0x74, 0xF0, 140), 1, true));
        ScrollBarUtils.applyIdeaScrollBar(releaseNotesScroll);
        releaseNotesScroll.setVisible(false);
        form.add(releaseNotesScroll, gbc);

        // 启动时自动检查更新开关
        gbc.gridy = 7;
        gbc.insets = new Insets(0, 0, 12, 0);
        autoCheckUpdateCheckBox = new JCheckBox(isEn
                ? "Automatically check for updates on startup"
                : "启动时自动检查新版本更新");
        autoCheckUpdateCheckBox.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        autoCheckUpdateCheckBox.setOpaque(false);
        autoCheckUpdateCheckBox.setFocusable(false);
        form.add(autoCheckUpdateCheckBox, gbc);

        // 若后台静默检查已发现新版本，打开关于页时直接回显
        ReleaseInfo cachedRelease = AutoUpdateService.getInstance().getLastDetectedRelease();
        if (cachedRelease != null && VersionComparator.isNewer(cachedRelease.getVersion(), AppConstants.APP_VERSION)) {
            applyDetectedReleaseToUI(cachedRelease, isEn);
        }

        // 4. 开源声明小标题 Third-Party Open Source Licenses:
        gbc.gridy = 8;
        gbc.insets = new Insets(4, 0, 6, 0);
        JLabel licenseTitle = new JLabel("Third-Party Open Source Licenses:");
        licenseTitle.setFont(FontUtils.getUIFont(Font.PLAIN, 13f));
        form.add(licenseTitle, gbc);

        // 5. 开源许可协议多行文本滚动框
        gbc.gridy = 9;
        gbc.insets = new Insets(0, 0, 8, 0);
        JTextArea licenseArea = new JTextArea(AppConstants.THIRD_PARTY_LICENSES);
        licenseArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
        licenseArea.setEditable(false);
        licenseArea.setOpaque(false);
        licenseArea.setCaretPosition(0);
        licenseArea.setLineWrap(true);
        licenseArea.setWrapStyleWord(true);
        licenseArea.setMargin(new Insets(10, 12, 10, 12));

        JScrollPane licenseScroll = new JScrollPane(licenseArea);
        licenseScroll.setPreferredSize(new Dimension(540, 180));
        licenseScroll.setOpaque(false);
        licenseScroll.getViewport().setOpaque(false);
        licenseScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        licenseScroll.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(0x35, 0x74, 0xF0), 1, true),
                new EmptyBorder(2, 2, 2, 2)
        ));
        ScrollBarUtils.applyIdeaScrollBar(licenseScroll);
        form.add(licenseScroll, gbc);

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.setBorder(new EmptyBorder(8, 16, 12, 16));
        wrapper.add(form, BorderLayout.NORTH);

        add(wrapper, BorderLayout.CENTER);
    }

    private void triggerManualUpdateCheck(boolean isEn) {
        checkUpdateBtn.setEnabled(false);
        downloadUpdateBtn.setVisible(false);
        applyUpdateBtn.setVisible(false);
        updateProgressBar.setVisible(false);
        updateStatusLabel.setText(isEn
                ? "Checking GitHub Releases for updates..."
                : "正在连接 GitHub Releases 检查更新...");

        AutoUpdateService.getInstance().checkForUpdates().thenAccept(result -> SwingUtilities.invokeLater(() -> {
            checkUpdateBtn.setEnabled(true);
            if (!result.success()) {
                updateStatusLabel.setText("<html><font color='#dc3545'>"
                        + (isEn ? "✗ Update check failed: " : "✗ 检查更新失败：")
                        + (result.errorMessage() != null ? result.errorMessage() : "Network error")
                        + "</font></html>");
                return;
            }
            if (result.updateAvailable() && result.latestRelease() != null) {
                applyDetectedReleaseToUI(result.latestRelease(), isEn);
            } else {
                releaseNotesScroll.setVisible(false);
                updateStatusLabel.setText("<html><font color='#28a745'>"
                        + (isEn
                        ? "✓ BoviniShell is up to date (v" + AppConstants.APP_VERSION + ")"
                        : "✓ 当前已是最新版本 (v" + AppConstants.APP_VERSION + ")")
                        + "</font></html>");
            }
        }));
    }

    private void applyDetectedReleaseToUI(ReleaseInfo release, boolean isEn) {
        this.pendingReleaseInfo = release;
        String sizeInfo = release.getAssetSize() > 0
                ? String.format(Locale.ROOT, " (%.1f MB)", release.getAssetSize() / (1024.0 * 1024.0))
                : "";
        updateStatusLabel.setText("<html><font color='#3574F0'><b>"
                + (isEn
                ? "New version available: v" + release.getVersion() + sizeInfo
                : "发现新版本：v" + release.getVersion() + sizeInfo)
                + "</b></font></html>");

        if (!release.getBody().isBlank()) {
            releaseNotesArea.setText(release.getBody());
            releaseNotesArea.setCaretPosition(0);
            releaseNotesScroll.setVisible(true);
        } else {
            releaseNotesScroll.setVisible(false);
        }

        File prevDownloaded = AutoUpdateService.getInstance().getLastDownloadedFile();
        if (prevDownloaded != null && prevDownloaded.exists() && prevDownloaded.getName().equals(release.getAssetName())) {
            this.downloadedUpdateFile = prevDownloaded;
            downloadUpdateBtn.setVisible(false);
            applyUpdateBtn.setVisible(true);
        } else if (release.hasDownloadAsset()) {
            downloadUpdateBtn.setVisible(true);
            downloadUpdateBtn.setEnabled(true);
            applyUpdateBtn.setVisible(false);
        }
        revalidate();
        repaint();
    }

    private void triggerDownloadUpdate(boolean isEn) {
        if (pendingReleaseInfo == null || !pendingReleaseInfo.hasDownloadAsset()) {
            return;
        }
        checkUpdateBtn.setEnabled(false);
        downloadUpdateBtn.setEnabled(false);
        updateProgressBar.setValue(0);
        updateProgressBar.setString("0%");
        updateProgressBar.setVisible(true);
        updateStatusLabel.setText(isEn
                ? "Downloading " + pendingReleaseInfo.getAssetName() + "..."
                : "正在下载更新包 " + pendingReleaseInfo.getAssetName() + " ...");

        AutoUpdateService.getInstance().downloadUpdate(pendingReleaseInfo, prog -> SwingUtilities.invokeLater(() -> {
            int pct = Math.max(0, prog.percent());
            updateProgressBar.setValue(pct);
            String speedStr = prog.speedBytesPerSec() >= 1024 * 1024
                    ? String.format(Locale.ROOT, "%.1f MB/s", prog.speedBytesPerSec() / (1024.0 * 1024.0))
                    : String.format(Locale.ROOT, "%.0f KB/s", prog.speedBytesPerSec() / 1024.0);
            updateProgressBar.setString(pct + "%  (" + speedStr + ")");
        })).whenComplete((file, err) -> SwingUtilities.invokeLater(() -> {
            checkUpdateBtn.setEnabled(true);
            if (err != null || file == null) {
                downloadUpdateBtn.setEnabled(true);
                updateProgressBar.setVisible(false);
                String msg = err != null && err.getCause() != null ? err.getCause().getMessage() : (err != null ? err.getMessage() : "Unknown error");
                updateStatusLabel.setText("<html><font color='#dc3545'>"
                        + (isEn ? "✗ Download failed: " : "✗ 下载失败：") + msg
                        + "</font></html>");
                return;
            }
            this.downloadedUpdateFile = file;
            updateProgressBar.setValue(100);
            updateProgressBar.setString("100%");
            downloadUpdateBtn.setVisible(false);
            applyUpdateBtn.setVisible(true);
            updateStatusLabel.setText("<html><font color='#28a745'><b>"
                    + (isEn
                    ? "✓ Update ready & verified! Click \"Restart & Update Now\" to upgrade."
                    : "✓ 更新包下载并校验完成！点击「立即重启并更新」即可完成升级。")
                    + "</b></font></html>");
            revalidate();
            repaint();
        }));
    }

    private void triggerApplyUpdateAndRestart(boolean isEn) {
        if (downloadedUpdateFile == null || !downloadedUpdateFile.exists()) {
            return;
        }
        int choice = JOptionPane.showConfirmDialog(
                parentWindow != null ? parentWindow : this,
                isEn
                        ? "BoviniShell will save active sessions, replace the application package, and restart automatically.\nProceed now?"
                        : "BoviniShell 将自动保存当前活跃会话快照、替换新版本程序包并立即重启应用。\n是否立即执行更新？",
                isEn ? "Confirm Update & Restart" : "确认重启并更新",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE
        );
        if (choice == JOptionPane.YES_OPTION) {
            AutoUpdateService.getInstance().applyUpdateAndRestart(downloadedUpdateFile, null, true);
        }
    }

    public JCheckBox getAutoCheckUpdateCheckBox() {
        return autoCheckUpdateCheckBox;
    }

    public JLabel getUpdateStatusLabel() {
        return updateStatusLabel;
    }

    public JButton getCheckUpdateBtn() {
        return checkUpdateBtn;
    }

    public JButton getDownloadUpdateBtn() {
        return downloadUpdateBtn;
    }

    public JButton getApplyUpdateBtn() {
        return applyUpdateBtn;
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
        if (autoCheckUpdateCheckBox != null && config != null) {
            autoCheckUpdateCheckBox.setSelected(config.isAutoCheckUpdate());
        }
    }

    @Override
    public void applyToConfig(AppConfig config) {
        if (autoCheckUpdateCheckBox != null && config != null) {
            config.setAutoCheckUpdate(autoCheckUpdateCheckBox.isSelected());
        }
    }

    @Override
    public void resetDefaults() {
        if (autoCheckUpdateCheckBox != null) {
            autoCheckUpdateCheckBox.setSelected(true);
        }
    }
}
