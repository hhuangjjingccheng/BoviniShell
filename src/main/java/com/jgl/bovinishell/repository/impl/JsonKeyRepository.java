package com.jgl.bovinishell.repository.impl;

import com.google.gson.reflect.TypeToken;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.repository.KeyRepository;

import java.util.ArrayList;
import java.util.List;

/**
 * 基于 JSON 文件的 SSH 密钥仓储实现。
 */
@Singleton
public class JsonKeyRepository implements KeyRepository {
    private static final String KEYS_FILE = "keys.json";
    private static final String KEYS_TEMPLATE = "/json/default_keys.json";

    private final DataStorageService storageService;

    @Inject
    public JsonKeyRepository(DataStorageService storageService) {
        this.storageService = storageService;
    }

    @Override
    public List<KeyConfig> findAll() {
        List<KeyConfig> list = storageService.loadData(
                KEYS_FILE,
                KEYS_TEMPLATE,
                new TypeToken<List<KeyConfig>>() {},
                ArrayList::new
        );
        return list != null ? list : new ArrayList<>();
    }

    @Override
    public void saveAll(List<KeyConfig> keys) {
        storageService.saveData(KEYS_FILE, keys != null ? keys : new ArrayList<>());
    }

    @Override
    public void addKey(KeyConfig key) {
        if (key == null) {
            return;
        }
        List<KeyConfig> current = new ArrayList<>(findAll());
        current.removeIf(k -> (key.getName() != null && key.getName().equals(k.getName()))
                || (key.getPath() != null && key.getPath().equals(k.getPath())));
        current.add(key);
        saveAll(current);
    }

    @Override
    public void removeKey(KeyConfig key) {
        if (key == null) {
            return;
        }
        List<KeyConfig> current = new ArrayList<>(findAll());
        current.removeIf(k -> (key.getName() != null && key.getName().equals(k.getName()))
                || (key.getPath() != null && key.getPath().equals(k.getPath())));
        saveAll(current);
    }
}
