package com.jgl.bovinishell.ui.sync;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType;
import com.jgl.bovinishell.sync.model.ConflictResolution;
import com.jgl.bovinishell.sync.model.SyncConflictInfo;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Window;
import java.util.Map;
import java.util.StringJoiner;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 双端云同步冲突消解决策模态对话框。
 * <p>
 * 清晰对比本机与云端加密快照的设备来源、版本号及各模块记录条数，
 * 支持用户选择「智能合并并推送」、「以云端覆盖本机」或「强制以本机覆盖云端」。
 */
public class CloudSyncConflictDialog extends JDialog {
    private static final int DIALOG_WIDTH = 560;
    private static final int DIALOG_HEIGHT = 300;

    private ConflictResolution selectedResolution = ConflictResolution.CANCEL;

    /**
     * 构造云同步冲突决策对话框。
     *
     * @param owner        父级窗口
     * @param conflictInfo 双端冲突对比上下文信息
     */
    public CloudSyncConflictDialog(Window owner, SyncConflictInfo conflictInfo) {
        super(owner, I18nUtils.getString(I18nKeys.CLOUD_SYNC_CONFLICT_TITLE), ModalityType.APPLICATION_MODAL);
        initComponents(conflictInfo);
        setSize(new Dimension(DIALOG_WIDTH, DIALOG_HEIGHT));
        setMinimumSize(new Dimension(500, 270));
        setLocationRelativeTo(owner);
        DialogWallpaperSupport.install(this);
    }

    /**
     * 在任意线程（含后台虚拟线程）安全弹出模态冲突决策框并等待用户选择结果。
     *
     * @param parentComponent 关联父组件
     * @param conflictInfo    双端冲突对比数据
     * @return 用户选择的冲突消解策略
     */
    public static ConflictResolution showAndResolve(Component parentComponent, SyncConflictInfo conflictInfo) {
        if (SwingUtilities.isEventDispatchThread()) {
            Window owner = parentComponent != null ? SwingUtilities.getWindowAncestor(parentComponent) : null;
            if (owner == null && parentComponent instanceof Window w) {
                owner = w;
            }
            CloudSyncConflictDialog dialog = new CloudSyncConflictDialog(owner, conflictInfo);
            dialog.setVisible(true);
            return dialog.getSelectedResolution();
        }

        AtomicReference<ConflictResolution> ref = new AtomicReference<>(ConflictResolution.CANCEL);
        try {
            SwingUtilities.invokeAndWait(() -> {
                Window owner = parentComponent != null ? SwingUtilities.getWindowAncestor(parentComponent) : null;
                if (owner == null && parentComponent instanceof Window w) {
                    owner = w;
                }
                CloudSyncConflictDialog dialog = new CloudSyncConflictDialog(owner, conflictInfo);
                dialog.setVisible(true);
                ref.set(dialog.getSelectedResolution());
            });
        } catch (Exception ignored) {
            return ConflictResolution.CANCEL;
        }
        return ref.get();
    }

    /**
     * 获取用户最终选择的冲突消解策略。
     *
     * @return ConflictResolution 枚举
     */
    public ConflictResolution getSelectedResolution() {
        return selectedResolution;
    }

    private void initComponents(SyncConflictInfo info) {
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setOpaque(false);
        root.setBorder(new EmptyBorder(16, 18, 16, 18));

        // 1. 顶部说明区
        JPanel headerBox = new JPanel(new BorderLayout(10, 0));
        headerBox.setOpaque(false);
        JLabel iconLabel = new JLabel(AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_XLARGE, ThemeUtils.getWarningColor()));
        headerBox.add(iconLabel, BorderLayout.WEST);

        String descText = "<html><body style='width: 440px;'>"
                + I18nUtils.getMessage(
                I18nKeys.CLOUD_SYNC_CONFLICT_DESC,
                info.localDeviceName(),
                info.remoteDeviceName(),
                info.remoteRevision(),
                info.remoteUpdatedAt().isEmpty() ? "-" : info.remoteUpdatedAt())
                + "</body></html>";
        JLabel descLabel = new JLabel(descText);
        descLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        headerBox.add(descLabel, BorderLayout.CENTER);
        root.add(headerBox, BorderLayout.NORTH);

        // 2. 中部双端数据量对比卡片
        JPanel summaryCard = new JPanel(new GridLayout(2, 1, 0, 8));
        summaryCard.setOpaque(false);
        summaryCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                new EmptyBorder(12, 14, 12, 14)
        ));

        JLabel localLabel = new JLabel(I18nUtils.getMessage(
                I18nKeys.CLOUD_SYNC_CONFLICT_LOCAL_SUMMARY, formatCounts(info.localRecordCounts())));
        localLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        localLabel.setForeground(UIManager.getColor("Label.foreground"));

        JLabel remoteLabel = new JLabel(I18nUtils.getMessage(
                I18nKeys.CLOUD_SYNC_CONFLICT_REMOTE_SUMMARY, formatCounts(info.remoteRecordCounts())));
        remoteLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        remoteLabel.setForeground(ThemeUtils.getInfoColor());

        summaryCard.add(localLabel);
        summaryCard.add(remoteLabel);
        root.add(summaryCard, BorderLayout.CENTER);

        // 3. 底部决策按钮组
        JPanel btnBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btnBar.setOpaque(false);

        JButton cancelBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        cancelBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        cancelBtn.addActionListener(e -> {
            selectedResolution = ConflictResolution.CANCEL;
            dispose();
        });

        JButton forceLocalBtn = new JButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_CONFLICT_BTN_FORCE_LOCAL));
        forceLocalBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        forceLocalBtn.addActionListener(e -> {
            selectedResolution = ConflictResolution.FORCE_LOCAL;
            dispose();
        });

        JButton useRemoteBtn = new JButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_CONFLICT_BTN_USE_REMOTE));
        useRemoteBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        useRemoteBtn.addActionListener(e -> {
            selectedResolution = ConflictResolution.USE_REMOTE;
            dispose();
        });

        JButton mergeBtn = new JButton(I18nUtils.getString(I18nKeys.CLOUD_SYNC_CONFLICT_BTN_MERGE));
        mergeBtn.putClientProperty("JButton.buttonType", "default");
        mergeBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        mergeBtn.addActionListener(e -> {
            selectedResolution = ConflictResolution.SMART_MERGE;
            dispose();
        });

        btnBar.add(cancelBtn);
        btnBar.add(forceLocalBtn);
        btnBar.add(useRemoteBtn);
        btnBar.add(mergeBtn);
        root.add(btnBar, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().setDefaultButton(mergeBtn);
        root.putClientProperty("arc", AppConstants.DEFAULT_CARD_ARC);
    }

    private static String formatCounts(Map<ConfigFileType, Integer> counts) {
        if (counts == null || counts.isEmpty()) {
            return "0";
        }
        StringJoiner joiner = new StringJoiner(" · ");
        for (Map.Entry<ConfigFileType, Integer> entry : counts.entrySet()) {
            joiner.add(I18nUtils.getString(entry.getKey().getNameKey()) + ": " + entry.getValue());
        }
        return joiner.toString();
    }
}
