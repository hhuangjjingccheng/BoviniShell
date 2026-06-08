package com.jgl.mobaxtermfx;

import javafx.fxml.FXML;
import javafx.scene.layout.HBox;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.application.Platform;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.ResourceBundle;

public class FolderTabBarController {
    @FXML private HBox tabContainer;
    
    private MainController mainController;
    private ToggleGroup toggleGroup;
    private Set<String> activeFolders;
    
    private String currentFolder = "default";
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle("messages");
    
    // Minimal styling to look like an IDE tab
    private static final String baseStyle = "-fx-background-radius: 6 6 0 0; -fx-border-radius: 6 6 0 0; -fx-border-color: transparent transparent #cccccc transparent; -fx-border-width: 1; -fx-padding: 4 12 4 12; -fx-cursor: hand; -fx-font-size: 13px;";
    private static final String selectedStyle = "-fx-background-color: #ffffff; -fx-border-color: #cccccc #cccccc transparent #cccccc; -fx-text-fill: #000000;";
    private static final String unselectedStyle = "-fx-background-color: transparent; -fx-text-fill: #555555;";

    public void init(MainController mainController) {
        this.mainController = mainController;
        this.toggleGroup = new ToggleGroup();
        this.activeFolders = new LinkedHashSet<>();
        
        // Initial setup
        Platform.runLater(() -> {
            addActiveFolder("default");
            setActiveFolder("default");
        });
    }
    
    public void addActiveFolder(String folderName) {
        if (!activeFolders.contains(folderName)) {
            activeFolders.add(folderName);
            rebuildTabs();
        }
    }
    
    public void removeActiveFolder(String folderName) {
        if (activeFolders.contains(folderName)) {
            activeFolders.remove(folderName);
            rebuildTabs();
        }
    }
    
    public void setActiveFolder(String folderName) {
        this.currentFolder = folderName;
        // Also ensure it's in the active folders list
        addActiveFolder(folderName);
        
        for (javafx.scene.Node node : tabContainer.getChildren()) {
            if (node instanceof ToggleButton) {
                ToggleButton btn = (ToggleButton) node;
                if (folderName.equals(btn.getUserData())) {
                    btn.setSelected(true);
                }
            }
        }
    }
    
    public Set<String> getActiveFolders() {
        return activeFolders;
    }
    
    public void updateTabs(String newCurrentFolder) {
        // Just an alias to keep compatibility, though setActiveFolder is more precise
        setActiveFolder(newCurrentFolder);
    }
    
    private void rebuildTabs() {
        tabContainer.getChildren().clear();
        toggleGroup.getToggles().clear();
        
        for (String folder : activeFolders) {
            String displayFolder = "default".equals(folder) ? BUNDLE.getString("index.folder.default") : folder;
            ToggleButton btn = new ToggleButton(displayFolder);
            btn.setUserData(folder);
            btn.setToggleGroup(toggleGroup);
            
            btn.setStyle(baseStyle + (folder.equals(currentFolder) ? selectedStyle : unselectedStyle));
            btn.setTooltip(new Tooltip("Project: " + displayFolder));
            
            if (folder.equals(currentFolder)) {
                btn.setSelected(true);
            }
            
            // Hover effect
            btn.setOnMouseEntered(e -> {
                if (!btn.isSelected()) {
                    btn.setStyle(baseStyle + "-fx-background-color: #d0d0d0; -fx-text-fill: #000000;");
                }
            });
            btn.setOnMouseExited(e -> {
                if (!btn.isSelected()) {
                    btn.setStyle(baseStyle + unselectedStyle);
                }
            });
            
            btn.selectedProperty().addListener((obs, oldVal, newVal) -> {
                if (newVal) {
                    btn.setStyle(baseStyle + selectedStyle);
                } else {
                    btn.setStyle(baseStyle + unselectedStyle);
                }
            });
            
            btn.setOnAction(e -> {
                if (!btn.isSelected()) {
                    btn.setSelected(true); // Prevent un-toggling
                } else {
                    currentFolder = folder;
                    // Switch to the requested folder
                    mainController.switchFolder(folder);
                    // Also sync the top bar dropdown
                    if (mainController.getTopBarController() != null) {
                        mainController.getTopBarController().setProjectDropdownText("📁 " + displayFolder);
                    }
                }
            });
            
            tabContainer.getChildren().add(btn);
        }
    }
}
