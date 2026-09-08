package com.jgl.bovinishell.repository.impl;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.model.ScriptItem;
import com.jgl.bovinishell.repository.CommandRepository;
import com.jgl.bovinishell.repository.ScriptRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 历史脚本仓储适配器 (ScriptRepository Adapter)。
 * <p>
 * 自动委托底层统一的 {@link CommandRepository} 实现，确保历史接口与测试 100% 向下兼容。
 */
@Singleton
public class JsonScriptRepository implements ScriptRepository {
    private static final String DEFAULT_CATEGORY = AppConstants.DEFAULT_SCRIPT_CATEGORY;

    private final CommandRepository commandRepository;

    @Inject
    public JsonScriptRepository(CommandRepository commandRepository) {
        this.commandRepository = commandRepository;
    }

    @Override
    public List<ScriptItem> findAll() {
        List<CommandCategory> categories = commandRepository.findAll();
        List<ScriptItem> list = new ArrayList<>();
        for (CommandCategory cat : categories) {
            String catName = cat.getName() != null && !cat.getName().trim().isEmpty() ? cat.getName().trim() : DEFAULT_CATEGORY;
            if (cat.getCommands() != null) {
                for (CommandItem cmd : cat.getCommands()) {
                    list.add(new ScriptItem(cmd.getName(), catName, cmd.getCommandText()));
                }
            }
        }
        return list;
    }

    @Override
    public void saveAll(List<ScriptItem> scripts) {
        Map<String, List<CommandItem>> grouped = new LinkedHashMap<>();
        if (scripts != null) {
            for (ScriptItem item : scripts) {
                String cat = item.getCategory() != null && !item.getCategory().trim().isEmpty() ? item.getCategory().trim() : DEFAULT_CATEGORY;
                grouped.computeIfAbsent(cat, k -> new ArrayList<>())
                        .add(new CommandItem(item.getName(), item.getContent(), true));
            }
        }
        List<CommandCategory> categories = new ArrayList<>();
        for (Map.Entry<String, List<CommandItem>> entry : grouped.entrySet()) {
            categories.add(new CommandCategory(entry.getKey(), entry.getValue()));
        }
        commandRepository.saveAll(categories);
    }

    @Override
    public List<String> getCategories() {
        return commandRepository.getCategoryNames();
    }
}
