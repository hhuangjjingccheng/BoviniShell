package com.jgl.fxshell.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 全局未捕获异常处理类。
 * 当 JavaFX 线程或其他线程发生未捕获异常时，统一收集日志并弹窗提示。
 */
public class GlobalExceptionHandler implements Thread.UncaughtExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @Override
    public void uncaughtException(Thread t, Throwable e) {
        log.error("Uncaught exception in thread {}: {}", t.getName(), e.getMessage(), e);
        
        // 弹出异常提示框给用户
        ExceptionAlertUtils.showErrorDialog(e);
    }
}
