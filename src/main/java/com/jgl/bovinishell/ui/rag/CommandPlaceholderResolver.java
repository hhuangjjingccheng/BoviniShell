package com.jgl.bovinishell.ui.rag;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.JComponent;

/**
 * 运维排查命令/脚本占位符解析与轻量交互填参工具 ({@code CommandPlaceholderResolver})。
 * <p>
 * 支持安全识别形如 {@code <POD_NAME>}、{@code <pod-name>}、{@code <PID>}、{@code <TARGET_DIR>}
 * 以及 {@code {{NAMESPACE}}} 的参数占位符，自动规避 Shell 重定向（{@code < /etc/hosts}、{@code <<<}、{@code <(...)}）
 * 与成对 XML/HTML 标签（{@code <TAG>...</TAG>}），避免误伤合法 Shell 语法。
 */
public final class CommandPlaceholderResolver {

    /** 匹配 <PARAM_NAME>（仅对尖括号规避重定向/闭合标签）或 {{PARAM_NAME}}（允许出现在 URL/路径中） */
    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile(
            "(?:(?<![<>&/\\\\])(<([A-Za-z][A-Za-z0-9_-]{1,31})>)|(\\{\\{\\s*([A-Za-z][A-Za-z0-9_-]{1,31})\\s*\\}\\}))"
    );

    /**
     * 单个解析出的占位符元数据。
     *
     * @param rawToken     原始占位符文本（如 {@code <POD_NAME>} 或 {@code {{NAMESPACE}}}）
     * @param name         规范化参数名（如 {@code POD_NAME}）
     * @param defaultValue 推荐默认值（可为空字符串）
     */
    public record PlaceholderSpec(String rawToken, String name, String defaultValue) {
    }

    private CommandPlaceholderResolver() {
    }

    /**
     * 从单行命令或多行排查脚本中按出现顺序提取全部不重复的参数占位符。
     */
    public static List<PlaceholderSpec> extractPlaceholders(String script) {
        if (script == null || script.isBlank()) {
            return List.of();
        }
        Map<String, PlaceholderSpec> ordered = new LinkedHashMap<>();
        Matcher matcher = PLACEHOLDER_PATTERN.matcher(script);
        while (matcher.find()) {
            String angleRaw = matcher.group(1);
            String angleName = matcher.group(2);
            String braceRaw = matcher.group(3);
            String braceName = matcher.group(4);
            String rawToken = angleRaw != null ? angleRaw : braceRaw;
            String name = angleName != null ? angleName : braceName;
            if (rawToken == null || name == null || name.isBlank()) {
                continue;
            }
            // 若为尖括号形式且脚本中存在对应的闭合 XML/HTML 标签 </NAME>，判定为标记而非参数占位符
            if (angleName != null && script.contains("</" + angleName + ">")) {
                continue;
            }
            // 若尖括号紧跟字符是 '=' 或 '>' 或 '('，避免误判比较/进程替换语法
            int endIdx = matcher.end();
            if (angleName != null && endIdx < script.length()) {
                char next = script.charAt(endIdx);
                if (next == '(' || next == '>') {
                    continue;
                }
            }
            ordered.putIfAbsent(rawToken, new PlaceholderSpec(rawToken, name, suggestDefaultValue(name)));
        }
        return new ArrayList<>(ordered.values());
    }

    /**
     * 根据常见运维参数名自动推断友好的初始默认值，减少线上救火时的键盘输入。
     */
    static String suggestDefaultValue(String name) {
        if (name == null) {
            return "";
        }
        String norm = name.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        return switch (norm) {
            case "namespace", "ns" -> "default";
            case "target_dir", "dir", "path" -> "/";
            case "domain", "host", "hostname" -> "localhost";
            case "port" -> "443";
            default -> "";
        };
    }

    /**
     * 将用户填写的参数值映射安全替换回命令/脚本；未填写或为空值的占位符保留原样以便用户在编辑器内继续修改。
     */
    public static String applyValues(String script, Map<String, String> values) {
        if (script == null || script.isEmpty() || values == null || values.isEmpty()) {
            return script != null ? script : "";
        }
        String result = script;
        for (Map.Entry<String, String> entry : values.entrySet()) {
            String token = entry.getKey();
            String val = entry.getValue();
            if (token != null && !token.isEmpty() && val != null && !val.isBlank()) {
                result = result.replace(token, val.trim());
            }
        }
        return result;
    }

    /**
     * 检测脚本是否包含参数占位符：
     * <ul>
     *   <li>若无占位符，直接静默返回原始脚本（零打扰）；</li>
     *   <li>若存在占位符且处于图形界面环境，弹出轻量参数填框；用户确认后返回替换后的脚本，点击「跳过」返回原脚本，取消则返回 {@link Optional#empty()}。</li>
     * </ul>
     */
    public static Optional<String> promptAndResolve(Component parent, String title, String script) {
        if (script == null || script.isBlank()) {
            return Optional.empty();
        }
        List<PlaceholderSpec> specs = extractPlaceholders(script);
        if (specs.isEmpty() || GraphicsEnvironment.isHeadless()) {
            return Optional.of(script);
        }

        Window owner = parent != null ? SwingUtilities.getWindowAncestor(parent) : null;
        JDialog dialog = new JDialog(owner,
                I18nUtils.getString(I18nKeys.RAG_PLACEHOLDER_DIALOG_TITLE),
                JDialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBorder(new EmptyBorder(14, 18, 14, 18));
        root.setOpaque(false);

        JPanel topInfo = new JPanel();
        topInfo.setLayout(new BoxLayout(topInfo, BoxLayout.Y_AXIS));
        topInfo.setOpaque(false);

        if (title != null && !title.isBlank()) {
            JLabel titleLbl = new JLabel(title);
            titleLbl.setFont(FontUtils.getUIFont(Font.BOLD, 12.5f));
            titleLbl.setForeground(UIManager.getColor("Label.foreground"));
            titleLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
            topInfo.add(titleLbl);
            topInfo.add(Box.createVerticalStrut(4));
        }

        JLabel descLbl = new JLabel(I18nUtils.getString(I18nKeys.RAG_PLACEHOLDER_DIALOG_DESC));
        descLbl.setFont(FontUtils.getUIFont(Font.PLAIN, 11.5f));
        descLbl.setForeground(UIManager.getColor("Label.disabledForeground"));
        descLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        topInfo.add(descLbl);
        root.add(topInfo, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 0, 5, 10);
        gbc.anchor = GridBagConstraints.WEST;

        Map<String, JTextField> fieldMap = new LinkedHashMap<>();
        JTextField firstEmptyField = null;
        int row = 0;
        for (PlaceholderSpec spec : specs) {
            gbc.gridx = 0;
            gbc.gridy = row;
            gbc.weightx = 0.0;
            gbc.fill = GridBagConstraints.NONE;
            JLabel lbl = new JLabel(spec.rawToken() + ":");
            lbl.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12f));
            lbl.setForeground(UIManager.getColor("Label.foreground"));
            form.add(lbl, gbc);

            gbc.gridx = 1;
            gbc.weightx = 1.0;
            gbc.fill = GridBagConstraints.HORIZONTAL;
            gbc.insets = new Insets(5, 0, 5, 0);
            JTextField field = new JTextField(spec.defaultValue(), 22);
            field.setFont(FontUtils.getTerminalFont(Font.PLAIN, 12.5f));
            field.setPreferredSize(new Dimension(260, 28));
            field.putClientProperty("JTextField.placeholderText", spec.name());
            form.add(field, gbc);
            gbc.insets = new Insets(5, 0, 5, 10);

            fieldMap.put(spec.rawToken(), field);
            if (firstEmptyField == null && spec.defaultValue().isEmpty()) {
                firstEmptyField = field;
            }
            row++;
        }
        root.add(form, BorderLayout.CENTER);

        AtomicReference<Optional<String>> resultRef = new AtomicReference<>(Optional.empty());

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btnRow.setOpaque(false);
        btnRow.setBorder(BorderFactory.createCompoundBorder(
                ThemeUtils.createDynamicMatteBorder(1, 0, 0, 0, ThemeUtils::getHeaderSeparatorColor),
                new EmptyBorder(10, 0, 0, 0)
        ));

        JButton cancelBtn = new JButton(I18nUtils.getString(I18nKeys.COMMON_CANCEL));
        cancelBtn.addActionListener(e -> {
            resultRef.set(Optional.empty());
            dialog.dispose();
        });

        JButton skipBtn = new JButton(I18nUtils.getString(I18nKeys.RAG_PLACEHOLDER_BTN_SKIP));
        skipBtn.addActionListener(e -> {
            resultRef.set(Optional.of(script));
            dialog.dispose();
        });

        JButton applyBtn = new JButton(I18nUtils.getString(I18nKeys.RAG_PLACEHOLDER_BTN_APPLY));
        applyBtn.putClientProperty("JButton.buttonType", "default");
        Runnable confirmAction = () -> {
            Map<String, String> values = new LinkedHashMap<>();
            fieldMap.forEach((k, tf) -> values.put(k, tf.getText()));
            resultRef.set(Optional.of(applyValues(script, values)));
            dialog.dispose();
        };
        applyBtn.addActionListener(e -> confirmAction.run());

        btnRow.add(cancelBtn);
        btnRow.add(skipBtn);
        btnRow.add(applyBtn);
        root.add(btnRow, BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.getRootPane().setDefaultButton(applyBtn);
        dialog.getRootPane().registerKeyboardAction(
                e -> {
                    resultRef.set(Optional.empty());
                    dialog.dispose();
                },
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );

        DialogWallpaperSupport.install(dialog);
        dialog.pack();
        dialog.setMinimumSize(new Dimension(Math.max(420, dialog.getWidth()), dialog.getHeight()));
        dialog.setLocationRelativeTo(owner != null ? owner : parent);

        JTextField focusTarget = firstEmptyField != null
                ? firstEmptyField
                : fieldMap.values().iterator().next();
        SwingUtilities.invokeLater(focusTarget::requestFocusInWindow);

        dialog.setVisible(true);
        return resultRef.get();
    }
}
