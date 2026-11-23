package com.jgl.bovinishell.ui.dialog.settings;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.ShortcutManager;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;

/**
 * 快捷键中心设置面板 (KeymapSettingsPanel)。
 * <p>
 * 参考 IntelliJ IDEA Keymap 架构与排版，支持多维度过滤、双向快捷键按键徽章渲染。
 */
public class KeymapSettingsPanel extends JPanel implements SettingsSection {

    public static final String CARD_KEY = "keymap";

    public KeymapSettingsPanel() {
        super(new BorderLayout(0, 10));
        setOpaque(false);
        setBorder(new EmptyBorder(6, 16, 12, 16));
        buildUI();
    }

    private void buildUI() {
        // 1. 顶部检索与统计栏
        JPanel topBar = new JPanel(new BorderLayout(12, 0));
        topBar.setOpaque(false);

        JTextField keymapSearch = new JTextField();
        keymapSearch.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, I18nUtils.getString(I18nKeys.KEYMAP_SEARCH_HINT));
        keymapSearch.putClientProperty(FlatClientProperties.TEXT_FIELD_SHOW_CLEAR_BUTTON, true);
        keymapSearch.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 3,6,3,6;");
        keymapSearch.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));

        JLabel countLabel = new JLabel();
        countLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        countLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        topBar.add(keymapSearch, BorderLayout.CENTER);
        topBar.add(countLabel, BorderLayout.EAST);
        add(topBar, BorderLayout.NORTH);

        // 2. 快捷键清单与过滤
        List<KeymapEntry> allEntries = buildAllKeymapEntries();
        List<KeymapEntry> filtered = new ArrayList<>(allEntries);

        // 3. 表格模型与渲染
        KeymapTableModel tableModel = new KeymapTableModel(filtered);
        JTable table = new JTable(tableModel);
        table.setRowHeight(36);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setOpaque(false);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.putClientProperty(FlatClientProperties.STYLE, "selectionArc: 6;");

        table.getColumnModel().getColumn(0).setHeaderValue(I18nUtils.getString(I18nKeys.KEYMAP_COL_ACTION));
        table.getColumnModel().getColumn(1).setHeaderValue(I18nUtils.getString(I18nKeys.KEYMAP_COL_SHORTCUT));
        table.getColumnModel().getColumn(0).setPreferredWidth(330);
        table.getColumnModel().getColumn(1).setPreferredWidth(210);

        table.getColumnModel().getColumn(0).setCellRenderer(new KeymapActionRenderer());
        table.getColumnModel().getColumn(1).setCellRenderer(new KeymapBadgeRenderer());

        countLabel.setText(I18nUtils.getMessage(I18nKeys.KEYMAP_MATCH_COUNT, filtered.size()));

        // 搜索框过滤事件
        keymapSearch.getDocument().addDocumentListener(new DocumentListener() {
            private void updateFilter() {
                String q = keymapSearch.getText().trim();
                filtered.clear();
                for (KeymapEntry entry : allEntries) {
                    if (entry.matches(q)) {
                        filtered.add(entry);
                    }
                }
                tableModel.fireTableDataChanged();
                countLabel.setText(I18nUtils.getMessage(I18nKeys.KEYMAP_MATCH_COUNT, filtered.size()));
            }

            @Override public void insertUpdate(DocumentEvent e) { updateFilter(); }
            @Override public void removeUpdate(DocumentEvent e) { updateFilter(); }
            @Override public void changedUpdate(DocumentEvent e) { updateFilter(); }
        });

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemeUtils.getHeaderSeparatorColor(), 1, true),
                new EmptyBorder(1, 1, 1, 1)
        ));
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        ScrollBarUtils.applyIdeaScrollBar(scroll);

        add(scroll, BorderLayout.CENTER);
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
        // 快捷键面板由 ShortcutManager 驱动，无需保存变更配置
    }

    @Override
    public void applyToConfig(AppConfig config) {
        // 快捷键面板由 ShortcutManager 驱动，无需保存变更配置
    }

    @Override
    public void resetDefaults() {
        // 快捷键面板无需重置
    }

    public static List<KeymapEntry> buildAllKeymapEntries() {
        return new ArrayList<>(ShortcutManager.getAllKeymapEntries());
    }

    public static class KeymapEntry {
        private final String categoryKey;
        private final String actionKey;
        private final String macShortcut;
        private final String winShortcut;
        private final String keywords;

        public KeymapEntry(String categoryKey, String actionKey, String macShortcut, String winShortcut, String keywords) {
            this.categoryKey = categoryKey;
            this.actionKey = actionKey;
            this.macShortcut = macShortcut;
            this.winShortcut = winShortcut;
            this.keywords = keywords != null ? keywords.toLowerCase() : "";
        }

        public String getCategoryKey() {
            return categoryKey;
        }

        public String getActionKey() {
            return actionKey;
        }

        public String getMacShortcut() {
            return macShortcut;
        }

        public String getWinShortcut() {
            return winShortcut;
        }

        public String getCategory() {
            return I18nUtils.getString(categoryKey);
        }

        public String getAction() {
            return I18nUtils.getString(actionKey);
        }

        public String getShortcut() {
            return MacWindowUtils.isMac() ? macShortcut : winShortcut;
        }

        public boolean matches(String query) {
            if (query == null || query.isBlank()) return true;
            String q = query.toLowerCase().trim();
            return getCategory().toLowerCase().contains(q)
                    || getAction().toLowerCase().contains(q)
                    || getShortcut().toLowerCase().contains(q)
                    || macShortcut.toLowerCase().contains(q)
                    || winShortcut.toLowerCase().contains(q)
                    || keywords.contains(q);
        }
    }

    public static class KeymapTableModel extends AbstractTableModel {
        private final List<KeymapEntry> entries;

        public KeymapTableModel(List<KeymapEntry> entries) {
            this.entries = entries;
        }

        @Override
        public int getRowCount() {
            return entries.size();
        }

        @Override
        public int getColumnCount() {
            return 2;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            return entries.get(rowIndex);
        }
    }

    public static class KeymapActionRenderer extends DefaultTableCellRenderer {
        private final JPanel panel = new JPanel(new BorderLayout(8, 0));
        private final JLabel nameLabel = new JLabel();
        private final JLabel catLabel = new JLabel();

        public KeymapActionRenderer() {
            panel.setOpaque(true);
            panel.setBorder(new EmptyBorder(4, 10, 4, 10));
            nameLabel.setFont(FontUtils.getUIFont(Font.BOLD, 12f));
            catLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 10.5f));
            catLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
            panel.add(nameLabel, BorderLayout.WEST);
            panel.add(catLabel, BorderLayout.EAST);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            if (value instanceof KeymapEntry entry) {
                nameLabel.setText(entry.getAction());
                catLabel.setText(entry.getCategory());
                if (isSelected) {
                    panel.setOpaque(true);
                    panel.setBackground(table.getSelectionBackground());
                    nameLabel.setForeground(table.getSelectionForeground());
                    catLabel.setForeground(table.getSelectionForeground());
                } else {
                    panel.setOpaque(row % 2 != 0);
                    panel.setBackground(row % 2 == 0
                            ? new Color(0, 0, 0, 0)
                            : (ThemeUtils.isDark() ? new Color(255, 255, 255, 16) : new Color(0, 0, 0, 12)));
                    nameLabel.setForeground(table.getForeground());
                    catLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
                }
            }
            return panel;
        }
    }

    public static class KeymapBadgeRenderer extends DefaultTableCellRenderer {
        private final JPanel panel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 6));

        public KeymapBadgeRenderer() {
            panel.setOpaque(true);
            panel.setBorder(new EmptyBorder(0, 4, 0, 10));
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            panel.removeAll();
            if (isSelected) {
                panel.setOpaque(true);
                panel.setBackground(table.getSelectionBackground());
            } else {
                panel.setOpaque(row % 2 != 0);
                panel.setBackground(row % 2 == 0
                        ? new Color(0, 0, 0, 0)
                        : (ThemeUtils.isDark() ? new Color(255, 255, 255, 16) : new Color(0, 0, 0, 12)));
            }
            if (value instanceof KeymapEntry entry) {
                String shortcut = entry.getShortcut();
                renderShortcutBadges(panel, shortcut, isSelected);
            }
            return panel;
        }

        public static void renderShortcutBadges(JPanel target, String shortcut, boolean isSelected) {
            if (shortcut == null || shortcut.isBlank()) return;
            String[] rawTokens = shortcut.trim().split("\\s+");
            boolean prevWasKeycap = false;
            String prevToken = null;
            for (int i = 0; i < rawTokens.length; i++) {
                String token = rawTokens[i];
                if (token.isBlank()) continue;
                boolean isSlash = "/".equals(token);
                boolean isConnectorPlus = "+".equals(token)
                        && prevWasKeycap
                        && !isMacModifierSymbol(prevToken)
                        && (i + 1 < rawTokens.length)
                        && !"/".equals(rawTokens[i + 1]);
                if (isSlash || isConnectorPlus) {
                    JLabel sep = new JLabel(token);
                    sep.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
                    sep.setForeground(isSelected ? Color.WHITE : UIManager.getColor("Label.disabledForeground"));
                    target.add(sep);
                    prevWasKeycap = false;
                } else {
                    KeycapBadge badge = new KeycapBadge(token, isSelected);
                    target.add(badge);
                    prevWasKeycap = true;
                }
                prevToken = token;
            }
        }

        private static boolean isMacModifierSymbol(String token) {
            return "⌘".equals(token) || "⌥".equals(token) || "⇧".equals(token) || "⌃".equals(token);
        }
    }

    public static class KeycapBadge extends SettingsDialog.KeycapBadge {
        public KeycapBadge(String text, boolean isSelected) {
            super(text, isSelected);
        }
    }
}
