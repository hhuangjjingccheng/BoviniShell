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
    /**
     * 命令分类配置文件的默认路径。
     */
    public static final String COMMAND_FILE = AppConstants.APP_DATA_DIR + File.separator + "command_management.json";

    /**
     * 从本地文件中加载所有的命令分类配置。
     *
     * @return 包含所有命令分类配置的列表；如果文件不存在或解析失败，则返回空列表
     */
    public static List<CommandCategory> loadCategories() {
        List<CommandCategory> categories = LocalDataManager.loadData(
                "command_management.json",
                "/json/command_management.json",
                new TypeToken<List<CommandCategory>>() {},
                ArrayList::new
        );
        return categories != null ? categories : new ArrayList<>();
    }

    /**
     * 将给定的命令分类配置列表保存到本地文件中。
     *
     * @param categories 需要保存的命令分类配置列表
     */
    public static void saveCategories(List<CommandCategory> categories) {
        LocalDataManager.saveData("command_management.json", categories != null ? categories : new ArrayList<>());
    }
}
