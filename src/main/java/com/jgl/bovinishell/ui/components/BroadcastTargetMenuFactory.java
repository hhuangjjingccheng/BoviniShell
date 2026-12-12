package com.jgl.bovinishell.ui.components;

import com.formdev.flatlaf.FlatClientProperties;
import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.event.SendCommandEvent;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ScrollBarUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 统一广播目标选择弹出菜单构建器（命令编辑器与终端底栏共享）。
 * <p>
 * 支持三种广播模式：
 * <ul>
 *     <li>「当前会话」：点击后立即切换并关闭菜单；</li>
 *     <li>「全部会话」：点击后立即切换并关闭菜单；</li>
 *     <li>「指定项目」：点击模式行或下方已打开项目复选框时保持菜单展开，支持一次勾选多个项目或一键全选/清空。</li>
 * </ul>
 */
public final class BroadcastTargetMenuFactory {

    private BroadcastTargetMenuFactory() {
    }

    public record Config(
            Supplier<SendCommandEvent.Target> targetSupplier,
            Consumer<SendCommandEvent.Target> targetSetter,
            Supplier<List<String>> openedFoldersSupplier,
            Supplier<List<String>> selectedOpenedFoldersSupplier,
            BiConsumer<String, Boolean> folderSelectionUpdater,
            Consumer<Collection<String>> selectedFoldersReplacer,
            Supplier<String> activeFolderSupplier,
            Function<String, Integer> folderSessionCountProvider,
            Runnable onStateChanged
    ) {
    }

    /**
     * 构建三级广播模式与已打开项目多选弹出菜单。
     */
    public static JPopupMenu build(Config config) {
        List<String> rawOpened = config.openedFoldersSupplier().get();
        List<String> openedFolders = rawOpened != null ? new ArrayList<>(rawOpened) : List.of();

        JPopupMenu menu = new JPopupMenu();

        SendCommandEvent.Target initialTarget = safeTarget(config.targetSupplier().get());
        JCheckBoxMenuItem currentItem = new JCheckBoxMenuItem(
                I18nUtils.getString(I18nKeys.CMDEDITOR_CURRENT_SESSION),
                initialTarget == SendCommandEvent.Target.CURRENT_SESSION);
        currentItem.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        currentItem.addActionListener(e -> {
            config.targetSetter().accept(SendCommandEvent.Target.CURRENT_SESSION);
            config.onStateChanged().run();
        });
        menu.add(currentItem);

        JCheckBoxMenuItem allItem = new JCheckBoxMenuItem(
                I18nUtils.getString(I18nKeys.CMDEDITOR_ALL_SESSIONS),
                initialTarget == SendCommandEvent.Target.ALL_SESSIONS);
        allItem.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        allItem.addActionListener(e -> {
            config.targetSetter().accept(SendCommandEvent.Target.ALL_SESSIONS);
            config.onStateChanged().run();
        });
        menu.add(allItem);

        // 第三种模式：指定项目（点击不关闭弹窗，方便直接多选下方已打开项目）
        JLabel selectedProjectsCheckIcon = new JLabel();
        selectedProjectsCheckIcon.setPreferredSize(new Dimension(16, 16));
        selectedProjectsCheckIcon.setHorizontalAlignment(SwingConstants.CENTER);
        JLabel selectedProjectsCountLabel = new JLabel();
        selectedProjectsCountLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        selectedProjectsCountLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

        HoverableMenuRow selectedProjectsRow = new HoverableMenuRow(new BorderLayout(8, 0));
        selectedProjectsRow.setBorder(new EmptyBorder(5, 10, 5, 12));
        selectedProjectsRow.add(selectedProjectsCheckIcon, BorderLayout.WEST);
        JLabel selectedProjectsTitle = new JLabel(I18nUtils.getString(I18nKeys.CMD_EDITOR_SELECTED_PROJECTS));
        selectedProjectsTitle.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));
        selectedProjectsRow.add(selectedProjectsTitle, BorderLayout.CENTER);
        selectedProjectsRow.add(selectedProjectsCountLabel, BorderLayout.EAST);
        selectedProjectsRow.installHoverForwarding(
                selectedProjectsCheckIcon, selectedProjectsTitle, selectedProjectsCountLabel);
        menu.add(selectedProjectsRow);

        menu.addSeparator();

        // 已打开项目多选区标题栏 + 全选/清空快捷切换
        JPanel headerRow = new JPanel(new BorderLayout(8, 0));
        headerRow.setOpaque(false);
        headerRow.setBorder(new EmptyBorder(4, 12, 4, 10));

        JLabel headerLabel = new JLabel(I18nUtils.getString(I18nKeys.CMD_EDITOR_OPENED_PROJECTS_HEADER));
        headerLabel.setFont(FontUtils.getUIFont(Font.BOLD, 10.5f));
        headerLabel.setForeground(UIManager.getColor("Label.disabledForeground"));
        headerRow.add(headerLabel, BorderLayout.WEST);

        JButton toggleAllBtn = new JButton();
        toggleAllBtn.putClientProperty("JButton.buttonType", "toolBarButton");
        toggleAllBtn.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 1,6,1,6;");
        toggleAllBtn.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
        toggleAllBtn.setFocusable(false);
        toggleAllBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        headerRow.add(toggleAllBtn, BorderLayout.EAST);
        menu.add(headerRow);

        // 已打开项目多选复选框列表
        JPanel projectsListPanel = new JPanel();
        projectsListPanel.setLayout(new BoxLayout(projectsListPanel, BoxLayout.Y_AXIS));
        projectsListPanel.setOpaque(false);

        List<JCheckBox> projectCheckBoxes = new ArrayList<>();
        Runnable syncPopupVisualState = () -> {
            SendCommandEvent.Target target = safeTarget(config.targetSupplier().get());
            boolean isFolderMode = target == SendCommandEvent.Target.FOLDER_SESSIONS;
            currentItem.setSelected(target == SendCommandEvent.Target.CURRENT_SESSION);
            allItem.setSelected(target == SendCommandEvent.Target.ALL_SESSIONS);
            selectedProjectsCheckIcon.setIcon(isFolderMode ? AppIcons.CHECK_ROUNDED.get(AppIcons.SIZE_TINY) : null);

            List<String> activeSelected = safeList(config.selectedOpenedFoldersSupplier().get());
            Set<String> activeSelectedSet = new HashSet<>(activeSelected);
            selectedProjectsCountLabel.setText(activeSelected.isEmpty() ? "" : "(" + activeSelected.size() + ")");

            boolean allSelected = !openedFolders.isEmpty() && activeSelected.size() == openedFolders.size();
            toggleAllBtn.setText(I18nUtils.getString(
                    allSelected ? I18nKeys.CMD_EDITOR_CLEAR_SELECTED_PROJECTS : I18nKeys.CMD_EDITOR_SELECT_ALL_PROJECTS));

            for (JCheckBox cb : projectCheckBoxes) {
                String folderKey = (String) cb.getClientProperty("folderName");
                cb.setSelected(activeSelectedSet.contains(folderKey));
            }
            config.onStateChanged().run();
            menu.repaint();
        };

        MouseAdapter selectProjectsModeClick = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (!SwingUtilities.isLeftMouseButton(e)) {
                    return;
                }
                config.targetSetter().accept(SendCommandEvent.Target.FOLDER_SESSIONS);
                if (safeList(config.selectedOpenedFoldersSupplier().get()).isEmpty() && !openedFolders.isEmpty()) {
                    String active = config.activeFolderSupplier().get();
                    String initial = (active != null && openedFolders.contains(active)) ? active : openedFolders.get(0);
                    config.folderSelectionUpdater().accept(initial, true);
                }
                syncPopupVisualState.run();
            }
        };
        selectedProjectsRow.addMouseListener(selectProjectsModeClick);
        selectedProjectsCheckIcon.addMouseListener(selectProjectsModeClick);
        selectedProjectsTitle.addMouseListener(selectProjectsModeClick);
        selectedProjectsCountLabel.addMouseListener(selectProjectsModeClick);

        toggleAllBtn.addActionListener(e -> {
            List<String> activeSelected = safeList(config.selectedOpenedFoldersSupplier().get());
            boolean allSelected = !openedFolders.isEmpty() && activeSelected.size() == openedFolders.size();
            config.selectedFoldersReplacer().accept(allSelected ? List.of() : openedFolders);
            config.targetSetter().accept(SendCommandEvent.Target.FOLDER_SESSIONS);
            syncPopupVisualState.run();
        });

        Set<String> initialSelectedSet = new HashSet<>(safeList(config.selectedOpenedFoldersSupplier().get()));
        for (String folder : openedFolders) {
            HoverableMenuRow projectRow = new HoverableMenuRow(new BorderLayout(8, 0));
            projectRow.setBorder(new EmptyBorder(4, 10, 4, 12));

            JCheckBox checkBox = new JCheckBox();
            checkBox.setOpaque(false);
            checkBox.setFocusable(false);
            checkBox.setSelected(initialSelectedSet.contains(folder));
            checkBox.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            checkBox.putClientProperty("folderName", folder);
            projectCheckBoxes.add(checkBox);

            JLabel nameLabel = new JLabel(folder);
            nameLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));

            Integer rawCount = config.folderSessionCountProvider().apply(folder);
            int sessionCount = rawCount != null ? Math.max(0, rawCount) : 0;
            JLabel countLabel = new JLabel(I18nUtils.getString(I18nKeys.CMD_EDITOR_PROJECT_SESSION_COUNT, sessionCount));
            countLabel.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
            countLabel.setForeground(UIManager.getColor("Label.disabledForeground"));

            Runnable toggleFolderSelection = () -> {
                boolean currentlySelected = safeList(config.selectedOpenedFoldersSupplier().get()).contains(folder);
                config.folderSelectionUpdater().accept(folder, !currentlySelected);
                config.targetSetter().accept(SendCommandEvent.Target.FOLDER_SESSIONS);
                syncPopupVisualState.run();
            };

            checkBox.addActionListener(e -> {
                config.folderSelectionUpdater().accept(folder, checkBox.isSelected());
                config.targetSetter().accept(SendCommandEvent.Target.FOLDER_SESSIONS);
                syncPopupVisualState.run();
            });

            MouseAdapter rowClickAdapter = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        toggleFolderSelection.run();
                    }
                }
            };
            projectRow.addMouseListener(rowClickAdapter);
            nameLabel.addMouseListener(rowClickAdapter);
            countLabel.addMouseListener(rowClickAdapter);

            projectRow.add(checkBox, BorderLayout.WEST);
            projectRow.add(nameLabel, BorderLayout.CENTER);
            projectRow.add(countLabel, BorderLayout.EAST);
            projectRow.installHoverForwarding(checkBox, nameLabel, countLabel);
            projectsListPanel.add(projectRow);
        }

        if (openedFolders.size() > 6) {
            JScrollPane projectScroll = new JScrollPane(projectsListPanel);
            projectScroll.setOpaque(false);
            projectScroll.getViewport().setOpaque(false);
            projectScroll.setBorder(BorderFactory.createEmptyBorder());
            projectScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            projectScroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
            projectScroll.setPreferredSize(new Dimension(220, 176));
            ScrollBarUtils.applyIdeaScrollBar(projectScroll);
            menu.add(projectScroll);
        } else {
            menu.add(projectsListPanel);
        }

        syncPopupVisualState.run();
        return menu;
    }

    private static SendCommandEvent.Target safeTarget(SendCommandEvent.Target target) {
        return target != null ? target : SendCommandEvent.Target.CURRENT_SESSION;
    }

    private static List<String> safeList(List<String> list) {
        return list != null ? list : List.of();
    }

    private static final class HoverableMenuRow extends JPanel {
        private boolean hovered;

        HoverableMenuRow(LayoutManager layout) {
            super(layout);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            installHoverForwarding(this);
        }

        void installHoverForwarding(Component... components) {
            MouseAdapter hoverListener = new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    if (!hovered) {
                        hovered = true;
                        repaint();
                    }
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), HoverableMenuRow.this);
                    if (!HoverableMenuRow.this.contains(p) && hovered) {
                        hovered = false;
                        repaint();
                    }
                }
            };
            for (Component c : components) {
                if (c != null) {
                    c.addMouseListener(hoverListener);
                }
            }
        }

        @Override
        public Dimension getMaximumSize() {
            Dimension pref = getPreferredSize();
            return new Dimension(Integer.MAX_VALUE, pref.height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (hovered) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color bg = UIManager.getColor("MenuItem.selectionBackground");
                    if (bg == null) {
                        bg = ThemeUtils.getToolButtonHoverBackground();
                    }
                    g2.setColor(bg);
                    int arc = ThemeUtils.getSmallArc();
                    g2.fillRoundRect(4, 1, Math.max(0, getWidth() - 8), Math.max(0, getHeight() - 2), arc, arc);
                } finally {
                    g2.dispose();
                }
            }
            super.paintComponent(g);
        }
    }
}
