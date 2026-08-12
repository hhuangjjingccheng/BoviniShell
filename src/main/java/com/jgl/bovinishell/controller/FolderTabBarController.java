package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.SvgUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.beans.binding.Bindings;
import com.jgl.bovinishell.ui.MacThemeHelper;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.*;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 文件夹标签栏控制器 (Folder Tab Bar)。
 * 控制位于主界面顶部的水平方向的文件夹切换 Tabs。
 * 标签少时均分填满整行，标签多时可左右滚动。
 */
public class FolderTabBarController {
    private static final Logger log = LoggerFactory.getLogger(FolderTabBarController.class);

    @FXML private ScrollPane tabScrollPane;
    @FXML private HBox tabContainer;
    
    /**
     * 应用的主控制器
     */
    private MainController mainController;
    /**
     * 表示 toggleGroup 的字段。
     */
    private ToggleGroup toggleGroup;
    /** 保存当前所有处于激活状态（已打开会话）的文件夹 */
    private Set<String> activeFolders = new LinkedHashSet<>();
    
    /** 当前选中的文件夹，默认为 AppConstants.DEFAULT_FOLDER */
    private String currentFolder = AppConstants.DEFAULT_FOLDER;

    /**
     * 初始化控制器。
     * @param mainController 主控制器实例
     */
    public void init(MainController mainController) {
        this.mainController = mainController;
        this.toggleGroup = new ToggleGroup();
        
        // 鼠标滚轮支持水平滚动
        tabScrollPane.setOnScroll(event -> {
            if (event.getDeltaY() != 0) {
                double delta = event.getDeltaY() * 3;
                double contentWidth = tabContainer.getBoundsInLocal().getWidth();
                double viewportWidth = tabScrollPane.getViewportBounds().getWidth();
                if (contentWidth > viewportWidth) {
                    double hvalue = tabScrollPane.getHvalue() - delta / (contentWidth - viewportWidth);
                    tabScrollPane.setHvalue(Math.max(0, Math.min(1, hvalue)));
                }
                event.consume();
            }
        });
        
        // 延迟执行初始 UI 渲染
        Platform.runLater(() -> {
            addActiveFolder(AppConstants.DEFAULT_FOLDER);
            setActiveFolder(AppConstants.DEFAULT_FOLDER);
        });
    }
    
    /**
     * 添加一个新的活动文件夹到标签栏中。
     * @param folderName 文件夹名称
     */
    public void addActiveFolder(String folderName) {
        if (!activeFolders.contains(folderName)) {
            activeFolders.add(folderName);
            rebuildTabs();
        }
    }
    
    /**
     * 从标签栏中移除某个文件夹（当其下的所有会话都被关闭时）。
     * @param folderName 文件夹名称
     */
    public void removeActiveFolder(String folderName) {
        if (activeFolders.contains(folderName)) {
            activeFolders.remove(folderName);
            if (activeFolders.isEmpty()) {
                activeFolders.add(AppConstants.DEFAULT_FOLDER);
            }
            rebuildTabs();
        }
    }
    
    /**
     * 关闭指定文件夹，移除该文件夹下的所有终端会话并更新状态。
     * @param folder 要关闭的文件夹名称
     */
    private void closeFolder(String folder) {
        if (mainController.getTerminalAreaController() != null) {
            // 关闭目标文件夹下所有的终端实例
            mainController.getTerminalAreaController().closeFolderTerminals(folder);
        }
        activeFolders.remove(folder);
    }
    
    /**
     * 处理点击关闭文件夹标签的逻辑。
     * 1. 如果这是当前应用中剩下的最后一个文件夹标签，会弹出一个自定义确认框，
     *    询问用户是要退出程序还是仅仅最小化窗口。
     * 2. 如果还有多个文件夹标签，则直接调用 closeFolder 进行关闭，并根据情况切换到最左侧标签。
     * 
     * @param folder 需要关闭的目标文件夹名称
     */
    public void handleFolderClose(String folder) {
        if (activeFolders.size() == 1 && activeFolders.contains(folder)) {
            try {
                // 加载自定义的关闭确认对话框
                FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/close-confirm-dialog.fxml"));
                VBox page = loader.load();
                
                // 配置弹窗的基本属性
                Stage dialogStage = new Stage();
                dialogStage.initModality(Modality.WINDOW_MODAL);
                if (tabContainer.getScene() != null && tabContainer.getScene().getWindow() != null) {
                    dialogStage.initOwner(tabContainer.getScene().getWindow()); // 将主窗口设置为弹窗的所有者
                }
                
                Scene scene = new Scene(page);
                ThemeUtils.applyCurrentTheme(scene);
                if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
                    boolean isDark = AppConstants.THEME_DARK.equalsIgnoreCase(ThemeUtils.getEffectiveTheme());
                    MacThemeHelper.setAppearance(isDark);
                }
                dialogStage.setScene(scene);
                
                // 初始化控制器并注入国际化资源
                CloseConfirmDialogController controller = loader.getController();
                controller.setDialogStage(dialogStage, I18nUtils.getBundle());
                
                dialogStage.showAndWait(); // 阻塞等待用户操作
                
                // 获取用户的选择结果并执行相应操作
                String result = controller.getResult();
                if ("EXIT".equals(result)) {
                    Platform.exit();
                    System.exit(0);
                } else if ("MINIMIZE".equals(result)) {
                    if (tabContainer.getScene() != null && tabContainer.getScene().getWindow() instanceof Stage) {
                        ((Stage) tabContainer.getScene().getWindow()).setIconified(true);
                    }
                }
            } catch (IOException e) {
                log.error("Exception occurred: ", e);
            }
            return;
        }
        
        closeFolder(folder);
        
        if (!activeFolders.isEmpty()) {
            String leftmost = activeFolders.iterator().next();
            updateTabs(leftmost);
            mainController.switchFolder(leftmost);
            rebuildTabs();
        } else {
            rebuildTabs();
        }
    }
    
    /**
     * 强行选中指定的文件夹标签，并更新内部状态。
     * @param folderName 目标文件夹名称
     */
    public void setActiveFolder(String folderName) {
        this.currentFolder = folderName;
        addActiveFolder(folderName);
        
        for (Node node : tabContainer.getChildren()) {
            if (node instanceof ToggleButton) {
                ToggleButton btn = (ToggleButton) node;
                if (folderName.equals(btn.getUserData())) {
                    btn.setSelected(true);
                    scrollToButton(btn);
                }
            }
        }
    }
    
    /**
     * 获取当前所有活动的文件夹集合。
     * @return 活动文件夹的集合
     */
    public Set<String> getActiveFolders() {
        return activeFolders;
    }
    
    /**
     * 更新标签栏，兼容性别名方法，等同于 setActiveFolder。
     * @param newCurrentFolder 新的当前文件夹名称
     */
    public void updateTabs(String newCurrentFolder) {
        setActiveFolder(newCurrentFolder);
    }
    
    /**
     * 更新指定文件夹标签上显示的子标签名称
     * @param folderName 目标文件夹名称
     * @param subTabName 子标签名称，如果为 null 则恢复为仅显示文件夹名称
     */
    public void updateSubTabName(String folderName, String subTabName) {
        if (folderName == null) return;
        for (Node node : tabContainer.getChildren()) {
            if (node instanceof ToggleButton) {
                ToggleButton btn = (ToggleButton) node;
                if (folderName.equals(btn.getUserData())) {
                    Object iconLabelObj = btn.getProperties().get("iconLabel");
                    Object subTabLabelObj = btn.getProperties().get("subTabLabel");
                    if (iconLabelObj instanceof Label && subTabLabelObj instanceof Label) {
                        Label iconLabel = (Label) iconLabelObj;
                        Label subTabLabel = (Label) subTabLabelObj;
                        if (subTabName != null && !subTabName.isEmpty()) {
                            iconLabel.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/mage--tag-minus-fill.svg"), AppConstants.COLOR_ICON_NORMAL, 12.0));
                            subTabLabel.setText(subTabName);
                        } else {
                            iconLabel.setGraphic(null);
                            subTabLabel.setText("");
                        }
                    }
                }
            }
        }
    }

    /**
     * 滚动标签栏到指定的按钮使其可见。
     * @param btn 需要滚动到可视区域的按钮对象
     */
    private void scrollToButton(ToggleButton btn) {
        Platform.runLater(() -> {
            if (tabScrollPane.getViewportBounds() == null) return;
            double containerWidth = tabContainer.getBoundsInLocal().getWidth();
            double viewportWidth = tabScrollPane.getViewportBounds().getWidth();
            if (containerWidth > viewportWidth) {
                double buttonMinX = btn.getBoundsInParent().getMinX();
                double buttonMaxX = btn.getBoundsInParent().getMaxX();
                double hvalue = tabScrollPane.getHvalue();
                double viewMinX = hvalue * (containerWidth - viewportWidth);
                double viewMaxX = viewMinX + viewportWidth;
                
                if (buttonMinX < viewMinX) {
                    tabScrollPane.setHvalue(buttonMinX / (containerWidth - viewportWidth));
                } else if (buttonMaxX > viewMaxX) {
                    tabScrollPane.setHvalue((buttonMaxX - viewportWidth) / (containerWidth - viewportWidth));
                }
            }
        });
    }
    
    /**
     * 重绘整个标签栏。
     * 遍历 activeFolders 集合并生成对应的 ToggleButton 组件。
     * 每个按钮设置 HGrow=ALWAYS + maxWidth=MAX_VALUE，使标签均分填满。
     */
    private void rebuildTabs() {
        tabContainer.getChildren().clear();
        toggleGroup.getToggles().clear();
        
        for (String folder : activeFolders) {
            String displayFolder = AppConstants.DEFAULT_FOLDER.equals(folder) ? I18nUtils.getString(I18nKeys.INDEX_FOLDER_DEFAULT) : folder;
            ToggleButton btn = new ToggleButton();
            btn.setUserData(folder);
            btn.setToggleGroup(toggleGroup);
            
            btn.getStyleClass().add("folder-tab-btn");
            
            HBox graphicBox = new HBox(8);
            graphicBox.setAlignment(Pos.CENTER);
            
            HBox textBox = new HBox(4);
            textBox.setAlignment(Pos.CENTER);
            
            Label folderLabel = new Label(displayFolder);
            folderLabel.textFillProperty().bind(btn.textFillProperty());
            
            Label iconLabel = new Label();
            Label subTabLabel = new Label();
            subTabLabel.textFillProperty().bind(btn.textFillProperty());
            
            textBox.getChildren().addAll(folderLabel, iconLabel, subTabLabel);
            
            btn.getProperties().put("iconLabel", iconLabel);
            btn.getProperties().put("subTabLabel", subTabLabel);
            
            Label closeBtn = new Label();
            Node closeIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/close-rounded.svg"), AppConstants.COLOR_ICON_NORMAL, 12.0);
            closeBtn.setGraphic(closeIcon);
            closeBtn.getStyleClass().add("custom-tab-close-btn");
            closeBtn.setOpacity(0.0);
            closeBtn.setCursor(Cursor.HAND);
            
            btn.hoverProperty().addListener((obs, old, isHover) -> {
                closeBtn.setOpacity(isHover ? 1.0 : 0.0);
            });
            
            closeBtn.setOnMousePressed(e -> e.consume());
            closeBtn.setOnMouseReleased(e -> e.consume());
            closeBtn.setOnMouseClicked(e -> {
                e.consume();
                handleFolderClose(folder);
            });
            
            Region spacer1 = new Region();
            HBox.setHgrow(spacer1, Priority.ALWAYS);
            
            Region spacer2 = new Region();
            HBox.setHgrow(spacer2, Priority.ALWAYS);
            
            graphicBox.getChildren().addAll(closeBtn, spacer1, textBox, spacer2);
            btn.setGraphic(graphicBox);
            
            ContextMenu contextMenu = new ContextMenu();
            MenuItem closeItem = new MenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_CLOSE));
            closeItem.setAccelerator(KeyCombination.keyCombination("Shortcut+W"));
            MenuItem closeOtherItem = new MenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_CLOSE_OTHER));
            MenuItem closeAllItem = new MenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_CLOSE_ALL));
            MenuItem closeLeftItem = new MenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_CLOSE_LEFT));
            MenuItem closeRightItem = new MenuItem(I18nUtils.getString(I18nKeys.INDEX_TAB_MENU_CLOSE_RIGHT));

            closeItem.setOnAction(e -> handleFolderClose(folder));
            
            closeOtherItem.setOnAction(e -> {
                List<String> others = new ArrayList<>(activeFolders);
                for (String other : others) {
                    if (!other.equals(folder)) {
                        closeFolder(other);
                    }
                }
                rebuildTabs();
                mainController.switchFolder(folder);
            });
            
            closeAllItem.setOnAction(e -> {
                List<String> all = new ArrayList<>(activeFolders);
                for (String f : all) {
                    closeFolder(f);
                }
                rebuildTabs();
            });
            
            closeLeftItem.setOnAction(e -> {
                List<String> all = new ArrayList<>(activeFolders);
                int index = all.indexOf(folder);
                if (index > 0) {
                    for (int i = 0; i < index; i++) {
                        closeFolder(all.get(i));
                    }
                    rebuildTabs();
                }
            });
            
            closeRightItem.setOnAction(e -> {
                List<String> all = new ArrayList<>(activeFolders);
                int index = all.indexOf(folder);
                if (index >= 0 && index < all.size() - 1) {
                    for (int i = index + 1; i < all.size(); i++) {
                        closeFolder(all.get(i));
                    }
                    rebuildTabs();
                }
            });
            
            contextMenu.getItems().addAll(
                closeItem, 
                closeOtherItem, 
                closeAllItem, 
                closeLeftItem, 
                closeRightItem
            );
            btn.setContextMenu(contextMenu);
            
            folderLabel.setMinWidth(0);
            subTabLabel.setMinWidth(0);
            textBox.setMinWidth(0);

            // 让所有标签的 prefWidth 和 minWidth 保持一致，从而保证在 HBox 分配空间时永远等分
            btn.setPrefWidth(200);
            btn.setMaxWidth(Double.MAX_VALUE);
            btn.setMinWidth(80);
            btn.setAlignment(Pos.CENTER);
            HBox.setHgrow(btn, Priority.ALWAYS);
            
            if (folder.equals(currentFolder)) {
                btn.setSelected(true);
            }
            
            btn.setOnAction(e -> {
                if (!btn.isSelected()) {
                    btn.setSelected(true);
                } else {
                    currentFolder = folder;
                    mainController.switchFolder(folder);
                }
            });
            
            if (!tabContainer.getChildren().isEmpty()) {
                Region separator = new Region();
                separator.getStyleClass().add("folder-tab-separator");
                // 移除外边距，使其高度与标签栏一致
                HBox.setMargin(separator, new Insets(2, 0, 2, 0));
                
                Node lastNode = tabContainer.getChildren().get(tabContainer.getChildren().size() - 1);
                if (lastNode instanceof ToggleButton) {
                    ToggleButton prevBtn = (ToggleButton) lastNode;
                    separator.opacityProperty().bind(
                        Bindings.when(prevBtn.selectedProperty().or(btn.selectedProperty())).then(0.0).otherwise(1.0)
                    );
                }
                tabContainer.getChildren().add(separator);
            }
            
            tabContainer.getChildren().add(btn);
        }
    }
}
