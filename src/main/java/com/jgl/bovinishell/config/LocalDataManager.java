package com.jgl.bovinishell.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.function.Supplier;

import com.google.gson.JsonSyntaxException;
import com.google.gson.JsonIOException;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ProgramException;

/**
 * 本地数据存储通用管理器。
 * 负责应用数据的通用读写、反序列化以及初始化模板拷贝逻辑。
 */
public class LocalDataManager {
    private static final Logger log = LoggerFactory.getLogger(LocalDataManager.class);
    private static final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private static final Object lock = new Object();

    /**
     * 定义一个读取 JSON 文件的功能接口。
     *
     * @param <T> 返回的数据类型
     */
    @FunctionalInterface
    private interface JsonReader<T> {
        /**
         * 从文件中读取数据。
         *
         * @param file 目标文件
         * @return 读取解析后的数据对象
         * @throws IOException 如果读取过程中发生 I/O 错误
         */
        T read(File file) throws IOException;
    }

    /**
     * 内部通用的 JSON 数据读取逻辑。
     *
     * @param fileName     文件名
     * @param templatePath 资源模板路径
     * @param defaultVal   当文件不存在或读取失败时的默认返回值
     * @param reader       具体的读取实现
     * @param <T>          泛型类型
     * @return 解析后的数据对象
     */
    private static <T> T loadJsonData(String fileName, String templatePath, Supplier<T> defaultVal, JsonReader<T> reader) {
        File file = initAndGetFile(fileName, templatePath);
        if (!file.exists()) {
            return defaultVal.get();
        }
        synchronized (lock) {
            try {
                return reader.read(file);
            } catch (IOException e) {
                log.error("Failed to load local data [{}]", fileName, new ProgramException(ErrorCode.PROGRAM_CONFIG_LOAD_ERROR, "Config load failed: " + fileName, e));
                return defaultVal.get();
            }
        }
    }

    /**
     * 加载 JSON 数据文件。支持使用 TypeToken 反序列化复杂的泛型对象（如 List<T>）。
     *
     * @param fileName     文件名 (如 "sessions.json")
     * @param templatePath 资源模板路径 (如 "/json/sessions.json")
     * @param typeToken    Gson 的 TypeToken
     * @param defaultVal   默认回调，在文件不存在且拷贝失败或解析失败时返回
     * @param <T>          返回类型
     * @return 解析后的对象
     */
    public static <T> T loadData(String fileName, String templatePath, TypeToken<T> typeToken, Supplier<T> defaultVal) {
        return loadJsonData(fileName, templatePath, defaultVal, f -> {
            try (InputStreamReader isr = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
                return gson.fromJson(isr, typeToken.getType());
            } catch (JsonSyntaxException | JsonIOException e) {
                log.error("JSON parsing error in file [{}]", fileName, new ProgramException(ErrorCode.PROGRAM_CONFIG_LOAD_ERROR, "Config JSON syntax error: " + fileName, e));
                return defaultVal.get();
            }
        });
    }

    /**
     * 加载 JSON 数据文件。支持使用 Class 反序列化简单的实体对象。
     *
     * @param fileName     文件名 (如 "app_config.json")
     * @param templatePath 资源模板路径 (如 "/json/app_config.json")
     * @param clazz        Gson 解析的目标类类型
     * @param defaultVal   默认回调，在文件不存在且拷贝失败或解析失败时返回
     * @param <T>          返回类型
     * @return 解析后的对象
     */
    public static <T> T loadData(String fileName, String templatePath, Class<T> clazz, Supplier<T> defaultVal) {
        return loadJsonData(fileName, templatePath, defaultVal, f -> {
            try (InputStreamReader isr = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
                return gson.fromJson(isr, clazz);
            } catch (JsonSyntaxException | JsonIOException e) {
                log.error("JSON parsing error in file [{}]", fileName, new ProgramException(ErrorCode.PROGRAM_CONFIG_LOAD_ERROR, "Config JSON syntax error: " + fileName, e));
                return defaultVal.get();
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
                // 确保应用数据目录存在
                File dir = new File(AppConstants.APP_DATA_DIR);
                if (!dir.exists() && !dir.mkdirs()) {
                    log.warn("Failed to create directory: {}", dir.getAbsolutePath());
                }
                File file = new File(dir, fileName);
                // 将数据转换为 JSON 并写入文件
                try (OutputStreamWriter osw = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
                    gson.toJson(data, osw);
                }
            } catch (IOException e) {
                log.error("Failed to save local data [{}]", fileName, new ProgramException(ErrorCode.PROGRAM_CONFIG_SAVE_ERROR, "Config save failed: " + fileName, e));
            }
        }
    }

    /**
     * 获取并初始化插件目录。
     *
     * @return 插件目录对象
     */
    public static File getPluginsDir() {
        File dir = new File(AppConstants.PLUGINS_DIR);
        if (!dir.exists() && !dir.mkdirs()) {
            log.warn("Failed to create plugins directory: {}", dir.getAbsolutePath());
        }
        return dir;
    }

    /**
     * 初始化环境，并尝试将默认模板拷贝到用户数据目录。
     *
     * @param fileName     目标文件名
     * @param templatePath 模板资源在 Classpath 中的路径
     * @return 最终在本地数据目录下对应的文件对象
     */
    private static File initAndGetFile(String fileName, String templatePath) {
        // 检查并创建应用数据目录
        File dir = new File(AppConstants.APP_DATA_DIR);
        if (!dir.exists() && !dir.mkdirs()) {
            log.warn("Failed to create directory: {}", dir.getAbsolutePath());
        }
        
        File targetFile = new File(dir, fileName);
        // 如果目标文件不存在且提供了模板路径，则从 classpath 拷贝默认模板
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
