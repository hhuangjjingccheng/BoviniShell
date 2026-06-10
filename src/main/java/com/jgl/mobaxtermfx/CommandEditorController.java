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
    
    @FXML private TextArea commandTextArea;
    @FXML private ComboBox<String> sendTargetComboBox;
    @FXML private CheckMenuItem clearAfterSendCheck;
    @FXML private CheckMenuItem addCRCheck;

    private MainController mainController;
    private ObservableList<CommandCategory> categories = FXCollections.observableArrayList();
    private CommandItem currentSelectedCommand;
    private CommandCategory currentSelectedCategory;
    private ToggleGroup tabToggleGroup = new ToggleGroup();

    // Styles for custom tabs
    private static final String tabBaseStyle = 
        "-fx-background-radius: 6 6 0 0; -fx-border-width: 0; " +
        "-fx-background-insets: 0; -fx-padding: 5 15 5 15; " +
        "-fx-cursor: hand; -fx-font-size: 12px; -fx-alignment: center;";
    private static final String tabSelectedStyle = 
        "-fx-background-color: #ffffff; -fx-text-fill: #000000; " +
        "-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.05), 2, 0, 0, -1);";
    private static final String tabUnselectedStyle = 
        "-fx-background-color: transparent; -fx-text-fill: #666666;";

    public void init(MainController mainController) {
        this.mainController = mainController;
    }

    @FXML
    public void initialize() {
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
        categoryTabContainer.getChildren().clear();
        tabToggleGroup.getToggles().clear();
        
        for (CommandCategory cat : categories) {
            ToggleButton btn = new ToggleButton("📁 " + cat.getName());
            btn.setUserData(cat);
            btn.setToggleGroup(tabToggleGroup);
            
            boolean isSelected = (cat == currentSelectedCategory);
            btn.setStyle(tabBaseStyle + (isSelected ? tabSelectedStyle : tabUnselectedStyle));
            
            btn.setMaxWidth(Double.MAX_VALUE);
            btn.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
            btn.setAlignment(Pos.CENTER);
            HBox.setHgrow(btn, Priority.ALWAYS);
            
            if (isSelected) {
                btn.setSelected(true);
                refreshCommands();
            }
            
            // Hover effect
            btn.setOnMouseEntered(e -> {
                if (!btn.isSelected()) {
                    btn.setStyle(tabBaseStyle + "-fx-background-color: #d5d5d5; -fx-text-fill: #000000;");
                }
            });
            btn.setOnMouseExited(e -> {
                if (!btn.isSelected()) {
                    btn.setStyle(tabBaseStyle + tabUnselectedStyle);
                }
            });
            
            btn.selectedProperty().addListener((obs, oldVal, newVal) -> {
                if (newVal) {
                    btn.setStyle(tabBaseStyle + tabSelectedStyle);
                } else {
                    btn.setStyle(tabBaseStyle + tabUnselectedStyle);
                }
            });
            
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
    
    private void refreshCommands() {
        commandFlowPane.getChildren().clear();
        if (currentSelectedCategory == null) return;
        
        for (CommandItem cmd : currentSelectedCategory.getCommands()) {
            Button cmdBtn = new Button(cmd.getName() + " ⚙");
            cmdBtn.setStyle("-fx-background-color: transparent; -fx-cursor: hand; -fx-text-fill: #333333;");
            cmdBtn.setOnAction(e -> {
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
}
