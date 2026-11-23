package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.utils.WindowUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.awt.RenderingHints;
import java.awt.Window;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * SSH 主机公钥变更安全告警确认对话框 (HostKeyMismatchDialog)。
 * <p>
 * 当目标服务器呈现的主机公钥 (Host Key) 与本地 {@code ~/.ssh/known_hosts} 中已记录的指纹不匹配时触发。
 * 向用户展示旧公钥与新公钥类型及 SHA256 指纹，提示潜在中间人攻击 (MITM) 或系统重装风险，
 * 并允许用户选择是否信任并更新本地记录。
 */
@SuppressWarnings("SpellCheckingInspection")
public class HostKeyMismatchDialog extends JDialog {
    private static final Logger log = LoggerFactory.getLogger(HostKeyMismatchDialog.class);

    private static final int DIALOG_WIDTH = 580;
    private static final int DIALOG_HEIGHT = 440;

    private boolean accepted = false;

    private final String host;
    private final String expectedType;
    private final String expectedFingerprint;
    private final String actualType;
    private final String actualFingerprint;

    public HostKeyMismatchDialog(
            Window owner,
            String host,
            String expectedType,
            String expectedFingerprint,
            String actualType,
            String actualFingerprint) {
        super(WindowUtils.resolveDialogOwner(owner),
                I18nUtils.getString(I18nKeys.SSH_HOSTKEY_CHANGED_TITLE, "主机公钥变更安全警告"),
                ModalityType.APPLICATION_MODAL);
        this.host = host;
        this.expectedType = expectedType;
        this.expectedFingerprint = expectedFingerprint;
        this.actualType = actualType;
        this.actualFingerprint = actualFingerprint;

        initUI();
    }

    private void initUI() {
        setSize(DIALOG_WIDTH, DIALOG_HEIGHT);
        setResizable(false);
        setLocationRelativeTo(getOwner());
        WindowUtils.installEscapeCloseOperation(this);

        Color bg = ThemeUtils.getCardBackgroundColor();
        getContentPane().setBackground(bg);
        getRootPane().putClientProperty(FlatClientProperties.TITLE_BAR_BACKGROUND, bg);

        JPanel contentBox = new JPanel(new BorderLayout(0, 16));
        contentBox.setOpaque(false);
        contentBox.setBorder(new EmptyBorder(18, 22, 18, 22));

        contentBox.add(createHeaderPanel(), BorderLayout.NORTH);
        contentBox.add(createDetailsPanel(), BorderLayout.CENTER);
        contentBox.add(createButtonsPanel(), BorderLayout.SOUTH);

        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(contentBox, BorderLayout.CENTER);
        DialogWallpaperSupport.install(this);
    }

    private JPanel createHeaderPanel() {
        JPanel headerPanel = new JPanel(new BorderLayout(14, 0));
        headerPanel.setOpaque(false);

        JLabel iconLabel = new JLabel(UIManager.getIcon("OptionPane.warningIcon"));
        headerPanel.add(iconLabel, BorderLayout.WEST);

        JPanel textPanel = new JPanel();
        textPanel.setLayout(new BoxLayout(textPanel, BoxLayout.Y_AXIS));
        textPanel.setOpaque(false);

        JLabel titleLabel = new JLabel(I18nUtils.getString(I18nKeys.SSH_HOSTKEY_CHANGED_HEADER, "目标服务器的主机公钥与本地记录不匹配！"));
        titleLabel.setFont(FontUtils.getUIFont(Font.BOLD, 15f));
        titleLabel.setForeground(new Color(0xD9534F));

        JLabel subLabel = new JLabel("Host Identification Changed: " + host);
        subLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        Color subtleColor = UIManager.getColor("Label.disabledForeground");
        subLabel.setForeground(subtleColor != null ? subtleColor : new Color(0x888888));

        textPanel.add(titleLabel);
        textPanel.add(Box.createVerticalStrut(4));
        textPanel.add(subLabel);

        headerPanel.add(textPanel, BorderLayout.CENTER);
        return headerPanel;
    }

    private JPanel createDetailsPanel() {
        JPanel card = createGlassCard();
        buildKeySection(card);
        buildWarningSection(card);
        return card;
    }

    private JPanel createGlassCard() {
        JPanel card = new JPanel(new GridBagLayout()) {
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
        card.setOpaque(false);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getGlassBorderColor(), 1, true),
                new EmptyBorder(14, 16, 14, 16)
        ));
        return card;
    }

    private void buildKeySection(JPanel card) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 0, 4, 0);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;

        // 原公钥指纹 (known_hosts)
        gbc.gridy = 0;
        JLabel lblOld = new JLabel(I18nUtils.getString(I18nKeys.SSH_HOSTKEY_CHANGED_OLD_KEY, "本地 known_hosts 记录的公钥指纹："));
        lblOld.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        card.add(lblOld, gbc);

        gbc.gridy = 1;
        JTextField oldKeyField = createFingerprintField(expectedType + " " + expectedFingerprint);
        card.add(oldKeyField, gbc);

        // 新公钥指纹 (Server)
        gbc.gridy = 2;
        gbc.insets = new Insets(10, 0, 4, 0);
        JLabel lblNew = new JLabel(I18nUtils.getString(I18nKeys.SSH_HOSTKEY_CHANGED_NEW_KEY, "目标服务器当前呈现的公钥指纹："));
        lblNew.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
        card.add(lblNew, gbc);

        gbc.gridy = 3;
        gbc.insets = new Insets(4, 0, 4, 0);
        JTextField newKeyField = createFingerprintField(actualType + " " + actualFingerprint);
        card.add(newKeyField, gbc);
    }

    private void buildWarningSection(JPanel card) {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(12, 0, 2, 0);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.gridy = 4;

        JTextArea warningArea = new JTextArea(I18nUtils.getString(I18nKeys.SSH_HOSTKEY_CHANGED_WARNING,
                "此现象常见于目标主机重置/重装操作系统、更新 SSH 证书或密钥轮换。但这也可能是中间人攻击 (MITM) 伪造了服务器身份！\n若您确认该变更合法，请点击「信任并更新公钥」继续连接。"));
        warningArea.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        Color subtleColor = UIManager.getColor("Label.disabledForeground");
        warningArea.setForeground(subtleColor != null ? subtleColor : new Color(0x888888));
        warningArea.setOpaque(false);
        warningArea.setEditable(false);
        warningArea.setLineWrap(true);
        warningArea.setWrapStyleWord(true);
        card.add(warningArea, gbc);
    }

    private JTextField createFingerprintField(String text) {
        JTextField field = new JTextField(text);
        field.setEditable(false);
        field.setFont(FontUtils.getTerminalFont(Font.PLAIN, 11.5f));
        field.putClientProperty(FlatClientProperties.STYLE, "arc: 4; margin: 3,6,3,6;");
        field.setPreferredSize(new Dimension(DIALOG_WIDTH - 90, 28));
        return field;
    }

    private JPanel createButtonsPanel() {
        JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        btnPanel.setOpaque(false);

        JButton cancelBtn = new JButton(I18nUtils.getString(I18nKeys.SSH_HOSTKEY_CHANGED_BTN_CANCEL, "中止连接并断开"));
        cancelBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        cancelBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6;");
        cancelBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        cancelBtn.addActionListener(e -> {
            accepted = false;
            dispose();
        });

        JButton updateBtn = new JButton(I18nUtils.getString(I18nKeys.SSH_HOSTKEY_CHANGED_BTN_UPDATE, "信任并更新公钥"));
        updateBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        updateBtn.putClientProperty("JButton.buttonType", "default");
        updateBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6;");
        updateBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        updateBtn.addActionListener(e -> {
            accepted = true;
            dispose();
        });

        btnPanel.add(cancelBtn);
        btnPanel.add(updateBtn);

        // 默认焦点置于安全的中止按钮
        getRootPane().setDefaultButton(cancelBtn);

        return btnPanel;
    }

    public boolean isAccepted() {
        return accepted;
    }

    /**
     * 线程安全且同步阻塞的公钥变更交互确认入口。
     *
     * @param host               主机地址及端口
     * @param expectedType       已记录的公钥类型（如 ssh-ed25519）
     * @param expectedFingerprint 已记录的指纹（如 SHA256:xxx）
     * @param actualType         服务器呈现的公钥类型（如 ecdsa-sha2-nistp256）
     * @param actualFingerprint  服务器呈现的指纹（如 SHA256:yyy）
     * @return 若用户明确确认信任并更新返回 true，取消或异常返回 false
     */
    public static boolean promptForMismatch(
            String host,
            String expectedType,
            String expectedFingerprint,
            String actualType,
            String actualFingerprint) {

        final AtomicBoolean result = new AtomicBoolean(false);

        Runnable showTask = () -> {
            try {
                Window activeWindow = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();
                HostKeyMismatchDialog dialog = new HostKeyMismatchDialog(
                        activeWindow, host,
                        expectedType, expectedFingerprint,
                        actualType, actualFingerprint
                );
                dialog.setVisible(true);
                result.set(dialog.isAccepted());
            } catch (Throwable t) {
                log.error("显示主机公钥冲突确认对话框异常: host={}", host, t);
                result.set(false);
            }
        };

        if (EventQueue.isDispatchThread()) {
            showTask.run();
        } else {
            try {
                EventQueue.invokeAndWait(showTask);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("等待主机公钥确认弹窗线程被中断: host={}", host);
                return false;
            } catch (InvocationTargetException e) {
                log.error("在 EDT 显示主机公钥确认对话框执行失败: host={}", host, e);
                return false;
            }
        }

        return result.get();
    }
}
