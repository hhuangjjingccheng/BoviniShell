package com.jgl.bovinishell.core;

import com.google.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 全局 EventBus 管理器，自研微内核极简实现。
 * <p>
 * 支持主线程自动调度、无反射开销，并提供 {@link Subscription} 反注册句柄防止长期运行下的内存泄漏。
 */
@Singleton
public class EventBusManager {
    private static final Logger log = LoggerFactory.getLogger(EventBusManager.class);
    // 订阅关系表
    private final Map<Class<?>, CopyOnWriteArrayList<EventSubscription<?>>> listeners = new ConcurrentHashMap<>();

    public EventBusManager() {
    }

    /**
     * 订阅凭据句柄接口，用于反注册和清理监听器
     */
    @FunctionalInterface
    public interface Subscription extends AutoCloseable {
        void unsubscribe();

        @Override
        default void close() {
            unsubscribe();
        }
    }

    /**
     * 订阅事件，默认在 MAIN 线程执行。
     *
     * @return 订阅凭据句柄
     */
    public static <T> Subscription subscribe(Class<T> eventType, Consumer<T> listener) {
        return subscribe(eventType, listener, ThreadMode.MAIN);
    }

    /**
     * 订阅事件，指定线程模式。
     *
     * @return 订阅凭据句柄
     */
    public static <T> Subscription subscribe(Class<T> eventType, Consumer<T> listener, ThreadMode threadMode) {
        return AppContext.getService(EventBusManager.class).doSubscribe(eventType, listener, threadMode);
    }

    /**
     * 发布事件。
     */
    public static void post(Object event) {
        if (event == null) return;
        AppContext.getService(EventBusManager.class).doPost(event);
    }

    @SuppressWarnings("unchecked")
    private <T> Subscription doSubscribe(Class<T> eventType, Consumer<T> listener, ThreadMode threadMode) {
        EventSubscription<T> subscription = new EventSubscription<>(listener, threadMode);
        listeners.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>())
                .add((EventSubscription<Object>) subscription);

        return () -> {
            CopyOnWriteArrayList<EventSubscription<?>> list = listeners.get(eventType);
            if (list != null) {
                list.remove(subscription);
                if (list.isEmpty()) {
                    listeners.remove(eventType);
                }
            }
        };
    }

    private void doPost(Object event) {
        Class<?> eventType = event.getClass();
        CopyOnWriteArrayList<EventSubscription<?>> subscriptions = listeners.get(eventType);
        if (subscriptions != null) {
            for (EventSubscription<?> subscription : subscriptions) {
                dispatch(event, subscription);
            }
        }
    }

    private void dispatch(Object event, EventSubscription<?> subscription) {
        Runnable task = () -> {
            try {
                @SuppressWarnings("unchecked")
                Consumer<Object> consumer = (Consumer<Object>) subscription.listener;
                consumer.accept(event);
            } catch (Exception e) {
                log.error("Error dispatching event: {}", event.getClass().getSimpleName(), e);
            }
        };
        if (subscription.threadMode == ThreadMode.MAIN) {
            if (SwingUtilities.isEventDispatchThread()) {
                task.run();
            } else {
                SwingUtilities.invokeLater(task);
            }
        } else {
            task.run();
        }
    }

    // 线程模式枚举
    public enum ThreadMode {
        MAIN,       // 强制在 Swing UI 线程执行
        BACKGROUND  // 在发布者的原线程执行
    }

    /**
     * 内部订阅包装类
     */
    private static class EventSubscription<T> {
        final Consumer<T> listener;
        final ThreadMode threadMode;

        EventSubscription(Consumer<T> listener, ThreadMode threadMode) {
            this.listener = listener;
            this.threadMode = threadMode;
        }
    }
}
