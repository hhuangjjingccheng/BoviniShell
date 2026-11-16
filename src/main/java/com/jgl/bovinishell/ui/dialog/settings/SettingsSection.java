package com.jgl.bovinishell.ui.dialog.settings;

import com.jgl.bovinishell.config.AppConfig;
import javax.swing.JComponent;

/**
 * 独立系统设置配置段接口 (SettingsSection)。
 * <p>
 * 用于将超大单体 SettingsDialog (5,600+ 行) 解耦拆分为高内聚、低耦合的独立卡片组件。
 */
public interface SettingsSection {

    /**
     * 获取当前配置段在 CardLayout 中的唯一卡片键名 (例如 CARD_KEYMAP, CARD_ABOUT 等)。
     */
    String getCardKey();

    /**
     * 构建并返回当前配置段的 UI 展现容器组件。
     */
    JComponent createComponent();

    /**
     * 将给定的全局配置加载至界面输入控件。
     */
    default void loadFromConfig(AppConfig config) {}

    /**
     * 将当前界面控件输入值应用保存至配置对象。
     */
    default void applyToConfig(AppConfig config) {}

    /**
     * 恢复当前卡片的默认配置值。
     */
    default void resetDefaults() {}
}
