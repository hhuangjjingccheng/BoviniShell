package com.jgl.fxshell.controller;

import com.jgl.fxshell.config.AppConstants;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Label;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.Region;
import javafx.stage.Stage;
import com.jgl.fxshell.utils.SvgUtils;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.ResourceBundle;

/**
 * Controller for the main Settings dialog.
 * Handles left navigation (TreeView) and dynamically loads right content.
 */
public class SettingsDialogController {

    @FXML
    private TreeView<String> menuTree;

    @FXML
    private StackPane contentPane;

    @FXML
    private Label contentTitle;

    @FXML
    private javafx.scene.layout.StackPane searchIconContainer;

    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);
    private final Map<String, Node> cachedPages = new HashMap<>();

    public void init() {
        if (searchIconContainer != null) {
            searchIconContainer.getChildren().add(com.jgl.fxshell.utils.SvgUtils.createSvgIconNode(com.jgl.fxshell.utils.SvgUtils.parseSvg("/icon/search.svg"), "#8c8c8c", 14.0));
        }

        // Initialize TreeView structure
        TreeItem<String> rootItem = new TreeItem<>("Root");

        TreeItem<String> appearanceBehaviorItem = new TreeItem<>("Appearance & Behavior");
        appearanceBehaviorItem.setExpanded(true);
        appearanceBehaviorItem.getChildren().add(new TreeItem<>("Appearance"));
        appearanceBehaviorItem.getChildren().add(new TreeItem<>("System Settings"));
        appearanceBehaviorItem.getChildren().add(new TreeItem<>("Updates"));

        TreeItem<String> editorItem = new TreeItem<>("Editor");
        TreeItem<String> pluginsItem = new TreeItem<>("Plugins");

        rootItem.getChildren().addAll(appearanceBehaviorItem, editorItem, pluginsItem);
        menuTree.setRoot(rootItem);

        // Customize TreeCell to adjust styling if needed (basic string representation by default)
        
        menuTree.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                handleMenuSelection(newVal);
            }
        });
        
        // Select Appearance & Behavior -> Appearance by default
        // We defer this selection in case the caller wants to select a specific menu.
        // It will be selected if nothing is selected yet.
    }

    public void selectMenu(String itemName) {
        selectTreeItem(menuTree.getRoot(), itemName);
    }

    private boolean selectTreeItem(TreeItem<String> current, String targetName) {
        if (targetName.equals(current.getValue())) {
            menuTree.getSelectionModel().select(current);
            return true;
        }
        for (TreeItem<String> child : current.getChildren()) {
            if (selectTreeItem(child, targetName)) {
                return true;
            }
        }
        return false;
    }

    private void handleMenuSelection(TreeItem<String> item) {
        String itemName = item.getValue();
        
        if ("Updates".equals(itemName)) {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle("版本检查");
            alert.setHeaderText(null);
            alert.setContentText("暂无新版本");
            alert.showAndWait();
            return;
        }

        String fxmlFile = "";
        String title = itemName;

        switch (itemName) {
            case "Appearance":
                fxmlFile = "/fxml/settings-themes.fxml";
                break;
            case "System Settings":
                fxmlFile = "/fxml/settings-general.fxml";
                break;
            case "Plugins":
                fxmlFile = "/fxml/settings-plugins.fxml";
                break;
            case "Appearance & Behavior":
            case "Editor":
                // IDEA often shows an overview page, but for now we can just clear or show a placeholder
                contentPane.getChildren().clear();
                contentTitle.setText(itemName);
                return;
            default:
                return;
        }

        contentTitle.setText(title);
        loadPage(fxmlFile);
    }

    private void loadPage(String fxmlFile) {
        try {
            Node page = cachedPages.get(fxmlFile);
            if (page == null) {
                FXMLLoader loader = new FXMLLoader(getClass().getResource(fxmlFile));
                loader.setResources(BUNDLE);
                page = loader.load();
                
                // Initialize controller if needed
                Object controller = loader.getController();
                if (controller instanceof SettingsGeneralController) {
                    ((SettingsGeneralController) controller).init();
                } else if (controller instanceof SettingsThemesController) {
                    ((SettingsThemesController) controller).init();
                } else if (controller instanceof SettingsPluginsController) {
                    ((SettingsPluginsController) controller).init();
                }
                
                cachedPages.put(fxmlFile, page);
            }

            contentPane.getChildren().clear();
            contentPane.getChildren().add(page);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    @FXML
    public void onCancel() {
        closeDialog();
    }

    @FXML
    public void onApply() {
        // Changes are currently applied immediately upon selection in sub-controllers.
        // We could implement explicit apply logic here in the future.
    }

    @FXML
    public void onOk() {
        onApply();
        closeDialog();
    }

    private void closeDialog() {
        Stage stage = (Stage) menuTree.getScene().getWindow();
        stage.close();
    }
}
