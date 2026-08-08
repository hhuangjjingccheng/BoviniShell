package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.model.PluginItem;
import com.jgl.bovinishell.utils.SvgUtils;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.layout.Region;
import javafx.scene.control.CheckBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 插件列表的自定义单元格渲染器。
 * 负责将 PluginItem 对象呈现为带 SVG 图标、名称和简短描述的混合 UI 元素。
 */
public class PluginListCell extends ListCell<PluginItem> {

    private static final Logger log = LoggerFactory.getLogger(PluginListCell.class);

    private final HBox root;
    private final Label iconLabel;
    private final Label nameLabel;
    private final Label vendorVersionLabel;
    private final CheckBox enableCheckBox;
    private java.util.function.Consumer<PluginItem> onToggleEnable;

    public PluginListCell(java.util.function.Consumer<PluginItem> onToggleEnable) {
        super();
        this.onToggleEnable = onToggleEnable;
        
        iconLabel = new Label();
        iconLabel.setPrefSize(32, 32);
        iconLabel.setMinSize(32, 32);
        iconLabel.setMaxSize(32, 32);
        iconLabel.setAlignment(Pos.CENTER);
        
        nameLabel = new Label();
        nameLabel.getStyleClass().add("plugin-list-name");
        nameLabel.setMaxWidth(Double.MAX_VALUE);
        nameLabel.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
        
        vendorVersionLabel = new Label();
        vendorVersionLabel.getStyleClass().add("plugin-list-meta");
        vendorVersionLabel.setMaxWidth(Double.MAX_VALUE);
        vendorVersionLabel.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
        
        VBox textBox = new VBox(2, nameLabel, vendorVersionLabel);
        HBox.setHgrow(textBox, Priority.ALWAYS);
        
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        
        enableCheckBox = new CheckBox();
        enableCheckBox.getStyleClass().add("plugin-enable-checkbox");
        enableCheckBox.setOnAction(e -> {
            PluginItem currentItem = getItem();
            if (currentItem != null && onToggleEnable != null) {
                // Notifying controller to handle toggle logic
                onToggleEnable.accept(currentItem);
            }
        });
        
        root = new HBox(10, iconLabel, textBox, spacer, enableCheckBox);
        root.setAlignment(Pos.CENTER_LEFT);
        root.getStyleClass().add("plugin-list-cell-root");
    }

    @Override
    protected void updateItem(PluginItem item, boolean empty) {
        super.updateItem(item, empty);
        
        if (empty || item == null) {
            setGraphic(null);
            setText(null);
        } else {
            nameLabel.setText(item.getName());
            
            // Format version and vendor like IDEA: "2026.1.0520  Gerry"
            String vText = "";
            if (item.getVersion() != null) vText += item.getVersion();
            if (item.getVendor() != null && !item.getVendor().isEmpty()) {
                if (!vText.isEmpty()) vText += "  ";
                vText += item.getVendor();
            }
            vendorVersionLabel.setText(vText);
            
            try {
                if (item.getIconPath() != null && !item.getIconPath().isEmpty()) {
                    iconLabel.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg(item.getIconPath()), com.jgl.bovinishell.config.AppConstants.COLOR_BORDER, 24.0));
                } else {
                    iconLabel.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/app.svg"), com.jgl.bovinishell.config.AppConstants.COLOR_BORDER, 24.0));
                }
            } catch (Exception e) {
                log.warn("渲染插件列表图标失败, 插件名称: {}", item.getName(), e);
                iconLabel.setGraphic(null);
            }
            
            // Checkbox 永远显示，选中表示正在使用/已启用
            enableCheckBox.setVisible(true);
            enableCheckBox.setManaged(true);
            enableCheckBox.setSelected(item.isEnabled());
            
            if (item.isUninstallPending()) {
                nameLabel.getStyleClass().add("strikethrough");
                vendorVersionLabel.getStyleClass().add("strikethrough");
            } else {
                nameLabel.getStyleClass().remove("strikethrough");
                vendorVersionLabel.getStyleClass().remove("strikethrough");
            }
            
            if (isSelected()) {
                if (!root.getStyleClass().contains("selected")) {
                    root.getStyleClass().add("selected");
                }
            } else {
                root.getStyleClass().remove("selected");
            }

            if (getListView() != null) {
                root.prefWidthProperty().bind(getListView().widthProperty().subtract(20));
                root.maxWidthProperty().bind(getListView().widthProperty().subtract(20));
            }
            
            setGraphic(root);
        }
    }

    @Override
    public void updateSelected(boolean selected) {
        super.updateSelected(selected);
        if (root != null) {
            if (selected) {
                if (!root.getStyleClass().contains("selected")) {
                    root.getStyleClass().add("selected");
                }
            } else {
                root.getStyleClass().remove("selected");
            }
        }
    }
}
