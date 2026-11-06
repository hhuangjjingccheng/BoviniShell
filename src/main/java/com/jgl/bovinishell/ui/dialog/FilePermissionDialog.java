package com.jgl.bovinishell.ui.dialog;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.KeyStroke;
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

/**
 * 文件与目录权限修改对话框 (FilePermissionDialog)
 * <p>
 * 对标现代 IDE 与专业终端 UI 规范：
 * <ul>
 *   <li><b>所有者 (Owner)、组 (Group)、其他 (Others)</b>：三段式圆角卡片布局；</li>
 *   <li><b>权限多选控制</b>：读取 (r/4)、写入 (w/2)、执行 (x/1) 状态联动；</li>
 *   <li><b>递归设置子目录选项</b>：支持应用到文件/目录/全量的智能递归过滤；</li>
 *   <li><b>扁平质感与主题适配</b>：支持深浅色主题自适应与键盘快捷键绑定。</li>
 * </ul>
 */
public class FilePermissionDialog extends JDialog {

    private static final int DEFAULT_WIDTH = 340;
    private static final int DEFAULT_HEIGHT = 520;
    private static final int CARD_CORNER_RADIUS = 8;
    private static final int CARD_GAP = 10;
    private static final int RECURSIVE_FLAG_ALL = 3;
    private static final int RECURSIVE_FLAG_FILES = 1;
    private static final int RECURSIVE_FLAG_DIRS = 2;

    private JLabel fileNameLabel;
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
     * 设计时无参构造函数（专供 Eclipse WindowBuilder 可视化设计器使用）
     */
    public FilePermissionDialog() {
        this(null, "example.txt", 0755, false);
    }

    /**
     * 构造文件权限编辑对话框实例。
     *
     * @param owner              父级窗口
     * @param fileName           目标文件名或路径
     * @param currentPermissions 当前权限的八进制/整型数值
     * @param isDirectory        当前目标是否为目录
     */
    public FilePermissionDialog(Window owner, String fileName, int currentPermissions, boolean isDirectory) {
        super(WindowUtils.resolveDialogOwner(owner), I18nUtils.getString(I18nKeys.FILEPERM_TITLE), ModalityType.APPLICATION_MODAL);
        initComponents();
        if (!Beans.isDesignTime()) {
            initData(fileName, currentPermissions, isDirectory);
            initEvents();
        }
    }

    /**
     * 纯 UI 组件初始化
     */
    private void initComponents() {
        setSize(DEFAULT_WIDTH, DEFAULT_HEIGHT);
        setMinimumSize(new Dimension(DEFAULT_WIDTH, DEFAULT_HEIGHT));
        setLocationRelativeTo(getOwner());
        getContentPane().setLayout(new BorderLayout());

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        JPanel rootPanel = new JPanel(new BorderLayout());
        rootPanel.setOpaque(false);
        rootPanel.setBackground(cardBg);
        rootPanel.setBorder(new EmptyBorder(12, 16, 12, 16));

        // 1. 顶部文件名标题栏
        JPanel topPanel = new JPanel(new BorderLayout());
        topPanel.setOpaque(false);
        topPanel.setBorder(new EmptyBorder(0, 2, 10, 2));

        fileNameLabel = new JLabel(I18nUtils.getString(I18nKeys.FILEPERM_LABEL_FILE_NAME));
        fileNameLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 14f));
        fileNameLabel.setForeground(UIManager.getColor("Label.foreground"));
        topPanel.add(fileNameLabel, BorderLayout.WEST);
        rootPanel.add(topPanel, BorderLayout.NORTH);

        // 2. 中间卡片容器区
        JPanel centerPanel = new JPanel();
        centerPanel.setLayout(new BoxLayout(centerPanel, BoxLayout.Y_AXIS));
        centerPanel.setOpaque(false);

        // 初始化各个复选框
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

        // 3. 底部操作按钮栏
        JPanel bottomBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 6));
        bottomBar.setOpaque(false);
        bottomBar.setBorder(new EmptyBorder(10, 0, 0, 0));

        cancelBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        cancelBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 13f));
        cancelBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        okBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_OK));
        okBtn.setFont(FontUtils.getUIFont(Font.BOLD, 13f));
        okBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        okBtn.putClientProperty("JButton.buttonType", "default");
        okBtn.setBackground(new Color(0x1E, 0x80, 0xFF));
        okBtn.setForeground(Color.WHITE);

        bottomBar.add(cancelBtn);
        bottomBar.add(okBtn);
        rootPanel.add(bottomBar, BorderLayout.SOUTH);

        getContentPane().add(rootPanel, BorderLayout.CENTER);
        getRootPane().setDefaultButton(okBtn);
        DialogWallpaperSupport.install(this);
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
                    // 填平下方直角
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

        // 联动启用/禁用单选按钮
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
    private void initData(String fileName, int currentPermissions, boolean isDirectory) {
        fileNameLabel.setText(fileName != null ? fileName : I18nUtils.getString(I18nKeys.FILEPERM_LABEL_FILE_NAME));

        // 解析现有权限位 (User / Group / Others)
        ownerReadCb.setSelected((currentPermissions & 0400) != 0);
        ownerWriteCb.setSelected((currentPermissions & 0200) != 0);
        ownerExecCb.setSelected((currentPermissions & 0100) != 0);

        groupReadCb.setSelected((currentPermissions & 0040) != 0);
        groupWriteCb.setSelected((currentPermissions & 0020) != 0);
        groupExecCb.setSelected((currentPermissions & 0010) != 0);

        othersReadCb.setSelected((currentPermissions & 0004) != 0);
        othersWriteCb.setSelected((currentPermissions & 0002) != 0);
        othersExecCb.setSelected((currentPermissions & 0001) != 0);

        // 若不是目录，则禁用递归选项
        if (!isDirectory) {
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

            boolean recursive = recursiveCb.isSelected();
            int targetFlag = RECURSIVE_FLAG_ALL;
            if (applyFilesOnlyRb.isSelected()) {
                targetFlag = RECURSIVE_FLAG_FILES;
            } else if (applyDirsOnlyRb.isSelected()) {
                targetFlag = RECURSIVE_FLAG_DIRS;
            }

            result = new PermissionResult(permissions, recursive, targetFlag);
            dispose();
        });

        // ESC 快捷键关闭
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

    /**
     * 获取用户提交的权限修改配置结果
     *
     * @return PermissionResult 结果对象，若用户取消则返回 null
     */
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
