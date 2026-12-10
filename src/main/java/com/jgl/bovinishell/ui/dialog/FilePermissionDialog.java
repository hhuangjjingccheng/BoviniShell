package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ssh.SftpFileItem;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListModel;
import javax.swing.DefaultListSelectionModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.beans.Beans;
import java.util.ArrayList;
import java.util.List;

/**
 * 文件与目录权限修改对话框 (FilePermissionDialog)
 * <p>
 * 支持单文件/单目录及多选批量权限编辑：
 * <ul>
 *   <li><b>单选与多选目标展示</b>：单选时展示目标文件名；多选时展示选中项总数及全部选中文件的圆角滚动预览清单（含图标与当前 rwx 权限）；</li>
 *   <li><b>所有者 (Owner)、组 (Group)、其他 (Others)</b>：三段式圆角卡片布局；</li>
 *   <li><b>权限多选控制</b>：读取 (r/4)、写入 (w/2)、执行 (x/1) 状态联动；</li>
 *   <li><b>递归设置子目录选项</b>：当选中项包含目录时自动激活，支持应用到文件/目录/全量的智能递归过滤。</li>
 * </ul>
 */
public class FilePermissionDialog extends JDialog {

    private static final int DEFAULT_WIDTH = 340;
    private static final int BATCH_WIDTH = 380;
    private static final int DEFAULT_HEIGHT = 520;
    private static final int CARD_CORNER_RADIUS = 8;
    private static final int CARD_GAP = 10;
    private static final int TARGET_ROW_HEIGHT = 26;
    private static final int RECURSIVE_FLAG_ALL = 3;
    private static final int RECURSIVE_FLAG_FILES = 1;
    private static final int RECURSIVE_FLAG_DIRS = 2;

    /**
     * 待修改权限的目标文件/目录不可变描述载体。
     *
     * @param name        文件或目录名称
     * @param permissions 当前整型权限位
     * @param directory   是否为目录
     */
    public record PermissionTarget(String name, int permissions, boolean directory) {
    }

    private final List<PermissionTarget> targets;

    private JLabel fileNameLabel;
    private JList<PermissionTarget> selectedFilesList;

    private JCheckBox ownerReadCb;
    private JCheckBox ownerWriteCb;
    private JCheckBox ownerExecCb;

    private JCheckBox groupReadCb;
    private JCheckBox groupWriteCb;
    private JCheckBox groupExecCb;

    private JCheckBox othersReadCb;
    private JCheckBox othersWriteCb;
    private JCheckBox othersExecCb;

    private JCheckBox recursiveCb;
    private JRadioButton applyAllRb;
    private JRadioButton applyFilesOnlyRb;
    private JRadioButton applyDirsOnlyRb;

    private JButton cancelBtn;
    private JButton okBtn;

    private PermissionResult result;

    /**
     * @wbp.parser.constructor
     * 设计时无参构造函数（专供可视化设计器使用）
     */
    public FilePermissionDialog() {
        this(null, "example.txt", 0755, false);
    }

    /**
     * 构造单文件/单目录权限编辑对话框实例。
     *
     * @param owner              父级窗口
     * @param fileName           目标文件名或路径
     * @param currentPermissions 当前权限的八进制/整型数值
     * @param isDirectory        当前目标是否为目录
     */
    public FilePermissionDialog(Window owner, String fileName, int currentPermissions, boolean isDirectory) {
        this(owner, List.of(new PermissionTarget(
                fileName != null ? fileName : I18nUtils.getString(I18nKeys.FILEPERM_LABEL_FILE_NAME),
                currentPermissions,
                isDirectory
        )));
    }

    /**
     * 构造支持单选与多选批量的文件权限编辑对话框实例。
     *
     * @param owner   父级窗口
     * @param targets 选中的目标文件/目录列表
     */
    public FilePermissionDialog(Window owner, List<PermissionTarget> targets) {
        super(WindowUtils.resolveDialogOwner(owner), I18nUtils.getString(I18nKeys.FILEPERM_TITLE), ModalityType.APPLICATION_MODAL);
        if (targets == null || targets.isEmpty()) {
            this.targets = List.of(new PermissionTarget(
                    I18nUtils.getString(I18nKeys.FILEPERM_LABEL_FILE_NAME), 0644, false));
        } else {
            this.targets = List.copyOf(targets);
        }
        initComponents();
        if (!Beans.isDesignTime()) {
            initData();
            initEvents();
        }
        finalizeDialogLayout();
    }

    /**
     * 基于 SFTP 选中文件项列表构建权限修改对话框。
     */
    public static FilePermissionDialog forSftpItems(Window owner, List<SftpFileItem> items) {
        List<PermissionTarget> mapped = new ArrayList<>();
        if (items != null) {
            for (SftpFileItem item : items) {
                if (item != null && item.getFilename() != null) {
                    mapped.add(new PermissionTarget(item.getFilename(), item.getPermissions(), item.isDirectory()));
                }
            }
        }
        return new FilePermissionDialog(owner, mapped);
    }

    /**
     * 纯 UI 组件初始化
     */
    private void initComponents() {
        boolean batchMode = targets.size() > 1;

        getContentPane().setLayout(new BorderLayout());

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        JPanel rootPanel = new JPanel(new BorderLayout());
        rootPanel.setOpaque(false);
        rootPanel.setBackground(cardBg);
        rootPanel.setBorder(new EmptyBorder(12, 16, 14, 16));

        // 1. 顶部目标文件信息区（单选显示文件名，多选显示选中总数与全部选中文件卡片清单）
        rootPanel.add(createTargetHeaderPanel(batchMode), BorderLayout.NORTH);

        // 2. 中间卡片容器区
        JPanel centerPanel = new JPanel();
        centerPanel.setLayout(new BoxLayout(centerPanel, BoxLayout.Y_AXIS));
        centerPanel.setOpaque(false);

        ownerReadCb = new JCheckBox(I18nUtils.getString(I18nKeys.FILEPERM_READ));
        ownerWriteCb = new JCheckBox(I18nUtils.getString(I18nKeys.FILEPERM_WRITE));
        ownerExecCb = new JCheckBox(I18nUtils.getString(I18nKeys.FILEPERM_EXECUTE));

        groupReadCb = new JCheckBox(I18nUtils.getString(I18nKeys.FILEPERM_READ));
        groupWriteCb = new JCheckBox(I18nUtils.getString(I18nKeys.FILEPERM_WRITE));
        groupExecCb = new JCheckBox(I18nUtils.getString(I18nKeys.FILEPERM_EXECUTE));

        othersReadCb = new JCheckBox(I18nUtils.getString(I18nKeys.FILEPERM_READ));
        othersWriteCb = new JCheckBox(I18nUtils.getString(I18nKeys.FILEPERM_WRITE));
        othersExecCb = new JCheckBox(I18nUtils.getString(I18nKeys.FILEPERM_EXECUTE));

        // 卡片 1：所有者 (Owner)
        JPanel ownerCard = createPermissionCard(I18nUtils.getString(I18nKeys.FILEPERM_OWNER), ownerReadCb, ownerWriteCb, ownerExecCb);
        centerPanel.add(ownerCard);
        centerPanel.add(Box.createVerticalStrut(CARD_GAP));

        // 卡片 2：组 (Group)
        JPanel groupCard = createPermissionCard(I18nUtils.getString(I18nKeys.FILEPERM_GROUP), groupReadCb, groupWriteCb, groupExecCb);
        centerPanel.add(groupCard);
        centerPanel.add(Box.createVerticalStrut(CARD_GAP));

        // 卡片 3：其他 (Others)
        JPanel othersCard = createPermissionCard(I18nUtils.getString(I18nKeys.FILEPERM_OTHERS), othersReadCb, othersWriteCb, othersExecCb);
        centerPanel.add(othersCard);
        centerPanel.add(Box.createVerticalStrut(CARD_GAP));

        // 卡片 4：递归设置子目录 (Recursive)
        JPanel recursiveCard = createRecursiveCard();
        centerPanel.add(recursiveCard);

        rootPanel.add(centerPanel, BorderLayout.CENTER);
        getContentPane().add(rootPanel, BorderLayout.CENTER);

        // 3. 底部操作按钮栏（通栏 1px 顶部分割线，与全应用模态对话框底栏视觉统一）
        JPanel bottomBar = new JPanel(new BorderLayout());
        bottomBar.setOpaque(false);
        bottomBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(10, 16, 12, 16)
        ));

        JPanel btnBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        btnBox.setOpaque(false);

        cancelBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        cancelBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 13f));
        cancelBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        okBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_OK));
        okBtn.setFont(FontUtils.getUIFont(Font.BOLD, 13f));
        okBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        okBtn.putClientProperty("JButton.buttonType", "default");
        okBtn.setBackground(new Color(0x1E, 0x80, 0xFF));
        okBtn.setForeground(Color.WHITE);

        btnBox.add(cancelBtn);
        btnBox.add(okBtn);
        bottomBar.add(btnBox, BorderLayout.EAST);

        getContentPane().add(bottomBar, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(okBtn);
    }

    /**
     * 在标题文本、复选框与多选文件列表数据全部填充完成后挂载壁纸/沉浸标题栏并执行精确 pack，
     * 防止因顶部标签空文本测算导致底部递归选项卡片被底栏遮挡。
     */
    private void finalizeDialogLayout() {
        boolean batchMode = targets.size() > 1;
        int minWidth = batchMode ? BATCH_WIDTH : DEFAULT_WIDTH;

        DialogWallpaperSupport.install(this);
        pack();

        Dimension pref = getPreferredSize();
        int dialogWidth = Math.max(minWidth, pref.width);
        int targetHeight = Math.max(DEFAULT_HEIGHT, pref.height);
        setSize(dialogWidth, targetHeight);
        setMinimumSize(new Dimension(dialogWidth, targetHeight));
        validate();
        setLocationRelativeTo(getOwner());
    }

    /**
     * 构建顶部文件展示区域：
     * 单选展示单个文件名，多选（如同时选中 2 个文件）在顶部完整罗列所选文件及其图标与当前权限。
     */
    private JPanel createTargetHeaderPanel(boolean batchMode) {
        JPanel topPanel = new JPanel(new BorderLayout(0, 6));
        topPanel.setOpaque(false);
        topPanel.setBorder(new EmptyBorder(0, 2, 10, 2));

        fileNameLabel = new JLabel();
        fileNameLabel.setForeground(UIManager.getColor("Label.foreground"));

        if (!batchMode) {
            fileNameLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 14f));
            topPanel.add(fileNameLabel, BorderLayout.CENTER);
            return topPanel;
        }

        fileNameLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
        topPanel.add(fileNameLabel, BorderLayout.NORTH);

        DefaultListModel<PermissionTarget> listModel = new DefaultListModel<>();
        for (PermissionTarget target : targets) {
            listModel.addElement(target);
        }

        selectedFilesList = new JList<>(listModel);
        selectedFilesList.setOpaque(false);
        selectedFilesList.setFocusable(false);
        selectedFilesList.setFixedCellHeight(TARGET_ROW_HEIGHT);
        selectedFilesList.setSelectionModel(new DefaultListSelectionModel() {
            @Override
            public void setSelectionInterval(int index0, int index1) {
                // 只读展示选中目标清单，禁用内部二次选中高亮
            }
        });
        selectedFilesList.setCellRenderer(new ListCellRenderer<>() {
            private final JPanel rowPanel = new JPanel(new BorderLayout(6, 0));
            private final JLabel iconLabel = new JLabel();
            private final JLabel nameLabel = new JLabel();
            private final JLabel permLabel = new JLabel();

            {
                rowPanel.setOpaque(false);
                rowPanel.setBorder(new EmptyBorder(2, 8, 2, 8));
                nameLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
                permLabel.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11f));
                permLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
                rowPanel.add(iconLabel, BorderLayout.WEST);
                rowPanel.add(nameLabel, BorderLayout.CENTER);
                rowPanel.add(permLabel, BorderLayout.EAST);
            }

            @Override
            public Component getListCellRendererComponent(JList<? extends PermissionTarget> list,
                                                          PermissionTarget value,
                                                          int index,
                                                          boolean isSelected,
                                                          boolean cellHasFocus) {
                if (value != null) {
                    iconLabel.setIcon(value.directory()
                            ? AppIcons.FOLDER.get(AppIcons.SIZE_SMALL)
                            : AppIcons.FILE.get(AppIcons.SIZE_SMALL));
                    nameLabel.setText(value.name());
                    nameLabel.setForeground(UIManager.getColor("Label.foreground"));
                    permLabel.setText(formatPermissions(value.permissions()));
                    rowPanel.setToolTipText(value.name());
                }
                return rowPanel;
            }
        });

        JScrollPane scrollPane = new JScrollPane(selectedFilesList) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    g2.setColor(hasWp ? ThemeUtils.getGlassCardBackground() : ThemeUtils.getInputFieldBackground());
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), CARD_CORNER_RADIUS, CARD_CORNER_RADIUS);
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
                new EmptyBorder(3, 2, 3, 2)
        ));
        ScrollBarUtils.applyIdeaScrollBar(scrollPane);

        int visibleRows = Math.clamp(targets.size(), 2, 4);
        int listHeight = visibleRows * TARGET_ROW_HEIGHT + 8;
        scrollPane.setPreferredSize(new Dimension(BATCH_WIDTH - 36, listHeight));

        topPanel.add(scrollPane, BorderLayout.CENTER);
        return topPanel;
    }

    /**
     * 创建单组权限卡片 (包含头部标题栏与主体复选框行)
     */
    private JPanel createPermissionCard(String title, JCheckBox rCb, JCheckBox wCb, JCheckBox xCb) {
        JPanel card = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    g2.setColor(hasWp ? ThemeUtils.getGlassCardBackground() : ThemeUtils.getCardBackgroundColor());
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), CARD_CORNER_RADIUS, CARD_CORNER_RADIUS);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        card.setOpaque(false);
        Color borderColor = ThemeUtils.getGlassBorderColor();
        card.setBorder(BorderFactory.createLineBorder(borderColor, 1, true));

        // 顶部标题栏
        JPanel header = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    Color headerBg = hasWp
                            ? ThemeUtils.getGlassCardHeaderBackground()
                            : (ThemeUtils.isDark() ? new Color(0x2B, 0x2D, 0x30) : new Color(0xEB, 0xEC, 0xF0));
                    g2.setColor(headerBg);
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), CARD_CORNER_RADIUS, CARD_CORNER_RADIUS);
                    g2.fillRect(0, getHeight() - 6, getWidth(), 6);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        header.setOpaque(false);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, borderColor),
                new EmptyBorder(6, 12, 6, 12)
        ));

        JLabel titleLbl = new JLabel(title);
        titleLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        titleLbl.setForeground(UIManager.getColor("Label.foreground"));
        header.add(titleLbl, BorderLayout.WEST);
        card.add(header, BorderLayout.NORTH);

        // 主体复选框区域
        JPanel body = new JPanel(new FlowLayout(FlowLayout.LEFT, 18, 8));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(4, 6, 4, 6));

        styleCheckBox(rCb);
        styleCheckBox(wCb);
        styleCheckBox(xCb);

        body.add(rCb);
        body.add(wCb);
        body.add(xCb);

        card.add(body, BorderLayout.CENTER);
        return card;
    }

    /**
     * 创建递归设置子目录选项卡片
     */
    private JPanel createRecursiveCard() {
        JPanel card = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    g2.setColor(hasWp ? ThemeUtils.getGlassCardBackground() : ThemeUtils.getCardBackgroundColor());
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), CARD_CORNER_RADIUS, CARD_CORNER_RADIUS);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        card.setOpaque(false);
        Color borderColor = ThemeUtils.getGlassBorderColor();
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(borderColor, 1, true),
                new EmptyBorder(8, 12, 10, 12)
        ));

        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setOpaque(false);

        recursiveCb = new JCheckBox(I18nUtils.getString(I18nKeys.FILEPERM_RECURSIVE));
        styleCheckBox(recursiveCb);
        recursiveCb.setAlignmentX(Component.LEFT_ALIGNMENT);
        content.add(recursiveCb);

        content.add(Box.createVerticalStrut(6));

        JPanel radioGroupPanel = new JPanel();
        radioGroupPanel.setLayout(new BoxLayout(radioGroupPanel, BoxLayout.Y_AXIS));
        radioGroupPanel.setOpaque(false);
        radioGroupPanel.setBorder(new EmptyBorder(0, 22, 0, 0));
        radioGroupPanel.setAlignmentX(Component.LEFT_ALIGNMENT);

        applyAllRb = new JRadioButton(I18nUtils.getString(I18nKeys.FILEPERM_APPLY_ALL), true);
        applyFilesOnlyRb = new JRadioButton(I18nUtils.getString(I18nKeys.FILEPERM_APPLY_FILES_ONLY));
        applyDirsOnlyRb = new JRadioButton(I18nUtils.getString(I18nKeys.FILEPERM_APPLY_DIRS_ONLY));

        ButtonGroup bg = new ButtonGroup();
        bg.add(applyAllRb);
        bg.add(applyFilesOnlyRb);
        bg.add(applyDirsOnlyRb);

        styleRadioButton(applyAllRb);
        styleRadioButton(applyFilesOnlyRb);
        styleRadioButton(applyDirsOnlyRb);

        radioGroupPanel.add(applyAllRb);
        radioGroupPanel.add(Box.createVerticalStrut(4));
        radioGroupPanel.add(applyFilesOnlyRb);
        radioGroupPanel.add(Box.createVerticalStrut(4));
        radioGroupPanel.add(applyDirsOnlyRb);

        content.add(radioGroupPanel);
        card.add(content, BorderLayout.CENTER);

        Runnable updateRadioState = () -> {
            boolean enabled = recursiveCb.isEnabled() && recursiveCb.isSelected();
            applyAllRb.setEnabled(enabled);
            applyFilesOnlyRb.setEnabled(enabled);
            applyDirsOnlyRb.setEnabled(enabled);
        };
        recursiveCb.addActionListener(e -> updateRadioState.run());
        updateRadioState.run();

        return card;
    }

    private void styleCheckBox(JCheckBox cb) {
        cb.setOpaque(false);
        cb.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        cb.setFocusPainted(false);
        cb.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private void styleRadioButton(JRadioButton rb) {
        rb.setOpaque(false);
        rb.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        rb.setFocusPainted(false);
        rb.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    /**
     * 运行时数据加载与状态绑定
     */
    private void initData() {
        PermissionTarget primary = targets.get(0);
        if (targets.size() == 1) {
            String singleName = primary.name() != null
                    ? primary.name()
                    : I18nUtils.getString(I18nKeys.FILEPERM_LABEL_FILE_NAME);
            fileNameLabel.setText(singleName);
            fileNameLabel.setToolTipText(singleName);
        } else {
            fileNameLabel.setText(I18nUtils.getString(I18nKeys.FILE_PERM_SELECTED_ITEMS, targets.size()));
        }

        int currentPermissions = primary.permissions();
        ownerReadCb.setSelected((currentPermissions & 0400) != 0);
        ownerWriteCb.setSelected((currentPermissions & 0200) != 0);
        ownerExecCb.setSelected((currentPermissions & 0100) != 0);

        groupReadCb.setSelected((currentPermissions & 0040) != 0);
        groupWriteCb.setSelected((currentPermissions & 0020) != 0);
        groupExecCb.setSelected((currentPermissions & 0010) != 0);

        othersReadCb.setSelected((currentPermissions & 0004) != 0);
        othersWriteCb.setSelected((currentPermissions & 0002) != 0);
        othersExecCb.setSelected((currentPermissions & 0001) != 0);

        // 只要选中项中包含任意目录，即可启用递归设置子目录选项；全为普通文件时禁用
        boolean hasAnyDirectory = targets.stream().anyMatch(PermissionTarget::directory);
        if (!hasAnyDirectory) {
            recursiveCb.setSelected(false);
            recursiveCb.setEnabled(false);
            applyAllRb.setEnabled(false);
            applyFilesOnlyRb.setEnabled(false);
            applyDirsOnlyRb.setEnabled(false);
        }
    }

    /**
     * 注册事件监听与快捷键绑定
     */
    private void initEvents() {
        cancelBtn.addActionListener(e -> {
            result = null;
            dispose();
        });

        okBtn.addActionListener(e -> {
            result = buildCurrentPermissionResult();
            dispose();
        });

        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeDialog");
        getRootPane().getActionMap().put("closeDialog", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                result = null;
                dispose();
            }
        });
    }

    PermissionResult buildCurrentPermissionResult() {
        int permissions = 0;
        if (ownerReadCb.isSelected()) permissions |= 0400;
        if (ownerWriteCb.isSelected()) permissions |= 0200;
        if (ownerExecCb.isSelected()) permissions |= 0100;

        if (groupReadCb.isSelected()) permissions |= 0040;
        if (groupWriteCb.isSelected()) permissions |= 0020;
        if (groupExecCb.isSelected()) permissions |= 0010;

        if (othersReadCb.isSelected()) permissions |= 0004;
        if (othersWriteCb.isSelected()) permissions |= 0002;
        if (othersExecCb.isSelected()) permissions |= 0001;

        boolean recursive = recursiveCb.isEnabled() && recursiveCb.isSelected();
        int targetFlag = RECURSIVE_FLAG_ALL;
        if (applyFilesOnlyRb.isSelected()) {
            targetFlag = RECURSIVE_FLAG_FILES;
        } else if (applyDirsOnlyRb.isSelected()) {
            targetFlag = RECURSIVE_FLAG_DIRS;
        }
        return new PermissionResult(permissions, recursive, targetFlag);
    }

    public static String formatPermissions(int permissions) {
        StringBuilder sb = new StringBuilder(9);
        sb.append((permissions & 0400) != 0 ? 'r' : '-');
        sb.append((permissions & 0200) != 0 ? 'w' : '-');
        sb.append((permissions & 0100) != 0 ? 'x' : '-');
        sb.append((permissions & 0040) != 0 ? 'r' : '-');
        sb.append((permissions & 0020) != 0 ? 'w' : '-');
        sb.append((permissions & 0010) != 0 ? 'x' : '-');
        sb.append((permissions & 0004) != 0 ? 'r' : '-');
        sb.append((permissions & 0002) != 0 ? 'w' : '-');
        sb.append((permissions & 0001) != 0 ? 'x' : '-');
        return sb.toString();
    }

    public List<PermissionTarget> getTargets() {
        return targets;
    }

    public List<String> getSelectedFileNames() {
        List<String> names = new ArrayList<>(targets.size());
        for (PermissionTarget target : targets) {
            names.add(target.name());
        }
        return List.copyOf(names);
    }

    public JLabel getFileNameLabel() {
        return fileNameLabel;
    }

    public JList<PermissionTarget> getSelectedFilesList() {
        return selectedFilesList;
    }

    public boolean isRecursiveOptionEnabled() {
        return recursiveCb != null && recursiveCb.isEnabled();
    }

    public PermissionResult getResult() {
        return result;
    }

    /**
     * 文件权限修改结果封装类
     */
    public static class PermissionResult {
        private final int permissions;
        private final boolean recursive;
        private final int targetFlag;

        public PermissionResult(int permissions, boolean recursive, int targetFlag) {
            this.permissions = permissions;
            this.recursive = recursive;
            this.targetFlag = targetFlag;
        }

        public int getPermissions() {
            return permissions;
        }

        public boolean isRecursive() {
            return recursive;
        }

        public int getTargetFlag() {
            return targetFlag;
        }
    }
}
