package com.jgl.bovinishell.core;

import com.google.inject.Guice;
import com.google.inject.Injector;

/**
 * 包含 Guice 注入器的全局应用上下文。
 */

public class AppContext {
    private static Injector injector;

    public static void init() {
        // 初始化 Guice
        injector = Guice.createInjector(new AppModule());
    }

    public static Injector getInjector() {
        return injector;
    }

    public static <T> T getService(Class<T> type) {
        return injector.getInstance(type);
    }

    public static void shutdown() {
    }
}
