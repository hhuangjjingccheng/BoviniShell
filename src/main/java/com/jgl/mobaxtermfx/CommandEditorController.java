package com.jgl.mobaxtermfx;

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
import java.util.Optional;

public class CommandEditorController {

    @FXML private ScrollPane categoryScrollPane;
    @FXML private HBox categoryTabContainer;
    @FXML private ScrollPane commandScrollPane;
    @FXML private FlowPane commandFlowPane;
    @FXML private VBox leftCardPanel;
    @FXML private VBox rightCardPanel;
    
    @FXML private TextArea commandTextArea;
    @FXML private ComboBox<String> sendTargetComboBox;
    @FXML private CheckMenuItem clearAfterSendCheck;
    @FXML private CheckMenuItem addCRCheck;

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
        // Apply rounded corner clips to both card panels.
        // JavaFX -fx-background-radius only rounds the node's own background paint;
        // it does NOT clip children. A Rectangle clip is the only reliable approach.
        applyRoundedClip(leftCardPanel, 16);
        applyRoundedClip(rightCardPanel, 16);
        
        sendTargetComboBox.getItems().addAll("当前会话", "全部会话");
        sendTargetComboBox.getSelectionModel().selectFirst();

        commandTextArea.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && event.isShortcutDown()) {
                handleSendAction();
                event.consume();
            }
        });

        // Horizontal scroll with mouse wheel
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

        // Initialize dummy data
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
    
    private void refreshTabs(String searchQuery) {
        categoryTabContainer.getChildren().clear();
        tabToggleGroup.getToggles().clear();
        
        // Determine display order: if searching, matched categories come first
        java.util.List<CommandCategory> displayOrder = new java.util.ArrayList<>(categories);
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
            
            // Dim non-matching tabs during search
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
        
        // Add search button at the end
        Button searchBtn = new Button();
        searchBtn.setGraphic(com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(
                com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/search.svg"), "#7a7a7a", 14.0));
        searchBtn.getStyleClass().add("cmd-editor-btn");
        searchBtn.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        searchBtn.setOnAction(e -> showSearchField());
        categoryTabContainer.getChildren().add(searchBtn);
    }
    
    private void showSearchField() {
        // Replace the search button with a TextField
        if (!categoryTabContainer.getChildren().isEmpty()) {
            categoryTabContainer.getChildren().remove(categoryTabContainer.getChildren().size() - 1);
        }
        
        TextField searchField = new TextField();
        searchField.setPromptText("搜索文件夹...");
        searchField.setPrefWidth(100);
        searchField.setMinWidth(80);
        searchField.setStyle("-fx-background-radius: 6; -fx-border-radius: 6; -fx-border-color: #c0c0c0; -fx-border-width: 1; -fx-font-size: 11px; -fx-padding: 2 6;");
        categoryTabContainer.getChildren().add(searchField);
        searchField.requestFocus();
        
        // Live fuzzy search as user types
        searchField.textProperty().addListener((obs, oldVal, newVal) -> {
            refreshTabs(newVal);
            // Re-add search field at the end (refreshTabs replaced it with search button)
            if (!categoryTabContainer.getChildren().isEmpty()) {
                categoryTabContainer.getChildren().remove(categoryTabContainer.getChildren().size() - 1);
            }
            categoryTabContainer.getChildren().add(searchField);
            searchField.requestFocus();
            // Move caret to end
            searchField.positionCaret(searchField.getText().length());
        });
        
        // Close search on Escape
        searchField.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                refreshTabs();
            } else if (event.getCode() == KeyCode.ENTER) {
                // Select the first matching category
                String query = searchField.getText().toLowerCase();
                if (!query.isEmpty()) {
                    for (CommandCategory cat : categories) {
                        if (cat.getName().toLowerCase().contains(query)) {
                            currentSelectedCategory = cat;
                            refreshCommands();
                            break;
                        }
                    }
                }
                refreshTabs();
            }
        });
        
        // Close search when focus is lost
        searchField.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (!isFocused) {
                refreshTabs();
            }
        });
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
        
        // Attach context menu to the whole left sidebar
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
     * Applies a rounded Rectangle clip to a Region so that child nodes
     * are properly clipped at the corners. arcSize uses JavaFX units
     * (arcWidth/arcHeight), so 16 means an 8px visual radius.
     */
    private void applyRoundedClip(javafx.scene.layout.Region node, double arcSize) {
        javafx.scene.shape.Rectangle clip = new javafx.scene.shape.Rectangle();
        clip.setArcWidth(arcSize);
        clip.setArcHeight(arcSize);
        clip.widthProperty().bind(node.widthProperty());
        clip.heightProperty().bind(node.heightProperty());
        node.setClip(clip);
    }
}
