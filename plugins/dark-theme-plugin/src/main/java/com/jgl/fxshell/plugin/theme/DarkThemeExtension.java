package com.jgl.fxshell.plugin.theme;

import com.jgl.fxshell.ui.theme.ThemeExtensionPoint;
import org.pf4j.Extension;

import java.net.URL;

@Extension
public class DarkThemeExtension implements ThemeExtensionPoint {
    @Override
    public String getThemeId() {
        return "dark";
    }

    @Override
    public String getThemeName() {
        return "Dark (IDEA New UI)";
    }

    @Override
    public URL getStylesheetUrl() {
        return getClass().getResource("/css/dark-theme.css");
    }
}
