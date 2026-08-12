package com.jgl.bovinishell.ui;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jgl.bovinishell.config.AppConstants;


import com.jgl.bovinishell.controller.NotificationPanelController;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;

import com.jgl.bovinishell.utils.I18nUtils;
import java.io.IOException;

/**
 * 通知工具窗口的工厂类。
 * 负责创建并初始化通知工具窗口及其控制器。
 */
public class NotificationToolWindowFactory implements ToolWindowFactory {
    private static final Logger log = LoggerFactory.getLogger(NotificationToolWindowFactory.class);


    /**
     * 创建并返回一个通知工具窗口实例。
     *
     * @return 工具窗口实例
     */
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

    /**
     * 获取工具窗口的唯一标识符。
     *
     * @return 工具窗口标识符字符串
     */
    @Override
    public String getId() {
        return "Notification";
    }

    /**
     * 获取工具窗口停靠的锚点位置。
     *
     * @return 工具窗口锚点
     */
    @Override
    public ToolWindowAnchor getAnchor() {
        return ToolWindowAnchor.RIGHT;
    }
}
