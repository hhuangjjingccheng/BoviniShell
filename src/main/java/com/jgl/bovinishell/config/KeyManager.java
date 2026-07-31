package com.jgl.bovinishell.config;

import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 密钥管理器工具类。
 * 负责从 key_management.json 中读取和保存 SSH 密钥配置。
 */
public class KeyManager {
    public static final String KEY_FILE = AppConstants.APP_DATA_DIR + File.separator + "key_management.json";

    public static List<KeyConfig> loadKeys() {
        List<KeyConfig> keys = LocalDataManager.loadData(
                "key_management.json",
                "/json/key_management.json",
                new TypeToken<List<KeyConfig>>() {},
                ArrayList::new
        );
        return keys != null ? keys : new ArrayList<>();
    }

    public static void saveKeys(List<KeyConfig> keys) {
        LocalDataManager.saveData("key_management.json", keys != null ? keys : new ArrayList<>());
    }
}
