package com.jgl.bovinishell.ui;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jgl.bovinishell.config.AppConstants;


import com.jgl.bovinishell.controller.SystemInfoPanelController;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;

import com.jgl.bovinishell.utils.I18nUtils;
import java.io.IOException;

/**
 * 系统信息侧边栏的 ToolWindow 工厂，将其注册到指定的锚点。
 */
public class SystemInfoToolWindowFactory implements ToolWindowFactory {
    private static final Logger log = LoggerFactory.getLogger(SystemInfoToolWindowFactory.class);


    /**
     * 创建系统信息工具窗口实例。
     *
     * @return 创建好的 ToolWindow 实例
     */
    @Override
    public ToolWindow createToolWindow() {
        return new ToolWindow() {
            private Node component;
            private SystemInfoPanelController controller;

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
                        // 加载系统信息面板的 FXML 文件并设置资源绑定
                        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/system-info-panel.fxml"));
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

            /**
             * 当工具窗口显示时触发。
             */
            @Override
            public void onShow() {
                if (controller != null) {
                    controller.onShow();
                }
            }

            /**
             * 当工具窗口隐藏时触发。
             */
            @Override
            public void onHide() {
                if (controller != null) {
                    controller.onHide();
                }
            }
        };
    }

    /**
     * 获取工具窗口的唯一标识符。
     *
     * @return 工具窗口 ID 字符串
     */
    @Override
    public String getId() {
        return "SystemInfo";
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
