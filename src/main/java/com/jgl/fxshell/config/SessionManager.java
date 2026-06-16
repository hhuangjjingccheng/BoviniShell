package com.jgl.fxshell.config;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 会话管理器工具类。
 * 
 * 负责将会话配置集合（SessionConfig 的列表）持久化保存到本地 JSON 文件中，
 * 或者从 JSON 文件中读取并还原配置。
 */
public class SessionManager {
    // 存放会话信息的本地 JSON 配置文件名称
    public static final String SESSIONS_FILE = AppConstants.APP_DATA_DIR + File.separator + "sessions.json";

    /**
     * 从本地文件中加载所有保存的 SSH 会话配置。
     * 
     * @return 会话配置列表，如果文件不存在或读取失败则返回空列表。
     */
    public static List<SessionConfig> loadSessions() {
        return LocalDataManager.loadData(
                "sessions.json",
                "/json/default_sessions.json",
                new TypeReference<List<SessionConfig>>() {},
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
}
