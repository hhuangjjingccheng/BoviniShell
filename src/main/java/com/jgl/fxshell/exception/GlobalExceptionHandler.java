package com.jgl.fxshell.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;

/**
 * 全局未捕获异常处理器。
 * 捕获来自 JavaFX 线程或其他线程的未处理异常，按【其他异常 (OTHER)】或指定类别归类后统一记日志并弹窗。
 */
public class GlobalExceptionHandler implements Thread.UncaughtExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @Override
    public void uncaughtException(Thread t, Throwable e) {
        log.error("Uncaught exception in thread [{}]: {}", t.getName(), e.getMessage(), e);

        BaseException baseEx;
        if (e instanceof BaseException) {
            baseEx = (BaseException) e;
        } else {
            // 包装未捕获的常规 Throwable 为 “其他异常 (OTHER)”
            baseEx = new OtherException(ErrorCode.OTHER_UNCAUGHT_RUNTIME_ERROR, "Thread [" + t.getName() + "] uncaught error: " + e.getMessage(), e);
        }

        // 弹出错误对话框
        showErrorDialog(baseEx);
    }
    
    private void showErrorDialog(BaseException ex) {
        SwingUtilities.invokeLater(() -> {
            JOptionPane.showMessageDialog(
                null,
                ex.getMessage(),
                "错误: " + ex.getErrorCode().name(),
                JOptionPane.ERROR_MESSAGE
            );
        });
    }
}
