package com.jgl.bovinishell.core.event;

import com.jgl.bovinishell.updater.ReleaseInfo;

/**
 * 应用新版本可用状态变更事件。
 * <p>
 * 由 {@code AutoUpdateService} 在自动或手动检测完成后广播，
 * 供顶栏 {@code TopBarPanel} 实时显隐「Update BoviniShell」胶囊按钮。
 */
public record UpdateAvailableEvent(ReleaseInfo releaseInfo, boolean updateAvailable) {
    public ReleaseInfo getReleaseInfo() {
        return releaseInfo;
    }

    public boolean isUpdateAvailable() {
        return updateAvailable;
    }
}
