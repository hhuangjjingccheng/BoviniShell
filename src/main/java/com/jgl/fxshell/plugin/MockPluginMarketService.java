package com.jgl.fxshell.plugin;

import com.jgl.fxshell.model.PluginItem;

import java.util.ArrayList;
import java.util.List;

public class MockPluginMarketService {

    public static List<PluginItem> getMarketPlugins() {
        List<PluginItem> plugins = new ArrayList<>();
        
        plugins.add(new PluginItem(
                "com.jgl.plugin.git",
                "Git Integration",
                "1.2.0",
                "JGL Team",
                "Provides seamless Git integration within the terminal. Features include visual commit history, branch management, and conflict resolution tools.",
                "/icon/git.svg",
                false,
                false,
                true
        ));

        plugins.add(new PluginItem(
                "com.jgl.plugin.docker",
                "Docker Explorer",
                "2.0.1",
                "ContainerOps",
                "Manage Docker containers, images, and volumes directly from FXShell. View logs, start/stop containers, and execute commands inside containers with a single click.",
                "/icon/docker.svg",
                false,
                false,
                true
        ));

        plugins.add(new PluginItem(
                "com.jgl.plugin.jsonviewer",
                "JSON Viewer & Formatter",
                "1.0.5",
                "DevTools",
                "A lightweight tool to parse, format, and visualize JSON responses. Easily handle large JSON files and copy formatted data to your clipboard.",
                "/icon/json.svg",
                false,
                false,
                true
        ));
        
        plugins.add(new PluginItem(
                "com.jgl.plugin.sftp_pro",
                "SFTP Pro",
                "3.1.0",
                "JGL Team",
                "Advanced SFTP client with parallel transfers, folder synchronization, drag-and-drop support, and resume capabilities for interrupted uploads.",
                "/icon/folder.svg",
                false,
                false,
                true
        ));

        return plugins;
    }
}
