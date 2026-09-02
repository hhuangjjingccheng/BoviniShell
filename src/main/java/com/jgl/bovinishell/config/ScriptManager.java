package com.jgl.bovinishell.config;

import com.google.gson.reflect.TypeToken;
import com.jgl.bovinishell.model.ScriptItem;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Shell 脚本与指令片段管理器 (ScriptManager)。
 * <p>
 * 负责用户自定义 Shell 脚本的持久化存储、分类管理及增删改查。
 */
public class ScriptManager {
    public static final String DEFAULT_CATEGORY = AppConstants.DEFAULT_SCRIPT_CATEGORY;
    private static final String SCRIPTS_FILE_NAME = "scripts.json";

    /**
     * 加载所有已保存的脚本条目。若本地无配置，则自动初始化常用默认脚本。
     *
     * @return 脚本列表
     */
    public static List<ScriptItem> loadScripts() {
        List<ScriptItem> list = LocalDataManager.loadData(
                SCRIPTS_FILE_NAME,
                null,
                new TypeToken<List<ScriptItem>>() {
                },
                ArrayList::new
        );

        if (list == null || list.isEmpty()) {
            list = createDefaultScripts();
            saveScripts(list);
        }
        return list;
    }

    /**
     * 将脚本列表持久化保存至本地 JSON。
     *
     * @param scripts 脚本列表
     */
    public static void saveScripts(List<ScriptItem> scripts) {
        LocalDataManager.saveData(SCRIPTS_FILE_NAME, scripts != null ? scripts : new ArrayList<>());
    }

    /**
     * 获取所有现存的分类名称列表（"默认分类" 始终排在首位）。
     *
     * @return 分类名称列表
     */
    public static List<String> getCategories() {
        List<ScriptItem> scripts = loadScripts();
        Set<String> categorySet = new LinkedHashSet<>();
        categorySet.add(DEFAULT_CATEGORY);
        for (ScriptItem item : scripts) {
            if (item.getCategory() != null && !item.getCategory().trim().isEmpty()) {
                categorySet.add(item.getCategory().trim());
            }
        }
        return new ArrayList<>(categorySet);
    }

    /**
     * 根据分类名称筛选脚本列表。
     *
     * @param category 分类名称
     * @return 符合分类的脚本列表
     */
    public static List<ScriptItem> getScriptsByCategory(String category) {
        List<ScriptItem> all = loadScripts();
        String targetCategory = category != null && !category.trim().isEmpty() ? category.trim() : DEFAULT_CATEGORY;
        List<ScriptItem> result = new ArrayList<>();
        for (ScriptItem item : all) {
            if (targetCategory.equalsIgnoreCase(item.getCategory())) {
                result.add(item);
            }
        }
        return result;
    }

    /**
     * 添加或更新指定脚本条目。
     *
     * @param item 脚本条目
     */
    public static void saveOrUpdateScript(ScriptItem item) {
        if (item == null) return;
        List<ScriptItem> list = loadScripts();
        boolean found = false;
        long now = System.currentTimeMillis();
        item.setUpdateTimeMillis(now);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getId().equals(item.getId())) {
                list.set(i, item);
                found = true;
                break;
            }
        }
        if (!found) {
            list.add(item);
        }
        saveScripts(list);
    }

    /**
     * 删除指定 ID 的脚本。
     *
     * @param id 脚本 ID
     */
    public static void deleteScript(String id) {
        if (id == null) return;
        List<ScriptItem> list = loadScripts();
        list.removeIf(item -> id.equals(item.getId()));
        saveScripts(list);
    }

    /**
     * 创建开箱即用的默认实用脚本条目。
     */
    private static List<ScriptItem> createDefaultScripts() {
        List<ScriptItem> defaults = new ArrayList<>();
        defaults.add(new ScriptItem("Clear 1", DEFAULT_CATEGORY, "clear\n"));
        defaults.add(new ScriptItem("Clear 2", DEFAULT_CATEGORY, "printf \"\\033c\"\n"));
        defaults.add(new ScriptItem("Reset", DEFAULT_CATEGORY, "reset\n"));
        defaults.add(new ScriptItem("System Info", "Ops", "uname -a\nuptime\n"));
        defaults.add(new ScriptItem("Disk Space", "Ops", "df -h\n"));
        defaults.add(new ScriptItem("Memory Usage", "Ops", "free -m\n"));
        return defaults;
    }
}
