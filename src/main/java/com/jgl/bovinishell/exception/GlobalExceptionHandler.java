package com.jgl.bovinishell.exception;

import com.jgl.bovinishell.ui.dialog.ExceptionDialog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 全局未捕获异常处理器。
 * <p>
 * 捕获来自 Java 线程或其他线程的未处理异常，按【其他异常 (OTHER)】或指定类别归类后统一记日志并弹窗。
 * 内置防重入锁与弹窗兜底捕获，彻底杜绝弹窗自身抛出 {@link LinkageError}/{@link NoClassDefFoundError} 时引发的 EDT 死循环风暴。
 */
public class GlobalExceptionHandler implements Thread.UncaughtExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final AtomicBoolean dialogActive = new AtomicBoolean(false);

    @Override
    public void uncaughtException(Thread t, Throwable e) {
        log.error("Uncaught exception in thread [{}]: {}", t.getName(), e.getMessage(), e);
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        BaseException baseEx;
        if (e instanceof BaseException) {
            baseEx = (BaseException) e;
        } else {
            // 包装未捕获的常规 Throwable 为 “其他异常 (OTHER)”
            baseEx = new OtherException(ErrorCode.OTHER_UNCAUGHT_RUNTIME_ERROR, "Thread [" + t.getName() + "] uncaught error: " + e.getMessage(), e);
        }
        // 弹出错误对话框（单活防重入，避免级联异常导致无限弹窗或 EDT 死循环）
        showErrorDialog(baseEx);
    }

    private void showErrorDialog(BaseException ex) {
        if (!dialogActive.compareAndSet(false, true)) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            try {
                ExceptionDialog.showDialog(null, ex);
            } catch (Throwable dialogError) {
                // 吞断弹窗阶段自身错误（如热构建期间的 NoClassDefFoundError / LinkageError），严禁回抛至 EDT 形成无限递归风暴
                log.error("Failed to show ExceptionDialog (suppressed to prevent recursive EDT loop): {}",
                        dialogError.getMessage(), dialogError);
            } finally {
                dialogActive.set(false);
            }
        });
    }
}
