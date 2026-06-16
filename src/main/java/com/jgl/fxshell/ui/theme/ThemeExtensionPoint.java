package com.jgl.fxshell.ui.theme;

import org.pf4j.ExtensionPoint;
import java.net.URL;

/**
 * Extension point for providing UI themes via plugins.
 */
public interface ThemeExtensionPoint extends ExtensionPoint {
    /**
     * Unique identifier for the theme (e.g., "dark", "dracula", "github-light").
     * This will be stored in the AppConfig when selected.
     */
    String getThemeId();

    /**
     * Display name for the theme (e.g., "Dark Theme").
     * This will be shown in the UI settings dropdown.
     */
    String getThemeName();

    /**
     * URL to the JavaFX CSS stylesheet for this theme.
     * Can be loaded using getClass().getResource("/your-theme.css").
     */
    URL getStylesheetUrl();
}
