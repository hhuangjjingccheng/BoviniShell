package com.jgl.bovinishell.core;

import com.jgl.bovinishell.config.CommandManager;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.utils.I18nUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 命令服务类，负责加载和保存命令分类等相关的业务逻辑。
 */
public class CommandService {
    
    /**
     * 加载持久化的命令分类配置。
     *
     * @return 包含命令分类的列表，如果不存在则返回默认的初始化数据
     */
    public List<CommandCategory> loadCategories() {
        List<CommandCategory> categories = CommandManager.loadCategories();
        if (categories != null && !categories.isEmpty()) {
            return new ArrayList<>(categories);
        } else {
            // 如果为空，初始化默认数据
            List<CommandCategory> defaults = new ArrayList<>();
            CommandCategory defaultCat = new CommandCategory(I18nUtils.getString(I18nKeys.CMDEDITOR_DEFAULT_CATEGORY));
            defaultCat.getCommands().add(new CommandItem(I18nUtils.getString(I18nKeys.CMDEDITOR_TEST), "clear", true));
            defaults.add(defaultCat);
            saveCategories(defaults);
            return defaults;
        }
    }

    /**
     * 保存命令分类配置到持久化存储。
     *
     * @param categories 需要保存的命令分类列表
     */
    public void saveCategories(List<CommandCategory> categories) {
        CommandManager.saveCategories(new ArrayList<>(categories));
    }
}
