package com.jgl.bovinishell.core;

import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.Module;

/**
 * 包含 Guice 注入器的全局应用上下文。
 */
public class AppContext {
    private static volatile Injector injector;
    private static final Object lock = new Object();

    public static void init() {
        init(new AppModule());
    }

    public static void init(Module module) {
        synchronized (lock) {
            if (injector == null) {
                injector = Guice.createInjector(module);
            }
        }
    }

    public static Injector getInjector() {
        if (injector == null) {
            init();
        }
        return injector;
    }

    public static <T> T getService(Class<T> type) {
        return getInjector().getInstance(type);
    }

    public static void setInjectorForTesting(Injector testInjector) {
        synchronized (lock) {
            injector = testInjector;
        }
    }

    public static void shutdown() {
        synchronized (lock) {
            injector = null;
        }
    }
}
