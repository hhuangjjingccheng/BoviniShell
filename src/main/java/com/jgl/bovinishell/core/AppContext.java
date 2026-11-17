package com.jgl.bovinishell.core;

import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.Module;

import java.util.concurrent.locks.ReentrantLock;

/**
 * 包含 Guice 注入器的全局应用上下文。
 */
public class AppContext {
    private static volatile Injector injector;
    private static final ReentrantLock INIT_LOCK = new ReentrantLock();

    public static void init() {
        init(new AppModule());
    }

    public static void init(Module module) {
        INIT_LOCK.lock();
        try {
            if (injector == null) {
                injector = Guice.createInjector(module);
            }
        } finally {
            INIT_LOCK.unlock();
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
        INIT_LOCK.lock();
        try {
            injector = testInjector;
        } finally {
            INIT_LOCK.unlock();
        }
    }

    public static void shutdown() {
        INIT_LOCK.lock();
        try {
            injector = null;
        } finally {
            INIT_LOCK.unlock();
        }
    }
}
