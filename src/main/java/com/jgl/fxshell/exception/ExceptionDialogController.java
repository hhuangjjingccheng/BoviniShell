package com.jgl.fxshell.exception;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * 异常提示框对话框控制器。
 * 负责解析传入的 Throwable 对象，并将错误代码和堆栈信息映射到对话框的 UI 元素上。
 */
public class ExceptionDialogController {

    @FXML
    private Label errorMessageLabel;

    @FXML
    private TextArea stackTraceArea;

    /**
     * 设置并解析需要显示的异常。
     *
     * @param t 需要被展示的异常对象
     */
    public void setException(Throwable t) {
        String contentText = t.getMessage();
        
        // 判断是否为内部业务异常，如果是，则提取特定的错误码
        if (t instanceof AppException) {
            AppException appEx = (AppException) t;
            contentText = "[" + appEx.getErrorCode().getCode() + "] " + appEx.getMessage();
        }
        
        // 绑定错误信息到上方的主标签
        errorMessageLabel.setText(contentText != null ? contentText : "Unknown Error");

        // 使用 StringWriter 和 PrintWriter 来展开 Throwable 的详细堆栈信息
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        t.printStackTrace(pw);
        
        // 绑定完整堆栈信息到可折叠的 TextArea
        stackTraceArea.setText(sw.toString());
    }
}
