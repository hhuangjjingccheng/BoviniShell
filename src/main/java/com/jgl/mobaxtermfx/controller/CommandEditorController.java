package com.jgl.mobaxtermfx.controller;

import com.jgl.mobaxtermfx.model.CommandCategory;
import com.jgl.mobaxtermfx.model.CommandItem;
import com.jgl.mobaxtermfx.ssh.JediTerminalWidget;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public class CommandEditorController {

    @FXML private ScrollPane categoryScrollPane;
    @FXML private HBox categoryTabContainer;
    @FXML private ScrollPane commandScrollPane;
    @FXML private FlowPane commandFlowPane;
    @FXML private VBox leftCardPanel;
    @FXML private VBox rightCardPanel;
    @FXML private HBox searchContainer;
    
    @FXML private TextArea commandTextArea;
    @FXML private ComboBox<String> sendTargetComboBox;
    @FXML private CheckMenuItem clearAfterSendCheck;
    @FXML private CheckMenuItem addCRCheck;
    @FXML private SplitPane rootPane;

    private MainController mainController;
    private ObservableList<CommandCategory> categories = FXCollections.observableArrayList();
    private CommandItem currentSelectedCommand;
    private CommandCategory currentSelectedCategory;
    private ToggleGroup tabToggleGroup = new ToggleGroup();
    private ToggleGroup commandToggleGroup = new ToggleGroup();

    public void init(MainController mainController) {
        this.mainController = mainController;
    }

    @FXML
    public void initialize() {
        // 为左右卡片面板应用圆角裁剪。
        // JavaFX 的 -fx-background-radius 仅能圆角化节点自身的背景绘制；
        // 它并不会裁剪子节点。因此使用 Rectangle 裁剪是唯一可靠的方法。
        applyRoundedClip(leftCardPanel, 16);
        applyRoundedClip(rightCardPanel, 16);
        
        sendTargetComboBox.getItems().addAll("当前会话", "全部会话");
        sendTargetComboBox.getSelectionModel().selectFirst();
        
        setupSearchContainer();

        commandTextArea.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && event.isShortcutDown()) {
                handleSendAction();
                event.consume();
            }
        });

        // 鼠标滚轮水平滚动
        categoryScrollPane.setOnScroll(event -> {
            if (event.getDeltaY() != 0) {
                double delta = event.getDeltaY() * 3;
                double contentWidth = categoryTabContainer.getBoundsInLocal().getWidth();
                double viewportWidth = categoryScrollPane.getViewportBounds().getWidth();
                if (contentWidth > viewportWidth) {
                    double hvalue = categoryScrollPane.getHvalue() - delta / (contentWidth - viewportWidth);
                    categoryScrollPane.setHvalue(Math.max(0, Math.min(1, hvalue)));
                }
                event.consume();
            }
        });

        // 初始化测试数据
        CommandCategory defaultCat = new CommandCategory("默认分类");
        defaultCat.getCommands().add(new CommandItem("测试", "echo 'test'", true));
        defaultCat.getCommands().add(new CommandItem("测试1", "echo 'test1'", true));
        categories.add(defaultCat);
        categories.add(new CommandCategory("12"));

        if (!categories.isEmpty()) {
            currentSelectedCategory = categories.get(0);
        }

        refreshTabs();
        setupContextMenu();
    }
    
    private void refreshTabs() {
        refreshTabs(null);
    }

    /**
     * 完全重建：清空并重新创建所有的选项卡按钮。
     * 仅在非实时搜索模式下调用，以避免中断输入法（IME）的组合输入。
     */
    private void refreshTabs(String searchQuery) {
        categoryTabContainer.getChildren().clear();
        tabToggleGroup.getToggles().clear();

        List<CommandCategory> displayOrder = new ArrayList<>(categories);
        if (searchQuery != null && !searchQuery.isEmpty()) {
            String query = searchQuery.toLowerCase();
            displayOrder.sort((a, b) -> {
                boolean aMatch = a.getName().toLowerCase().contains(query);
                boolean bMatch = b.getName().toLowerCase().contains(query);
                if (aMatch && !bMatch) return -1;
                if (!aMatch && bMatch) return 1;
                return 0;
            });
        }

        for (CommandCategory cat : displayOrder) {
            ToggleButton btn = new ToggleButton(cat.getName());
            btn.setGraphic(com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(
                    com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/folder.svg"), "#7a7a7a"));
            btn.setUserData(cat);
            btn.setToggleGroup(tabToggleGroup);
            btn.getStyleClass().add("cmd-editor-btn");
            btn.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);

            if (searchQuery != null && !searchQuery.isEmpty()) {
                boolean matches = cat.getName().toLowerCase().contains(searchQuery.toLowerCase());
                btn.setOpacity(matches ? 1.0 : 0.4);
            }

            boolean isSelected = (cat == currentSelectedCategory);
            if (isSelected) {
                btn.setSelected(true);
                refreshCommands();
            }

            btn.setOnAction(e -> {
                if (!btn.isSelected()) {
                    btn.setSelected(true);
                } else {
                    currentSelectedCategory = cat;
                    refreshCommands();
                }
            });

            categoryTabContainer.getChildren().add(btn);
        }
    }

    /**
     * 根据搜索查询条件对选项卡按钮进行过滤和重新排序。
     *
     * <p>该方法仅由防抖回调调用（用户停止输入后 300 毫秒执行），因此执行时输入法的组合已始终完成
     * —— 这意味着使用 {@code setAll()} 和重新排序是安全的，并且不会中断输入法状态。
     *
     * <ul>
     *   <li>空查询：以完全不透明的状态恢复原始分类顺序。</li>
     *   <li>非空查询：匹配到的文件夹移至最前方并保持完全不透明；未匹配的文件夹随之其后并设为 40% 不透明度。</li>
     * </ul>
     */
    private void filterTabs(String searchQuery) {
        if (categoryTabContainer.getChildren().isEmpty()) return;

        if (searchQuery == null || searchQuery.isEmpty()) {
            // 恢复原始顺序和完全不透明度，并滚动回起点
            List<javafx.scene.Node> nodes = new ArrayList<>(categoryTabContainer.getChildren());
            nodes.sort(Comparator.comparingInt(n -> categories.indexOf(n.getUserData())));
            nodes.forEach(n -> n.setOpacity(1.0));
            categoryTabContainer.getChildren().setAll(nodes);
            categoryScrollPane.setHvalue(0);
            return;
        }

        String query = searchQuery.toLowerCase();
        List<javafx.scene.Node> nodes = new ArrayList<>(categoryTabContainer.getChildren());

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
    
    private void setupSearchContainer() {
        searchContainer.getChildren().clear();
        com.jgl.mobaxtermfx.components.ExpandableSearchBox searchBox = new com.jgl.mobaxtermfx.components.ExpandableSearchBox();
        searchBox.setPromptText("搜索文件夹...");

        // 实时搜索期间使用轻量级的 filterTabs —— 此举不会重建场景图，
        // 从而永远不会打断 macOS 输入法的输入组合。
        searchBox.setOnSearch(query -> {
            filterTabs(query);
        });

        // 取消时：在不重建场景图的情况下恢复原始顺序
        searchBox.setOnCancel(() -> {
            filterTabs(null);
        });

        // 按回车时：选择最佳匹配，然后进行完全重建以干净地重置状态
        searchBox.setOnCommit(query -> {
            if (query != null && !query.isEmpty()) {
                String q = query.toLowerCase();
                for (CommandCategory cat : categories) {
                    if (cat.getName().toLowerCase().contains(q)) {
                        currentSelectedCategory = cat;
                        refreshCommands();
                        break;
                    }
                }
            }
            filterTabs(null);
        });

        searchContainer.getChildren().add(searchBox);
    }
    
    private void refreshCommands() {
        commandFlowPane.getChildren().clear();
        commandToggleGroup.getToggles().clear();
        if (currentSelectedCategory == null) return;
        
        for (CommandItem cmd : currentSelectedCategory.getCommands()) {
            ToggleButton cmdBtn = new ToggleButton(cmd.getName());
            javafx.scene.Node shellIcon = com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(
                    com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/file-type-shell.svg"), "#7a7a7a", 14.0);
            cmdBtn.setGraphic(shellIcon);
            cmdBtn.setGraphicTextGap(5);
            cmdBtn.setToggleGroup(commandToggleGroup);
            cmdBtn.getStyleClass().add("cmd-editor-btn");
            cmdBtn.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
            
            if (cmd == currentSelectedCommand) {
                cmdBtn.setSelected(true);
            }
            
            cmdBtn.setOnAction(e -> {
                if (!cmdBtn.isSelected()) {
                    cmdBtn.setSelected(true);
                }
                currentSelectedCommand = cmd;
                commandTextArea.setText(cmd.getCommandText());
                addCRCheck.setSelected(cmd.isAppendCr());
            });
            commandFlowPane.getChildren().add(cmdBtn);
        }
    }
    
    private void setupContextMenu() {
        ContextMenu contextMenu = new ContextMenu();
        MenuItem newFolderItem = new MenuItem("新建文件夹...");
        MenuItem renameItem = new MenuItem("重命名");
        MenuItem deleteItem = new MenuItem("删除");
        MenuItem addCommandItem = new MenuItem("添加命令...");
        
        newFolderItem.setOnAction(e -> {
            TextInputDialog dialog = new TextInputDialog("新分类");
            dialog.setTitle("新建文件夹");
            dialog.setHeaderText("请输入文件夹名称");
            Optional<String> result = dialog.showAndWait();
            result.ifPresent(name -> {
                CommandCategory newCat = new CommandCategory(name);
                categories.add(newCat);
                currentSelectedCategory = newCat;
                refreshTabs();
            });
        });
        
        renameItem.setOnAction(e -> {
            if (currentSelectedCategory != null) {
                TextInputDialog dialog = new TextInputDialog(currentSelectedCategory.getName());
                dialog.setTitle("重命名");
                dialog.setHeaderText("请输入新的文件夹名称");
                Optional<String> result = dialog.showAndWait();
                result.ifPresent(name -> {
                    currentSelectedCategory.setName(name);
                    refreshTabs();
                });
            }
        });
        
        deleteItem.setOnAction(e -> {
            if (currentSelectedCategory != null) {
                categories.remove(currentSelectedCategory);
                if (!categories.isEmpty()) {
                    currentSelectedCategory = categories.get(0);
                } else {
                    currentSelectedCategory = null;
                }
                refreshTabs();
            }
        });
        
        addCommandItem.setOnAction(e -> openAddCommandDialog());
        
        contextMenu.getItems().addAll(newFolderItem, renameItem, deleteItem, new SeparatorMenuItem(), addCommandItem);
        
        // 将上下文菜单附加到整个左侧栏
        categoryScrollPane.setContextMenu(contextMenu);
        commandScrollPane.setContextMenu(contextMenu);
    }
    
    private void openAddCommandDialog() {
        if (currentSelectedCategory == null) return;
        
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/add-command-dialog.fxml"));
            VBox page = loader.load();
            
            Stage dialogStage = new Stage();
            dialogStage.setTitle("添加命令");
            dialogStage.initModality(Modality.WINDOW_MODAL);
            Scene scene = new Scene(page);
            dialogStage.setScene(scene);
            
            AddCommandDialogController controller = loader.getController();
            controller.setDialogStage(dialogStage);
            
            dialogStage.showAndWait();
            
            if (controller.isOkClicked()) {
                CommandItem newItem = controller.getCommandItem();
                currentSelectedCategory.getCommands().add(newItem);
                refreshCommands();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    @FXML
    private void handleSendAction() {
        String command = commandTextArea.getText();
        if (command.isEmpty()) return;
        
        if (addCRCheck.isSelected() && !command.endsWith("\r")) {
            command += "\r";
        }
        
        String target = sendTargetComboBox.getValue();
        if ("当前会话".equals(target)) {
            sendToActiveTerminal(command);
        } else if ("全部会话".equals(target)) {
            sendToAllTerminals(command);
        }
        
        if (clearAfterSendCheck.isSelected()) {
            commandTextArea.clear();
        }
    }

    private void sendToActiveTerminal(String command) {
        if (mainController != null && mainController.getTerminalAreaController() != null) {
            TabPane tabPane = mainController.getTerminalAreaController().getTerminalTabPane();
            Tab activeTab = tabPane.getSelectionModel().getSelectedItem();
            if (activeTab != null && activeTab.getContent() instanceof JediTerminalWidget) {
                ((JediTerminalWidget) activeTab.getContent()).sendCommand(command);
            }
        }
    }

    private void sendToAllTerminals(String command) {
        if (mainController != null && mainController.getTerminalAreaController() != null) {
            TabPane tabPane = mainController.getTerminalAreaController().getTerminalTabPane();
            for (Tab tab : tabPane.getTabs()) {
                if (tab.getContent() instanceof JediTerminalWidget) {
                    ((JediTerminalWidget) tab.getContent()).sendCommand(command);
                }
            }
        }
    }

    /**
     * 为区域 (Region) 节点应用圆角矩形裁剪，使得其子节点在四个角落能够被正确裁剪。
     * arcSize 参数使用的是 JavaFX 的计量单位（arcWidth/arcHeight），因此设置为 16 即表示 8 像素的视觉圆角半径。
     */
    private void applyRoundedClip(javafx.scene.layout.Region node, double arcSize) {
        javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
        clip.setArcWidth(arcSize);
        clip.setArcHeight(arcSize);
        clip.widthProperty().bind(node.widthProperty());
        clip.heightProperty().bind(node.heightProperty());
        node.setClip(clip);
    }

    @FXML
    private void minimizeCommandEditor() {
        setCommandEditorVisible(false);
    }

    public void setCommandEditorVisible(boolean visible) {
        if (mainController != null) {
            mainController.toggleCommandEditorVisibility(visible);
        }
    }

    public boolean isCommandEditorVisible() {
        if (mainController != null) {
            // 检查 verticalSplitPane 是否包含我们的 rootPane
            // 不过，为了简单起见，我们只需检查它是否有父节点即可
            return rootPane != null && rootPane.getParent() != null;
        }
        return false;
    }

    public SplitPane getRootPane() {
        return rootPane;
    }
}
