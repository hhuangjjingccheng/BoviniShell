package com.jgl.bovinishell.config;

import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.ConfigRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 应用配置管理器（兼容门面）。
 * <p>
 * @deprecated 建议通过依赖注入直接使用 {@link ConfigRepository}，保留静态方法以确保历史代码向下兼容。
 */
@Deprecated
public class AppConfigManager {
    private static final Logger log = LoggerFactory.getLogger(AppConfigManager.class);

    private static ConfigRepository getRepository() {
        try {
            return AppContext.getService(ConfigRepository.class);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 加载应用配置
     */
    public static AppConfig loadConfig() {
        try {
            ConfigRepository repo = getRepository();
            if (repo != null) {
                return repo.loadConfig();
            }
        } catch (Exception e) {
            log.warn("Failed to load config from repository, falling back to defaults: {}", e.getMessage());
        }
        return new AppConfig();
    }

    /**
     * 将当前的应用配置保存至本地磁盘文件。
     *
     * @param config 需要保存的应用配置对象
     */
    public static void saveConfig(AppConfig config) {
        try {
            ConfigRepository repo = getRepository();
            if (repo != null) {
                repo.saveConfig(config);
            }
        } catch (Exception e) {
            log.error("Failed to save config to repository: {}", e.getMessage(), e);
        }
    }

    /**
     * 强制刷新内存缓存并重新加载配置。
     *
     * @return 刷新后的应用配置对象
     */
    public static AppConfig reloadConfig() {
        try {
            ConfigRepository repo = getRepository();
            if (repo != null) {
                return repo.reloadConfig();
            }
        } catch (Exception e) {
            log.warn("Failed to reload config from repository, falling back to defaults: {}", e.getMessage());
        }
        return new AppConfig();
    }
}
