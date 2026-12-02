package com.jgl.bovinishell.ui;

/**
 * 主题实时热切换响应接口 (ThemeRefreshable)。
 * <p>
 * 任何常驻在主工作区或打开中的弹窗组件只需实现此接口，即可在 {@link com.jgl.bovinishell.utils.ThemeUtils#switchThemeLive}
 * 触发深浅主题切换后自动收到回调，刷新构造期绑定的自定义颜色、边框、渲染器或底层终端样式，实现类似 IntelliJ IDEA 的无重启无缝切换。
 */
public interface ThemeRefreshable {

    /**
     * 响应当前深浅主题的实时切换，刷新组件自身的主题色、边框与子控件样式。
     */
    void refreshTheme();
}
