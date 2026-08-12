package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.model.ShortcutItem;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeTableCell;
import javafx.scene.control.TreeTableColumn;
import javafx.scene.control.TreeTableView;
import javafx.scene.layout.HBox;

/**
 * 快捷键设置页面的 Controller 控制器。
 * 负责展示和管理应用程序的快捷键列表。
 */
public class SettingsShortcutsController implements ISettingsPage {

    @FXML
    private TreeTableView<ShortcutItem> shortcutsTable;

    @FXML
    private TreeTableColumn<ShortcutItem, String> actionColumn;

    @FXML
    private TreeTableColumn<ShortcutItem, String> shortcutColumn;

    private final SimpleBooleanProperty dirty = new SimpleBooleanProperty(false);

    /**
     * 初始化快捷键设置页面。
     * 配置表格列，绑定数据，并加载默认快捷键数据。
     */
    public void init() {
        actionColumn.setCellValueFactory(param -> param.getValue().getValue().actionNameProperty());
        shortcutColumn.setCellValueFactory(param -> param.getValue().getValue().shortcutProperty());

        shortcutColumn.setCellFactory(column -> new TreeTableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null || item.isEmpty()) {
                    setGraphic(null);
                    setText(null);
                } else {
                    HBox box = new HBox(4);
                    box.setAlignment(Pos.CENTER_RIGHT);
                    String[] keys = item.split("\\+");
                    for (String key : keys) {
                        Label keyLabel = new Label(mapToMacSymbol(key.trim()));
                        keyLabel.getStyleClass().add("keycap");
                        box.getChildren().add(keyLabel);
                    }
                    setGraphic(box);
                    setText(null);
                }
            }
        });

        // 取消列排序，隐藏表头
        actionColumn.setSortable(false);
        shortcutColumn.setSortable(false);

        loadData();
    }

    private void loadData() {
        TreeItem<ShortcutItem> root = new TreeItem<>(new ShortcutItem("Root", "", true));

        // 1. 全局快捷键
        TreeItem<ShortcutItem> global = new TreeItem<>(new ShortcutItem(I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUTS_CAT_GLOBAL), "", true));
        global.setExpanded(true);
        global.getChildren().add(new TreeItem<>(new ShortcutItem(I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUTS_GLOBAL_PALETTE), "⌘+A", false)));
        global.getChildren().add(new TreeItem<>(new ShortcutItem(I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUTS_GLOBAL_SETTINGS), "⌘+,", false)));

        // 2. 终端快捷键
        TreeItem<ShortcutItem> terminal = new TreeItem<>(new ShortcutItem(I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUTS_CAT_TERMINAL), "", true));
        terminal.setExpanded(true);
        terminal.getChildren().add(new TreeItem<>(new ShortcutItem(I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUTS_TERM_CLOSE), "⌘+W", false)));
        terminal.getChildren().add(new TreeItem<>(new ShortcutItem(I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUTS_TERM_UP), "Up", false)));
        terminal.getChildren().add(new TreeItem<>(new ShortcutItem(I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUTS_TERM_DOWN), "Down", false)));
        terminal.getChildren().add(new TreeItem<>(new ShortcutItem(I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUTS_TERM_ESC), "Esc", false)));

        // 3. 编辑器快捷键
        TreeItem<ShortcutItem> editor = new TreeItem<>(new ShortcutItem(I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUTS_CAT_EDITOR), "", true));
        editor.setExpanded(true);
        editor.getChildren().add(new TreeItem<>(new ShortcutItem(I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUTS_EDITOR_SAVE), "⌘+S", false)));
        editor.getChildren().add(new TreeItem<>(new ShortcutItem(I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUTS_EDITOR_EXEC), "⌘+Enter", false)));

        // 4. AI 对话快捷键
        TreeItem<ShortcutItem> aiChat = new TreeItem<>(new ShortcutItem(I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUTS_CAT_AICHAT), "", true));
        aiChat.setExpanded(true);
        aiChat.getChildren().add(new TreeItem<>(new ShortcutItem("BoviniShell AI", "⌘+A", false)));
        aiChat.getChildren().add(new TreeItem<>(new ShortcutItem(I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUTS_AICHAT_SEND), "Enter", false)));
        aiChat.getChildren().add(new TreeItem<>(new ShortcutItem(I18nUtils.getString(I18nKeys.SETTINGS_SHORTCUTS_AICHAT_NEWLINE), "Shift+Enter", false)));

        root.getChildren().addAll(global, terminal, editor, aiChat);
        shortcutsTable.setRoot(root);
    }

    private String mapToMacSymbol(String key) {
        switch (key.toUpperCase()) {
            case "CMD":
            case "⌘":
            case "META":
                return "⌘";
            case "OPTION":
            case "ALT":
            case "⌥":
                return "⌥";
            case "SHIFT":
            case "⇧":
                return "⇧";
            case "CTRL":
            case "CONTROL":
            case "⌃":
                return "⌃";
            case "ENTER":
            case "RETURN":
            case "↩":
                return "↩";
            case "ESC":
            case "ESCAPE":
            case "⎋":
                return "⎋";
            case "UP":
                return "↑";
            case "DOWN":
                return "↓";
            case "LEFT":
                return "←";
            case "RIGHT":
                return "→";
            case "BACKSPACE":
            case "DELETE":
            case "⌫":
                return "⌫";
            default:
                return key;
        }
    }

    /**
     * 获取表示页面是否有未保存更改的属性。
     * @return 脏状态属性
     */
    @Override
    public SimpleBooleanProperty dirtyProperty() {
        return dirty;
    }

    /**
     * 应用快捷键更改。
     */
    @Override
    public void applyChanges() {
        // 目前为只读模式，无需应用更改
    }

    /**
     * 取消更改操作。
     */
    @Override
    public void cancelChanges() {
        // 目前为只读模式，无需取消更改
    }
}
