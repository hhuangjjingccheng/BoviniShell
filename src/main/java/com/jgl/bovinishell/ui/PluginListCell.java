package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.model.PluginItem;
import com.jgl.bovinishell.utils.SvgUtils;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.layout.Region;
import javafx.scene.control.CheckBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;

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
    
    // 全局静态缓存，避免重复解析同一个 SVG 资源 (缓存数据而不是 Node，避免 JavaFX 父节点冲突)
    private static final Map<String, com.jgl.bovinishell.ui.icon.SvgIconData> SVG_DATA_CACHE = new HashMap<>();
    
    // 针对每个 PluginItem 缓存其渲染好的 Node，防止滚动时重复调用耗时的 createSvgIconNode 导致 ListView 重新 layout 产生卡顿
    private static final Map<PluginItem, Node> ITEM_GRAPHIC_CACHE = new java.util.WeakHashMap<>();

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
            if (currentItem != null && this.onToggleEnable != null) {
                // Notifying controller to handle toggle logic
                this.onToggleEnable.accept(currentItem);
            }
        });
        
        root = new HBox(10, iconLabel, textBox, spacer, enableCheckBox);
        root.setAlignment(Pos.CENTER_LEFT);
        root.getStyleClass().add("plugin-list-cell-root");
        
        // 性能优化：仅在 Cell 创建时监听 ListView 并绑定一次宽度，避免每次 updateItem 重复绑定导致内存泄漏
        listViewProperty().addListener((obs, oldList, newList) -> {
            if (newList != null) {
                root.prefWidthProperty().bind(newList.widthProperty().subtract(20));
                root.maxWidthProperty().bind(newList.widthProperty().subtract(20));
            } else {
                root.prefWidthProperty().unbind();
                root.maxWidthProperty().unbind();
            }
        });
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
                String path = item.getIconPath();
                if (path != null && !path.isEmpty()) {
                    // Check if node is already fully cached for THIS specific item to avoid any JavaFX node creation during scroll
                    if (ITEM_GRAPHIC_CACHE.containsKey(item)) {
                        iconLabel.setGraphic(ITEM_GRAPHIC_CACHE.get(item));
                    } else if (SVG_DATA_CACHE.containsKey(path)) {
                        // Data is cached but node is not created for this item yet
                        com.jgl.bovinishell.ui.icon.SvgIconData cachedData = SVG_DATA_CACHE.get(path);
                        if (cachedData != null) {
                            Node newGraphic = SvgUtils.createSvgIconNode(cachedData, com.jgl.bovinishell.config.AppConstants.COLOR_BORDER, 24.0);
                            ITEM_GRAPHIC_CACHE.put(item, newGraphic);
                            iconLabel.setGraphic(newGraphic);
                        } else {
                            iconLabel.setGraphic(null);
                        }
                    } else {
                        // Not cached, clear current graphic and load asynchronously
                        iconLabel.setGraphic(null);
                        java.util.concurrent.CompletableFuture.runAsync(() -> {
                            try {
                                com.jgl.bovinishell.ui.icon.SvgIconData parsedData = SvgUtils.parseSvg(path);
                                SVG_DATA_CACHE.put(path, parsedData);
                                
                                javafx.application.Platform.runLater(() -> {
                                    // Ensure cell is still rendering the same item
                                    if (getItem() == item) {
                                        if (parsedData != null) {
                                            Node asyncGraphic = SvgUtils.createSvgIconNode(parsedData, com.jgl.bovinishell.config.AppConstants.COLOR_BORDER, 24.0);
                                            ITEM_GRAPHIC_CACHE.put(item, asyncGraphic);
                                            iconLabel.setGraphic(asyncGraphic);
                                        } else {
                                            iconLabel.setGraphic(null);
                                        }
                                    }
                                });
                            } catch (Exception ex) {
                                SVG_DATA_CACHE.put(path, null); // mark as failed
                                log.warn("渲染插件图标(异步)失败: {}", path, ex);
                            }
                        });
                    }
                } else {
                    iconLabel.setGraphic(null);
                }
            } catch (Exception e) {
                log.warn("渲染插件图标过程中出错, 插件名称: {}", item.getName(), e);
                iconLabel.setGraphic(null);
            }
            
            // Checkbox 永远显示，选中表示正在使用/已启用
            enableCheckBox.setVisible(true);
            enableCheckBox.setManaged(true);
            enableCheckBox.setSelected(item.isEnabled());
            
            if (item.isUninstallPending()) {
                if (!nameLabel.getStyleClass().contains("strikethrough")) {
                    nameLabel.getStyleClass().add("strikethrough");
                }
                if (!vendorVersionLabel.getStyleClass().contains("strikethrough")) {
                    vendorVersionLabel.getStyleClass().add("strikethrough");
                }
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
