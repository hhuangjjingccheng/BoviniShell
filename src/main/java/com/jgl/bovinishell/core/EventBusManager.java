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
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 全局 EventBus 管理器，自研微内核极简实现。
 * <p>
 * 支持主线程自动调度、无反射开销，并提供 {@link Subscription} 反注册句柄与零强引用闭环的弱引用订阅能力，
 * 彻底杜绝 Lambda 捕获 {@code this} 引发的 UI 组件树内存泄漏。
 */
@Singleton
public class EventBusManager {
    private static final Logger log = LoggerFactory.getLogger(EventBusManager.class);
    private static final String CLIENT_PROP_EVENTBUS_ANCHORS = "bovinishell.eventbus.listenerAnchors";
    private static final ReentrantLock ANCHOR_INIT_LOCK = new ReentrantLock();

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
     * 订阅事件，默认在 MAIN 线程执行（强引用常驻订阅，仅用于应用级全局服务）。
     */
    public static <T> Subscription subscribe(Class<T> eventType, Consumer<T> listener) {
        return subscribe(eventType, listener, ThreadMode.MAIN);
    }

    /**
     * 订阅事件，指定线程模式（强引用常驻订阅）。
     */
    public static <T> Subscription subscribe(Class<T> eventType, Consumer<T> listener, ThreadMode threadMode) {
        return AppContext.getService(EventBusManager.class).doSubscribe(eventType, listener, threadMode);
    }

    /**
     * 弱引用订阅事件（指定拥有者对象，如 UI 面板或窗口）。
     * <p>
     * 若拥有者为 {@link JComponent} 或 {@link RootPaneContainer}，回调实例将被锚定至组件自身属性表，
     * 事件总线内部仅保留对拥有者与回调的双弱引用，即使 Lambda 捕获了 {@code this} 亦可在组件关闭脱树后被 GC 完整回收。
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
     * 零捕获弱引用订阅重载（推荐非 JComponent 控制器使用，如 {@code MyController::onEvent} 或 {@code (self, e) -> ...}）。
     * 回调本身不捕获 {@code owner} 强引用，适用于任意普通 Java 对象拥有者。
     */
    public static <O, T> Subscription subscribeWeak(O owner, Class<T> eventType, BiConsumer<O, T> handler) {
        return subscribeWeak(owner, eventType, handler, ThreadMode.MAIN);
    }

    /**
     * 零捕获弱引用订阅重载，指定线程模式。
     */
    public static <O, T> Subscription subscribeWeak(O owner, Class<T> eventType, BiConsumer<O, T> handler, ThreadMode threadMode) {
        return AppContext.getService(EventBusManager.class).doSubscribeWeakBi(owner, eventType, handler, threadMode);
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
        JComponent anchorTarget = resolveAnchorComponent(owner);
        CopyOnWriteArrayList<Object> anchorList = null;
        boolean holdWeakListenerOnly = false;
        if (owner != null && anchorTarget != null) {
            anchorList = getOrCreateAnchorList(anchorTarget);
            anchorList.add(listener);
            holdWeakListenerOnly = true;
        }

        EventSubscription<T> subscription = EventSubscription.forConsumer(listener, threadMode, owner, holdWeakListenerOnly);
        listeners.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>())
                .add((EventSubscription<Object>) subscription);

        CopyOnWriteArrayList<Object> finalAnchorList = anchorList;
        return () -> {
            if (finalAnchorList != null) {
                finalAnchorList.remove(listener);
            }
            removeSubscription(eventType, subscription);
        };
    }

    @SuppressWarnings("unchecked")
    public <O, T> Subscription doSubscribeWeakBi(O owner, Class<T> eventType, BiConsumer<O, T> handler, ThreadMode threadMode) {
        EventSubscription<T> subscription = EventSubscription.forBiConsumer(owner, handler, threadMode);
        listeners.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>())
                .add((EventSubscription<Object>) subscription);
        return () -> removeSubscription(eventType, subscription);
    }

    private void removeSubscription(Class<?> eventType, EventSubscription<?> subscription) {
        CopyOnWriteArrayList<EventSubscription<?>> list = listeners.get(eventType);
        if (list != null) {
            list.remove(subscription);
            if (list.isEmpty()) {
                listeners.remove(eventType, list);
            }
        }
    }

    private static JComponent resolveAnchorComponent(Object owner) {
        if (owner instanceof JComponent jc) {
            return jc;
        }
        if (owner instanceof RootPaneContainer rpc) {
            return rpc.getRootPane();
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static CopyOnWriteArrayList<Object> getOrCreateAnchorList(JComponent component) {
        Object existing = component.getClientProperty(CLIENT_PROP_EVENTBUS_ANCHORS);
        if (existing instanceof CopyOnWriteArrayList<?> list) {
            return (CopyOnWriteArrayList<Object>) list;
        }
        ANCHOR_INIT_LOCK.lock();
        try {
            existing = component.getClientProperty(CLIENT_PROP_EVENTBUS_ANCHORS);
            if (existing instanceof CopyOnWriteArrayList<?> list) {
                return (CopyOnWriteArrayList<Object>) list;
            }
            CopyOnWriteArrayList<Object> created = new CopyOnWriteArrayList<>();
            component.putClientProperty(CLIENT_PROP_EVENTBUS_ANCHORS, created);
            return created;
        } finally {
            ANCHOR_INIT_LOCK.unlock();
        }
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
                subscription.invoke(event);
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
     * 内部订阅包装类（支持双弱引用组件锚定与零捕获 BiConsumer 两种无泄漏模式）
     */
    private static final class EventSubscription<T> {
        final Consumer<T> strongListener;
        final WeakReference<Consumer<T>> weakListenerRef;
        final BiConsumer<Object, T> biHandler;
        final ThreadMode threadMode;
        final WeakReference<Object> ownerRef;

        private EventSubscription(Consumer<T> strongListener,
                                  WeakReference<Consumer<T>> weakListenerRef,
                                  BiConsumer<Object, T> biHandler,
                                  ThreadMode threadMode,
                                  WeakReference<Object> ownerRef) {
            this.strongListener = strongListener;
            this.weakListenerRef = weakListenerRef;
            this.biHandler = biHandler;
            this.threadMode = threadMode;
            this.ownerRef = ownerRef;
        }

        static <T> EventSubscription<T> forConsumer(Consumer<T> listener,
                                                    ThreadMode threadMode,
                                                    Object owner,
                                                    boolean holdWeakListenerOnly) {
            WeakReference<Object> oRef = owner != null ? new WeakReference<>(owner) : null;
            if (holdWeakListenerOnly) {
                return new EventSubscription<>(null, new WeakReference<>(listener), null, threadMode, oRef);
            }
            return new EventSubscription<>(listener, null, null, threadMode, oRef);
        }

        @SuppressWarnings("unchecked")
        static <O, T> EventSubscription<T> forBiConsumer(O owner, BiConsumer<O, T> handler, ThreadMode threadMode) {
            WeakReference<Object> oRef = owner != null ? new WeakReference<>(owner) : null;
            return new EventSubscription<>(null, null, (BiConsumer<Object, T>) handler, threadMode, oRef);
        }

        boolean isDead() {
            if (ownerRef != null && ownerRef.get() == null) {
                return true;
            }
            return weakListenerRef != null && weakListenerRef.get() == null;
        }

        @SuppressWarnings("unchecked")
        void invoke(Object rawEvent) {
            if (ownerRef != null) {
                Object owner = ownerRef.get();
                if (owner == null) {
                    return;
                }
                if (biHandler != null) {
                    biHandler.accept(owner, (T) rawEvent);
                    return;
                }
            }
            Consumer<T> target = strongListener != null
                    ? strongListener
                    : (weakListenerRef != null ? weakListenerRef.get() : null);
            if (target != null) {
                target.accept((T) rawEvent);
            }
        }
    }
}
