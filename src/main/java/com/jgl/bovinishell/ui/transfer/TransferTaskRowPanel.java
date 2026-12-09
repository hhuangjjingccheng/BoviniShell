package com.jgl.bovinishell.ui.transfer;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.transfer.TransferManager;
import com.jgl.bovinishell.core.transfer.TransferTask;
import com.jgl.bovinishell.utils.FileUtils;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.PopupMenuUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.util.List;

/**
 * 传输任务条目渲染行卡片 (TransferTaskRowPanel)
 * <p>
 * 遵循 IntelliJ IDEA 极简卡片视觉规范，支持鼠标悬浮、进度平滑渐变、瞬时速率展示与即时取消。
 */
public class TransferTaskRowPanel extends JPanel {
    public static final int ROW_HEIGHT = 54;

    private final TransferTask task;
    private final TransferProgressPopup popup;
    private JLabel iconLabel;
    private JLabel nameLabel;
    private JLabel arrowLabel;
    private JLabel sizeLabel;
    private JProgressBar progressBar;
    private JLabel statusLabel;
    private JButton cancelBtn;
    private JPanel subItemsPanel;
    private boolean hovered = false;
    private boolean expanded = false;

    public TransferTaskRowPanel(TransferTask task) {
        this(task, null);
    }

    public TransferTaskRowPanel(TransferTask task, TransferProgressPopup popup) {
        this.task = task;
        this.popup = popup;
        initComponents();
        updateView();
    }

    private void initComponents() {
        setLayout(new BorderLayout(8, 0));
        setOpaque(false);
        // 左内边距设为 14px，与上方的 headerPanel 标题图标 (leftX = 14) 严格垂直对齐
        setBorder(new EmptyBorder(5, 14, 5, 10));
        setPreferredSize(new Dimension(360, ROW_HEIGHT));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        setMinimumSize(new Dimension(280, ROW_HEIGHT));

        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        String defaultTip = (task.isDirectory() ? "点击打开本地文件夹: " : "点击打开本地文件: ")
                + task.getLocalPath();
        setToolTipText(defaultTip);

        MouseAdapter rowMouseListener = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                    showContextMenu(e);
                } else if (SwingUtilities.isLeftMouseButton(e)) {
                    if (e.getClickCount() == 2 && task.isDirectory()) {
                        openDetailDialog();
                    } else {
                        handleOpenLocal();
                    }
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                    showContextMenu(e);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    showContextMenu(e);
                }
            }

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
        };

        addMouseListener(rowMouseListener);

        // 1. 左侧图标 (普通文件显示上传/下载，文件夹显示专门的文件夹图标)
        // 宽度规格为 16px，与 16x16 图标无间隙贴合，使图标起点严格对齐 x = 14
        iconLabel = new JLabel();
        iconLabel.setHorizontalAlignment(SwingConstants.CENTER);
        iconLabel.setVerticalAlignment(SwingConstants.CENTER);
        iconLabel.setPreferredSize(new Dimension(16, 22));
        iconLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        iconLabel.addMouseListener(rowMouseListener);
        add(iconLabel, BorderLayout.WEST);

        // 2. 中间主体区 (主信息行、进度条、状态行、折叠子文件树)
        JPanel centerPanel = new JPanel();
        centerPanel.setLayout(new BoxLayout(centerPanel, BoxLayout.Y_AXIS));
        centerPanel.setOpaque(false);

        // 行 1: [展开指示器] 文件名 (左) + 总大小 (右)
        JPanel topRow = new JPanel(new BorderLayout(6, 0));
        topRow.setOpaque(false);

        JPanel nameBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        nameBox.setOpaque(false);

        if (task.isDirectory()) {
            arrowLabel = new JLabel("▶");
            arrowLabel.setFont(FontUtils.getUIFont(Font.BOLD, 10f));
            arrowLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
            arrowLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            arrowLabel.setToolTipText(I18nUtils.getString(I18nKeys.TRANSFER_UI_TOOLTIP_TOGGLE_ITEMS));
            arrowLabel.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        toggleExpanded();
                    }
                }
            });
            nameBox.add(arrowLabel);
        }

        nameLabel = new JLabel(task.getFileName());
        nameLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        nameLabel.setForeground(UIManager.getColor("Label.foreground"));
        nameLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        nameLabel.setToolTipText(defaultTip);
        nameLabel.addMouseListener(rowMouseListener);
        nameBox.add(nameLabel);

        if (task.isDirectory()) {
            JLabel badge = new JLabel(I18nUtils.getString(I18nKeys.TRANSFER_UI_BADGE_FOLDER));
            badge.setFont(FontUtils.getUIFont(Font.PLAIN, 10f));
            badge.setForeground(ThemeUtils.getInfoColor());
            badge.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            badge.addMouseListener(rowMouseListener);
            nameBox.add(badge);
        }

        sizeLabel = new JLabel(task.getFormattedTotalSize());
        sizeLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        sizeLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        sizeLabel.setHorizontalAlignment(SwingConstants.RIGHT);

        topRow.add(nameBox, BorderLayout.CENTER);
        topRow.add(sizeLabel, BorderLayout.EAST);
        centerPanel.add(topRow);

        centerPanel.add(Box.createVerticalStrut(3));

        // 行 2: 纤细进度条
        progressBar = new JProgressBar(0, 100);
        progressBar.setPreferredSize(new Dimension(-1, 4));
        progressBar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 4));
        progressBar.putClientProperty(FlatClientProperties.STYLE, "arc: 4;");
        centerPanel.add(progressBar);

        centerPanel.add(Box.createVerticalStrut(3));

        // 行 3: 状态与传输速率信息
        statusLabel = new JLabel();
        statusLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        statusLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        centerPanel.add(statusLabel);

        // 行 4: 文件夹子文件折叠面板
        subItemsPanel = new JPanel();
        subItemsPanel.setLayout(new BoxLayout(subItemsPanel, BoxLayout.Y_AXIS));
        subItemsPanel.setOpaque(false);
        subItemsPanel.setVisible(false);
        centerPanel.add(subItemsPanel);

        add(centerPanel, BorderLayout.CENTER);

        // 3. 右侧取消按钮
        cancelBtn = new JButton();
        cancelBtn.setIcon(AppIcons.CLOSE_SMALL.get(AppIcons.SIZE_TINY, UIManager.getColor("Label.disabledForeground")));
        cancelBtn.setToolTipText(I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        cancelBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        cancelBtn.setFocusable(false);
        cancelBtn.setPreferredSize(new Dimension(20, 20));
        cancelBtn.setMaximumSize(new Dimension(20, 20));
        cancelBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        cancelBtn.addActionListener(e -> TransferManager.getInstance().cancelTask(task));

        JPanel rightWrapper = new JPanel(new GridBagLayout());
        rightWrapper.setOpaque(false);
        rightWrapper.add(cancelBtn);
        add(rightWrapper, BorderLayout.EAST);
    }

    public void toggleExpanded() {
        if (!task.isDirectory()) return;
        expanded = !expanded;
        if (arrowLabel != null) {
            arrowLabel.setText(expanded ? "▼" : "▶");
        }
        task.ensureSubItemsDiscovered();
        buildSubItemsView();
        updateRowSize();
    }

    private void updateRowSize() {
        if (expanded) {
            subItemsPanel.setVisible(true);
            int prefH = 54 + subItemsPanel.getPreferredSize().height + 6;
            setPreferredSize(new Dimension(360, prefH));
        } else {
            subItemsPanel.setVisible(false);
            setPreferredSize(new Dimension(360, ROW_HEIGHT));
        }
        revalidate();
        repaint();
        if (popup != null) {
            popup.updatePopupSizeAndLayout();
        }
    }

    private void buildSubItemsView() {
        subItemsPanel.removeAll();
        if (!expanded) return;

        subItemsPanel.add(Box.createVerticalStrut(4));

        // 子视图工具栏
        JPanel toolbar = new JPanel(new BorderLayout(4, 0));
        toolbar.setOpaque(false);
        toolbar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(3, 2, 3, 2)
        ));

        int totalCount = task.getSubItemCount();
        JLabel countLbl = new JLabel(I18nUtils.getString(I18nKeys.TRANSFER_UI_DIR_MANIFEST, totalCount));
        countLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 10.5f));
        countLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
        toolbar.add(countLbl, BorderLayout.WEST);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.setOpaque(false);

        JButton detailBtn = new JButton(I18nUtils.getString(I18nKeys.TRANSFER_UI_BTN_DETAILS));
        detailBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        detailBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 10.5f));
        detailBtn.setForeground(ThemeUtils.getInfoColor());
        detailBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        detailBtn.addActionListener(e -> openDetailDialog());
        actions.add(detailBtn);

        toolbar.add(actions, BorderLayout.EAST);
        subItemsPanel.add(toolbar);

        // 渲染前 6 个子项
        List<TransferTask.TransferSubItem> subItems = task.getSubItems();
        int displayLimit = Math.min(6, subItems.size());
        for (int i = 0; i < displayLimit; i++) {
            TransferTask.TransferSubItem item = subItems.get(i);
            File subLocalFile = new File(task.getLocalPath(), item.getRelativePath());
            JPanel itemRow = new JPanel(new BorderLayout(6, 0));
            itemRow.setOpaque(false);
            itemRow.setPreferredSize(new Dimension(-1, 20));
            itemRow.setBorder(new EmptyBorder(1, 4, 1, 2));
            itemRow.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            String subTip = "点击打开本地项: " + subLocalFile.getAbsolutePath();
            itemRow.setToolTipText(subTip);

            JLabel nameLbl = new JLabel(item.getName());
            nameLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
            if (item.isDirectory()) {
                nameLbl.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_TINY, ThemeUtils.getInfoColor()));
            } else {
                nameLbl.setIcon(AppIcons.FILE.get(AppIcons.SIZE_TINY, UIManager.getColor("Label.disabledForeground")));
            }
            nameLbl.setToolTipText(subTip);
            nameLbl.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            MouseAdapter subAdapter = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                        showSubItemContextMenu(e, subLocalFile, item);
                    } else if (SwingUtilities.isLeftMouseButton(e)) {
                        FileUtils.openFileOrDirectory(TransferTaskRowPanel.this, subLocalFile);
                    }
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                        showSubItemContextMenu(e, subLocalFile, item);
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (e.isPopupTrigger()) {
                        showSubItemContextMenu(e, subLocalFile, item);
                    }
                }
            };
            itemRow.addMouseListener(subAdapter);
            nameLbl.addMouseListener(subAdapter);

            JPanel itemRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
            itemRight.setOpaque(false);

            JLabel itemSize = new JLabel(item.getFormattedSize());
            itemSize.setFont(FontUtils.getUIFont(Font.PLAIN, 10.5f));
            itemSize.setForeground(UIManager.getColor("Label.disabledForeground"));
            itemRight.add(itemSize);

            JLabel statusIcon = new JLabel();
            if (item.isCompleted() || task.getStatus() == TransferTask.Status.COMPLETED) {
                statusIcon.setIcon(AppIcons.CHECK_ROUNDED.get(AppIcons.SIZE_TINY, ThemeUtils.getSuccessColor()));
            } else if (item.isFailed()) {
                statusIcon.setIcon(AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_TINY, ThemeUtils.getDangerColor()));
            } else {
                statusIcon.setIcon(AppIcons.HOLLOW_CIRCLE.get(AppIcons.SIZE_TINY, ThemeUtils.getInfoColor()));
            }
            itemRight.add(statusIcon);

            itemRow.add(nameLbl, BorderLayout.CENTER);
            itemRow.add(itemRight, BorderLayout.EAST);
            subItemsPanel.add(itemRow);
        }

        if (subItems.size() > 6) {
            JButton moreBtn = new JButton(I18nUtils.getString(I18nKeys.TRANSFER_UI_BTN_VIEW_ALL, subItems.size()));
            moreBtn.putClientProperty("JButton.buttonType", "toolBarButton");
            moreBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 10.5f));
            moreBtn.setForeground(ThemeUtils.getInfoColor());
            moreBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            moreBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
            moreBtn.addActionListener(e -> openDetailDialog());
            subItemsPanel.add(moreBtn);
        }

        subItemsPanel.revalidate();
    }

    private void handleOpenLocal() {
        String path = task.getLocalPath();
        if (path == null || path.isEmpty()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.TRANSFER_UI_TOAST_PATH_EMPTY));
            return;
        }
        File localFile = new File(path);
        if (!localFile.exists()) {
            if (task.getStatus() == TransferTask.Status.RUNNING || task.getStatus() == TransferTask.Status.WAITING) {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.TRANSFER_UI_TOAST_IN_PROGRESS));
                return;
            } else {
                ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.TRANSFER_UI_TOAST_FILE_MISSING, localFile.getName()));
                return;
            }
        }
        FileUtils.openFileOrDirectory(this, localFile);
    }

    private void showContextMenu(MouseEvent e) {
        JPopupMenu menu = new JPopupMenu();
        File localFile = new File(task.getLocalPath());

        // 1. 打开文件/文件夹
        String openText = task.isDirectory() ? "打开文件夹" : "打开文件";
        menu.add(PopupMenuUtils.createMenuItem(openText, AppIcons.FILE, evt -> handleOpenLocal()));

        // 2. 在访达/资源管理器中显示
        String revealText = MacWindowUtils.isMac() ? "在访达中显示" : "在资源管理器中显示";
        menu.add(PopupMenuUtils.createMenuItem(revealText, AppIcons.FOLDER, evt -> FileUtils.revealInFileManager(this, localFile)));
        menu.addSeparator();

        // 3. 复制本地路径
        menu.add(PopupMenuUtils.createMenuItem("复制本地路径", AppIcons.CASE, evt -> {
            StringSelection sel = new StringSelection(localFile.getAbsolutePath());
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, sel);
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_COPIED));
        }));

        if (task.isDirectory()) {
            menu.addSeparator();
            menu.add(PopupMenuUtils.createMenuItem("查看传输清单详情...", AppIcons.EDIT, evt -> openDetailDialog()));
        }

        menu.show(e.getComponent(), e.getX(), e.getY());
    }

    private void showSubItemContextMenu(MouseEvent e, File subFile, TransferTask.TransferSubItem item) {
        JPopupMenu menu = new JPopupMenu();
        String openText = item.isDirectory() ? "打开文件夹" : "打开文件";
        menu.add(PopupMenuUtils.createMenuItem(openText, AppIcons.FILE, evt -> FileUtils.openFileOrDirectory(this, subFile)));
        String revealText = MacWindowUtils.isMac() ? "在访达中显示" : "在资源管理器中显示";
        menu.add(PopupMenuUtils.createMenuItem(revealText, AppIcons.FOLDER, evt -> FileUtils.revealInFileManager(this, subFile)));
        menu.addSeparator();
        menu.add(PopupMenuUtils.createMenuItem("复制本地路径", AppIcons.CASE, evt -> {
            StringSelection sel = new StringSelection(subFile.getAbsolutePath());
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, sel);
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.KEYMANAGER_MSG_COPIED));
        }));
        menu.show(e.getComponent(), e.getX(), e.getY());
    }

    public void openDetailDialog() {
        task.ensureSubItemsDiscovered();
        FolderTransferDetailDialog.showDialog(WindowUtils.findDialogOwner(this), task);
    }

    public void updateView() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::updateView);
            return;
        }

        TransferTask.Status st = task.getStatus();
        Color iconColor;
        switch (st) {
            case RUNNING:
                iconColor = ThemeUtils.getInfoColor();
                break;
            case COMPLETED:
                iconColor = ThemeUtils.getSuccessColor();
                break;
            case FAILED:
                iconColor = ThemeUtils.getDangerColor();
                break;
            case WAITING:
            case CANCELLED:
            default:
                iconColor = UIManager.getColor("Label.disabledForeground");
                break;
        }

        if (task.getType() == TransferTask.Type.UPLOAD) {
            iconLabel.setIcon(AppIcons.TRANSMISSION_UPLOAD.get(AppIcons.SIZE_MEDIUM, iconColor));
        } else {
            iconLabel.setIcon(AppIcons.TRANSMISSION.get(AppIcons.SIZE_MEDIUM, iconColor));
        }

        sizeLabel.setText(task.getFormattedTotalSize());

        // 进度与状态文本
        switch (st) {
            case RUNNING:
                progressBar.setValue(task.getPercent());
                progressBar.setForeground(ThemeUtils.getInfoColor());
                String speed = task.getFormattedSpeed();
                statusLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
                statusLabel.setText(task.getFormattedTransferredSize() + " / " + task.getFormattedTotalSize() + "  •  " + speed + "  •  " + task.getPercent() + "%");
                cancelBtn.setVisible(true);
                break;
            case WAITING:
                progressBar.setValue(0);
                progressBar.setForeground(ThemeUtils.getInfoColor());
                statusLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
                statusLabel.setText(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_WAITING) + "...");
                cancelBtn.setVisible(true);
                break;
            case COMPLETED:
                progressBar.setValue(100);
                progressBar.setForeground(ThemeUtils.getSuccessColor());
                statusLabel.setForeground(ThemeUtils.getSuccessColor());
                statusLabel.setText(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS) + " (" + task.getFormattedTotalSize() + ")");
                cancelBtn.setVisible(false);
                break;
            case FAILED:
                progressBar.setValue(100);
                progressBar.setForeground(ThemeUtils.getDangerColor());
                statusLabel.setForeground(ThemeUtils.getDangerColor());
                String err = task.getErrorMessage();
                statusLabel.setText(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_FAILED) + (err.isEmpty() ? "" : ": " + err));
                cancelBtn.setVisible(false);
                break;
            case CANCELLED:
                progressBar.setValue(task.getPercent());
                progressBar.setForeground(UIManager.getColor("Label.disabledForeground"));
                statusLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
                statusLabel.setText(I18nUtils.getString(I18nKeys.SFTP_TRANSFER_CANCELLED));
                cancelBtn.setVisible(false);
                break;
        }

        revalidate();
        repaint();
    }

    public TransferTask getTask() {
        return task;
    }

    @Override
    protected void paintComponent(Graphics g) {
        if (hovered) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ThemeUtils.getToolButtonHoverBackground());
                g2.fill(new RoundRectangle2D.Float(2, 2, getWidth() - 4, getHeight() - 4, 6, 6));
            } finally {
                g2.dispose();
            }
        }
        super.paintComponent(g);
    }
}
