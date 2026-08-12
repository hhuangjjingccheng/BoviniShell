package com.jgl.bovinishell.controller;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 设置窗口中“关于”页面的控制器。
 * 负责显示应用版本和加载 NOTICES.txt 等声明信息。
 */
public class SettingsAboutController implements ISettingsPage {
    private static final Logger log = LoggerFactory.getLogger(SettingsAboutController.class);

    @FXML private Label versionLabel;
    @FXML private TextArea noticesArea;

    private final BooleanProperty dirty = new SimpleBooleanProperty(false);

    /**
     * 初始化关于页面，加载版本信息和通知内容。
     */
    public void init() {
        // 如果需要，可以在此处从 properties 文件或 manifest 中动态加载版本号
        versionLabel.setText("Version: 1.0.0");

        // 加载 NOTICES.txt 文件
        try (InputStream is = getClass().getResourceAsStream("/NOTICES.txt")) {
            if (is != null) {
                String notices = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                noticesArea.setText(notices);
            } else {
                noticesArea.setText("NOTICES.txt not found.");
            }
        } catch (Exception e) {
            log.error("Failed to load NOTICES.txt", e);
            noticesArea.setText("Failed to load notices.");
        }
    }

    /**
     * 获取表示页面是否有未保存更改的属性。
     * @return 脏状态属性（关于页面始终为 false）
     */
    @Override
    public BooleanProperty dirtyProperty() {
        return dirty;
    }

    /**
     * 应用更改操作。
     */
    @Override
    public void applyChanges() {
        // 关于页面是只读的，无需应用更改
    }

    /**
     * 取消更改操作。
     */
    @Override
    public void cancelChanges() {
        // 无需取消任何更改
    }
}
