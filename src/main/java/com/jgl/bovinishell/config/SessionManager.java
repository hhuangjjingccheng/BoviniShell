package com.jgl.bovinishell.config;

import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.SessionRepository;

import java.io.File;
import java.util.List;

/**
 * 会话管理器工具类（兼容门面）。
 * <p>
 * @deprecated 建议通过依赖注入直接使用 {@link SessionRepository}，保留静态方法以确保历史代码向下兼容。
 */
@Deprecated
public class SessionManager {
    public static final String SESSIONS_FILE = AppConstants.APP_DATA_DIR + File.separator + "sessions.json";

    private static SessionRepository getRepository() {
        return AppContext.getService(SessionRepository.class);
    }

    /**
     * 从本地存储中加载所有保存的 SSH 会话配置。
     *
     * @return 会话配置列表，如果文件不存在或读取失败则返回空列表。
     */
    public static List<SessionConfig> loadSessions() {
        return getRepository().findAll();
    }

    /**
     * 将当前的会话配置列表保存到本地存储中。
     *
     * @param sessions 需要保存的会话配置列表
     */
    public static void saveSessions(List<SessionConfig> sessions) {
        getRepository().saveAll(sessions);
    }
}
