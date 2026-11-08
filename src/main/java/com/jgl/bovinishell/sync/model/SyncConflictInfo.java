package com.jgl.bovinishell.sync.model;

import com.jgl.bovinishell.service.ConfigImportExportService.ConfigFileType;

import java.util.Collections;
import java.util.Map;

/**
 * 双端云同步冲突详情上下文信息，供 UI 冲突决策对话框展示对比。
 *
 * @param localDeviceName    本机设备标识
 * @param remoteDeviceName   云端最新提交设备标识
 * @param remoteRevision     云端当前修订号
 * @param remoteUpdatedAt    云端最后更新时间（ISO-8601 字符串）
 * @param localRecordCounts  本机各模块记录条数统计
 * @param remoteRecordCounts 云端解密后各模块记录条数统计
 */
public record SyncConflictInfo(
        String localDeviceName,
        String remoteDeviceName,
        long remoteRevision,
        String remoteUpdatedAt,
        Map<ConfigFileType, Integer> localRecordCounts,
        Map<ConfigFileType, Integer> remoteRecordCounts
) {
    public SyncConflictInfo {
        localRecordCounts = localRecordCounts != null
                ? Collections.unmodifiableMap(localRecordCounts)
                : Collections.emptyMap();
        remoteRecordCounts = remoteRecordCounts != null
                ? Collections.unmodifiableMap(remoteRecordCounts)
                : Collections.emptyMap();
    }
}
