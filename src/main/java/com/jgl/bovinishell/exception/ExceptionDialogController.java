package com.jgl.bovinishell.exception;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.format.DateTimeFormatter;

/**
 * 异常提示框对话框控制器。
 * 解析传入的三类异常（ProgramException, ServerException, OtherException），
 * 将分类 Badge、错误码、提示信息、排查建议与堆栈展开展示在 FXML 视图上。
 */
public class ExceptionDialogController {

    @FXML
    private Label categoryBadgeLabel;

    @FXML
    private Label errorCodeLabel;

    @FXML
    private Label timestampLabel;

    @FXML
    private Label errorMessageLabel;

    @FXML
    private Label suggestionLabel;

    @FXML
    private TextArea stackTraceArea;

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 设置并解析需要显示的异常。
     *
     * @param t 需要被展示的异常对象
     */
    public void setException(Throwable t) {
        BaseException baseEx;
        if (t instanceof BaseException) {
            baseEx = (BaseException) t;
        } else {
            baseEx = new OtherException(ErrorCode.OTHER_UNCAUGHT_RUNTIME_ERROR, t.getMessage() != null ? t.getMessage() : t.toString(), t);
        }

        ExceptionCategory category = baseEx.getCategory();
        ErrorCode errorCode = baseEx.getErrorCode();

        // 绑定分类 Badge
        if (categoryBadgeLabel != null) {
            categoryBadgeLabel.setText(category.getDisplayName());
            categoryBadgeLabel.setStyle("-fx-background-color: " + category.getBadgeColor() + "; -fx-background-radius: 4; -fx-padding: 3 8 3 8; -fx-text-fill: white; -fx-font-weight: bold;");
        }

        // 绑定错误代码
        if (errorCodeLabel != null) {
            errorCodeLabel.setText("CODE: " + errorCode.getCode());
        }

        // 绑定发生时间
        if (timestampLabel != null) {
            timestampLabel.setText(baseEx.getTimestamp().format(TIME_FORMATTER));
        }

        // 绑定主要错误提示
        String mainMsg = baseEx.getMessage();
        if (mainMsg == null || mainMsg.isEmpty()) {
            mainMsg = errorCode.getDefaultMessage();
        }
        if (errorMessageLabel != null) {
            errorMessageLabel.setText(mainMsg);
        }

        // 绑定分类排查建议
        if (suggestionLabel != null) {
            switch (category) {
                case PROGRAM:
                    suggestionLabel.setText("建议：此错误为应用内部错误。请检查配置文件格式、网络环境或重试。");
                    break;
                case SERVER:
                    suggestionLabel.setText("建议：此错误为远程服务器交互错误。请检查服务器IP、端口、账号密码/密钥及网络连通性。");
                    break;
                case OTHER:
                default:
                    suggestionLabel.setText("建议：此错误为系统未预期的其他异常。如反复出现请联系架构师或查看下方详细堆栈。");
                    break;
            }
        }

        // 展开堆栈信息
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        t.printStackTrace(pw);

        if (stackTraceArea != null) {
            stackTraceArea.setText(sw.toString());
        }
    }
}
