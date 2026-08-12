package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.BoviniShellApplication;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.ui.MacThemeHelper;
import com.jgl.bovinishell.ui.theme.ThemeExtensionPoint;
import javafx.scene.Scene;
import javafx.scene.control.DialogPane;
import javafx.scene.paint.Color;
import javafx.scene.control.Dialog;
import javafx.scene.control.TextInputDialog;
import javafx.collections.ObservableList;
import javafx.stage.Window;
import com.jgl.bovinishell.ssh.JediTerminalWidget;
import javafx.scene.Node;
import javafx.scene.control.TabPane;
import javafx.scene.control.Tab;
import javafx.scene.Parent;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListCell;

import java.net.URL;
import java.util.List;
import java.util.Set;
import java.util.HashSet;

/**
 * 主题工具类，用于统一向 Scene 或 DialogPane 注入基础样式和当前选中的主题样式。
 */
public class ThemeUtils {

    private static final Set<String> appliedThemeStylesheets = new HashSet<>();
    private static String currentThemeOverride = null;

    private static final String[] BASE_CSS_FILES = {
        "base.css", "layout.css", "tabs.css", "sidebar.css", 
        "components.css", "sftp.css", "notifications.css", "system-info.css"
    };

    /**
     * 计算当前生效的主题 ID (考虑跟随电脑系统的主题设置)。
     * 
     * @return 当前生效的主题 ID
     */
    public static String getEffectiveTheme() {
        if (currentThemeOverride != null) {
            return currentThemeOverride;
        }
        AppConfig config = AppConfigManager.loadConfig();
        if (config.isSyncOsTheme()) {
            return MacThemeHelper.isSystemDarkMode() ? AppConstants.THEME_DARK : AppConstants.THEME_LIGHT;
        }
        return config.getTheme() != null ? config.getTheme() : AppConstants.THEME_LIGHT;
    }

    /**
     * 为指定的 Scene 应用全局基础 CSS 以及当前选中的主题 CSS。
     * 
     * @param scene 需要应用主题的场景对象
     */
    public static void applyCurrentTheme(Scene scene) {
        if (scene == null) return;
        
        for (String file : BASE_CSS_FILES) {
            URL cssUrl = ThemeUtils.class.getResource("/css/" + file);
            if (cssUrl != null && !scene.getStylesheets().contains(cssUrl.toExternalForm())) {
                scene.getStylesheets().add(cssUrl.toExternalForm());
            }
        }
        
        applyThemeExtension(scene.getStylesheets());
        
        // 防止深色主题下弹窗瞬间白屏闪烁
        if (AppConstants.THEME_DARK.equalsIgnoreCase(getEffectiveTheme())) {
            scene.setFill(Color.web("#677b9c"));
        } else {
            scene.setFill(Color.web("#f4f4f4"));
        }
    }

    /**
     * 为指定的 DialogPane 应用全局基础 CSS 以及当前选中的主题 CSS。
     * 
     * @param dialogPane 需要应用主题的对话框面板对象
     */
    public static void applyCurrentTheme(DialogPane dialogPane) {
        if (dialogPane == null) return;
        
        for (String file : BASE_CSS_FILES) {
            URL cssUrl = ThemeUtils.class.getResource("/css/" + file);
            if (cssUrl != null && !dialogPane.getStylesheets().contains(cssUrl.toExternalForm())) {
                dialogPane.getStylesheets().add(cssUrl.toExternalForm());
            }
        }
        
        applyThemeExtension(dialogPane.getStylesheets());
    }

    /**
     * 为指定的 Dialog (Alert/TextInputDialog/ChoiceDialog等) 应用全局基础 CSS 以及当前选中的主题 CSS。
     * 
     * @param dialog 需要应用主题的对话框对象
     */
    public static void applyCurrentTheme(Dialog<?> dialog) {
        if (dialog == null) return;
        
        if (BoviniShellApplication.getPrimaryStage() != null) {
            try {
                if (dialog.getOwner() == null) {
                    dialog.initOwner(BoviniShellApplication.getPrimaryStage());
                }
            } catch (Exception ignored) {}
        }

        // 移除 TextInputDialog 默认的蓝色大问号图标，提供极简现代设计
        if (dialog instanceof TextInputDialog) {
            dialog.setGraphic(null);
        }

        DialogPane dialogPane = dialog.getDialogPane();
        if (dialogPane != null) {
            if (dialog instanceof TextInputDialog) {
                dialogPane.setGraphic(null);
            }
            applyCurrentTheme(dialogPane);
        }
        
        dialog.setOnShowing(e -> {
            if (dialog.getDialogPane() != null) {
                if (dialog instanceof TextInputDialog) {
                    dialog.getDialogPane().setGraphic(null);
                }
                if (dialog.getDialogPane().getScene() != null) {
                    applyCurrentTheme(dialog.getDialogPane().getScene());
                }
            }
        });
    }

    private static void applyThemeExtension(ObservableList<String> stylesheets) {
        applyThemeExtension(stylesheets, getEffectiveTheme());
    }

    private static void applyThemeExtension(ObservableList<String> stylesheets, String effectiveTheme) {
        // 内置暗色主题支持
        URL darkCssUrl = ThemeUtils.class.getResource("/css/dark.css");
        if (darkCssUrl != null) {
            String darkUrlStr = darkCssUrl.toExternalForm();
            if (AppConstants.THEME_DARK.equalsIgnoreCase(effectiveTheme)) {
                if (!stylesheets.contains(darkUrlStr)) {
                    stylesheets.add(darkUrlStr);
                }
                appliedThemeStylesheets.add(darkUrlStr);
            } else {
                stylesheets.remove(darkUrlStr);
            }
        }

        // 插件主题扩展
        if (AppContext.getPluginManager() == null) return;
        List<ThemeExtensionPoint> themes = AppContext.getPluginManager().getExtensions(ThemeExtensionPoint.class);
        for (ThemeExtensionPoint theme : themes) {
            if (theme.getThemeId().equalsIgnoreCase(effectiveTheme)) {
                URL themeUrl = theme.getStylesheetUrl();
                if (themeUrl != null) {
                    String urlStr = themeUrl.toExternalForm();
                    if (!stylesheets.contains(urlStr)) {
                        stylesheets.add(urlStr);
                    }
                    appliedThemeStylesheets.add(urlStr);
                }
                break;
            }
        }
    }

    /**
     * 为指定的 Dialog (Alert/TextInputDialog/ChoiceDialog等) 应用指定的主题 CSS，而不是全局生效的主题。
     * 
     * @param dialog 需要应用主题的对话框对象
     * @param themeId 指定的主题 ID
     */
    public static void applySpecificTheme(Dialog<?> dialog, String themeId) {
        if (dialog == null) return;
        
        if (BoviniShellApplication.getPrimaryStage() != null) {
            try {
                if (dialog.getOwner() == null) {
                    dialog.initOwner(BoviniShellApplication.getPrimaryStage());
                }
            } catch (Exception ignored) {}
        }

        DialogPane dialogPane = dialog.getDialogPane();
        if (dialogPane != null) {
            applyThemeExtension(dialogPane.getStylesheets(), themeId);
        }
        
        dialog.setOnShowing(e -> {
            if (dialog.getDialogPane() != null && dialog.getDialogPane().getScene() != null) {
                Scene scene = dialog.getDialogPane().getScene();
                applyThemeExtension(scene.getStylesheets(), themeId);
                
                if (AppConstants.THEME_DARK.equalsIgnoreCase(themeId)) {
                    scene.setFill(Color.web("#677b9c"));
                } else {
                    scene.setFill(Color.web("#f4f4f4"));
                }
            }
        });
    }

    /**
     * 全局动态无缝切换主题，实时应用到当前所有打开的窗口。
     * 
     * @param targetThemeId 目标主题 ID
     */
    public static void switchThemeGlobal(String targetThemeId) {
        currentThemeOverride = targetThemeId;
        String effectiveTheme = getEffectiveTheme();
        
        URL darkCssUrl = ThemeUtils.class.getResource("/css/dark.css");
        String darkUrlStr = darkCssUrl != null ? darkCssUrl.toExternalForm() : null;
        boolean isDark = AppConstants.THEME_DARK.equalsIgnoreCase(effectiveTheme);

        for (Window window : Window.getWindows()) {
            Scene scene = window.getScene();
            if (scene != null) {
                if (isDark) {
                    if (darkUrlStr != null && !scene.getStylesheets().contains(darkUrlStr)) {
                        scene.getStylesheets().add(darkUrlStr);
                    }
                } else {
                    if (darkUrlStr != null) {
                        scene.getStylesheets().remove(darkUrlStr);
                    }
                }
                
                // 插件主题处理
                if (AppContext.getPluginManager() != null) {
                    List<ThemeExtensionPoint> themePlugins = AppContext.getPluginManager().getExtensions(ThemeExtensionPoint.class);
                    for (ThemeExtensionPoint tp : themePlugins) {
                        URL url = tp.getStylesheetUrl();
                        if (url != null) {
                            String urlStr = url.toExternalForm();
                            if (tp.getThemeId().equalsIgnoreCase(effectiveTheme)) {
                                if (!scene.getStylesheets().contains(urlStr)) {
                                    scene.getStylesheets().add(urlStr);
                                }
                                appliedThemeStylesheets.add(urlStr);
                            } else {
                                scene.getStylesheets().remove(urlStr);
                            }
                        }
                    }
                }
            }
        }
        
        // 动态无缝切换 macOS 原生标题栏外观
        if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
            AppConfig currentConfig = AppConfigManager.loadConfig();
            if (currentConfig.isSyncOsTheme()) {
                MacThemeHelper.setAppearance(MacThemeHelper.isSystemDarkMode());
            } else {
                MacThemeHelper.setAppearance(isDark);
            }
        }

        // 强制向所有注册在案的 JediTerminalWidget 统一广播主题更新通知
        JediTerminalWidget.updateAllThemes();

        // 递归遍历所有场景图，向已打开的 JediTerminalWidget 发送实时主题刷新通知
        for (Window window : Window.getWindows()) {
            Scene scene = window.getScene();
            if (scene != null && scene.getRoot() != null) {
                notifyTerminalWidgets(scene.getRoot());
            }
        }
    }

    private static void notifyTerminalWidgets(Node node) {
        if (node instanceof JediTerminalWidget) {
            ((JediTerminalWidget) node).updateTheme();
        }
        if (node instanceof TabPane) {
            TabPane tabPane = (TabPane) node;
            for (Tab tab : tabPane.getTabs()) {
                if (tab.getContent() != null) {
                    notifyTerminalWidgets(tab.getContent());
                }
                Object nodeObj = tab.getProperties().get("contentNode");
                if (nodeObj instanceof Node) {
                    notifyTerminalWidgets((Node) nodeObj);
                }
                Object widget = tab.getProperties().get("terminalWidget");
                if (widget instanceof JediTerminalWidget) {
                    ((JediTerminalWidget) widget).updateTheme();
                }
            }
        }
        if (node instanceof Parent) {
            for (Node child : ((Parent) node).getChildrenUnmodifiable()) {
                notifyTerminalWidgets(child);
            }
        }
    }

    /**
     * 为指定的 ComboBox 设置单元格 Factory，动态为首项、末项以及单项注入 CSS class
     * 解决 JavaFX ListView 虚拟化导致 CSS :first-child / :last-child 无法精准匹配的问题。
     * 
     * @param <T> ComboBox 数据类型
     * @param comboBox 需要设置单元格工厂的下拉框对象
     */
    public static <T> void setupComboBoxCorners(ComboBox<T> comboBox) {
        if (comboBox == null) return;
        comboBox.setCellFactory(lv -> new ListCell<T>() {
            @Override
            protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    getStyleClass().removeAll("combo-first-item", "combo-last-item", "combo-single-item");
                } else {
                    setText(item.toString());
                    getStyleClass().removeAll("combo-first-item", "combo-last-item", "combo-single-item");
                    int idx = getIndex();
                    int total = getListView() != null && getListView().getItems() != null ? getListView().getItems().size() : 0;
                    if (total == 1) {
                        getStyleClass().add("combo-single-item");
                    } else if (idx == 0) {
                        getStyleClass().add("combo-first-item");
                    } else if (idx == total - 1) {
                        getStyleClass().add("combo-last-item");
                    }
                }
            }
        });
    }
}
