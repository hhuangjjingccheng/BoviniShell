package com.jgl.bovinishell.plugin;

import com.jgl.bovinishell.model.PluginItem;

import java.util.ArrayList;
import java.util.List;

/**
 * 虚拟的插件市场服务。
 * 用于在后台真实接口开发完毕前，在设置界面中模拟显示云端的插件列表及其详细信息。
 */
public class MockPluginMarketService {

    /**
     * 获取所有可用的模拟市场插件列表。
     *
     * @return 包含模拟市场插件数据的列表
     */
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
                "Manage Docker containers, images, and volumes directly from BoviniShell. View logs, start/stop containers, and execute commands inside containers with a single click.",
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
