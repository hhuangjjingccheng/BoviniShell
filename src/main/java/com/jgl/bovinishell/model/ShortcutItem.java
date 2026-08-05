package com.jgl.bovinishell.model;

import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;

public class ShortcutItem {
    private final SimpleStringProperty actionName;
    private final SimpleStringProperty shortcut;
    private final SimpleBooleanProperty isCategory;

    public ShortcutItem(String actionName, String shortcut, boolean isCategory) {
        this.actionName = new SimpleStringProperty(actionName);
        this.shortcut = new SimpleStringProperty(shortcut);
        this.isCategory = new SimpleBooleanProperty(isCategory);
    }

    public String getActionName() {
        return actionName.get();
    }

    public SimpleStringProperty actionNameProperty() {
        return actionName;
    }

    public String getShortcut() {
        return shortcut.get();
    }

    public SimpleStringProperty shortcutProperty() {
        return shortcut;
    }

    public boolean isCategory() {
        return isCategory.get();
    }

    public SimpleBooleanProperty isCategoryProperty() {
        return isCategory;
    }
}
