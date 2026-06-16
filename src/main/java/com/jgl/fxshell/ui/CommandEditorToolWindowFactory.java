package com.jgl.fxshell.ui;
import java.util.ResourceBundle;
import com.jgl.fxshell.config.AppConstants;


import com.jgl.fxshell.controller.CommandEditorController;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;

import java.io.IOException;

public class CommandEditorToolWindowFactory implements ToolWindowFactory {

    @Override
    public ToolWindow createToolWindow() {
        return new ToolWindow() {
            private Node component;
            private CommandEditorController controller;

            @Override
            public Node getComponent() {
                if (component == null) {
                    try {
                        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/command-editor.fxml"));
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
        return "CommandEditor";
    }

    @Override
    public ToolWindowAnchor getAnchor() {
        return ToolWindowAnchor.BOTTOM;
    }
}
