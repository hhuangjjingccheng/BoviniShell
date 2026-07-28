package com.jgl.bovinishell.ui;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jgl.bovinishell.config.AppConstants;


import com.jgl.bovinishell.controller.NotificationPanelController;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;

import com.jgl.bovinishell.utils.I18nUtils;
import java.io.IOException;

public class NotificationToolWindowFactory implements ToolWindowFactory {
    private static final Logger log = LoggerFactory.getLogger(NotificationToolWindowFactory.class);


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
                        loader.setResources(I18nUtils.getBundle());
                        component = loader.load();
                        controller = loader.getController();
                        controller.init();
                    } catch (IOException e) {
                        log.error("Exception occurred: ", e);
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
