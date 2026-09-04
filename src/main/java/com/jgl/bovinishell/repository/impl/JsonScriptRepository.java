package com.jgl.bovinishell.repository.impl;

import com.google.gson.reflect.TypeToken;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.model.ScriptItem;
import com.jgl.bovinishell.repository.ScriptRepository;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 基于 JSON 文件的脚本仓储实现。
 */
@Singleton
public class JsonScriptRepository implements ScriptRepository {
    private static final String SCRIPTS_FILE_NAME = "scripts.json";
    private static final String DEFAULT_CATEGORY = AppConstants.DEFAULT_SCRIPT_CATEGORY;

    private final DataStorageService storageService;

    @Inject
    public JsonScriptRepository(DataStorageService storageService) {
        this.storageService = storageService;
    }

    @Override
    public List<ScriptItem> findAll() {
        List<ScriptItem> list = storageService.loadData(
                SCRIPTS_FILE_NAME,
                null,
                new TypeToken<List<ScriptItem>>() {},
                ArrayList::new
        );
        if (list == null || list.isEmpty()) {
            list = createDefaultScripts();
            saveAll(list);
        }
        return list;
    }

    @Override
    public void saveAll(List<ScriptItem> scripts) {
        storageService.saveData(SCRIPTS_FILE_NAME, scripts != null ? scripts : new ArrayList<>());
    }

    @Override
    public List<String> getCategories() {
        List<ScriptItem> scripts = findAll();
        Set<String> categorySet = new LinkedHashSet<>();
        categorySet.add(DEFAULT_CATEGORY);
        for (ScriptItem item : scripts) {
            if (item.getCategory() != null && !item.getCategory().trim().isEmpty()) {
                categorySet.add(item.getCategory().trim());
            }
        }
        return new ArrayList<>(categorySet);
    }

    private List<ScriptItem> createDefaultScripts() {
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
