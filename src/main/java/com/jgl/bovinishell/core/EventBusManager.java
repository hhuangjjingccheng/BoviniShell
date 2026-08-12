package com.jgl.bovinishell.core;

import com.google.inject.Singleton;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 全局 EventBus 管理器，自研微内核极简实现。支持主线程自动调度，无反射开销。
 */
@Singleton
public class EventBusManager {
    private static final Logger log = LoggerFactory.getLogger(EventBusManager.class);

    // 线程模式枚举
    public enum ThreadMode {
        MAIN,       // 强制在 JavaFX UI 线程执行
        BACKGROUND  // 在发布者的原线程执行
    }

    // 订阅关系表
    private final Map<Class<?>, CopyOnWriteArrayList<EventSubscription<?>>> listeners = new ConcurrentHashMap<>();

    /**
     * 构造一个新的 EventBusManager。
     */
    public EventBusManager() {}

    /**
     * 内部订阅包装类。
     *
     * @param <T> 事件类型的泛型
     */
    private static class EventSubscription<T> {
        final Consumer<T> listener;
        final ThreadMode threadMode;

        EventSubscription(Consumer<T> listener, ThreadMode threadMode) {
            this.listener = listener;
            this.threadMode = threadMode;
        }
    }

    /**
     * 订阅事件，默认在 MAIN 线程执行。
     *
     * @param eventType 事件类型
     * @param listener  事件处理逻辑
     * @param <T>       事件类型的泛型
     */
    public static <T> void subscribe(Class<T> eventType, Consumer<T> listener) {
        subscribe(eventType, listener, ThreadMode.MAIN);
    }

    /**
     * 订阅事件，指定线程模式。
     *
     * @param eventType  事件类型
     * @param listener   事件处理逻辑
     * @param threadMode 线程执行模式
     * @param <T>        事件类型的泛型
     */
    public static <T> void subscribe(Class<T> eventType, Consumer<T> listener, ThreadMode threadMode) {
        AppContext.getService(EventBusManager.class).doSubscribe(eventType, listener, threadMode);
    }

    @SuppressWarnings("unchecked")
    private <T> void doSubscribe(Class<T> eventType, Consumer<T> listener, ThreadMode threadMode) {
        listeners.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>())
                 .add(new EventSubscription<>((Consumer<Object>) listener, threadMode));
    }

    /**
     * 发布事件。
     *
     * @param event 要发布的事件对象
     */
    public static void post(Object event) {
        AppContext.getService(EventBusManager.class).doPost(event);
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
                // 执行事件处理逻辑
                consumer.accept(event);
            } catch (Exception e) {
                log.error("Error dispatching event: {}", event.getClass().getSimpleName(), e);
            }
        };

        if (subscription.threadMode == ThreadMode.MAIN) {
            // 如果目标是主线程，检查当前是否在 UI 线程
            if (Platform.isFxApplicationThread()) {
                task.run();
            } else {
                // 如果当前不是 UI 线程，则切换到 UI 线程执行
                Platform.runLater(task);
            }
        } else {
            // 如果目标是后台线程，直接在当前线程执行
            task.run();
        }
    }
}
