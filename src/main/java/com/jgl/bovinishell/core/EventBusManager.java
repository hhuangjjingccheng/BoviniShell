package com.jgl.bovinishell.core;

import com.google.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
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
     * 弱引用订阅事件（指定拥有者对象，如 UI 面板或控制器）。
     * 当拥有者被 GC 回收后，事件发布时会自动剔除失效订阅，彻底防止因未显式调用 unsubscribe 而造成的内存泄漏。
     */
    public static <T> Subscription subscribeWeak(Object owner, Class<T> eventType, Consumer<T> listener) {
        return subscribeWeak(owner, eventType, listener, ThreadMode.MAIN);
    }

    /**
     * 弱引用订阅事件，指定拥有者与线程模式。
     */
    public static <T> Subscription subscribeWeak(Object owner, Class<T> eventType, Consumer<T> listener, ThreadMode threadMode) {
        return AppContext.getService(EventBusManager.class).doSubscribeWeak(owner, eventType, listener, threadMode);
    }

    /**
     * 便捷重载：当第一个参数为拥有者时，默认采用弱引用订阅。
     */
    public static <T> Subscription subscribe(Object owner, Class<T> eventType, Consumer<T> listener) {
        return subscribeWeak(owner, eventType, listener, ThreadMode.MAIN);
    }

    /**
     * 发布事件。
     */
    public static void post(Object event) {
        if (event == null) return;
        AppContext.getService(EventBusManager.class).doPost(event);
    }

    @SuppressWarnings("unchecked")
    public <T> Subscription doSubscribe(Class<T> eventType, Consumer<T> listener, ThreadMode threadMode) {
        return doSubscribeWeak(null, eventType, listener, threadMode);
    }

    @SuppressWarnings("unchecked")
    public <T> Subscription doSubscribeWeak(Object owner, Class<T> eventType, Consumer<T> listener, ThreadMode threadMode) {
        EventSubscription<T> subscription = new EventSubscription<>(listener, threadMode, owner);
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

    public void doPost(Object event) {
        Class<?> currType = event.getClass();
        while (currType != null && currType != Object.class) {
            Class<?> eventType = currType;
            CopyOnWriteArrayList<EventSubscription<?>> subscriptions = listeners.get(eventType);
            if (subscriptions != null) {
                List<EventSubscription<?>> deadSubscriptions = null;
                for (EventSubscription<?> subscription : subscriptions) {
                    if (subscription.isDead()) {
                        if (deadSubscriptions == null) {
                            deadSubscriptions = new ArrayList<>();
                        }
                        deadSubscriptions.add(subscription);
                    } else {
                        dispatch(event, subscription);
                    }
                }
                if (deadSubscriptions != null) {
                    subscriptions.removeAll(deadSubscriptions);
                    if (subscriptions.isEmpty()) {
                        listeners.remove(eventType, subscriptions);
                    }
                }
            }
            currType = currType.getSuperclass();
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
     * 内部订阅包装类（支持弱引用拥有者生命周期感应）
     */
    private static class EventSubscription<T> {
        final Consumer<T> listener;
        final ThreadMode threadMode;
        final WeakReference<Object> ownerRef;

        EventSubscription(Consumer<T> listener, ThreadMode threadMode, Object owner) {
            this.listener = listener;
            this.threadMode = threadMode;
            this.ownerRef = owner != null ? new WeakReference<>(owner) : null;
        }

        boolean isDead() {
            return ownerRef != null && ownerRef.get() == null;
        }
    }
}
