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

    /**
     * 创建 AI 对话侧边栏工具窗口实例。
     *
     * @return 创建好的 ToolWindow 实例
     */
    @Override
    public ToolWindow createToolWindow() {
        return new ToolWindow() {
            private Node component;
            private AiChatSidebarController controller;

            /**
             * 获取组件。
             * 如果尚未加载，则进行加载和初始化。
             *
             * @return 工具窗口的 UI 节点
             */
            @Override
            public Node getComponent() {
                if (component == null) {
                    try {
                        // 加载 AI 聊天侧边栏的 FXML 文件并设置资源绑定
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

            /**
             * 当工具窗口显示时触发。
             */
            @Override
            public void onShow() {
                if (controller != null) {
                    // 让输入框获取焦点
                    controller.focusInput();
                }
            }

            /**
             * 当工具窗口隐藏时触发。
             */
            @Override
            public void onHide() { /* no-op */ }
        };
    }

    /**
     * 获取工具窗口的唯一标识符。
     *
     * @return 工具窗口 ID 字符串
     */
    @Override
    public String getId() {
        return "AiChatSidebar";
    }

    /**
     * 获取工具窗口应停靠的锚点位置。
     *
     * @return 工具窗口的锚点枚举值
     */
    @Override
    public ToolWindowAnchor getAnchor() {
        return ToolWindowAnchor.RIGHT;
    }
}
