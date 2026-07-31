package com.jgl.bovinishell.config;

import com.google.gson.reflect.TypeToken;
import com.jgl.bovinishell.model.CommandCategory;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 命令分类管理器工具类。
 * 负责从 command_management.json 中读取和保存快捷命令分类配置。
 */
public class CommandManager {
    public static final String COMMAND_FILE = AppConstants.APP_DATA_DIR + File.separator + "command_management.json";

    public static List<CommandCategory> loadCategories() {
        List<CommandCategory> categories = LocalDataManager.loadData(
                "command_management.json",
                "/json/command_management.json",
                new TypeToken<List<CommandCategory>>() {},
                ArrayList::new
        );
        return categories != null ? categories : new ArrayList<>();
    }

    public static void saveCategories(List<CommandCategory> categories) {
        LocalDataManager.saveData("command_management.json", categories != null ? categories : new ArrayList<>());
    }
}
