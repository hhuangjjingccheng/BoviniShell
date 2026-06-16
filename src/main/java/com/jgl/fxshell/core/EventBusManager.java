package com.jgl.fxshell.core;

import com.google.common.eventbus.EventBus;
import com.google.inject.Singleton;

/**
 * Global EventBus manager to replace tight coupling between controllers.
 */
@Singleton
public class EventBusManager {
    private final EventBus eventBus;

    public EventBusManager() {
        this.eventBus = new EventBus("FXShell-EventBus");
    }

    /**
     * Post an event to the EventBus.
     */
    public static void post(Object event) {
        AppContext.getService(EventBusManager.class).eventBus.post(event);
    }

    /**
     * Register a listener to the EventBus.
     */
    public static void register(Object listener) {
        AppContext.getService(EventBusManager.class).eventBus.register(listener);
    }

    /**
     * Unregister a listener from the EventBus.
     */
    public static void unregister(Object listener) {
        AppContext.getService(EventBusManager.class).eventBus.unregister(listener);
    }
}
