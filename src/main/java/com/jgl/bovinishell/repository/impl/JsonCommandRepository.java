package com.jgl.bovinishell.repository.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.google.inject.name.Named;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.repository.CommandRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 基于本地 JSON 文件的快捷命令仓储实现。
 * <p>
 * 特性：
 * 1. 自动从 Classpath 释放默认 command_management.json 模板 (/json/command_management.json)；
 * 2. 运行时持久化到系统用户数据目录 (AppConstants.APP_DATA_DIR / command_management.json)；
 * 3. 开发态智能双向同步：处于工程源码开发环境时，自动将最新命令增删改同步回写至 src/main/resources/json/command_management.json；
 * 4. 线程安全的读写锁与内存缓存，提供高效稳定的 CRUD 操作；
 * 5. 单元测试沙箱隔离与 devFileOverride 支持。
 */
@Singleton
public class JsonCommandRepository implements CommandRepository {
    private static final Logger log = LoggerFactory.getLogger(JsonCommandRepository.class);
    private static final String COMMANDS_FILE = "command_management.json";
    private static final String COMMANDS_TEMPLATE = "/json/command_management.json";
    private static final String DEFAULT_CATEGORY = AppConstants.DEFAULT_SCRIPT_CATEGORY; // "默认分类"

    private final DataStorageService storageService;
    private final String baseDir;
    private final Gson gson;
    private final List<CommandCategory> cache = new CopyOnWriteArrayList<>();
    private final ReentrantLock ioLock = new ReentrantLock();
    private volatile boolean loaded = false;
    private volatile File devFileOverride = null;

    @Inject
    public JsonCommandRepository(DataStorageService storageService, @Named("app.data.dir") String baseDir) {
        this.storageService = storageService;
        this.baseDir = baseDir != null && !baseDir.isEmpty() ? baseDir : AppConstants.APP_DATA_DIR;
        this.gson = new GsonBuilder()
                .setPrettyPrinting()
                .excludeFieldsWithModifiers(Modifier.TRANSIENT, Modifier.STATIC)
                .create();
    }

    public JsonCommandRepository(DataStorageService storageService) {
        this(storageService, (storageService instanceof JsonFileDataStorageService s) ? s.getBaseDir() : AppConstants.APP_DATA_DIR);
    }

    /**
     * 设置自定义开发环境同步文件（主要供单元测试精确验证同步与沙箱隔离）。
     */
    public void setDevFileForTesting(File devFile) {
        this.devFileOverride = devFile;
    }

    @Override
    public List<CommandCategory> findAll() {
        ensureLoaded();
        ioLock.lock();
        try {
            List<CommandCategory> copy = new ArrayList<>();
            for (CommandCategory cat : cache) {
                copy.add(deepCopyCategory(cat));
            }
            return copy;
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public void saveAll(List<CommandCategory> categories) {
        ioLock.lock();
        try {
            List<CommandCategory> newCache = new ArrayList<>();
            if (categories != null) {
                for (CommandCategory cat : categories) {
                    if (cat != null && cat.getName() != null && !cat.getName().trim().isEmpty()) {
                        newCache.add(deepCopyCategory(cat));
                    }
                }
            }
            cache.clear();
            cache.addAll(newCache);
            ensureDefaultCategoryPresent();
            storageService.saveData(COMMANDS_FILE, new ArrayList<>(cache));
            syncToDevelopmentWorkspace(new ArrayList<>(cache));
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public List<String> getCategoryNames() {
        ensureLoaded();
        Set<String> names = new LinkedHashSet<>();
        names.add(DEFAULT_CATEGORY);
        for (CommandCategory cat : cache) {
            if (cat.getName() != null && !cat.getName().trim().isEmpty()) {
                names.add(cat.getName().trim());
            }
        }
        return new ArrayList<>(names);
    }

    @Override
    public Optional<CommandCategory> findCategoryByName(String categoryName) {
        ensureLoaded();
        String target = normalizeCategoryName(categoryName);
        for (CommandCategory cat : cache) {
            if (target.equalsIgnoreCase(cat.getName())) {
                return Optional.of(deepCopyCategory(cat));
            }
        }
        return Optional.empty();
    }

    @Override
    public List<CommandItem> findCommandsByCategory(String categoryName) {
        ensureLoaded();
        String target = normalizeCategoryName(categoryName);
        for (CommandCategory cat : cache) {
            if (target.equalsIgnoreCase(cat.getName())) {
                List<CommandItem> commands = new ArrayList<>();
                for (CommandItem item : cat.getCommands()) {
                    commands.add(new CommandItem(item.getName(), item.getCommandText(), item.isAppendCr()));
                }
                return commands;
            }
        }
        return new ArrayList<>();
    }

    @Override
    public void saveOrUpdateCommand(String categoryName, CommandItem commandItem) {
        if (commandItem == null || commandItem.getName() == null || commandItem.getName().trim().isEmpty()) {
            return;
        }
        ensureLoaded();
        ioLock.lock();
        try {
            String targetCat = normalizeCategoryName(categoryName);
            CommandCategory found = null;
            for (CommandCategory cat : cache) {
                if (targetCat.equalsIgnoreCase(cat.getName())) {
                    found = cat;
                    break;
                }
            }
            if (found == null) {
                found = new CommandCategory(targetCat);
                cache.add(found);
            }
            found.addOrUpdateCommand(new CommandItem(
                    commandItem.getName().trim(),
                    commandItem.getCommandText() != null ? commandItem.getCommandText() : "",
                    commandItem.isAppendCr()
            ));
            saveAll(cache);
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public void deleteCommand(String categoryName, String commandName) {
        if (commandName == null || commandName.trim().isEmpty()) {
            return;
        }
        ensureLoaded();
        ioLock.lock();
        try {
            String targetCat = normalizeCategoryName(categoryName);
            for (CommandCategory cat : cache) {
                if (targetCat.equalsIgnoreCase(cat.getName())) {
                    cat.removeCommand(commandName.trim());
                    break;
                }
            }
            saveAll(cache);
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public void addCategory(String categoryName) {
        String name = normalizeCategoryName(categoryName);
        ensureLoaded();
        ioLock.lock();
        try {
            for (CommandCategory cat : cache) {
                if (name.equalsIgnoreCase(cat.getName())) {
                    return;
                }
            }
            cache.add(new CommandCategory(name));
            saveAll(cache);
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public void renameCategory(String oldName, String newName) {
        if (oldName == null || newName == null) return;
        String oldClean = oldName.trim();
        String newClean = newName.trim();
        if (oldClean.isEmpty() || newClean.isEmpty() || oldClean.equalsIgnoreCase(newClean)) {
            return;
        }
        if (DEFAULT_CATEGORY.equalsIgnoreCase(oldClean)) {
            log.warn("Cannot rename default category: {}", oldClean);
            return;
        }
        ensureLoaded();
        ioLock.lock();
        try {
            for (CommandCategory cat : cache) {
                if (oldClean.equalsIgnoreCase(cat.getName())) {
                    cat.setName(newClean);
                    break;
                }
            }
            saveAll(cache);
        } finally {
            ioLock.unlock();
        }
    }

    @Override
    public void deleteCategory(String categoryName) {
        if (categoryName == null) return;
        String name = categoryName.trim();
        if (DEFAULT_CATEGORY.equalsIgnoreCase(name)) {
            log.warn("Cannot delete default category: {}", name);
            return;
        }
        ensureLoaded();
        ioLock.lock();
        try {
            cache.removeIf(cat -> name.equalsIgnoreCase(cat.getName()));
            saveAll(cache);
        } finally {
            ioLock.unlock();
        }
    }

    private void ensureLoaded() {
        if (!loaded) {
            ioLock.lock();
            try {
                if (!loaded) {
                    List<CommandCategory> data = null;
                    File devFile = findDevWorkspaceJsonFile();
                    if (devFile != null && devFile.exists() && (devFileOverride != null || (AppConstants.APP_DATA_DIR.equals(baseDir) && !AppConstants.isUnitTestEnvironment()))) {
                        try (InputStreamReader isr = new InputStreamReader(new FileInputStream(devFile), StandardCharsets.UTF_8)) {
                            data = gson.fromJson(isr, new TypeToken<List<CommandCategory>>() {}.getType());
                        } catch (Exception e) {
                            log.debug("从开发目录解析 command_management.json 异常: {}", e.getMessage());
                        }
                    }
                    if (data == null) {
                        data = storageService.loadData(
                                COMMANDS_FILE,
                                COMMANDS_TEMPLATE,
                                new TypeToken<List<CommandCategory>>() {},
                                ArrayList::new
                        );
                    }
                    cache.clear();
                    if (data != null && !data.isEmpty()) {
                        cache.addAll(data);
                    } else {
                        cache.addAll(createDefaultCategories());
                        storageService.saveData(COMMANDS_FILE, new ArrayList<>(cache));
                    }
                    ensureDefaultCategoryPresent();
                    loaded = true;
                }
            } finally {
                ioLock.unlock();
            }
        }
    }

    private void ensureDefaultCategoryPresent() {
        boolean hasDefault = false;
        for (CommandCategory cat : cache) {
            if (DEFAULT_CATEGORY.equalsIgnoreCase(cat.getName())) {
                hasDefault = true;
                break;
            }
        }
        if (!hasDefault) {
            cache.add(0, new CommandCategory(DEFAULT_CATEGORY));
        }
    }

    private List<CommandCategory> createDefaultCategories() {
        List<CommandCategory> defaults = new ArrayList<>();
        List<CommandItem> defaultCommands = new ArrayList<>();
        defaultCommands.add(new CommandItem("清屏1", "clear", true));
        defaultCommands.add(new CommandItem("清屏2", "clear -x", true));
        defaultCommands.add(new CommandItem("清屏3", "print(\"\\033c\", end=\"\")", true));
        defaults.add(new CommandCategory(DEFAULT_CATEGORY, defaultCommands));
        return defaults;
    }

    private String normalizeCategoryName(String categoryName) {
        return (categoryName != null && !categoryName.trim().isEmpty()) ? categoryName.trim() : DEFAULT_CATEGORY;
    }

    private CommandCategory deepCopyCategory(CommandCategory cat) {
        if (cat == null) return null;
        List<CommandItem> items = new ArrayList<>();
        if (cat.getCommands() != null) {
            for (CommandItem item : cat.getCommands()) {
                if (item != null) {
                    items.add(new CommandItem(item.getName(), item.getCommandText(), item.isAppendCr()));
                }
            }
        }
        return new CommandCategory(cat.getName(), items);
    }

    private void syncToDevelopmentWorkspace(List<CommandCategory> snapshot) {
        if (devFileOverride == null && (!AppConstants.APP_DATA_DIR.equals(baseDir) || AppConstants.isUnitTestEnvironment())) {
            // 测试环境或非默认目录，不污染源码工程中的默认模版
            return;
        }
        try {
            File devFile = findDevWorkspaceJsonFile();
            if (devFile != null) {
                writeJsonToFile(devFile, snapshot);
                log.info("Synced commands to development workspace: {}", devFile.getAbsolutePath());
            }

            if (Boolean.getBoolean("bovinishell.dev.sync")
                    && AppConstants.APP_DATA_DIR.equals(baseDir)
                    && devFileOverride == null
                    && !AppConstants.isUnitTestEnvironment()) {
                File targetFile = findTargetClassJsonFile();
                if (targetFile != null && targetFile.exists() && targetFile.canWrite()) {
                    writeJsonToFile(targetFile, snapshot);
                }
            }
        } catch (Exception e) {
            log.warn("Failed to sync commands to development workspace: {}", e.getMessage());
        }
    }

    private void writeJsonToFile(File file, List<CommandCategory> list) throws Exception {
        if (file.getParentFile() != null && !file.getParentFile().exists()) {
            file.getParentFile().mkdirs();
        }
        File tmpFile = new File(file.getParentFile(), file.getName() + ".tmp");
        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(tmpFile), StandardCharsets.UTF_8)) {
            if (list == null || list.isEmpty()) {
                writer.write("[]\n");
            } else {
                gson.toJson(list, writer);
                writer.write("\n");
            }
            writer.flush();
        }
        try {
            Files.move(tmpFile.toPath(), file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception moveEx) {
            Files.move(tmpFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private File findDevWorkspaceJsonFile() {
        if (devFileOverride != null) {
            return devFileOverride;
        }
        if (!Boolean.getBoolean("bovinishell.dev.sync")) {
            return null;
        }
        File direct = new File("src/main/resources/json/command_management.json");
        if (direct.exists() && direct.isFile()) {
            return direct;
        }

        try {
            URL url = getClass().getResource(COMMANDS_TEMPLATE);
            if (url != null && "file".equalsIgnoreCase(url.getProtocol())) {
                File classFile = new File(url.toURI());
                File dir = classFile.getParentFile(); // json
                if (dir != null) dir = dir.getParentFile(); // classes
                if (dir != null) dir = dir.getParentFile(); // target
                if (dir != null) dir = dir.getParentFile(); // project root
                if (dir != null) {
                    File candidate = new File(dir, "src/main/resources/json/command_management.json");
                    if (candidate.exists()) {
                        return candidate;
                    }
                }
            }
        } catch (Exception e) {
            log.trace("定位开发环境 command_management.json 路径异常: {}", e.getMessage());
        }
        return null;
    }

    private File findTargetClassJsonFile() {
        try {
            URL url = getClass().getResource(COMMANDS_TEMPLATE);
            if (url != null && "file".equalsIgnoreCase(url.getProtocol())) {
                return new File(url.toURI());
            }
        } catch (Exception e) {
            log.trace("定位 target classes command_management.json 路径异常: {}", e.getMessage());
        }
        File targetFile = new File("target/classes/json/command_management.json");
        return targetFile.exists() ? targetFile : null;
    }
}
