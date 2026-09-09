package com.jgl.bovinishell.config;

import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.ConfigRepository;

/**
 * 应用配置管理器（兼容门面）。
 * <p>
 * @deprecated 建议通过依赖注入直接使用 {@link ConfigRepository}，保留静态方法以确保历史代码向下兼容。
 */
@Deprecated
public class AppConfigManager {

    private static ConfigRepository getRepository() {
        return AppContext.getService(ConfigRepository.class);
    }

    /**
     * 加载应用配置
     */
    public static AppConfig loadConfig() {
        return getRepository().loadConfig();
    }

    /**
     * 将当前的应用配置保存至本地磁盘文件。
     *
     * @param config 需要保存的应用配置对象
     */
    public static void saveConfig(AppConfig config) {
        getRepository().saveConfig(config);
    }

    /**
     * 强制刷新内存缓存并重新加载配置。
     *
     * @return 刷新后的应用配置对象
     */
    public static AppConfig reloadConfig() {
        return getRepository().reloadConfig();
    }
}
