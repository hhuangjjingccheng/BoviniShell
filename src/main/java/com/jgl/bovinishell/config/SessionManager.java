package com.jgl.bovinishell.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 会话管理器工具类。
 * 
 * 负责将会话与文件夹配置（SessionContainer / SessionFolder / SessionConfig）
 * 持久化保存到本地 JSON 文件中，或者从 JSON 文件中读取并还原配置。
 */
public class SessionManager {
    private static final Logger log = LoggerFactory.getLogger(SessionManager.class);
    private static final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    /**
     * 存放会话信息的本地 JSON 配置文件名称。
     */
    public static final String SESSIONS_FILE = AppConstants.APP_DATA_DIR + File.separator + "sessions.json";

    /**
     * 加载 SessionContainer（包含所有文件夹及子会话）。
     * 自动处理新格式对象、合并预设模板文件夹（包含空文件夹），并兼容旧格式 JSON 数组。
     *
     * @return 包含所有文件夹及会话配置的容器对象
     */
    public static SessionContainer loadContainer() {
        File file = new File(AppConstants.APP_DATA_DIR, "sessions.json");
        // 如果磁盘文件不存在，先尝试从资源路径拷贝初始模板
        if (!file.exists()) {
            try (InputStream in = SessionManager.class.getResourceAsStream("/json/sessions.json")) {
                if (in != null) {
                    File dir = new File(AppConstants.APP_DATA_DIR);
                    if (!dir.exists() && !dir.mkdirs()) {
                        log.warn("Failed to create app data directory: {}", dir.getAbsolutePath());
                    }
                    Files.copy(in, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (Exception e) {
                log.error("Failed to copy default sessions.json template", e);
            }
        }

        SessionContainer container = null;
        if (file.exists()) {
            try (InputStreamReader isr = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
                JsonElement element = JsonParser.parseReader(isr);
                if (element != null && element.isJsonObject()) {
                    container = gson.fromJson(element, SessionContainer.class);
                } else if (element != null && element.isJsonArray()) {
                    // 如果磁盘上存的是旧版 JSON 数组，自动升级转换成新的 SessionContainer 结构
                    JsonArray array = element.getAsJsonArray();
                    List<SessionConfig> legacyList = new ArrayList<>();
                    for (JsonElement item : array) {
                        SessionConfig config = gson.fromJson(item, SessionConfig.class);
                        if (config != null) {
                            legacyList.add(config);
                        }
                    }
                    container = convertLegacySessionsToContainer(legacyList);
                }
            } catch (Exception e) {
                log.error("Failed to parse sessions.json on disk", e);
            }
        }

        if (container == null) {
            container = new SessionContainer();
        }

        // 读取 Classpath 内部的 /json/sessions.json 模板，补全任何预设的新文件夹（包含空文件夹）
        boolean modified = mergeTemplateFolders(container);

        ensureDefaultFolder(container);

        if (modified) {
            saveContainer(container);
        }

        return container;
    }

    /**
     * 将资源文件 /json/sessions.json 中预设的文件夹合并到容器中（包含空的文件夹）。
     *
     * @param container 当前的会话容器对象
     * @return 如果发生合并且数据有变化，则返回 true；否则返回 false
     */
    private static boolean mergeTemplateFolders(SessionContainer container) {
        boolean modified = false;
        try (InputStream in = SessionManager.class.getResourceAsStream("/json/sessions.json")) {
            if (in != null) {
                try (InputStreamReader isr = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    JsonElement element = JsonParser.parseReader(isr);
                    if (element != null && element.isJsonObject()) {
                        SessionContainer templateContainer = gson.fromJson(element, SessionContainer.class);
                        if (templateContainer != null && templateContainer.getFolders() != null) {
                            Map<String, SessionFolder> existingMap = new LinkedHashMap<>();
                            for (SessionFolder sf : container.getFolders()) {
                                if (sf.getName() != null) {
                                    existingMap.put(sf.getName(), sf);
                                }
                            }

                            for (SessionFolder tFolder : templateContainer.getFolders()) {
                                if (tFolder.getName() == null) continue;
                                if (!existingMap.containsKey(tFolder.getName())) {
                                    // 补全缺失的预设文件夹（包含空文件夹及其预设会话）
                                    container.getFolders().add(tFolder);
                                    existingMap.put(tFolder.getName(), tFolder);
                                    modified = true;
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.debug("No template merge needed or template read skipped", e);
        }
        return modified;
    }

    /**
     * 确保容器中存在默认文件夹，如果不存在则在首位添加。
     *
     * @param container 会话容器对象
     */
    private static void ensureDefaultFolder(SessionContainer container) {
        boolean hasDefault = container.getFolders().stream()
                .anyMatch(f -> AppConstants.DEFAULT_FOLDER.equals(f.getName()));
        if (!hasDefault) {
            container.getFolders().add(0, new SessionFolder(AppConstants.DEFAULT_FOLDER, new ArrayList<>()));
        }
    }

    /**
     * 将旧版的扁平 SessionConfig 列表转为包含 SessionFolder 的 SessionContainer。
     *
     * @param legacySessions 旧版格式的会话配置列表
     * @return 转换后的会话容器对象
     */
    private static SessionContainer convertLegacySessionsToContainer(List<SessionConfig> legacySessions) {
        Map<String, SessionFolder> map = new LinkedHashMap<>();
        map.put(AppConstants.DEFAULT_FOLDER, new SessionFolder(AppConstants.DEFAULT_FOLDER, new ArrayList<>()));

        for (SessionConfig config : legacySessions) {
            String folder = config.getFolderName() != null ? config.getFolderName() : AppConstants.DEFAULT_FOLDER;
            map.computeIfAbsent(folder, k -> new SessionFolder(k, new ArrayList<>()))
               .getSessions().add(config);
        }
        return new SessionContainer(new ArrayList<>(map.values()));
    }

    /**
     * 从本地文件中加载所有保存的 SSH 会话配置（平铺列表，每个配置补全其 folderName）。
     *
     * @return 包含所有会话配置的扁平化列表
     */
    public static List<SessionConfig> loadSessions() {
        SessionContainer container = loadContainer();
        List<SessionConfig> allSessions = new ArrayList<>();
        for (SessionFolder folder : container.getFolders()) {
            String folderName = folder.getName() != null ? folder.getName() : AppConstants.DEFAULT_FOLDER;
            for (SessionConfig session : folder.getSessions()) {
                session.setFolderName(folderName);
                allSessions.add(session);
            }
        }
        return allSessions;
    }

    /**
     * 加载所有文件夹名称（包含无会话的空文件夹）。
     *
     * @return 包含所有文件夹名称的列表，保证默认文件夹位于列表第一位
     */
    public static List<String> loadFolderNames() {
        SessionContainer container = loadContainer();
        List<String> folderNames = new ArrayList<>();
        for (SessionFolder folder : container.getFolders()) {
            if (folder.getName() != null && !folderNames.contains(folder.getName())) {
                folderNames.add(folder.getName());
            }
        }
        if (!folderNames.contains(AppConstants.DEFAULT_FOLDER)) {
            folderNames.add(0, AppConstants.DEFAULT_FOLDER);
        }
        return folderNames;
    }

    /**
     * 添加新的文件夹。
     *
     * @param folderName 要添加的文件夹名称
     */
    public static void addFolder(String folderName) {
        if (folderName == null || folderName.trim().isEmpty()) return;
        SessionContainer container = loadContainer();
        boolean exists = container.getFolders().stream()
                .anyMatch(f -> folderName.trim().equals(f.getName()));
        if (!exists) {
            container.getFolders().add(new SessionFolder(folderName.trim(), new ArrayList<>()));
            saveContainer(container);
        }
    }

    /**
     * 重命名文件夹。
     *
     * @param oldName 旧文件夹名称
     * @param newName 新文件夹名称
     */
    public static void renameFolder(String oldName, String newName) {
        if (oldName == null || newName == null || newName.trim().isEmpty()) return;
        SessionContainer container = loadContainer();
        for (SessionFolder folder : container.getFolders()) {
            if (oldName.equals(folder.getName())) {
                folder.setName(newName.trim());
                for (SessionConfig sc : folder.getSessions()) {
                    sc.setFolderName(newName.trim());
                }
                break;
            }
        }
        saveContainer(container);
    }

    /**
     * 删除文件夹并将其中会话转移至默认文件夹。
     *
     * @param folderName 要删除的文件夹名称
     */
    public static void deleteFolder(String folderName) {
        if (folderName == null || AppConstants.DEFAULT_FOLDER.equals(folderName)) return;
        SessionContainer container = loadContainer();
        SessionFolder targetFolder = null;
        SessionFolder defaultFolder = null;

        for (SessionFolder folder : container.getFolders()) {
            if (folderName.equals(folder.getName())) {
                targetFolder = folder;
            } else if (AppConstants.DEFAULT_FOLDER.equals(folder.getName())) {
                defaultFolder = folder;
            }
        }

        if (targetFolder != null) {
            container.getFolders().remove(targetFolder);
            if (defaultFolder == null) {
                defaultFolder = new SessionFolder(AppConstants.DEFAULT_FOLDER, new ArrayList<>());
                container.getFolders().add(0, defaultFolder);
            }
            for (SessionConfig sc : targetFolder.getSessions()) {
                sc.setFolderName(AppConstants.DEFAULT_FOLDER);
                defaultFolder.getSessions().add(sc);
            }
            saveContainer(container);
        }
    }

    /**
     * 将当前的会话配置列表保存到本地 JSON 文件中（保存为 { "folders": [...] } 结构）。
     * 自动保留现有的空文件夹。
     *
     * @param sessions 需要保存的扁平化会话配置列表
     */
    public static void saveSessions(List<SessionConfig> sessions) {
        SessionContainer existingContainer = loadContainer();
        Map<String, SessionFolder> folderMap = new LinkedHashMap<>();

        // 先记录所有已有文件夹（保留空文件夹）
        for (SessionFolder folder : existingContainer.getFolders()) {
            String fname = folder.getName() != null ? folder.getName() : AppConstants.DEFAULT_FOLDER;
            folderMap.put(fname, new SessionFolder(fname, new ArrayList<>()));
        }

        // 填充会话
        for (SessionConfig session : sessions) {
            String fname = session.getFolderName() != null ? session.getFolderName() : AppConstants.DEFAULT_FOLDER;
            folderMap.computeIfAbsent(fname, k -> new SessionFolder(k, new ArrayList<>()))
                     .getSessions().add(session);
        }

        SessionContainer newContainer = new SessionContainer(new ArrayList<>(folderMap.values()));
        saveContainer(newContainer);
    }

    /**
     * 保存完整的 SessionContainer 到本地 JSON 文件。
     *
     * @param container 需要保存的会话容器对象
     */
    public static void saveContainer(SessionContainer container) {
        LocalDataManager.saveData("sessions.json", container);
    }
}
