package com.jgl.bovinishell.ui;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jgl.bovinishell.config.AppConstants;


import com.jgl.bovinishell.controller.CommandEditorController;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;

import com.jgl.bovinishell.utils.I18nUtils;
import java.io.IOException;

/**
 * 命令编辑器侧边栏的 ToolWindow 工厂，将其注册到指定的锚点。
 */
public class CommandEditorToolWindowFactory implements ToolWindowFactory {
    private static final Logger log = LoggerFactory.getLogger(CommandEditorToolWindowFactory.class);


    /**
     * 创建命令编辑器工具窗口实例。
     *
     * @return 创建好的 ToolWindow 实例
     */
    @Override
    public ToolWindow createToolWindow() {
        return new ToolWindow() {
            private Node component;
            private CommandEditorController controller;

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
                        // 加载命令编辑器面板的 FXML 文件并设置资源绑定
                        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/command-editor.fxml"));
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
     * @return 工具窗口 ID 字符串
     */
    @Override
    public String getId() {
        return "CommandEditor";
    }

    /**
     * 获取工具窗口应停靠的锚点位置。
     *
     * @return 工具窗口的锚点枚举值
     */
    @Override
    public ToolWindowAnchor getAnchor() {
        return ToolWindowAnchor.BOTTOM;
    }
}
