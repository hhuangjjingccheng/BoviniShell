package com.jgl.mobaxtermfx.config;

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
    /**
     * 表示 SESSIONS_FILE 的字段。
     */
    private static final String SESSIONS_FILE = "sessions.json";
    // Jackson 提供的核心 JSON 序列化/反序列化工具实例
    /**
     * 表示 mapper 的字段。
     */
    private static final ObjectMapper mapper = new ObjectMapper();

    /**
     * 从本地文件中加载所有保存的 SSH 会话配置。
     * 
     * @return 会话配置列表，如果文件不存在或读取失败则返回空列表。
     */
    public static List<SessionConfig> loadSessions() {
        File file = new File(SESSIONS_FILE);
        // 如果文件不存在，代表是第一次运行，直接返回空列表
        if (!file.exists()) {
            return new ArrayList<>();
        }
        try {
            // 使用 TypeReference 告诉 Jackson 我们期望还原出的对象是一个泛型 List<SessionConfig>
            return mapper.readValue(file, new TypeReference<List<SessionConfig>>() {});
        } catch (IOException e) {
            e.printStackTrace();
            return new ArrayList<>();
        }
    }

    /**
     * 将当前的会话配置列表保存到本地 JSON 文件中。
     * 
     * @param sessions 需要保存的会话配置列表
     */
    public static void saveSessions(List<SessionConfig> sessions) {
        try {
            // 使用 defaultPrettyPrinter 会格式化 JSON 输出（带缩进和换行），让文件具有可读性
            mapper.writerWithDefaultPrettyPrinter().writeValue(new File(SESSIONS_FILE), sessions);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
