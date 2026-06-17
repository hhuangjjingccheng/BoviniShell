package com.jgl.fxshell.core;

import com.google.common.eventbus.EventBus;
import com.google.inject.Singleton;

/**
 * 全局 EventBus 管理器，用于替代控制器之间的紧耦合。
 */
@Singleton
public class EventBusManager {
    private final EventBus eventBus;

    public EventBusManager() {
        this.eventBus = new EventBus("FXShell-EventBus");
    }

    /**
     * 向 EventBus 发布事件。
     */
    public static void post(Object event) {
        AppContext.getService(EventBusManager.class).eventBus.post(event);
    }

    /**
     * 向 EventBus 注册监听器。
     */
    public static void register(Object listener) {
        AppContext.getService(EventBusManager.class).eventBus.register(listener);
    }

    /**
     * 从 EventBus 注销监听器。
     */
    public static void unregister(Object listener) {
        AppContext.getService(EventBusManager.class).eventBus.unregister(listener);
    }
}
