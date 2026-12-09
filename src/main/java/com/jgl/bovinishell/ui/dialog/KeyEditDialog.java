package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.keymanager.Pkcs11HardwareKeyService;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.components.FallbackTextAreaUI;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.ToastUtils;
import com.jgl.bovinishell.utils.WindowUtils;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.nio.file.Files;

/**
 * SSH 密钥属性可视化编辑弹窗 (KeyEditDialog)。
 * <p>
 * 参考运维剧本编排 (PlaybookStepEditDialog) 的交互体验设计：
 * <ul>
 *   <li>支持双击表格行或按 Enter 键触发；</li>
 *   <li>支持密钥别名与私钥文件路径的像素级编辑与文件选择器浏览定位；</li>
 *   <li>实时解析与展示对应公钥文件或 PKCS#11 硬件芯片信息；</li>
 *   <li>支持 Esc 取消与 ⌘+Enter / Ctrl+Enter 快速保存；</li>
 *   <li>无缝集成 macOS 原生交通灯、圆角无边框及 AreaType.DIALOG 毛玻璃壁纸渲染。</li>
 * </ul>
 */
public class KeyEditDialog extends JDialog {

    private static final int DEFAULT_WIDTH = 560;
    private static final int DEFAULT_HEIGHT = 440;
    private static final int MIN_WIDTH = 480;
    private static final int MIN_HEIGHT = 380;

    private final KeyConfig keyConfig;
    private final int keyIndex;
    private final int totalKeys;
    private final int focusColumn;
    private boolean confirmed = false;

    private JTextField nameField;
    private JTextField pathField;
    private JButton browseBtn;
    private JTextArea pubPreviewArea;
    private JScrollPane pubScrollPane;

    private JButton saveBtn;
    private JButton cancelBtn;

    /**
     * 弹出 SSH 密钥可视化编辑对话框。
     *
     * @param owner       父级窗口
     * @param keyConfig   待编辑的密钥对象
     * @param keyIndex    密钥当前索引（1-based）
     * @param totalKeys   密钥总数
     * @param focusColumn 触发双击的列索引（0: 别名，1: 路径）
     * @return 若用户保存成功返回 true，取消则返回 false
     */
    public static boolean showDialog(Window owner, KeyConfig keyConfig, int keyIndex, int totalKeys, int focusColumn) {
        if (keyConfig == null) {
            return false;
        }
        Window resolvedOwner = WindowUtils.resolveDialogOwner(owner);
        KeyEditDialog dialog = new KeyEditDialog(resolvedOwner, keyConfig, keyIndex, totalKeys, focusColumn);
        dialog.setVisible(true);
        return dialog.confirmed;
    }

    public KeyEditDialog(Window owner, KeyConfig keyConfig, int keyIndex, int totalKeys, int focusColumn) {
        super(owner, I18nUtils.getString(I18nKeys.KEYMANAGER_EDIT_TITLE), ModalityType.APPLICATION_MODAL);
        this.keyConfig = keyConfig;
        this.keyIndex = keyIndex;
        this.totalKeys = totalKeys;
        this.focusColumn = focusColumn;

        initUI();
        initShortcuts();
        updatePublicKeyPreview();
    }

    private void initUI() {
        setSize(DEFAULT_WIDTH, DEFAULT_HEIGHT);
        setMinimumSize(new Dimension(MIN_WIDTH, MIN_HEIGHT));
        setLocationRelativeTo(getOwner());
        setResizable(true);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        WindowUtils.installEscapeCloseOperation(this, this::onCancel);

        Color cardBg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(cardBg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, cardBg);

        // macOS 原生透明标题栏与红绿灯融合
        MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT);

        getContentPane().setLayout(new BorderLayout(0, 0));

        // 1. 顶部标准标题栏
        DialogTitleBarPanel titleBarPanel = new DialogTitleBarPanel(
                this,
                I18nUtils.getString(I18nKeys.KEYMANAGER_EDIT_TITLE),
                AppIcons.KEY.get(AppIcons.SIZE_TAB, ThemeUtils.getInfoColor())
        );
        if (keyConfig.getName() != null && !keyConfig.getName().isEmpty()) {
            titleBarPanel.setBadgeText("#" + keyConfig.getName() + (totalKeys > 0 ? (" (" + keyIndex + "/" + totalKeys + ")") : ""));
        }
        getContentPane().add(titleBarPanel, BorderLayout.NORTH);

        // 2. 主体表单卡片
        JPanel contentPanel = new JPanel();
        contentPanel.setLayout(new BoxLayout(contentPanel, BoxLayout.Y_AXIS));
        contentPanel.setOpaque(false);
        contentPanel.setBorder(new EmptyBorder(14, 20, 14, 20));

        // 2.1 密钥别名行
        contentPanel.add(createNameRow());
        contentPanel.add(Box.createVerticalStrut(12));

        // 2.2 私钥文件路径与浏览按钮行
        contentPanel.add(createPathRow());
        contentPanel.add(Box.createVerticalStrut(12));

        // 2.3 公钥内容与指纹实时预览卡片
        contentPanel.add(createPublicKeyPreviewCard());

        getContentPane().add(contentPanel, BorderLayout.CENTER);

        // 3. 底部操作动作栏
        getContentPane().add(createBottomActionBar(), BorderLayout.SOUTH);

        // 4. 挂载弹框壁纸与毛玻璃效果
        DialogWallpaperSupport.install(this);

        // 5. 依据双击列智能激活聚焦
        SwingUtilities.invokeLater(() -> {
            if (focusColumn == 1) {
                pathField.requestFocusInWindow();
                pathField.selectAll();
            } else {
                nameField.requestFocusInWindow();
                nameField.selectAll();
            }
        });
    }

    private static final int STANDARD_FIELD_HEIGHT = 30;

    private JPanel createNameRow() {
        JPanel panel = new JPanel(new BorderLayout(0, 5)) {
            @Override
            public Dimension getMaximumSize() {
                Dimension pref = getPreferredSize();
                return new Dimension(Integer.MAX_VALUE, pref != null ? pref.height : STANDARD_FIELD_HEIGHT + 24);
            }
        };
        panel.setOpaque(false);
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel label = new JLabel(I18nUtils.getString(I18nKeys.KEYMANAGER_EDIT_NAME_LABEL));
        label.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        label.setForeground(UIManager.getColor("Label.foreground"));
        panel.add(label, BorderLayout.NORTH);

        nameField = new JTextField();
        nameField.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        nameField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        nameField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "输入密钥别名，例如：dev-jump-server");
        nameField.setText(keyConfig.getName());
        nameField.setPreferredSize(new Dimension(0, STANDARD_FIELD_HEIGHT));
        nameField.setMinimumSize(new Dimension(0, STANDARD_FIELD_HEIGHT));
        nameField.setMaximumSize(new Dimension(Integer.MAX_VALUE, STANDARD_FIELD_HEIGHT));
        nameField.addActionListener(e -> {
            pathField.requestFocusInWindow();
            pathField.selectAll();
        });
        panel.add(nameField, BorderLayout.CENTER);

        return panel;
    }

    private JPanel createPathRow() {
        JPanel panel = new JPanel(new BorderLayout(0, 5)) {
            @Override
            public Dimension getMaximumSize() {
                Dimension pref = getPreferredSize();
                return new Dimension(Integer.MAX_VALUE, pref != null ? pref.height : STANDARD_FIELD_HEIGHT + 24);
            }
        };
        panel.setOpaque(false);
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel label = new JLabel(I18nUtils.getString(I18nKeys.KEYMANAGER_EDIT_PATH_LABEL));
        label.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        label.setForeground(UIManager.getColor("Label.foreground"));
        panel.add(label, BorderLayout.NORTH);

        JPanel inputWrap = new JPanel(new BorderLayout(8, 0));
        inputWrap.setOpaque(false);
        inputWrap.setPreferredSize(new Dimension(0, STANDARD_FIELD_HEIGHT));
        inputWrap.setMinimumSize(new Dimension(0, STANDARD_FIELD_HEIGHT));
        inputWrap.setMaximumSize(new Dimension(Integer.MAX_VALUE, STANDARD_FIELD_HEIGHT));

        pathField = new JTextField();
        pathField.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
        pathField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
        pathField.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "私钥在本地的绝对路径（例如 ~/.ssh/id_rsa）或 PKCS#11 URI");
        pathField.setText(keyConfig.getPath());
        pathField.setPreferredSize(new Dimension(0, STANDARD_FIELD_HEIGHT));
        pathField.setMinimumSize(new Dimension(0, STANDARD_FIELD_HEIGHT));
        pathField.setMaximumSize(new Dimension(Integer.MAX_VALUE, STANDARD_FIELD_HEIGHT));
        pathField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                updatePublicKeyPreview();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                updatePublicKeyPreview();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                updatePublicKeyPreview();
            }
        });
        inputWrap.add(pathField, BorderLayout.CENTER);

        browseBtn = new JButton(I18nUtils.getString(I18nKeys.KEYMANAGER_EDIT_BTN_BROWSE), AppIcons.FOLDER.get(AppIcons.SIZE_SMALL));
        browseBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        browseBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        browseBtn.setPreferredSize(new Dimension(browseBtn.getPreferredSize().width, STANDARD_FIELD_HEIGHT));
        browseBtn.setMinimumSize(new Dimension(browseBtn.getMinimumSize().width, STANDARD_FIELD_HEIGHT));
        browseBtn.setMaximumSize(new Dimension(browseBtn.getMaximumSize().width, STANDARD_FIELD_HEIGHT));
        browseBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        browseBtn.setFocusable(false);
        browseBtn.addActionListener(e -> onBrowseFile());
        inputWrap.add(browseBtn, BorderLayout.EAST);

        panel.add(inputWrap, BorderLayout.CENTER);
        return panel;
    }

    private JPanel createPublicKeyPreviewCard() {
        JPanel card = new JPanel(new BorderLayout(0, 6));
        card.setOpaque(false);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel pubTitle = new JLabel(I18nUtils.getString(I18nKeys.KEYMANAGER_LIST_PUBLIC_KEY));
        pubTitle.setFont(FontUtils.getUIFont(Font.BOLD, 11.5f));
        pubTitle.setForeground(UIManager.getColor("Label.disabledForeground"));
        card.add(pubTitle, BorderLayout.NORTH);

        pubPreviewArea = new JTextArea();
        FallbackTextAreaUI.apply(pubPreviewArea);
        pubPreviewArea.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
        pubPreviewArea.setEditable(false);
        pubPreviewArea.setLineWrap(true);
        pubPreviewArea.setWrapStyleWord(true);
        pubPreviewArea.setOpaque(false);
        pubPreviewArea.setForeground(ThemeUtils.isDark() ? new Color(223, 225, 229) : new Color(30, 30, 30));
        pubPreviewArea.setCaretColor(pubPreviewArea.getForeground());
        pubPreviewArea.setBorder(new EmptyBorder(6, 8, 6, 8));

        pubScrollPane = new JScrollPane(pubPreviewArea) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                    if (hasWp) {
                        g2.setColor(ThemeUtils.getGlassCardBackground());
                    } else {
                        g2.setColor(ThemeUtils.getInputFieldBackground());
                    }
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                } finally {
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        pubScrollPane.setOpaque(false);
        pubScrollPane.getViewport().setOpaque(false);
        pubScrollPane.setPreferredSize(new Dimension(-1, 130));
        pubScrollPane.setMinimumSize(new Dimension(-1, 90));
        pubScrollPane.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true),
                new EmptyBorder(2, 2, 2, 2)
        ));
        ScrollBarUtils.applyIdeaScrollBar(pubScrollPane);
        card.add(pubScrollPane, BorderLayout.CENTER);

        return card;
    }

    private JPanel createBottomActionBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ThemeUtils.getHeaderSeparatorColor()),
                new EmptyBorder(10, 18, 12, 18)
        ));

        String shortcutKey = MacWindowUtils.isMac() ? "⌘+Enter" : "Ctrl+Enter";
        JLabel shortcutHint = new JLabel(I18nUtils.getString(I18nKeys.KEYMANAGER_UI_HINT_QUICK_SAVE, shortcutKey));
        shortcutHint.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        shortcutHint.setForeground(UIManager.getColor("Label.disabledForeground"));
        shortcutHint.setIcon(AppIcons.KEY.get(12, ThemeUtils.getInfoColor()));
        bar.add(shortcutHint, BorderLayout.WEST);

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightBtns.setOpaque(false);

        cancelBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        cancelBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        cancelBtn.setFocusable(false);
        cancelBtn.addActionListener(e -> onCancel());

        saveBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_SAVE));
        saveBtn.putClientProperty("JButton.buttonType", "default");
        saveBtn.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        saveBtn.setFocusable(false);
        saveBtn.addActionListener(e -> onSave());

        rightBtns.add(cancelBtn);
        rightBtns.add(saveBtn);
        bar.add(rightBtns, BorderLayout.EAST);

        return bar;
    }

    private void onBrowseFile() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle(I18nUtils.getString(I18nKeys.KEYMANAGER_CHOOSER_TITLE));

        String currentPath = pathField.getText().trim();
        File initialDir = null;
        if (!currentPath.isEmpty()) {
            File curFile = new File(currentPath);
            if (curFile.exists()) {
                initialDir = curFile.isDirectory() ? curFile : curFile.getParentFile();
            }
        }
        if (initialDir == null || !initialDir.exists()) {
            File sshDir = new File(System.getProperty("user.home"), ".ssh");
            if (sshDir.exists()) initialDir = sshDir;
        }
        if (initialDir != null) fc.setCurrentDirectory(initialDir);

        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File selected = fc.getSelectedFile();
            if (selected != null) {
                pathField.setText(selected.getAbsolutePath());
                // 若别名为空则自动取文件名作为默认别名
                if (nameField.getText().trim().isEmpty()) {
                    nameField.setText(selected.getName());
                }
                updatePublicKeyPreview();
            }
        }
    }

    private void updatePublicKeyPreview() {
        if (pubPreviewArea == null) return;

        String path = pathField != null ? pathField.getText().trim() : "";
        if (path.isEmpty()) {
            pubPreviewArea.setText(I18nUtils.getString(I18nKeys.KEYMANAGER_EMPTY_HINT));
            return;
        }

        if (Pkcs11HardwareKeyService.isPkcs11Uri(path)) {
            pubPreviewArea.setText(I18nUtils.getString(I18nKeys.KEYMANAGER_BTN_LOAD_PKCS11) + ": " + (nameField != null ? nameField.getText() : "")
                    + "\nURI: " + path
                    + "\n\n(硬件安全密钥：私钥物理隔离驻留于芯片内部，支持 YubiKey/智能卡免密鉴权)");
            return;
        }

        final String targetPath = path;
        AppExecutors.io().execute(() -> {
            File pub = new File(targetPath + ".pub");
            if (!pub.exists() && targetPath.endsWith(".pem")) {
                File altPub = new File(targetPath.substring(0, targetPath.length() - 4) + ".pub");
                if (altPub.exists()) {
                    pub = altPub;
                }
            }
            String previewText;
            if (pub.exists() && pub.isFile()) {
                try {
                    previewText = Files.readString(pub.toPath()).trim();
                } catch (Exception e) {
                    previewText = "(无法读取公钥内容: " + e.getMessage() + ")";
                }
            } else {
                File priv = new File(targetPath);
                if (priv.exists()) {
                    previewText = "私钥文件有效: " + priv.getAbsolutePath()
                            + "\n(未在同级目录下检测到对应 .pub 公钥文件，SSH 连接时将直接解析私钥公钥参数)";
                } else {
                    previewText = "⚠️ 指定的私钥文件在本地不存在: " + targetPath;
                }
            }
            String finalPreview = previewText;
            SwingUtilities.invokeLater(() -> {
                pubPreviewArea.setText(finalPreview);
                pubPreviewArea.setCaretPosition(0);
            });
        });
    }

    private void initShortcuts() {
        int mask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        KeyStroke saveKey = KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, mask);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(saveKey, "saveKeyAction");
        getRootPane().getActionMap().put("saveKeyAction", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                onSave();
            }
        });
    }

    private void onSave() {
        String name = nameField.getText().trim();
        if (name.isEmpty()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.KEYMANAGER_UI_TOAST_ALIAS_EMPTY));
            nameField.requestFocusInWindow();
            return;
        }

        String path = pathField.getText().trim();
        if (path.isEmpty()) {
            ToastUtils.showToast(this, I18nUtils.getString(I18nKeys.KEYMANAGER_UI_TOAST_PATH_EMPTY));
            pathField.requestFocusInWindow();
            return;
        }

        keyConfig.setName(name);
        keyConfig.setPath(path);

        this.confirmed = true;
        dispose();
    }

    private void onCancel() {
        this.confirmed = false;
        dispose();
    }
}
