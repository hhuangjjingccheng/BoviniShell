package com.jgl.bovinishell.plugin;

import org.pf4j.ExtensionPoint;

/**
 * 终端生命周期监听器，用于插件捕获终端 SSH 会话的关键生命周期事件。
 * 对应【方案B】：当用户手动关闭终端 Tab 时，主程序会通知实现了该接口且 `sessionBound=true` 的插件，以便插件进行资源释放（如关闭端口转发 ServerSocket）。
 */
public interface ITerminalLifecycleListener extends ExtensionPoint {

    /**
     * 当 SSH 会话断开或对应的终端 Tab 被用户关闭时触发
     * @param sessionId 终端会话的唯一标识
     */
    void onTerminalClosed(String sessionId);

    /**
     * 当新的 SSH 会话建立时触发
     * @param sessionId 终端会话的唯一标识
     */
    void onTerminalOpened(String sessionId);
}
