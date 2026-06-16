package com.jgl.fxshell.core;

import com.google.inject.AbstractModule;
import com.jgl.fxshell.action.ActionManager;
import com.jgl.fxshell.ui.ToolWindowManager;

/**
 * Guice module for dependency injection.
 */
public class AppModule extends AbstractModule {
    
    @Override
    protected void configure() {
        // Bind singletons
        bind(EventBusManager.class).asEagerSingleton();
        bind(ActionManager.class).asEagerSingleton();
        bind(ToolWindowManager.class).asEagerSingleton();
        
        // Configuration and services
        // AppConfigManager could be bound here later if it's refactored from static.
    }
}
