package com.jgl.bovinishell.controller;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.stage.Stage;
import java.util.ResourceBundle;

/**
 * 最后一个文件夹标签关闭时的确认对话框控制器。
 * 负责渲染自定义的确认弹窗，并向调用方返回用户的选择（退出、最小化或取消）。
 */
public class CloseConfirmDialogController {
    
    @FXML private Label headerLabel;
    @FXML private Label contentLabel;
    @FXML private Button minimizeBtn;
    @FXML private Button cancelBtn;
    @FXML private Button exitBtn;
    
    /**
     * 表示 dialogStage 的字段。
     */
    private Stage dialogStage;
    /**
     * 表示 result 的字段。
     */
    private String result = "CANCEL"; // 默认返回取消状态，防止意外关闭
    
    /**
     * 表示 bundle 的字段。
     */
    private ResourceBundle bundle;
    
    /**
     * FXML 加载完毕后自动调用的初始化方法。
     */
    public void initialize() {
    }
    
    /**
     * 设置对话框 Stage，并根据传入的 ResourceBundle 渲染国际化文本。
     * 
     * @param dialogStage 绑定的 Stage
     * @param bundle 国际化资源包
     */
    public void setDialogStage(Stage dialogStage, ResourceBundle bundle) {
        this.dialogStage = dialogStage;
        this.bundle = bundle;
        
        if (bundle != null) {
            dialogStage.setTitle(bundle.getString("index.tab.close.confirm.title"));
            headerLabel.setText(bundle.getString("index.tab.close.confirm.header"));
            contentLabel.setText(bundle.getString("index.tab.close.confirm.content"));
            minimizeBtn.setText(bundle.getString("index.tab.close.confirm.minimize"));
            cancelBtn.setText(bundle.getString("index.tab.close.confirm.cancel"));
            exitBtn.setText(bundle.getString("index.tab.close.confirm.exit"));
        }
    }
    
    /**
     * 获取用户在弹窗中的最终选择结果。
     * 
     * @return 返回值包含: "MINIMIZE", "EXIT" 或 "CANCEL"
     */
    public String getResult() {
        return result;
    }
    
    /**
     * 处理点击“最小化”按钮事件。
     */
    @FXML
    private void handleMinimize() {
        result = "MINIMIZE";
        dialogStage.close();
    }
    
    /**
     * 处理点击“取消”按钮事件。
     */
    @FXML
    private void handleCancel() {
        result = "CANCEL";
        dialogStage.close();
    }
    
    /**
     * 处理点击“退出程序”按钮事件。
     */
    @FXML
    private void handleExit() {
        result = "EXIT";
        dialogStage.close();
    }
}
