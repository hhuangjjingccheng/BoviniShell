package com.jgl.bovinishell.core;

import com.google.inject.Binding;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.Key;
import com.google.inject.Module;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.repository.HistoryRepository;
import com.jgl.bovinishell.repository.KeyRepository;
import com.jgl.bovinishell.repository.NotificationRepository;
import com.jgl.bovinishell.repository.ProjectRepository;
import com.jgl.bovinishell.repository.impl.JsonHistoryRepository;
import com.jgl.bovinishell.repository.impl.JsonKeyRepository;
import com.jgl.bovinishell.repository.impl.JsonNotificationRepository;
import com.jgl.bovinishell.repository.impl.JsonProjectRepository;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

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
        Injector previous;
        INIT_LOCK.lock();
        try {
            previous = injector;
            injector = null;
        } finally {
            INIT_LOCK.unlock();
        }
        if (previous != null) {
            drainAsyncRepository(previous, NotificationRepository.class, repo -> {
                if (repo instanceof JsonNotificationRepository jsonRepo) {
                    jsonRepo.shutdown(5, TimeUnit.SECONDS);
                }
            });
            drainAsyncRepository(previous, HistoryRepository.class, repo -> {
                if (repo instanceof JsonHistoryRepository jsonRepo) {
                    jsonRepo.awaitPendingWrites(5, TimeUnit.SECONDS);
                }
            });
            drainAsyncRepository(previous, ProjectRepository.class, repo -> {
                if (repo instanceof JsonProjectRepository jsonRepo) {
                    jsonRepo.awaitPendingWrites(5, TimeUnit.SECONDS);
                }
            });
            drainAsyncRepository(previous, KeyRepository.class, repo -> {
                if (repo instanceof JsonKeyRepository jsonRepo) {
                    jsonRepo.awaitPendingWrites(5, TimeUnit.SECONDS);
                }
            });
            drainAsyncRepository(previous, HybridRagQueryEngine.class, HybridRagQueryEngine::close);
        }
        AppExecutors.awaitPendingIoWrites(5, TimeUnit.SECONDS);
    }

    private static <T> void drainAsyncRepository(Injector injector, Class<T> type, Consumer<T> drainer) {
        try {
            Binding<T> binding = injector.getExistingBinding(Key.get(type));
            if (binding != null) {
                drainer.accept(binding.getProvider().get());
            }
        } catch (Throwable ignored) {
            // 停机清理阶段忽略非关键依赖解析异常
        }
    }
}
