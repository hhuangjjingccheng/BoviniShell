package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.core.CommandService;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandEditorModel;
import com.jgl.bovinishell.model.CommandItem;

import java.util.ArrayList;

/**
 * 负责命令及分类的增删改和序列化存储管理。
 * 遵循单一职责原则，将原本在 Controller 中的数据变动和持久化逻辑提取出来。
 */
public class CommandStorageManager {

    private final CommandEditorModel model;
    private final CommandService commandService;
    private final Runnable onCategoriesChanged;
    private final Runnable onCommandsChanged;

    public CommandStorageManager(CommandEditorModel model, CommandService commandService,
                                 Runnable onCategoriesChanged, Runnable onCommandsChanged) {
        this.model = model;
        this.commandService = commandService;
        this.onCategoriesChanged = onCategoriesChanged;
        this.onCommandsChanged = onCommandsChanged;
    }

    /**
     * 新增分类并设为当前选中的分类。
     */
    public void addCategory(String name) {
        CommandCategory newCat = new CommandCategory(name);
        model.getCategories().add(newCat);
        model.setCurrentCategory(newCat);
        save();
        if (onCategoriesChanged != null) onCategoriesChanged.run();
    }

    /**
     * 重命名当前选中的分类。
     */
    public void renameCategory(String newName) {
        if (model.getCurrentCategory() != null) {
            model.getCurrentCategory().setName(newName);
            save();
            if (onCategoriesChanged != null) onCategoriesChanged.run();
        }
    }

    /**
     * 删除当前选中的分类，并尝试选中前一个分类。
     */
    public void deleteCurrentCategory() {
        if (model.getCurrentCategory() != null) {
            model.getCategories().remove(model.getCurrentCategory());
            if (!model.getCategories().isEmpty()) {
                model.setCurrentCategory(model.getCategories().get(0));
            } else {
                model.setCurrentCategory(null);
            }
            save();
            if (onCategoriesChanged != null) onCategoriesChanged.run();
        }
    }

    /**
     * 向当前分类中新增命令。
     */
    public void addCommand(CommandItem newItem) {
        if (model.getCurrentCategory() != null) {
            model.getCurrentCategory().getCommands().add(newItem);
            save();
            if (onCommandsChanged != null) onCommandsChanged.run();
        }
    }

    /**
     * 更新指定命令项的信息。
     */
    public void updateCommand(CommandItem cmd, CommandItem updatedItem) {
        cmd.setName(updatedItem.getName());
        cmd.setCommandText(updatedItem.getCommandText());
        cmd.setAppendCr(updatedItem.isAppendCr());
        save();
        if (onCommandsChanged != null) onCommandsChanged.run();
    }

    /**
     * 从当前分类中删除指定命令。
     */
    public void deleteCommand(CommandItem cmd) {
        if (model.getCurrentCategory() != null) {
            model.getCurrentCategory().getCommands().remove(cmd);
            save();
            if (onCommandsChanged != null) onCommandsChanged.run();
        }
    }

    /**
     * 持久化保存所有分类和命令。
     */
    public void save() {
        commandService.saveCategories(new ArrayList<>(model.getCategories()));
    }
}
