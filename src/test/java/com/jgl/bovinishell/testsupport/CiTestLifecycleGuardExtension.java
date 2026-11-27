package com.jgl.bovinishell.testsupport;

import com.jgl.bovinishell.core.AppExecutors;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

import java.util.concurrent.TimeUnit;

/**
 * 全局跨平台 CI 测试生命周期守卫扩展（通过 JUnit 5 SPI 自动加载）。
 * <p>
 * 在每个测试方法与测试类结束、且早于 JUnit 5 {@code @TempDir} 目录回收前，
 * 统一排空所有通过 {@link AppExecutors#trackAsyncIoWrite} 登记的后台 JSON 持久化与 Git 子进程任务，
 * 彻底杜绝 macOS / Windows / Linux 下因后台线程并发写入或持有文件句柄导致的
 * {@code Failed to close extension context} 错误。
 */
public class CiTestLifecycleGuardExtension implements AfterEachCallback, AfterAllCallback {

    @Override
    public void afterEach(ExtensionContext context) {
        AppExecutors.awaitPendingIoWrites(5, TimeUnit.SECONDS);
    }

    @Override
    public void afterAll(ExtensionContext context) {
        AppExecutors.awaitPendingIoWrites(5, TimeUnit.SECONDS);
    }
}
