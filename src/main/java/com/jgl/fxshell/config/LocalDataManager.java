package com.jgl.fxshell.config;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.function.Supplier;

/**
 * 本地数据存储通用管理器。
 * 负责应用数据的通用读写、反序列化以及初始化模板拷贝逻辑。
 */
public class LocalDataManager {
    private static final Logger log = LoggerFactory.getLogger(LocalDataManager.class);
    private static final ObjectMapper mapper = new ObjectMapper();
    private static final Object lock = new Object();

    /**
     * 加载 JSON 数据文件。支持使用 TypeReference 反序列化复杂的泛型对象（如 List<T>）。
     *
     * @param fileName     文件名 (如 "sessions.json")
     * @param templatePath 资源模板路径 (如 "/json/default_sessions.json")
     * @param typeRef      Jackson 的 TypeReference
     * @param defaultVal   默认回调，在文件不存在且拷贝失败或解析失败时返回
     * @param <T>          返回类型
     * @return 解析后的对象
     */
    public static <T> T loadData(String fileName, String templatePath, TypeReference<T> typeRef, Supplier<T> defaultVal) {
        File file = initAndGetFile(fileName, templatePath);
        if (file == null || !file.exists()) {
            return defaultVal.get();
        }
        synchronized (lock) {
            try {
                return mapper.readValue(file, typeRef);
            } catch (IOException e) {
                log.error("Failed to load local data: {}", fileName, e);
                return defaultVal.get();
            }
        }
    }

    /**
     * 加载 JSON 数据文件。支持使用 Class 反序列化简单的实体对象。
     *
     * @param fileName     文件名 (如 "app_config.json")
     * @param templatePath 资源模板路径 (如 "/json/default_app_config.json")
     * @param clazz        Jackson 解析的目标类类型
     * @param defaultVal   默认回调，在文件不存在且拷贝失败或解析失败时返回
     * @param <T>          返回类型
     * @return 解析后的对象
     */
    public static <T> T loadData(String fileName, String templatePath, Class<T> clazz, Supplier<T> defaultVal) {
        File file = initAndGetFile(fileName, templatePath);
        if (file == null || !file.exists()) {
            return defaultVal.get();
        }
        synchronized (lock) {
            try {
                return mapper.readValue(file, clazz);
            } catch (IOException e) {
                log.error("Failed to load local data: {}", fileName, e);
                return defaultVal.get();
            }
        }
    }

    /**
     * 将数据持久化保存到本地 JSON 文件中。
     *
     * @param fileName 文件名
     * @param data     需要保存的数据对象
     */
    public static void saveData(String fileName, Object data) {
        synchronized (lock) {
            try {
                File dir = new File(AppConstants.APP_DATA_DIR);
                if (!dir.exists()) {
                    dir.mkdirs();
                }
                File file = new File(dir, fileName);
                mapper.writerWithDefaultPrettyPrinter().writeValue(file, data);
            } catch (IOException e) {
                log.error("Failed to save local data: {}", fileName, e);
            }
        }
    }

    /**
     * 初始化环境，并尝试将默认模板拷贝到用户数据目录。
     */
    private static File initAndGetFile(String fileName, String templatePath) {
        File dir = new File(AppConstants.APP_DATA_DIR);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        File targetFile = new File(dir, fileName);
        if (!targetFile.exists() && templatePath != null) {
            try (InputStream in = LocalDataManager.class.getResourceAsStream(templatePath)) {
                if (in != null) {
                    Files.copy(in, targetFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (Exception e) {
                log.error("Failed to copy default template {} to {}", templatePath, fileName, e);
            }
        }
        return targetFile;
    }
}
