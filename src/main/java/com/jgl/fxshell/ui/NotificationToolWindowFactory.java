package com.jgl.fxshell.ui;
import java.util.ResourceBundle;
import com.jgl.fxshell.config.AppConstants;


import com.jgl.fxshell.controller.NotificationPanelController;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;

import java.io.IOException;

public class NotificationToolWindowFactory implements ToolWindowFactory {

    @Override
    public ToolWindow createToolWindow() {
        return new ToolWindow() {
            private Node component;
            private NotificationPanelController controller;

            @Override
            public Node getComponent() {
                if (component == null) {
                    try {
                        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/notification-panel.fxml"));
                        loader.setResources(ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME));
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
        return "Notification";
    }

    @Override
    public ToolWindowAnchor getAnchor() {
        return ToolWindowAnchor.RIGHT;
    }
}
