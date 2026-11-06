package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.transfer.TransferTask;
import com.jgl.bovinishell.ssh.SftpFileItem;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Collections;
import java.util.List;

/**
 * 现代企业级 SFTP 批量删除确认对话框 (SftpBatchDeleteDialog)
 * <p>
 * 对齐 BoviniShell 统一设计系统与 macOS 原生红绿灯规范：
 * 1. 采用 DialogTitleBarPanel，具有标准 34px 标题栏与全栏鼠标拖拽能力；
 * 2. 醒目展示文件与目录分类计数、总数据量汇总胶囊徽标；
 * 3. 现代化极简滚动预览列表，直观呈现即将被删除的具体文件与文件夹；
 * 4. 采用危险色 (Danger Red) 强化删除动作的破坏性认知，默认聚焦“取消”按钮防止误回车。
 */
public class SftpBatchDeleteDialog extends JDialog {

    private static final int DEFAULT_WIDTH = 480;
    private static final int DEFAULT_HEIGHT = 400;
    private static final int MAX_PREVIEW_ITEMS = 50;

    private final List<SftpFileItem> items;
    private boolean confirmed = false;

    private JButton cancelBtn;
    private JButton deleteBtn;

    public SftpBatchDeleteDialog(Window owner, List<SftpFileItem> items) {
        super(WindowUtils.resolveDialogOwner(owner), I18nUtils.getString(I18nKeys.SFTP_DELETE_DIALOG_TITLE), ModalityType.APPLICATION_MODAL);
        this.items = items != null ? items : Collections.emptyList();
        initComponents();
        initEvents();
    }

    private void initComponents() {
        setSize(DEFAULT_WIDTH, DEFAULT_HEIGHT);
        setResizable(false);
        setLocationRelativeTo(getOwner());
        getContentPane().setLayout(new BorderLayout());

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        // 统一顶层窗口样式：macOS 原生全窗口内容与透明标题栏集成，红绿灯 34px 居中
        MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);

        // 1. 顶部标题栏区域
        DialogTitleBarPanel titleBarPanel = new DialogTitleBarPanel(
                this,
                I18nUtils.getString(I18nKeys.SFTP_DELETE_DIALOG_TITLE),
                AppIcons.TAG_MINUS.get(AppIcons.SIZE_TAB)
        );
        getContentPane().add(titleBarPanel, BorderLayout.NORTH);

        // 2. 中部核心内容区
        JPanel centerPanel = new JPanel(new BorderLayout(0, 12));
        centerPanel.setOpaque(false);
        centerPanel.setBorder(new EmptyBorder(16, 20, 12, 20));

        // 2.1 头部提示与统计区域
        JPanel headerPanel = new JPanel();
        headerPanel.setLayout(new BoxLayout(headerPanel, BoxLayout.Y_AXIS));
        headerPanel.setOpaque(false);

        JLabel titleLabel = new JLabel(I18nUtils.getString(I18nKeys.SFTP_DELETE_DIALOG_HEADER, items.size()));
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 14f));
        titleLabel.setForeground(UIManager.getColor("Label.foreground"));
        headerPanel.add(titleLabel);

        headerPanel.add(Box.createVerticalStrut(4));

        JLabel subtitleLabel = new JLabel(I18nUtils.getString(I18nKeys.SFTP_DELETE_DIALOG_SUBTITLE));
        subtitleLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        subtitleLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        headerPanel.add(subtitleLabel);

        headerPanel.add(Box.createVerticalStrut(10));

        // 2.2 数据摘要胶囊区 (Summary Badges)
        long dirCount = items.stream().filter(SftpFileItem::isDirectory).count();
        long fileCount = items.size() - dirCount;
        long totalBytes = items.stream().filter(i -> !i.isDirectory()).mapToLong(SftpFileItem::getSize).sum();

        JPanel badgesPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        badgesPanel.setOpaque(false);

        if (dirCount > 0) {
            badgesPanel.add(createBadge(
                    I18nUtils.getString(I18nKeys.SFTP_DELETE_DIALOG_FOLDERS, dirCount),
                    AppIcons.FOLDER.get(AppIcons.SIZE_TINY)
            ));
        }
        if (fileCount > 0) {
            badgesPanel.add(createBadge(
                    I18nUtils.getString(I18nKeys.SFTP_DELETE_DIALOG_FILES, fileCount),
                    AppIcons.FILE.get(AppIcons.SIZE_TINY)
            ));
        }
        if (totalBytes > 0) {
            badgesPanel.add(createBadge(
                    I18nUtils.getString(I18nKeys.SFTP_DELETE_DIALOG_TOTAL_SIZE, TransferTask.formatSize(totalBytes)),
                    null
            ));
        }
        headerPanel.add(badgesPanel);
        centerPanel.add(headerPanel, BorderLayout.NORTH);

        // 2.3 待删除项目预览列表 (Scrollable Preview List)
        DefaultListModel<SftpFileItem> listModel = new DefaultListModel<>();
        int displayLimit = Math.min(items.size(), MAX_PREVIEW_ITEMS);
        for (int i = 0; i < displayLimit; i++) {
            listModel.addElement(items.get(i));
        }

        JList<SftpFileItem> previewList = new JList<>(listModel);
        previewList.setOpaque(false);
        previewList.setFocusable(false);
        previewList.setSelectionModel(new DefaultListSelectionModel() {
            @Override
            public void setSelectionInterval(int index0, int index1) {
                // 禁止列表内选中，保持只读预览视觉
            }
        });
        previewList.setCellRenderer(new ListCellRenderer<SftpFileItem>() {
            private final JPanel rowPanel = new JPanel(new BorderLayout(8, 0));
            private final JLabel iconLabel = new JLabel();
            private final JLabel nameLabel = new JLabel();
            private final JLabel infoLabel = new JLabel();

            {
                rowPanel.setOpaque(false);
                rowPanel.setBorder(new EmptyBorder(4, 6, 4, 8));
                nameLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
                infoLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
                infoLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

                JPanel leftBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
                leftBox.setOpaque(false);
                leftBox.add(iconLabel);
                leftBox.add(nameLabel);

                rowPanel.add(leftBox, BorderLayout.WEST);
                rowPanel.add(infoLabel, BorderLayout.EAST);
            }

            @Override
            public Component getListCellRendererComponent(JList<? extends SftpFileItem> list, SftpFileItem item,
                                                          int index, boolean isSelected, boolean cellHasFocus) {
                if (item != null) {
                    nameLabel.setText(item.getFilename());
                    nameLabel.setForeground(UIManager.getColor("Label.foreground"));
                    if (item.isDirectory()) {
                        iconLabel.setIcon(AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
                        infoLabel.setText(I18nUtils.getString(I18nKeys.SFTP_TYPE_DIR));
                    } else {
                        iconLabel.setIcon(AppIcons.FILE.get(AppIcons.SIZE_SMALL));
                        infoLabel.setText(TransferTask.formatSize(item.getSize()));
                    }
                }
                return rowPanel;
            }
        });

        JScrollPane scrollPane = new JScrollPane(previewList) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = com.jgl.bovinishell.ui.AreaWallpaperRenderer.forArea(com.jgl.bovinishell.model.AreaType.DIALOG).hasWallpaper();
                    g2.setColor(hasWp ? ThemeUtils.getGlassCardBackground() : ThemeUtils.getInputFieldBackground());
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true),
                new EmptyBorder(4, 4, 4, 4)
        ));

        // 若超出最大预览上限，显示更多条目提示
        if (items.size() > MAX_PREVIEW_ITEMS) {
            JPanel listContainer = new JPanel(new BorderLayout(0, 4));
            listContainer.setOpaque(false);
            listContainer.add(scrollPane, BorderLayout.CENTER);

            int remaining = items.size() - MAX_PREVIEW_ITEMS;
            JLabel moreLabel = new JLabel(I18nUtils.getString(I18nKeys.SFTP_DELETE_DIALOG_MORE_ITEMS, remaining));
            moreLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
            moreLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
            moreLabel.setBorder(new EmptyBorder(2, 4, 0, 0));
            listContainer.add(moreLabel, BorderLayout.SOUTH);

            centerPanel.add(listContainer, BorderLayout.CENTER);
        } else {
            centerPanel.add(scrollPane, BorderLayout.CENTER);
        }

        getContentPane().add(centerPanel, BorderLayout.CENTER);

        // 3. 底部操作按钮栏
        JPanel bottomPanel = new JPanel(new BorderLayout());
        bottomPanel.setOpaque(false);
        bottomPanel.setBackground(cardBg);
        bottomPanel.setBorder(new CompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(10, 16, 12, 16)
        ));

        JPanel btnBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        btnBox.setOpaque(false);

        cancelBtn = new JButton(I18nUtils.getString(I18nKeys.SFTP_DELETE_DIALOG_CANCEL_BTN));
        cancelBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 4,16,4,16;");
        btnBox.add(cancelBtn);

        deleteBtn = new JButton(I18nUtils.getString(I18nKeys.SFTP_DELETE_DIALOG_CONFIRM_BTN));
        deleteBtn.putClientProperty(FlatClientProperties.STYLE,
                "arc: 6; background: #E53935; foreground: #FFFFFF; hoverBackground: #D32F2F; pressedBackground: #C62828; margin: 4,16,4,16; font: bold;");
        btnBox.add(deleteBtn);

        bottomPanel.add(btnBox, BorderLayout.EAST);
        getContentPane().add(bottomPanel, BorderLayout.SOUTH);
        DialogWallpaperSupport.install(this);
    }

    private JPanel createBadge(String text, Icon icon) {
        JPanel badge = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = com.jgl.bovinishell.ui.AreaWallpaperRenderer.forArea(com.jgl.bovinishell.model.AreaType.DIALOG).hasWallpaper();
                    g2.setColor(hasWp ? ThemeUtils.getGlassInputBackground() : ThemeUtils.getInputFieldBackground());
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                    g2.setColor(ThemeUtils.getGlassBorderColor());
                    g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        badge.setOpaque(false);
        badge.setBorder(new EmptyBorder(3, 8, 3, 8));

        if (icon != null) {
            JLabel iconLabel = new JLabel(icon);
            badge.add(iconLabel);
        }
        JLabel textLabel = new JLabel(text);
        textLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        textLabel.setForeground(UIManager.getColor("Label.foreground"));
        badge.add(textLabel);
        return badge;
    }

    private void initEvents() {
        cancelBtn.addActionListener(e -> onCancel());
        deleteBtn.addActionListener(e -> onConfirm());

        // 键盘快捷键绑定：Escape 取消，Enter 彻底删除
        KeyStroke escapeKey = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
        getRootPane().registerKeyboardAction(e -> onCancel(), escapeKey, JComponent.WHEN_IN_FOCUSED_WINDOW);

        KeyStroke enterKey = KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0);
        getRootPane().registerKeyboardAction(e -> onConfirm(), enterKey, JComponent.WHEN_IN_FOCUSED_WINDOW);

        // 弹窗打开后默认聚焦“取消”按钮，防止用户习惯性回车误删
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                cancelBtn.requestFocusInWindow();
            }
        });
    }

    private void onCancel() {
        confirmed = false;
        dispose();
    }

    private void onConfirm() {
        confirmed = true;
        dispose();
    }

    public boolean isConfirmed() {
        return confirmed;
    }

    /**
     * 静态便捷调用方法：唤起批量删除确认弹窗
     *
     * @param owner 父级窗口
     * @param items 待删除的文件/目录模型列表
     * @return true 表示用户确认彻底删除，false 表示取消
     */
    public static boolean showConfirm(Window owner, List<SftpFileItem> items) {
        if (items == null || items.isEmpty()) {
            return false;
        }
        SftpBatchDeleteDialog dialog = new SftpBatchDeleteDialog(owner, items);
        dialog.setVisible(true);
        return dialog.isConfirmed();
    }
}
