package com.jgl.bovinishell.model;

import javafx.beans.property.*;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import java.util.List;
public class CommandEditorModel {
    private final ObservableList<CommandCategory> categories = FXCollections.observableArrayList();
    private final ObjectProperty<CommandCategory> currentCategory = new SimpleObjectProperty<>();
    private final ObjectProperty<CommandItem> currentCommand = new SimpleObjectProperty<>();
    private final BooleanProperty isManualMode = new SimpleBooleanProperty(false);
    private final StringProperty currentSendTarget = new SimpleStringProperty();
    private final BooleanProperty clearAfterSend = new SimpleBooleanProperty(true);
    private final BooleanProperty addCR = new SimpleBooleanProperty(true);
    private final StringProperty searchQuery = new SimpleStringProperty("");

    public ObservableList<CommandCategory> getCategories() {
        return categories;
    }

    public void setCategories(List<CommandCategory> newCategories) {
        categories.setAll(newCategories);
    }

    public ObjectProperty<CommandCategory> currentCategoryProperty() {
        return currentCategory;
    }

    public CommandCategory getCurrentCategory() {
        return currentCategory.get();
    }

    public void setCurrentCategory(CommandCategory category) {
        this.currentCategory.set(category);
    }

    public ObjectProperty<CommandItem> currentCommandProperty() {
        return currentCommand;
    }

    public CommandItem getCurrentCommand() {
        return currentCommand.get();
    }

    public void setCurrentCommand(CommandItem command) {
        this.currentCommand.set(command);
    }

    public BooleanProperty isManualModeProperty() {
        return isManualMode;
    }

    public boolean isManualMode() {
        return isManualMode.get();
    }

    public void setManualMode(boolean manualMode) {
        this.isManualMode.set(manualMode);
    }

    public StringProperty currentSendTargetProperty() {
        return currentSendTarget;
    }

    public String getCurrentSendTarget() {
        return currentSendTarget.get();
    }

    public void setCurrentSendTarget(String sendTarget) {
        this.currentSendTarget.set(sendTarget);
    }

    public BooleanProperty clearAfterSendProperty() {
        return clearAfterSend;
    }

    public boolean isClearAfterSend() {
        return clearAfterSend.get();
    }

    public void setClearAfterSend(boolean clear) {
        this.clearAfterSend.set(clear);
    }

    public BooleanProperty addCRProperty() {
        return addCR;
    }

    public boolean isAddCR() {
        return addCR.get();
    }

    public void setAddCR(boolean addCR) {
        this.addCR.set(addCR);
    }

    public StringProperty searchQueryProperty() {
        return searchQuery;
    }

    public String getSearchQuery() {
        return searchQuery.get();
    }

    public void setSearchQuery(String query) {
        this.searchQuery.set(query);
    }
}
