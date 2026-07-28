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

/**
 * 负责渲染终端区域的自定义 Tab 按钮视图并管理水平滚动位置。
 */
public class TerminalTabManager {
    private final ScrollPane customTabScrollPane;
    private final HBox customTabContainer;
    private final TabPane terminalTabPane;
    private final ToggleGroup tabToggleGroup = new ToggleGroup();
    private final Map<Tab, ToggleButton> tabToButtonMap = new HashMap<>();

    public TerminalTabManager(ScrollPane customTabScrollPane, HBox customTabContainer, TabPane terminalTabPane) {
        this.customTabScrollPane = customTabScrollPane;
        this.customTabContainer = customTabContainer;
        this.terminalTabPane = terminalTabPane;
    }

    public Map<Tab, ToggleButton> getTabToButtonMap() {
        return tabToButtonMap;
    }

    public ToggleGroup getTabToggleGroup() {
        return tabToggleGroup;
    }

    public void addTabButton(Tab tab) {
        ToggleButton btn = createCustomTabButton(tab);
        tabToButtonMap.put(tab, btn);
        customTabContainer.getChildren().add(btn);
    }

    public void removeTabButton(Tab tab) {
        ToggleButton btn = tabToButtonMap.remove(tab);
        if (btn != null) {
            customTabContainer.getChildren().remove(btn);
            tabToggleGroup.getToggles().remove(btn);
        }
    }

    public void scrollToButton(ToggleButton btn) {
        Platform.runLater(() -> {
            if (customTabScrollPane.getViewportBounds() == null) return;
            double containerWidth = customTabContainer.getBoundsInLocal().getWidth();
            double viewportWidth = customTabScrollPane.getViewportBounds().getWidth();
            if (containerWidth > viewportWidth) {
                double buttonMinX = btn.getBoundsInParent().getMinX();
                double buttonMaxX = btn.getBoundsInParent().getMaxX();
                double hvalue = customTabScrollPane.getHvalue();
                double viewMinX = hvalue * (containerWidth - viewportWidth);
                double viewMaxX = viewMinX + viewportWidth;
                
                if (buttonMinX < viewMinX) {
                    customTabScrollPane.setHvalue(buttonMinX / (containerWidth - viewportWidth));
                } else if (buttonMaxX > viewMaxX) {
                    customTabScrollPane.setHvalue((buttonMaxX - viewportWidth) / (containerWidth - viewportWidth));
                }
            }
        });
    }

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
        if (com.jgl.bovinishell.config.AppConstants.TAB_TYPE_TERMINAL.equals(tabType)) {
            String num = (String) tab.getProperties().get("tabNumber");
            Label numText = new Label(num != null ? num : "");
            numText.getStyleClass().add("tab-number-label");
            
            com.jgl.bovinishell.ssh.SshService sshService = (com.jgl.bovinishell.ssh.SshService) tab.getProperties().get("sshService");
            boolean isConnected = (sshService != null && sshService.getSession() != null && sshService.getSession().isOpen());
            String color = isConnected ? com.jgl.bovinishell.config.AppConstants.COLOR_SUCCESS : com.jgl.bovinishell.config.AppConstants.COLOR_DANGER;
            Node circleIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/hollow--circle.svg"), color, 20.0);
            
            StackPane stackPane = new StackPane(circleIcon, numText);
            stackPane.setAlignment(Pos.CENTER);
            stackPane.getStyleClass().add("tab-number-container");
            numNode = stackPane;
            
            tab.getProperties().put("numStackPane", stackPane);
            tab.getProperties().put("numText", numText);
            
            Node iconNode = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/terminal.svg"), com.jgl.bovinishell.config.AppConstants.COLOR_ICON_DARK);
            graphic.getChildren().addAll(iconNode, textLabel);
        } else if (com.jgl.bovinishell.config.AppConstants.TAB_TYPE_EDITOR.equals(tabType)) {
            String srvName = (String) tab.getProperties().get("serverName");
            if (srvName != null && !srvName.isEmpty()) {
                Label serverLabel = new Label(srvName);
                Node sepIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/mage--tag-minus-fill.svg"), AppConstants.COLOR_ICON_NORMAL, 12.0);
                graphic.getChildren().addAll(serverLabel, sepIcon, textLabel);
            } else {
                graphic.getChildren().add(textLabel);
            }
        } else {
            graphic.getChildren().add(textLabel);
        }
        graphic.setMinWidth(0);
        
        Label closeBtn = new Label();
        Node closeIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/close-rounded.svg"), com.jgl.bovinishell.config.AppConstants.COLOR_MUTED, 12.0);
        closeBtn.setGraphic(closeIcon);
        closeBtn.getStyleClass().add("custom-tab-close-btn");
        closeBtn.setCursor(Cursor.HAND);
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
            btn.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_CLICKED, event -> {
                if (event.getClickCount() == 2 && event.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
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
