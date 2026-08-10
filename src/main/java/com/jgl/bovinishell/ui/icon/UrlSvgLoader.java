package com.jgl.bovinishell.ui.icon;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;

public class UrlSvgLoader implements SvgResourceLoader {
    private static final Logger log = LoggerFactory.getLogger(UrlSvgLoader.class);

    @Override
    public InputStream load(String resourcePath) {
        if (resourcePath == null) return null;
        
        if (resourcePath.startsWith("http://") || resourcePath.startsWith("https://")) {
            try {
                URL url = new URL(resourcePath);
                URLConnection connection = url.openConnection();
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(5000);
                return connection.getInputStream();
            } catch (Exception e) {
                log.warn("Failed to load SVG from URL: {}", resourcePath, e);
                return null;
            }
        }
        return null;
    }
}
