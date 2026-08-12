package com.jgl.bovinishell.core;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.utils.SvgUtils;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

import java.util.HashMap;
import java.util.Map;
import com.jgl.bovinishell.ssh.SshService;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.MouseButton;

/**
 * 负责渲染终端区域的自定义 Tab 按钮视图并管理水平滚动位置。
 */
public class TerminalTabManager {
    private final ScrollPane customTabScrollPane;
    private final HBox customTabContainer;
    private final TabPane terminalTabPane;
    private final ToggleGroup tabToggleGroup = new ToggleGroup();
    private final Map<Tab, ToggleButton> tabToButtonMap = new HashMap<>();

    /**
     * 构造函数，初始化终端标签页管理器。
     *
     * @param customTabScrollPane 自定义标签的滚动面板
     * @param customTabContainer 自定义标签的容器 (HBox)
     * @param terminalTabPane 终端的 TabPane 组件
     */
    public TerminalTabManager(ScrollPane customTabScrollPane, HBox customTabContainer, TabPane terminalTabPane) {
        this.customTabScrollPane = customTabScrollPane;
        this.customTabContainer = customTabContainer;
        this.terminalTabPane = terminalTabPane;
    }

    /**
     * 获取标签页到按钮的映射关系。
     *
     * @return 标签页和对应的 ToggleButton 的 Map
     */
    public Map<Tab, ToggleButton> getTabToButtonMap() {
        return tabToButtonMap;
    }

    /**
     * 获取标签页按钮的 ToggleGroup。
     *
     * @return 管理所有标签按钮的 ToggleGroup
     */
    public ToggleGroup getTabToggleGroup() {
        return tabToggleGroup;
    }

    /**
     * 为指定的标签页添加自定义按钮。
     *
     * @param tab 需要添加按钮的标签页
     */
    public void addTabButton(Tab tab) {
        // 创建自定义的标签按钮
        ToggleButton btn = createCustomTabButton(tab);
        tabToButtonMap.put(tab, btn);
        customTabContainer.getChildren().add(btn);
    }

    /**
     * 移除指定标签页对应的自定义按钮。
     *
     * @param tab 需要移除按钮的标签页
     */
    public void removeTabButton(Tab tab) {
        ToggleButton btn = tabToButtonMap.remove(tab);
        if (btn != null) {
            // 从容器和 ToggleGroup 中移除该按钮
            customTabContainer.getChildren().remove(btn);
            tabToggleGroup.getToggles().remove(btn);
        }
    }

    /**
     * 将水平滚动条滚动到指定的按钮位置，以确保按钮完全可见。
     *
     * @param btn 需要滚动到可视区域的 ToggleButton
     */
    public void scrollToButton(ToggleButton btn) {
        Platform.runLater(() -> {
            if (customTabScrollPane.getViewportBounds() == null) return;
            double containerWidth = customTabContainer.getBoundsInLocal().getWidth();
            double viewportWidth = customTabScrollPane.getViewportBounds().getWidth();
            
            // 只有当容器宽度大于视口宽度时才需要滚动
            if (containerWidth > viewportWidth) {
                double buttonMinX = btn.getBoundsInParent().getMinX();
                double buttonMaxX = btn.getBoundsInParent().getMaxX();
                double hvalue = customTabScrollPane.getHvalue();
                double viewMinX = hvalue * (containerWidth - viewportWidth);
                double viewMaxX = viewMinX + viewportWidth;
                
                // 判断按钮是否在可视区域之外，并进行相应的滚动位置调整
                if (buttonMinX < viewMinX) {
                    customTabScrollPane.setHvalue(buttonMinX / (containerWidth - viewportWidth));
                } else if (buttonMaxX > viewMaxX) {
                    customTabScrollPane.setHvalue((buttonMaxX - viewportWidth) / (containerWidth - viewportWidth));
                }
            }
        });
    }

    /**
     * 根据传入的 Tab 创建包含特定样式和逻辑的 ToggleButton。
     *
     * @param tab 原始的 Tab 对象
     * @return 构建好的自定义 ToggleButton
     */
    private ToggleButton createCustomTabButton(Tab tab) {
        ToggleButton btn = new ToggleButton();
        btn.setToggleGroup(tabToggleGroup);
        btn.getStyleClass().add("custom-tab-button");
        
        btn.setMaxWidth(Double.MAX_VALUE);
        btn.setMinWidth(120);
        HBox.setHgrow(btn, Priority.ALWAYS);
        
        HBox graphic = new HBox(5);
        graphic.setAlignment(Pos.CENTER);
        
        Node numNode = null;
        Object tabType = tab.getProperties().get("tabType");
        Label textLabel = new Label(tab.getText());
        textLabel.setMinWidth(0);
        HBox.setHgrow(textLabel, Priority.ALWAYS);
        
        // 根据标签类型构建不同的显示内容
        if (AppConstants.TAB_TYPE_TERMINAL.equals(tabType)) {
            // 终端类型的标签处理逻辑
            String num = (String) tab.getProperties().get("tabNumber");
            Label numText = new Label(num != null ? num : "");
            numText.getStyleClass().add("tab-number-label");
            
            SshService sshService = (SshService) tab.getProperties().get("sshService");
            boolean isConnected = (sshService != null && sshService.getSession() != null && sshService.getSession().isOpen());
            // 根据连接状态设置指示器颜色
            String color = isConnected ? AppConstants.COLOR_SUCCESS : AppConstants.COLOR_DANGER;
            Node circleIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/hollow--circle.svg"), color, 20.0);
            
            StackPane stackPane = new StackPane(circleIcon, numText);
            stackPane.setAlignment(Pos.CENTER);
            stackPane.getStyleClass().add("tab-number-container");
            numNode = stackPane;
            
            tab.getProperties().put("numStackPane", stackPane);
            tab.getProperties().put("numText", numText);
            
            Node iconNode = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/terminal.svg"), AppConstants.COLOR_ICON_DARK);
            graphic.getChildren().addAll(iconNode, textLabel);
        } else if (AppConstants.TAB_TYPE_EDITOR.equals(tabType)) {
            // 编辑器类型的标签处理逻辑
            String srvName = (String) tab.getProperties().get("serverName");
            if (srvName != null && !srvName.isEmpty()) {
                Label serverLabel = new Label(srvName);
                Node sepIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/mage--tag-minus-fill.svg"), AppConstants.COLOR_ICON_NORMAL, 12.0);
                graphic.getChildren().addAll(serverLabel, sepIcon, textLabel);
            } else {
                graphic.getChildren().add(textLabel);
            }
        } else {
            // 其他类型直接显示文本
            graphic.getChildren().add(textLabel);
        }
        graphic.setMinWidth(0);
        
        // 构建关闭按钮
        Label closeBtn = new Label();
        Node closeIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/close-rounded.svg"), AppConstants.COLOR_MUTED, 12.0);
        closeBtn.setGraphic(closeIcon);
        closeBtn.getStyleClass().add("custom-tab-close-btn");
        closeBtn.setCursor(Cursor.HAND);
        // 阻止鼠标事件向上传递，避免触发选中逻辑
        closeBtn.setOnMousePressed(e -> e.consume());
        closeBtn.setOnMouseReleased(e -> e.consume());
        closeBtn.setOnMouseClicked(e -> {
            e.consume();
            terminalTabPane.getTabs().remove(tab);
            Event.fireEvent(tab, new Event(Tab.CLOSED_EVENT));
        });
        
        HBox content = new HBox(5);
        content.setAlignment(Pos.CENTER);
        
        Region spacer1 = new Region();
        HBox.setHgrow(spacer1, Priority.ALWAYS);
        
        Region spacer2 = new Region();
        HBox.setHgrow(spacer2, Priority.ALWAYS);
        
        if (numNode != null) {
            content.getChildren().addAll(closeBtn, spacer1, graphic, spacer2, numNode);
        } else {
            content.getChildren().addAll(closeBtn, spacer1, graphic, spacer2);
        }
        content.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(content, Priority.ALWAYS);
        btn.setGraphic(content);
        btn.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        
        Runnable onDoubleClick = (Runnable) tab.getProperties().get("onDoubleClick");
        if (onDoubleClick != null) {
            btn.addEventFilter(MouseEvent.MOUSE_CLICKED, event -> {
                if (event.getClickCount() == 2 && event.getButton() == MouseButton.PRIMARY) {
                    onDoubleClick.run();
                    event.consume();
                }
            });
        }
        
        btn.setOnAction(e -> {
            if (btn.isSelected()) {
                terminalTabPane.getSelectionModel().select(tab);
            } else {
                btn.setSelected(true);
            }
        });
        
        if (tab.getContextMenu() != null) {
            btn.setContextMenu(tab.getContextMenu());
        }
        
        return btn;
    }
}
