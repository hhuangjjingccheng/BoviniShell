package com.jgl.fxshell.ui;

import com.jgl.fxshell.controller.ExplorerPanelController;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;

import java.io.IOException;

public class ExplorerToolWindowFactory implements ToolWindowFactory {

    @Override
    public ToolWindow createToolWindow() {
        return new ToolWindow() {
            private Node component;
            private ExplorerPanelController controller;

            @Override
            public Node getComponent() {
                if (component == null) {
                    try {
                        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/explorer-panel.fxml"));
                        loader.setResources(java.util.ResourceBundle.getBundle(com.jgl.fxshell.config.AppConstants.RESOURCE_BUNDLE_NAME));
                        component = loader.load();
                        controller = loader.getController();
                        controller.init();
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                }
                return component;
            }
        };
    }

    @Override
    public String getId() {
        return "Explorer";
    }

    @Override
    public ToolWindowAnchor getAnchor() {
        return ToolWindowAnchor.LEFT;
    }
}
