package com.jgl.bovinishell.core.event;

/**
 * 检查会话状态事件。
 * 用于确认指定目标是否已有活动的SSH会话。
 */
public class CheckSessionEvent {
    /**
     * 目标对象
     */
    private final SendCommandEvent.Target target;
    
    /**
     * 是否存在活动会话的标志
     */
    private boolean hasSession = false;

    /**
     * 构造一个新的检查会话事件。
     *
     * @param target 要检查会话的目标主机信息
     */
    public CheckSessionEvent(SendCommandEvent.Target target) {
        this.target = target;
    }

    /**
     * 获取检查的目标对象。
     *
     * @return 目标主机信息对象
     */
    public SendCommandEvent.Target getTarget() {
        return target;
    }

    /**
     * 检查是否已确认存在活动会话。
     *
     * @return 如果存在活动会话则返回true，否则返回false
     */
    public boolean isHasSession() {
        return hasSession;
    }

    /**
     * 设置会话状态标志。
     * 此方法通常由事件监听器在检查完成后调用。
     *
     * @param hasSession 存在活动会话则传入true，否则传入false
     */
    public void setHasSession(boolean hasSession) {
        this.hasSession = hasSession;
    }
}
