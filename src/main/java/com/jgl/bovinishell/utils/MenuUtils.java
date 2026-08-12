package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.OverrunStyle;
import javafx.scene.layout.HBox;

import java.util.List;
import java.util.function.Consumer;

/**
 * 统一菜单与下拉框构建工具类。
 * 用于实现 IDEA 风格的菜单、Badge 及伪 ComboBox（使用 MenuButton 模拟）。
 */
public class MenuUtils {

    /**
     * 将 MenuButton 模拟成 ComboBox 的单选下拉模式。
     * 选择菜单项后，MenuButton 的文字会自动更新为所选项。
     *
     * @param menuButton      目标 MenuButton
     * @param items           所有选项字符串列表
     * @param defaultSelected 默认选中的字符串
     * @param onSelect        选择发生改变时的回调函数
     */
    public static void setupSelectableMenu(MenuButton menuButton, List<String> items, String defaultSelected, Consumer<String> onSelect) {
        menuButton.getItems().clear();
        menuButton.setText(defaultSelected);
        
        for (int i = 0; i < items.size(); i++) {
            String itemText = items.get(i);
            MenuItem menuItem = createCustomMenuItem(itemText, null, () -> {
                menuButton.setText(itemText);
                if (onSelect != null) {
                    onSelect.accept(itemText);
                }
            });
            if (i == 0) {
                menuItem.getStyleClass().add("idea-menu-first-item");
            }
            if (i == items.size() - 1) {
                menuItem.getStyleClass().add("idea-menu-last-item");
            }
            menuButton.getItems().add(menuItem);
        }
    }

    /**
     * 创建一个标准的 IDEA 风格自定义菜单项，支持左侧图标或统一的左侧留白。
     *
     * @param text   菜单文字
     * @param icon   左侧图标 Node（可为 null）
     * @param action 点击回调
     * @return 构建好的 MenuItem
     */
    public static MenuItem createCustomMenuItem(String text, Node icon, Runnable action) {
        MenuItem item = new MenuItem();
        
        Label titleLabel = new Label(text);
        titleLabel.getStyleClass().add("idea-menu-title");

        HBox box;
        if (icon != null) {
            box = new HBox(8, icon, titleLabel);
        } else {
            box = new HBox(titleLabel);
        }
        box.setAlignment(Pos.CENTER_LEFT);
        
        item.setGraphic(box);
        item.getStyleClass().add("idea-menu-item");
        
        if (action != null) {
            item.setOnAction(e -> action.run());
        }
        return item;
    }

    /**
     * 专为带有 Badge 徽标的项目下拉菜单或列表创建 MenuItem。
     *
     * @param folderName 文件夹名称
     * @param action     点击后的回调
     * @return 包含 Badge 和文字的 MenuItem
     */
    public static MenuItem createProjectMenuItem(String folderName, Runnable action) {
        String displayFolder = AppConstants.DEFAULT_FOLDER.equals(folderName) ? I18nUtils.getString(I18nKeys.INDEX_FOLDER_DEFAULT) : folderName;
        
        String initials = generateInitials(displayFolder);
        String bgColor = getBadgeColor(displayFolder);

        Label badge = new Label(initials);
        badge.getStyleClass().addAll("idea-menu-badge", bgColor);

        Label titleLabel = new Label(displayFolder);
        titleLabel.getStyleClass().add("idea-menu-title");

        HBox projectBox = new HBox(12, badge, titleLabel);
        projectBox.setAlignment(Pos.CENTER_LEFT);
        
        MenuItem folderItem = new MenuItem();
        folderItem.setGraphic(projectBox);
        folderItem.getStyleClass().add("idea-menu-item");
        
        if (action != null) {
            folderItem.setOnAction(e -> action.run());
        }
        return folderItem;
    }

    /**
     * 生成并返回一个文件夹 Badge 节点
     * 
     * @param folderName 文件夹名称
     * @return 包含徽标文字的 Label 节点
     */
    public static Label createProjectBadge(String folderName) {
        String displayFolder = AppConstants.DEFAULT_FOLDER.equals(folderName) ? I18nUtils.getString(I18nKeys.INDEX_FOLDER_DEFAULT) : folderName;
        String initials = generateInitials(displayFolder);
        String bgColor = getBadgeColor(displayFolder);
        Label badge = new Label(initials);
        badge.setTextOverrun(OverrunStyle.CLIP);
        badge.getStyleClass().addAll("idea-menu-badge", bgColor);
        return badge;
    }

    /**
     * 提取名称中的首字母作为徽标文字。
     * 
     * @param name 需要提取首字母的名称
     * @return 提取出的徽标文字
     */
    public static String generateInitials(String name) {
        if (name == null || name.isEmpty()) return "P";
        String[] parts = name.split("[\\s-_]+");
        if (parts.length >= 2) {
            return (parts[0].substring(0, 1) + parts[1].substring(0, 1)).toUpperCase();
        }
        // 如果包含中文字符，取第一个汉字以匹配 20px 徽标尺寸
        if (name.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN)) {
            return name.substring(0, 1);
        }
        if (name.length() >= 2) {
            return name.substring(0, 2).toUpperCase();
        }
        return name.substring(0, 1).toUpperCase();
    }

    /**
     * 根据名称的哈希值分配颜色样式类。
     * 
     * @param name 需要分配颜色的名称
     * @return 颜色样式类名
     */
    public static String getBadgeColor(String name) {
        String[] classes = {"idea-badge-1", "idea-badge-2", "idea-badge-3", "idea-badge-4", "idea-badge-5", "idea-badge-6", "idea-badge-7", "idea-badge-8"};
        int hash = Math.abs(name.hashCode());
        return classes[hash % classes.length];
    }
}
