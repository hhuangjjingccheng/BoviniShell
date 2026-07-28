package com.jgl.bovinishell.core;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.utils.I18nUtils;

import java.util.ArrayList;
import java.util.List;

public class CommandService {
    
    /**
     * 加载持久化的命令分类配置
     */
    public List<CommandCategory> loadCategories() {
        AppConfig config = AppConfigManager.loadConfig();
        if (config.getCommandCategories() != null && !config.getCommandCategories().isEmpty()) {
            return new ArrayList<>(config.getCommandCategories());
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
     * 保存命令分类配置到持久化存储
     */
    public void saveCategories(List<CommandCategory> categories) {
        AppConfig config = AppConfigManager.loadConfig();
        config.setCommandCategories(new ArrayList<>(categories));
        AppConfigManager.saveConfig(config);
    }
}
