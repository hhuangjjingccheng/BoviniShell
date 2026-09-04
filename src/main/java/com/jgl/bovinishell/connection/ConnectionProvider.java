package com.jgl.bovinishell.connection;

import com.jgl.bovinishell.config.SessionConfig;

import java.util.concurrent.CompletableFuture;

/**
 * 终端连接策略提供者接口 (Strategy Pattern)。
 * <p>
 * 为不同通信协议（SSH、本地Shell、串口、Docker/K8s等）提供标准化接入策略。
 */
public interface ConnectionProvider {

    /**
     * 获取支持的协议标识（如 "SSH"、"LOCAL"）
     */
    String getProtocol();

    /**
     * 策略优先级（数值越高优先级越高，默认为 0，兜底策略可设置为负值）
     */
    default int getPriority() {
        return 0;
    }

    /**
     * 判定该提供者是否支持处理给定的会话配置
     *
     * @param config 会话配置
     * @return 若支持则返回 true
     */
    boolean supports(SessionConfig config);

    /**
     * 异步建立终端连接并返回 {@link TerminalConnection} 实例
     *
     * @param config 会话配置
     * @return 异步连接完成 Future
     */
    CompletableFuture<TerminalConnection> openConnection(SessionConfig config);
}
