package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.controller.SftpToolWindowController;
import com.jgl.bovinishell.utils.I18nUtils;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

/**
 * SFTP 工具窗口的工厂类。
 * 负责创建并初始化 SFTP 工具窗口及其控制器。
 */
public class SftpToolWindowFactory implements ToolWindowFactory {
    private static final Logger log = LoggerFactory.getLogger(SftpToolWindowFactory.class);

    /**
     * 创建并返回一个 SFTP 工具窗口实例。
     *
     * @return 工具窗口实例
     */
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

    /**
     * 获取工具窗口的唯一标识符。
     *
     * @return 工具窗口标识符字符串
     */
    @Override
    public String getId() {
        return "Sftp";
    }

    /**
     * 获取工具窗口停靠的锚点位置。
     *
     * @return 工具窗口锚点
     */
    @Override
    public ToolWindowAnchor getAnchor() {
        return ToolWindowAnchor.BOTTOM;
    }
}
