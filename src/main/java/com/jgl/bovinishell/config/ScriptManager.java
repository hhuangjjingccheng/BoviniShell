package com.jgl.bovinishell.config;

import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.model.ScriptItem;
import com.jgl.bovinishell.repository.ScriptRepository;

import java.util.ArrayList;
import java.util.List;

/**
 * Shell 脚本与指令片段管理器 (兼容门面)。
 * <p>
 * @deprecated 建议通过依赖注入直接使用 {@link ScriptRepository}，保留静态方法以确保历史代码向下兼容。
 */
@Deprecated
public class ScriptManager {
    public static final String DEFAULT_CATEGORY = AppConstants.DEFAULT_SCRIPT_CATEGORY;

    private static ScriptRepository getRepository() {
        return AppContext.getService(ScriptRepository.class);
    }

    /**
     * 加载所有已保存的脚本条目。
     *
     * @return 脚本列表
     */
    public static List<ScriptItem> loadScripts() {
        return getRepository().findAll();
    }

    /**
     * 将脚本列表持久化保存。
     *
     * @param scripts 脚本列表
     */
    public static void saveScripts(List<ScriptItem> scripts) {
        getRepository().saveAll(scripts);
    }

    /**
     * 获取所有现存的分类名称列表。
     *
     * @return 分类名称列表
     */
    public static List<String> getCategories() {
        return getRepository().getCategories();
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
        List<ScriptItem> list = new ArrayList<>(loadScripts());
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
        List<ScriptItem> list = new ArrayList<>(loadScripts());
        list.removeIf(item -> id.equals(item.getId()));
        saveScripts(list);
    }
}
