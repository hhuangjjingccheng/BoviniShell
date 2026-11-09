package com.jgl.bovinishell.playbook;

import com.jgl.bovinishell.config.AppConstants;

import java.util.Objects;
import java.util.UUID;

/**
 * 运维自动化剧本单个执行步骤模型。
 * <p>
 * 封装单步名称、执行 Shell 命令（支持 ${var} 动态插值）、可选前置条件检查、
 * 正则断言表达式以及超时与故障容忍策略。
 */
public class PlaybookStep {
    private String id;
    private String name;
    private String command;
    private String preCheck;
    private String expectedRegex;
    private int timeoutSeconds;
    private boolean ignoreFailure;

    /**
     * 默认构造函数（供 JSON 反序列化）
     */
    public PlaybookStep() {
        this.id = UUID.randomUUID().toString();
        this.timeoutSeconds = AppConstants.DEFAULT_PLAYBOOK_STEP_TIMEOUT_SECONDS;
        this.ignoreFailure = false;
    }

    /**
     * 快速构建剧本步骤实例。
     *
     * @param name          步骤名称
     * @param command       执行命令行
     * @param preCheck      前置检查命令（可选）
     * @param expectedRegex 期望输出正则断言（可选）
     */
    public PlaybookStep(String name, String command, String preCheck, String expectedRegex) {
        this();
        this.name = name;
        this.command = command;
        this.preCheck = preCheck != null ? preCheck : "";
        this.expectedRegex = expectedRegex != null ? expectedRegex : "";
    }

    public String getId() {
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name != null ? name : "";
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCommand() {
        return command != null ? command : "";
    }

    public void setCommand(String command) {
        this.command = command;
    }

    public String getPreCheck() {
        return preCheck != null ? preCheck : "";
    }

    public void setPreCheck(String preCheck) {
        this.preCheck = preCheck;
    }

    public String getExpectedRegex() {
        return expectedRegex != null ? expectedRegex : "";
    }

    public void setExpectedRegex(String expectedRegex) {
        this.expectedRegex = expectedRegex;
    }

    public int getTimeoutSeconds() {
        if (timeoutSeconds <= 0) {
            return AppConstants.DEFAULT_PLAYBOOK_STEP_TIMEOUT_SECONDS;
        }
        return timeoutSeconds;
    }

    public void setTimeoutSeconds(int timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds > 0 ? timeoutSeconds : AppConstants.DEFAULT_PLAYBOOK_STEP_TIMEOUT_SECONDS;
    }

    public boolean isIgnoreFailure() {
        return ignoreFailure;
    }

    public void setIgnoreFailure(boolean ignoreFailure) {
        this.ignoreFailure = ignoreFailure;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PlaybookStep that)) return false;
        return Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return Objects.hash(getId());
    }

    @Override
    public String toString() {
        return "PlaybookStep{" +
                "name='" + name + '\'' +
                ", command='" + command + '\'' +
                '}';
    }
}
