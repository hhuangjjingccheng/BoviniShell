package com.jgl.bovinishell.playbook;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.ConfigRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 运维自动化剧本 (Playbook) 根实体对象。
 * <p>
 * 集中管理剧本元信息、步骤序列、动态变量表、故障阻断策略及执行目标会话作用域。
 */
public class Playbook {
    public static final String POLICY_ABORT = "ABORT";
    public static final String POLICY_CONTINUE = "CONTINUE";

    private String id;
    private String name;
    private String description;
    private String failurePolicy = POLICY_ABORT;
    private Map<String, String> variables = new LinkedHashMap<>();
    private List<PlaybookStep> steps = new ArrayList<>();
    private List<String> targetSessions = new ArrayList<>();
    private long createdAt;
    private long updatedAt;

    public Playbook() {
        this.id = UUID.randomUUID().toString();
        this.createdAt = System.currentTimeMillis();
        this.updatedAt = this.createdAt;
    }

    public Playbook(String name, String description) {
        this();
        this.name = name;
        this.description = description != null ? description : "";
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

    public String getDescription() {
        return description != null ? description : "";
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getFailurePolicy() {
        if (failurePolicy == null || failurePolicy.isBlank()) {
            try {
                ConfigRepository repo = AppContext.getService(ConfigRepository.class);
                if (repo != null) {
                    AppConfig cfg = repo.loadConfig();
                    if (cfg != null && cfg.getPlaybookFailurePolicy() != null) {
                        return cfg.getPlaybookFailurePolicy();
                    }
                }
            } catch (Throwable ignored) {
            }
            return POLICY_ABORT;
        }
        return failurePolicy.trim().toUpperCase();
    }

    public void setFailurePolicy(String failurePolicy) {
        this.failurePolicy = (failurePolicy != null && !failurePolicy.isBlank())
                ? failurePolicy.trim().toUpperCase()
                : POLICY_ABORT;
    }

    public Map<String, String> getVariables() {
        if (variables == null) {
            variables = new LinkedHashMap<>();
        }
        return variables;
    }

    public void setVariables(Map<String, String> variables) {
        this.variables = variables != null ? new LinkedHashMap<>(variables) : new LinkedHashMap<>();
    }

    public List<PlaybookStep> getSteps() {
        if (steps == null) {
            steps = new ArrayList<>();
        }
        return steps;
    }

    public void setSteps(List<PlaybookStep> steps) {
        this.steps = steps != null ? new ArrayList<>(steps) : new ArrayList<>();
    }

    public List<String> getTargetSessions() {
        if (targetSessions == null) {
            targetSessions = new ArrayList<>();
        }
        return targetSessions;
    }

    public void setTargetSessions(List<String> targetSessions) {
        this.targetSessions = targetSessions != null ? new ArrayList<>(targetSessions) : new ArrayList<>();
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Playbook playbook)) return false;
        return Objects.equals(getId(), playbook.getId());
    }

    @Override
    public int hashCode() {
        return Objects.hash(getId());
    }

    @Override
    public String toString() {
        return "Playbook{" +
                "id='" + id + '\'' +
                ", name='" + name + '\'' +
                ", steps=" + (steps != null ? steps.size() : 0) +
                '}';
    }
}
