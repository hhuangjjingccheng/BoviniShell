package com.jgl.bovinishell.controller;
import javafx.beans.property.BooleanProperty;
/**
 * 设置页面接口。
 * 所有在“设置”对话框中展示的子面板控制器都应实现此接口，
 * 以便统一处理用户点击“应用”、“确定”或“取消”时的状态提交与回滚逻辑。
 */
public interface ISettingsPage {
    
    /**
     * 当用户点击“应用”或“确定”时调用，用于真正执行并持久化所做的更改。
     */
    void applyChanges();
    
    /**
     * 当用户点击“取消”时调用，用于清空未提交的更改并恢复到初始状态。
     */
    void cancelChanges();
    
    /**
     * 返回该页面的 dirty 状态属性，用于控制 Apply 按钮的可用性。
     * @return 表示页面内容是否被修改的 BooleanProperty
     */
    BooleanProperty dirtyProperty();
}
