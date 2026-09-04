package com.jgl.bovinishell.repository.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.repository.SessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 基于 JSON 文件的终端会话仓储实现。
 * <p>
 * 自动兼容旧版嵌套结构迁移，并为上层提供统一的增删改查。
 */
@Singleton
public class JsonSessionRepository implements SessionRepository {
    private static final Logger log = LoggerFactory.getLogger(JsonSessionRepository.class);
    private static final String SESSIONS_FILE = "sessions.json";
    private static final String SESSIONS_TEMPLATE = "/json/default_sessions.json";

    private final DataStorageService storageService;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    @Inject
    public JsonSessionRepository(DataStorageService storageService) {
        this.storageService = storageService;
    }

    @Override
    public List<SessionConfig> findAll() {
        migrateLegacySessionsFileIfNeeded();
        List<SessionConfig> list = storageService.loadData(
                SESSIONS_FILE,
                SESSIONS_TEMPLATE,
                new TypeToken<List<SessionConfig>>() {},
                ArrayList::new
        );
        return list != null ? list : new ArrayList<>();
    }

    @Override
    public void saveAll(List<SessionConfig> sessions) {
        storageService.saveData(SESSIONS_FILE, sessions != null ? sessions : new ArrayList<>());
    }

    @Override
    public Optional<SessionConfig> findById(String id) {
        if (id == null || id.isEmpty()) {
            return Optional.empty();
        }
        return findAll().stream()
                .filter(s -> id.equals(s.getId()))
                .findFirst();
    }

    @Override
    public Optional<SessionConfig> findByName(String name) {
        if (name == null || name.isEmpty()) {
            return Optional.empty();
        }
        return findAll().stream()
                .filter(s -> name.equals(s.getName()))
                .findFirst();
    }

    @Override
    public void save(SessionConfig session) {
        if (session == null) {
            return;
        }
        List<SessionConfig> current = new ArrayList<>(findAll());
        boolean replaced = false;
        for (int i = 0; i < current.size(); i++) {
            SessionConfig s = current.get(i);
            if ((session.getId() != null && session.getId().equals(s.getId()))
                    || (session.getName() != null && session.getName().equals(s.getName()))) {
                current.set(i, session);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            current.add(session);
        }
        saveAll(current);
    }

    @Override
    public void deleteById(String id) {
        if (id == null || id.isEmpty()) {
            return;
        }
        List<SessionConfig> current = new ArrayList<>(findAll());
        boolean removed = current.removeIf(s -> id.equals(s.getId()));
        if (removed) {
            saveAll(current);
        }
    }

    /**
     * 兼容旧版本（嵌套 folders -> sessions 结构）的 sessions.json 幂等迁移。
     */
    private void migrateLegacySessionsFileIfNeeded() {
        File file = new File(AppConstants.APP_DATA_DIR, SESSIONS_FILE);
        if (!file.exists()) {
            return;
        }
        try {
            String raw = Files.readString(file.toPath(), StandardCharsets.UTF_8).trim();
            if (raw.isEmpty()) {
                return;
            }
            JsonElement root = JsonParser.parseString(raw);
            if (!root.isJsonObject()) {
                return; // 当前格式为 JSON 数组，无需迁移
            }
            JsonObject obj = root.getAsJsonObject();
            if (!obj.has("folders")) {
                return; // 不是旧版嵌套结构
            }
            LegacySessionsFile legacy = gson.fromJson(root, LegacySessionsFile.class);
            List<SessionConfig> flat = new ArrayList<>();
            if (legacy.folders != null) {
                for (LegacyFolder folder : legacy.folders) {
                    if (folder == null || folder.sessions == null) {
                        continue;
                    }
                    for (SessionConfig s : folder.sessions) {
                        if (s.getFolderName() == null || s.getFolderName().isEmpty()) {
                            s.setFolderName(folder.name);
                        }
                        flat.add(s);
                    }
                }
            }
            if (!flat.isEmpty()) {
                storageService.saveData(SESSIONS_FILE, flat);
                log.info("已将旧版嵌套 sessions.json（{} 个会话）自动平铺迁移为标准格式", flat.size());
            }
        } catch (Exception e) {
            log.warn("旧版 sessions.json 迁移检测失败，将回退到默认机制", e);
        }
    }

    private static class LegacySessionsFile {
        List<LegacyFolder> folders;
    }

    private static class LegacyFolder {
        String name;
        List<SessionConfig> sessions;
    }
}
