package com.jgl.bovinishell.ssh;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SFTP 批量权限修改结果不可变载体 (BatchChmodResult)。
 *
 * @param succeededPaths 成功完成权限更新的远程路径列表
 * @param failedPaths    修改失败的远程路径及对应错误原因映射
 */
public record BatchChmodResult(List<String> succeededPaths, Map<String, String> failedPaths) {

    public BatchChmodResult {
        succeededPaths = succeededPaths != null ? List.copyOf(succeededPaths) : List.of();
        failedPaths = failedPaths != null
                ? Collections.unmodifiableMap(new LinkedHashMap<>(failedPaths))
                : Map.of();
    }

    public int successCount() {
        return succeededPaths.size();
    }

    public int failureCount() {
        return failedPaths.size();
    }

    public int totalCount() {
        return succeededPaths.size() + failedPaths.size();
    }

    public boolean isAllSuccess() {
        return !succeededPaths.isEmpty() && failedPaths.isEmpty();
    }

    public boolean isPartialSuccess() {
        return !succeededPaths.isEmpty() && !failedPaths.isEmpty();
    }

    public boolean isAllFailed() {
        return succeededPaths.isEmpty() && !failedPaths.isEmpty();
    }
}
