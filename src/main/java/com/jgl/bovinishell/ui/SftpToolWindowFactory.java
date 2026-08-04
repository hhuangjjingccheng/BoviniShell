package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.controller.SftpToolWindowController;
import com.jgl.bovinishell.utils.I18nUtils;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

public class SftpToolWindowFactory implements ToolWindowFactory {
    private static final Logger log = LoggerFactory.getLogger(SftpToolWindowFactory.class);

    @Override
    public ToolWindow createToolWindow() {
        return new ToolWindow() {
            private Node component;
            private SftpToolWindowController controller;

            @Override
            public Node getComponent() {
                if (component == null) {
                    try {
                        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/sftp-tool-window.fxml"));
                        loader.setResources(I18nUtils.getBundle());
                        component = loader.load();
                        controller = loader.getController();
                        controller.init();
                    } catch (IOException e) {
                        log.error("Exception occurred creating SFTP tool window: ", e);
                    }
                }
                return component;
            }

            @Override
            public void onShow() {
                if (controller != null) {
                    controller.refreshActiveSftp();
                }
            }
        };
    }

    @Override
    public String getId() {
        return "Sftp";
    }

    @Override
    public ToolWindowAnchor getAnchor() {
        return ToolWindowAnchor.BOTTOM;
    }
}
