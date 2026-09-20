package com.jgl.bovinishell.ssh;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SFTP 批量删除结果契约对象 (BatchDeleteResult)
 * <p>
 * 封装批量删除操作的执行结果，包括成功删除路径、失败路径及失败原因、
 * 被系统安全策略拦截的保护路径，以及操作是否被用户中断。
 */
public class BatchDeleteResult implements Serializable {
    private static final long serialVersionUID = 1L;

    private final List<String> succeededPaths = new ArrayList<>();
    private final Map<String, String> failedPaths = new LinkedHashMap<>();
    private final List<String> protectedPaths = new ArrayList<>();
    private boolean cancelled = false;

    public BatchDeleteResult() {
    }

    public void addSuccess(String path) {
        if (path != null) {
            succeededPaths.add(path);
        }
    }

    public void addFailure(String path, String errorMessage) {
        if (path != null) {
            failedPaths.put(path, errorMessage != null ? errorMessage : "Unknown error");
        }
    }

    public void addProtected(String path) {
        if (path != null) {
            protectedPaths.add(path);
        }
    }

    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public List<String> getSucceededPaths() {
        return Collections.unmodifiableList(succeededPaths);
    }

    public Map<String, String> getFailedPaths() {
        return Collections.unmodifiableMap(failedPaths);
    }

    public List<String> getProtectedPaths() {
        return Collections.unmodifiableList(protectedPaths);
    }

    public int getSuccessCount() {
        return succeededPaths.size();
    }

    public int getFailureCount() {
        return failedPaths.size();
    }

    public int getProtectedCount() {
        return protectedPaths.size();
    }

    public int getTotalCount() {
        return succeededPaths.size() + failedPaths.size() + protectedPaths.size();
    }

    public boolean isAllSuccess() {
        return !cancelled && !succeededPaths.isEmpty() && failedPaths.isEmpty() && protectedPaths.isEmpty();
    }

    public boolean isPartialSuccess() {
        return getSuccessCount() > 0 && (getFailureCount() > 0 || getProtectedCount() > 0);
    }

    public boolean isAllFailed() {
        return getSuccessCount() == 0 && (getFailureCount() > 0 || getProtectedCount() > 0);
    }

    @Override
    public String toString() {
        return "BatchDeleteResult{" +
                "success=" + succeededPaths.size() +
                ", failed=" + failedPaths.size() +
                ", protected=" + protectedPaths.size() +
                ", cancelled=" + cancelled +
                '}';
    }
}
