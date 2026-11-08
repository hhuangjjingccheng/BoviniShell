package com.jgl.bovinishell.sync.model;

/**
 * 云同步运行状态枚举。
 */
public enum SyncStatus {
    /**
     * 未启用云同步
     */
    DISABLED,
    /**
     * 已启用但尚未同步
     */
    IDLE,
    /**
     * 正在与云端传输或加解密中
     */
    SYNCING,
    /**
     * 本地与云端数据完全一致
     */
    UP_TO_DATE,
    /**
     * 云端存在较新的加密版本待拉取
     */
    REMOTE_AHEAD,
    /**
     * 本地与云端自上次同步后均发生了修改（冲突）
     */
    CONFLICT,
    /**
     * 最近一次同步操作发生异常
     */
    ERROR
}
