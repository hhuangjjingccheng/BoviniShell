package com.jgl.fxshell.ui;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jgl.fxshell.config.AppConstants;


import com.jgl.fxshell.controller.ExplorerPanelController;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;

import com.jgl.fxshell.utils.I18nUtils;
import java.io.IOException;

public class ExplorerToolWindowFactory implements ToolWindowFactory {
    private static final Logger log = LoggerFactory.getLogger(ExplorerToolWindowFactory.class);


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
        return "Explorer";
    }

    @Override
    public ToolWindowAnchor getAnchor() {
        return ToolWindowAnchor.LEFT;
    }
}
