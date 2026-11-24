package com.jgl.bovinishell.infrastructure.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonIOException;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.google.inject.name.Named;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * 基于本地磁盘 JSON 文件的通用存储服务实现。
 * <p>
 * 支持线程安全的文件读写互斥锁、自动建立应用工作目录、从 Classpath 释放默认模版以及严格的 UTF-8 编码。
 */
@Singleton
public class JsonFileDataStorageService implements DataStorageService {
    private static final Logger log = LoggerFactory.getLogger(JsonFileDataStorageService.class);

    private final String baseDir;
    private final EventBusManager eventBusManager;
    private final Gson gson;
    private final ReentrantLock ioLock = new ReentrantLock();

    @Inject
    public JsonFileDataStorageService(@Named("app.data.dir") String baseDir, EventBusManager eventBusManager) {
        String effectiveDir = (baseDir != null && !baseDir.isEmpty()) ? baseDir : AppConstants.APP_DATA_DIR;
        if (AppConstants.isUnitTestEnvironment() && AppConstants.APP_DATA_DIR.equals(effectiveDir)) {
            effectiveDir = new File(System.getProperty("java.io.tmpdir"), "bovinishell-test-appdata").getAbsolutePath();
        }
        this.baseDir = effectiveDir;
        this.eventBusManager = eventBusManager;
        this.gson = new GsonBuilder()
                .setPrettyPrinting()
                .disableHtmlEscaping()
                .excludeFieldsWithModifiers(Modifier.TRANSIENT, Modifier.STATIC)
                .create();
    }

    public JsonFileDataStorageService(String baseDir) {
        this(baseDir, null);
    }

    public JsonFileDataStorageService() {
        this(AppConstants.APP_DATA_DIR, null);
    }

    public String getBaseDir() {
        return baseDir;
    }

    @Override
    public <T> T loadData(String fileName, String templatePath, TypeToken<T> typeToken, Supplier<T> defaultVal) {
        File file = initAndGetFile(fileName, templatePath);
        if (!file.exists()) {
            return defaultVal != null ? defaultVal.get() : null;
        }
        ioLock.lock();
        try {
            try (InputStreamReader isr = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
                return gson.fromJson(isr, typeToken.getType());
            } catch (JsonSyntaxException | JsonIOException e) {
                log.error("JSON syntax/IO error while loading [{}]: {}", fileName, e.getMessage(),
                        new ProgramException(ErrorCode.PROGRAM_CONFIG_LOAD_ERROR, "Config load failed: " + fileName, e));
                return defaultVal != null ? defaultVal.get() : null;
            } catch (IOException e) {
                log.error("I/O error while reading [{}]: {}", fileName, e.getMessage());
                return defaultVal != null ? defaultVal.get() : null;
            }
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public <T> T loadData(String fileName, String templatePath, Class<T> clazz, Supplier<T> defaultVal) {
        File file = initAndGetFile(fileName, templatePath);
        if (!file.exists()) {
            return defaultVal != null ? defaultVal.get() : null;
        }
        ioLock.lock();
        try {
            try (InputStreamReader isr = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
                return gson.fromJson(isr, clazz);
            } catch (JsonSyntaxException | JsonIOException e) {
                log.error("JSON syntax/IO error while loading [{}]: {}", fileName, e.getMessage(),
                        new ProgramException(ErrorCode.PROGRAM_CONFIG_LOAD_ERROR, "Config load failed: " + fileName, e));
                return defaultVal != null ? defaultVal.get() : null;
            } catch (IOException e) {
                log.error("I/O error while reading [{}]: {}", fileName, e.getMessage());
                return defaultVal != null ? defaultVal.get() : null;
            }
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public void saveData(String fileName, Object data) {
        boolean saved = false;
        ioLock.lock();
        try {
            try {
                File dir = new File(baseDir);
                if (!dir.exists() && !dir.mkdirs()) {
                    log.warn("Failed to create storage directory: {}", dir.getAbsolutePath());
                }
                File file = new File(dir, fileName);
                File tmpFile = new File(dir, fileName + ".tmp");
                try {
                    try (OutputStreamWriter osw = new OutputStreamWriter(new FileOutputStream(tmpFile), StandardCharsets.UTF_8)) {
                        gson.toJson(data, osw);
                        osw.flush();
                    }
                    try {
                        Files.move(tmpFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                    } catch (Exception moveEx) {
                        Files.move(tmpFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    }
                    saved = true;
                } finally {
                    if (tmpFile.exists()) {
                        tmpFile.delete();
                    }
                }
            } catch (IOException e) {
                log.error("Failed to save local data [{}]", fileName,
                        new ProgramException(ErrorCode.PROGRAM_CONFIG_SAVE_ERROR, "Config save failed: " + fileName, e));
            }
        } finally {
            ioLock.unlock();
        }
        if (saved && eventBusManager != null && ConfigFileType.fromFileName(fileName) != null) {
            try {
                eventBusManager.doPost(new LocalDataSavedEvent(fileName));
            } catch (Exception e) {
                log.debug("广播本地业务数据落盘事件异常: {}", e.getMessage());
            }
        }
    }

    private File initAndGetFile(String fileName, String templatePath) {
        File dir = new File(baseDir);
        if (!dir.exists() && !dir.mkdirs()) {
            log.warn("Failed to create storage directory: {}", dir.getAbsolutePath());
        }
        File targetFile = new File(dir, fileName);
        if (!targetFile.exists() && templatePath != null) {
            try (InputStream in = getClass().getResourceAsStream(templatePath)) {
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
