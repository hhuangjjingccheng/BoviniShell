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
    /**
     * 密钥配置文件的默认路径。
     */
    public static final String KEY_FILE = AppConstants.APP_DATA_DIR + File.separator + "key_management.json";

    /**
     * 从本地文件中加载所有的 SSH 密钥配置。
     *
     * @return 包含所有密钥配置的列表；如果文件不存在或解析失败，则返回空列表
     */
    public static List<KeyConfig> loadKeys() {
        List<KeyConfig> keys = LocalDataManager.loadData(
                "key_management.json",
                "/json/key_management.json",
                new TypeToken<List<KeyConfig>>() {},
                ArrayList::new
        );
        return keys != null ? keys : new ArrayList<>();
    }

    /**
     * 将给定的 SSH 密钥配置列表保存到本地文件中。
     *
     * @param keys 需要保存的密钥配置列表
     */
    public static void saveKeys(List<KeyConfig> keys) {
        LocalDataManager.saveData("key_management.json", keys != null ? keys : new ArrayList<>());
    }
}
