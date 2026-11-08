package com.jgl.bovinishell.sync.model;

import com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType;

import java.util.Collections;
import java.util.Map;

/**
 * 单次云同步动作执行结果封装。
 *
 * @param success           是否执行成功
 * @param actionType        实际完成的动作类型
 * @param revision          同步完成后的最新修订号
 * @param updatedCategories 本次受影响的配置分类数量
 * @param recordCounts      各分类记录数快照
 * @param message           面向用户的状态摘要文案
 * @param errorMessage      失败时的详细错误说明
 */
public record SyncResult(
        boolean success,
        ActionType actionType,
        long revision,
        int updatedCategories,
        Map<ConfigFileType, Integer> recordCounts,
        String message,
        String errorMessage
) {
    /**
     * 同步动作结果子类型枚举。
     */
    public enum ActionType {
        /**
         * 双端一致，无需传输
         */
        UP_TO_DATE,
        /**
         * 已将本机快照加密推送至云端
         */
        PUSHED,
        /**
         * 已从云端拉取并解密应用至本机
         */
        PULLED,
        /**
         * 已完成双端智能合并并同步回云端
         */
        MERGED,
        /**
         * 远端存在待拉取更新（仅检查模式返回）
         */
        REMOTE_AHEAD,
        /**
         * 用户主动取消了冲突消解
         */
        CANCELLED,
        /**
         * 执行失败
         */
        FAILED
    }

    public SyncResult {
        recordCounts = recordCounts != null
                ? Collections.unmodifiableMap(recordCounts)
                : Collections.emptyMap();
    }

    /**
     * 构建成功结果实例。
     *
     * @param actionType        动作类型
     * @param revision          最新修订号
     * @param updatedCategories 受影响分类数
     * @param counts            记录统计
     * @param message           成功提示文案
     * @return SyncResult 实例
     */
    public static SyncResult ok(ActionType actionType, long revision, int updatedCategories,
                                Map<ConfigFileType, Integer> counts, String message) {
        return new SyncResult(true, actionType, revision, updatedCategories, counts, message, null);
    }

    /**
     * 构建用户取消结果实例。
     *
     * @param revision 当前远端修订号
     * @return SyncResult 实例
     */
    public static SyncResult cancelled(long revision) {
        return new SyncResult(false, ActionType.CANCELLED, revision, 0, Collections.emptyMap(), null, null);
    }

    /**
     * 构建失败结果实例。
     *
     * @param errorMessage 错误说明文案
     * @return SyncResult 实例
     */
    public static SyncResult fail(String errorMessage) {
        return new SyncResult(false, ActionType.FAILED, 0L, 0, Collections.emptyMap(), null, errorMessage);
    }
}
