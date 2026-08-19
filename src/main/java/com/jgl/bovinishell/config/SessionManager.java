package com.jgl.bovinishell.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * 会话管理器工具类。
 * <p>
 * 负责将会话配置集合（SessionConfig 的列表）持久化保存到本地 JSON 文件中，
 * 或者从 JSON 文件中读取并还原配置。
 */

public class SessionManager {
    private static final Logger log = LoggerFactory.getLogger(SessionManager.class);
    private static final Gson gson = new GsonBuilder()
            .setPrettyPrinting()
            .excludeFieldsWithModifiers(Modifier.TRANSIENT, Modifier.STATIC)
            .create();
    // 存放会话信息的本地 JSON 配置文件名称
    public static final String SESSIONS_FILE = AppConstants.APP_DATA_DIR + File.separator + "sessions.json";

    /**
     * 从本地文件中加载所有保存的 SSH 会话配置。
     * <p>
     * 兼容旧版本嵌套结构 {@code { "folders": [ { "name", "sessions": [...] } ] }}：
     * 若检测到该旧格式，会先展平为当前的扁平 {@code List<SessionConfig>} 并回写，避免解析失败导致会话全部丢失。
     *
     * @return 会话配置列表，如果文件不存在或读取失败则返回空列表。
     */
    public static List<SessionConfig> loadSessions() {
        migrateLegacySessionsFileIfNeeded();
        return LocalDataManager.loadData(
                "sessions.json",
                "/json/default_sessions.json",
                new TypeToken<List<SessionConfig>>() {
                },
                ArrayList::new
        );
    }

    /**
     * 将当前的会话配置列表保存到本地 JSON 文件中。
     *
     * @param sessions 需要保存的会话配置列表
     */
    public static void saveSessions(List<SessionConfig> sessions) {
        LocalDataManager.saveData("sessions.json", sessions);
    }

    /**
     * 兼容旧版本（嵌套 {@code folders -> sessions} 结构）的 sessions.json。
     * <p>
     * 旧版本以对象形式保存（顶层含 {@code folders} 数组），而当前契约是扁平的会话数组，
     * 直接解析会抛 {@code Expected BEGIN_ARRAY but was BEGIN_OBJECT} 并使所有会话回退到默认模板。
     * 此处检测旧格式后将各 folder 下的 session 展平（每个 session 已自带 {@code folderName}），
     * 并以当前格式回写，使后续加载恢复正常。该方法是幂等的：一旦文件已是扁平数组便直接返回。
     */
    private static void migrateLegacySessionsFileIfNeeded() {
        File file = new File(SESSIONS_FILE);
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
                LocalDataManager.saveData("sessions.json", flat);
                log.info("已将旧版嵌套 sessions.json（{} 个会话）迁移为扁平格式", flat.size());
            }
        } catch (Exception e) {
            log.warn("旧版 sessions.json 迁移失败，将回退到默认模板", e);
        }
    }

    /**
     * 旧版嵌套格式的承载类（仅用于一次性迁移）。
     */
    private static class LegacySessionsFile {
        List<LegacyFolder> folders;
    }

    /**
     * 旧版嵌套格式中的文件夹节点。
     */
    private static class LegacyFolder {
        String name;
        List<SessionConfig> sessions;
    }
}
