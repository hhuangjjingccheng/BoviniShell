package com.jgl.fxshell.ui;

import com.jgl.fxshell.model.PluginItem;
import com.jgl.fxshell.utils.SvgUtils;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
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
    private final Label descLabel;

    public PluginListCell() {
        super();
        
        iconLabel = new Label();
        iconLabel.setPrefSize(32, 32);
        iconLabel.setMinSize(32, 32);
        iconLabel.setMaxSize(32, 32);
        iconLabel.setAlignment(Pos.CENTER);
        
        nameLabel = new Label();
        nameLabel.getStyleClass().add("plugin-list-name");
        
        descLabel = new Label();
        descLabel.getStyleClass().add("plugin-list-desc");
        descLabel.setMaxWidth(Double.MAX_VALUE);
        
        VBox textBox = new VBox(2, nameLabel, descLabel);
        HBox.setHgrow(textBox, Priority.ALWAYS);
        
        root = new HBox(10, iconLabel, textBox);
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
            // Shorten description for list
            String desc = item.getDescription();
            if (desc != null && desc.length() > 60) {
                desc = desc.substring(0, 60) + "...";
            }
            descLabel.setText(desc);
            
            try {
                if (item.getIconPath() != null && !item.getIconPath().isEmpty()) {
                    iconLabel.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg(item.getIconPath()), "#CCCCCC", 24.0));
                } else {
                    iconLabel.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/app.svg"), "#CCCCCC", 24.0));
                }
            } catch (Exception e) {
                log.warn("渲染插件列表图标失败, 插件名称: {}", item.getName(), e);
                iconLabel.setGraphic(null);
            }
            
            setGraphic(root);
        }
    }
}
