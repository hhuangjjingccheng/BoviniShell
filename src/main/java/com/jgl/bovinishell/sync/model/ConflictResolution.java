package com.jgl.bovinishell.sync.model;

/**
 * 双端数据冲突消解策略枚举。
 */
public enum ConflictResolution {
    /**
     * 智能增量合并：将云端快照按增量策略合并至本机后，再将合并结果加密推送至云端
     */
    SMART_MERGE,
    /**
     * 以云端为准：自动备份本机快照后，使用云端数据全量覆盖本机
     */
    USE_REMOTE,
    /**
     * 以本机为准：忽略云端修改，强制将本机当前数据加密覆盖至云端
     */
    FORCE_LOCAL,
    /**
     * 取消本次同步，不做任何数据变更
     */
    CANCEL
}
