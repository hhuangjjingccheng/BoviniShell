package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.components.ExpandableSearchBox;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandEditorModel;
import com.jgl.bovinishell.utils.I18nUtils;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 专门处理 CommandEditorController 中与搜索和过滤分类/选项卡相关的逻辑。
 * 遵循单一职责原则，将原本混杂在主 Controller 中的 UI 更新和搜索匹配代码解耦。
 */
public class CommandSearchHelper {

    private final CommandEditorController controller;
    private final CommandEditorModel model;
    private final HBox categoryTabContainer;
    private final ScrollPane categoryScrollPane;

    /**
     * 构造函数。
     * @param controller 命令编辑器控制器
     * @param model 命令编辑器模型
     * @param categoryTabContainer 分类选项卡容器
     * @param categoryScrollPane 分类滚动面板
     */
    public CommandSearchHelper(CommandEditorController controller, CommandEditorModel model,
                               HBox categoryTabContainer, ScrollPane categoryScrollPane) {
        this.controller = controller;
        this.model = model;
        this.categoryTabContainer = categoryTabContainer;
        this.categoryScrollPane = categoryScrollPane;
    }

    /**
     * 根据搜索查询条件对选项卡按钮进行过滤和重新排序。
     * @param searchQuery 搜索关键词
     */
    public void filterTabs(String searchQuery) {
        if (categoryTabContainer.getChildren().isEmpty()) return;

        if (searchQuery == null || searchQuery.isEmpty()) {
            // 恢复原始顺序和完全不透明度，并滚动回起点
            List<Node> nodes = new ArrayList<>(categoryTabContainer.getChildren());
            nodes.sort(Comparator.comparingInt(n -> model.getCategories().indexOf(n.getUserData())));
            nodes.forEach(n -> n.setOpacity(1.0));
            categoryTabContainer.getChildren().setAll(nodes);
            categoryScrollPane.setHvalue(0);
            return;
        }

        String query = searchQuery.toLowerCase();
        List<Node> nodes = new ArrayList<>(categoryTabContainer.getChildren());

        // 分区：匹配的在前面，不匹配的在后面
        nodes.sort((a, b) -> {
            boolean aMatch = ((CommandCategory) a.getUserData()).getName().toLowerCase().contains(query);
            boolean bMatch = ((CommandCategory) b.getUserData()).getName().toLowerCase().contains(query);
            if (aMatch && !bMatch) return -1;
            if (!aMatch && bMatch) return 1;
            return 0;
        });

        // 更新不透明度
        nodes.forEach(n -> {
            boolean matches = ((CommandCategory) n.getUserData()).getName().toLowerCase().contains(query);
            n.setOpacity(matches ? 1.0 : 0.4);
        });

        categoryTabContainer.getChildren().setAll(nodes);
        // 滚动到开头，使匹配的文件夹（现在在前排）立即显示出来
        categoryScrollPane.setHvalue(0);
    }

    /**
     * 为搜索框安装事件监听器并设置相关逻辑。
     *
     * @param searchContainer 搜索框的容器节点
     */
    public void setupSearchContainer(HBox searchContainer) {
        searchContainer.getChildren().clear();
        ExpandableSearchBox searchBox = new ExpandableSearchBox();
        searchBox.setPromptText(I18nUtils.getString(I18nKeys.CMDEDITOR_SEARCH_FOLDER));

        // 实时搜索期间使用轻量级的 filterTabs
        searchBox.setOnSearch(this::filterTabs);

        // 取消时：在不重建场景图的情况下恢复原始顺序
        searchBox.setOnCancel(() -> filterTabs(null));

        // 按回车时：选择最佳匹配，然后进行完全重建以干净地重置状态，并滚动到对应位置
        searchBox.setOnCommit(query -> {
            if (query != null && !query.isEmpty()) {
                String q = query.toLowerCase();
                for (CommandCategory cat : model.getCategories()) {
                    if (cat.getName().toLowerCase().contains(q)) {
                        model.setCurrentCategory(cat);
                        controller.refreshTabs(null); // 通知控制器完全重建选项卡

                        // 确保布局完成，否则 bounds 可能是旧的或 0
                        Platform.runLater(() -> {
                            Platform.runLater(() -> {
                                categoryTabContainer.applyCss();
                                categoryTabContainer.layout();
                                categoryScrollPane.applyCss();
                                categoryScrollPane.layout();

                                double width = categoryTabContainer.getBoundsInLocal().getWidth();
                                double viewportWidth = categoryScrollPane.getViewportBounds().getWidth();
                                if (width > viewportWidth) {
                                    for (Node node : categoryTabContainer.getChildren()) {
                                        if (node.getUserData() == model.getCurrentCategory()) {
                                            double x = node.getBoundsInParent().getMinX();
                                            double hval = x / (width - viewportWidth);
                                            categoryScrollPane.setHvalue(Math.max(0, Math.min(1, hval)));
                                            break;
                                        }
                                    }
                                }
                            });
                        });
                        return;
                    }
                }
            }
            filterTabs(null);
        });

        searchContainer.getChildren().add(searchBox);
    }
}
