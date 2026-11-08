package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.sync.model.SyncStatus;

/**
 * 无服务器云端同步状态变更事件。
 * <p>
 * 用于实时通知底部状态栏云同步徽标与设置中心面板刷新状态展示。
 */
public class CloudSyncStateEvent {
    private final SyncStatus status;
    private final long revision;
    private final String detailMessage;

    /**
     * 构造云同步状态变更事件。
     *
     * @param status        最新同步状态
     * @param revision      最新关联修订号
     * @param detailMessage 面向界面的状态说明文案
     */
    public CloudSyncStateEvent(SyncStatus status, long revision, String detailMessage) {
        this.status = status != null ? status : SyncStatus.IDLE;
        this.revision = Math.max(0L, revision);
        this.detailMessage = detailMessage != null ? detailMessage : "";
    }

    /**
     * 获取当前云同步状态枚举。
     *
     * @return SyncStatus 枚举
     */
    public SyncStatus getStatus() {
        return status;
    }

    /**
     * 获取当前关联修订号。
     *
     * @return 修订号
     */
    public long getRevision() {
        return revision;
    }

    /**
     * 获取状态详情提示文案。
     *
     * @return 详情提示文案
     */
    public String getDetailMessage() {
        return detailMessage;
    }
}
