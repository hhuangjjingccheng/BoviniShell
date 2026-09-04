package com.jgl.bovinishell.config;

import com.google.gson.reflect.TypeToken;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;

import java.util.function.Supplier;

/**
 * 本地数据存储通用管理器 (兼容门面)。
 * <p>
 * @deprecated 建议通过依赖注入直接使用 {@link DataStorageService} 或对应的领域仓储接口。
 */
@Deprecated
public class LocalDataManager {

    private static DataStorageService getStorageService() {
        return AppContext.getService(DataStorageService.class);
    }

    public static <T> T loadData(String fileName, String templatePath, TypeToken<T> typeToken, Supplier<T> defaultVal) {
        return getStorageService().loadData(fileName, templatePath, typeToken, defaultVal);
    }

    public static <T> T loadData(String fileName, String templatePath, Class<T> clazz, Supplier<T> defaultVal) {
        return getStorageService().loadData(fileName, templatePath, clazz, defaultVal);
    }

    public static void saveData(String fileName, Object data) {
        getStorageService().saveData(fileName, data);
    }
}
