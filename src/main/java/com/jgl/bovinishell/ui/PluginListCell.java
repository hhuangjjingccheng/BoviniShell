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
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.scene.control.Control;
import javafx.scene.control.OverrunStyle;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.ui.icon.SvgIconData;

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
    private Consumer<PluginItem> onToggleEnable;
    
    // 全局静态缓存，避免重复解析同一个 SVG 资源 (缓存数据而不是 Node，避免 JavaFX 父节点冲突)
    private static final Map<String, SvgIconData> SVG_DATA_CACHE = new HashMap<>();
    
    // 针对每个 PluginItem 缓存其渲染好的 Node，防止滚动时重复调用耗时的 createSvgIconNode 导致 ListView 重新 layout 产生卡顿
    private static final Map<PluginItem, Node> ITEM_GRAPHIC_CACHE = new WeakHashMap<>();

    /**
     * 构造插件列表单元格实例。
     *
     * @param onToggleEnable 当启用/禁用复选框状态改变时的回调函数
     */
    public PluginListCell(Consumer<PluginItem> onToggleEnable) {
        super();
        this.onToggleEnable = onToggleEnable;
        
        iconLabel = new Label();
        iconLabel.setPrefSize(32, 32);
        iconLabel.setMinSize(32, 32);
        iconLabel.setMaxSize(32, 32);
        iconLabel.setAlignment(Pos.CENTER);
        
        nameLabel = new Label();
        nameLabel.getStyleClass().add("plugin-list-name");
        nameLabel.setMinWidth(0);
        nameLabel.setMaxWidth(Double.MAX_VALUE);
        nameLabel.setTextOverrun(OverrunStyle.ELLIPSIS);
        
        vendorVersionLabel = new Label();
        vendorVersionLabel.getStyleClass().add("plugin-list-meta");
        vendorVersionLabel.setMinWidth(0);
        vendorVersionLabel.setMaxWidth(Double.MAX_VALUE);
        vendorVersionLabel.setTextOverrun(OverrunStyle.ELLIPSIS);
        
        HBox textBox = new HBox(10, nameLabel, vendorVersionLabel);
        textBox.setAlignment(Pos.CENTER_LEFT);
        textBox.setMinWidth(0);
        HBox.setHgrow(textBox, Priority.ALWAYS);
        
        enableCheckBox = new CheckBox();
        enableCheckBox.getStyleClass().add("plugin-enable-checkbox");
        enableCheckBox.setOnAction(e -> {
            PluginItem currentItem = getItem();
            if (currentItem != null && this.onToggleEnable != null) {
                // 通知控制器处理切换逻辑
                this.onToggleEnable.accept(currentItem);
            }
        });
        
        root = new HBox(10, iconLabel, textBox, enableCheckBox);
        root.setAlignment(Pos.CENTER_LEFT);
        root.getStyleClass().add("plugin-list-cell-root");
        
        listViewProperty().addListener((obs, oldList, newList) -> {
            if (newList != null) {
                prefWidthProperty().bind(newList.widthProperty().subtract(15));
                setMaxWidth(Control.USE_PREF_SIZE);
            } else {
                prefWidthProperty().unbind();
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
            
            // 按照 IDEA 的风格格式化版本和供应商信息，例如："2026.1.0520  Gerry"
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
                    // 检查当前特定的 item 是否已经完全缓存了节点，避免在滚动时创建任何 JavaFX 节点
                    if (ITEM_GRAPHIC_CACHE.containsKey(item)) {
                        iconLabel.setGraphic(ITEM_GRAPHIC_CACHE.get(item));
                    } else if (SVG_DATA_CACHE.containsKey(path)) {
                        // 数据已缓存，但尚未为此 item 创建节点
                        SvgIconData cachedData = SVG_DATA_CACHE.get(path);
                        if (cachedData != null) {
                            Node newGraphic = SvgUtils.createSvgIconNode(cachedData, AppConstants.COLOR_BORDER, 24.0);
                            ITEM_GRAPHIC_CACHE.put(item, newGraphic);
                            iconLabel.setGraphic(newGraphic);
                        } else {
                            iconLabel.setGraphic(null);
                        }
                    } else {
                        // 未缓存，清除当前图形并异步加载
                        iconLabel.setGraphic(null);
                        CompletableFuture.runAsync(() -> {
                            try {
                                SvgIconData parsedData = SvgUtils.parseSvg(path);
                                SVG_DATA_CACHE.put(path, parsedData);
                                
                                Platform.runLater(() -> {
                                    // 确保单元格仍在渲染相同的 item
                                    if (getItem() == item) {
                                        if (parsedData != null) {
                                            Node asyncGraphic = SvgUtils.createSvgIconNode(parsedData, AppConstants.COLOR_BORDER, 24.0);
                                            ITEM_GRAPHIC_CACHE.put(item, asyncGraphic);
                                            iconLabel.setGraphic(asyncGraphic);
                                        } else {
                                            iconLabel.setGraphic(null);
                                        }
                                    }
                                });
                            } catch (Exception ex) {
                                SVG_DATA_CACHE.put(path, null); // 标记为失败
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

    /**
     * 更新单元格的选择状态。
     *
     * @param selected 是否被选中
     */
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
