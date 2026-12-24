package com.jgl.bovinishell.core.event;

/**
 * 终端换行锁定模式变更事件。
 * <p>
 * {@code noWrapLocked == false}（开锁）：终端字符按视口宽度自动换行；
 * {@code noWrapLocked == true}（关锁）：终端字符不自动换行并在底部显示横向滚动条支持左右滑动。
 */
public record TerminalWrapModeChangedEvent(boolean noWrapLocked) {
    public boolean isNoWrapLocked() {
        return noWrapLocked;
    }
}
