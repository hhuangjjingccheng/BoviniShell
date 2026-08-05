package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.controller.AiChatSidebarController;
import com.jgl.bovinishell.utils.I18nUtils;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

/**
 * AI 对话侧边栏的 ToolWindow 工厂，将其注册到 rightAnchor。
 */
public class AiChatSidebarToolWindowFactory implements ToolWindowFactory {
    private static final Logger log = LoggerFactory.getLogger(AiChatSidebarToolWindowFactory.class);

    @Override
    public ToolWindow createToolWindow() {
        return new ToolWindow() {
            private Node component;
            private AiChatSidebarController controller;

            @Override
            public Node getComponent() {
                if (component == null) {
                    try {
                        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/ai-chat-sidebar.fxml"));
                        loader.setResources(I18nUtils.getBundle());
                        component = loader.load();
                        controller = loader.getController();
                        controller.init();
                    } catch (IOException e) {
                        log.error("Failed to load ai-chat-sidebar.fxml", e);
                    }
                }
                return component;
            }

            @Override
            public void onShow() {
                if (controller != null) {
                    controller.focusInput();
                }
            }

            @Override
            public void onHide() { /* no-op */ }
        };
    }

    @Override
    public String getId() {
        return "AiChatSidebar";
    }

    @Override
    public ToolWindowAnchor getAnchor() {
        return ToolWindowAnchor.RIGHT;
    }
}
