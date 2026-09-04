package com.jgl.bovinishell.pipeline;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.event.SendCommandEvent;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 命令执行上下文 (Command Execution Context)。
 * <p>
 * 在命令管道的各个过滤器之间流转，携带原始命令、修改后的处理命令、目标会话配置以及运行时扩展属性。
 */
public class CommandExecutionContext {
    private final String rawCommand;
    private String processedCommand;
    private final SendCommandEvent.Target target;
    private final SessionConfig sessionConfig;
    private final Map<String, Object> attributes = new HashMap<>();

    private boolean cancelled = false;
    private String cancelReason;

    public CommandExecutionContext(String rawCommand, SendCommandEvent.Target target, SessionConfig sessionConfig) {
        this.rawCommand = Objects.requireNonNull(rawCommand, "rawCommand cannot be null");
        this.processedCommand = rawCommand;
        this.target = target != null ? target : SendCommandEvent.Target.CURRENT_SESSION;
        this.sessionConfig = sessionConfig;
    }

    public String getRawCommand() {
        return rawCommand;
    }

    public String getProcessedCommand() {
        return processedCommand;
    }

    public void setProcessedCommand(String processedCommand) {
        this.processedCommand = Objects.requireNonNull(processedCommand, "processedCommand cannot be null");
    }

    public SendCommandEvent.Target getTarget() {
        return target;
    }

    public SessionConfig getSessionConfig() {
        return sessionConfig;
    }

    public void cancel(String reason) {
        this.cancelled = true;
        this.cancelReason = reason;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public void setAttribute(String key, Object value) {
        if (key != null) {
            attributes.put(key, value);
        }
    }

    @SuppressWarnings("unchecked")
    public <T> T getAttribute(String key) {
        return (T) attributes.get(key);
    }

    public boolean hasAttribute(String key) {
        return attributes.containsKey(key);
    }

    public Map<String, Object> getAttributes() {
        return Collections.unmodifiableMap(attributes);
    }

    public boolean isDangerous() {
        return Boolean.TRUE.equals(attributes.get("dangerous"));
    }

    public String getDangerReason() {
        return (String) attributes.get("dangerReason");
    }

    public void markDangerous(String reason) {
        setAttribute("dangerous", true);
        setAttribute("dangerReason", reason);
    }
}
