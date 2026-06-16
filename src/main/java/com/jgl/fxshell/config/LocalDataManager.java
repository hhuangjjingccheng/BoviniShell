package com.jgl.fxshell.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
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
    private static final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private static final Object lock = new Object();

    @FunctionalInterface
    private interface JsonReader<T> {
        T read(File file) throws IOException;
    }

    private static <T> T loadJsonData(String fileName, String templatePath, Supplier<T> defaultVal, JsonReader<T> reader) {
        File file = initAndGetFile(fileName, templatePath);
        if (!file.exists()) {
            return defaultVal.get();
        }
        synchronized (lock) {
            try {
                return reader.read(file);
            } catch (IOException e) {
                log.error("Failed to load local data: {}", fileName, e);
                return defaultVal.get();
            }
        }
    }

    /**
     * 加载 JSON 数据文件。支持使用 TypeToken 反序列化复杂的泛型对象（如 List<T>）。
     *
     * @param fileName     文件名 (如 "sessions.json")
     * @param templatePath 资源模板路径 (如 "/json/default_sessions.json")
     * @param typeToken    Gson 的 TypeToken
     * @param defaultVal   默认回调，在文件不存在且拷贝失败或解析失败时返回
     * @param <T>          返回类型
     * @return 解析后的对象
     */
    public static <T> T loadData(String fileName, String templatePath, TypeToken<T> typeToken, Supplier<T> defaultVal) {
        return loadJsonData(fileName, templatePath, defaultVal, f -> {
            try (FileReader fr = new FileReader(f)) {
                return gson.fromJson(fr, typeToken.getType());
            }
        });
    }

    /**
     * 加载 JSON 数据文件。支持使用 Class 反序列化简单的实体对象。
     *
     * @param fileName     文件名 (如 "app_config.json")
     * @param templatePath 资源模板路径 (如 "/json/default_app_config.json")
     * @param clazz        Gson 解析的目标类类型
     * @param defaultVal   默认回调，在文件不存在且拷贝失败或解析失败时返回
     * @param <T>          返回类型
     * @return 解析后的对象
     */
    public static <T> T loadData(String fileName, String templatePath, Class<T> clazz, Supplier<T> defaultVal) {
        return loadJsonData(fileName, templatePath, defaultVal, f -> {
            try (FileReader fr = new FileReader(f)) {
                return gson.fromJson(fr, clazz);
            }
        });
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
                if (!dir.exists() && !dir.mkdirs()) {
                    log.warn("Failed to create directory: {}", dir.getAbsolutePath());
                }
                File file = new File(dir, fileName);
                try (FileWriter fw = new FileWriter(file)) {
                    gson.toJson(data, fw);
                }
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
        if (!dir.exists() && !dir.mkdirs()) {
            log.warn("Failed to create directory: {}", dir.getAbsolutePath());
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
