package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.config.AppConstants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.lang.reflect.Field;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("侧边栏卡片默认宽度与剧本编排引擎一致性测试")
public class SidePanelDefaultWidthTest {

    @Test
    @DisplayName("验证资源管理器与云端同步卡片的默认宽度严格对标运维剧本编排引擎宽度 (260px)")
    void testSidePanelsDefaultWidthMatchesPlaybook() {
        // 1. 常量级 Single Source of Truth 契约验证
        assertEquals(AppConstants.DEFAULT_RIGHT_PANEL_WIDTH, AppConstants.DEFAULT_LEFT_PANEL_WIDTH,
                "资源管理器 (Explorer) 默认宽度必须与运维剧本编排引擎/右侧工具卡片默认宽度严格一致");
        assertEquals(AppConstants.DEFAULT_RIGHT_PANEL_WIDTH, AppConstants.DEFAULT_CLOUD_SYNC_PANEL_WIDTH,
                "云端同步 (CloudSync) 默认宽度必须与运维剧本编排引擎/右侧工具卡片默认宽度严格一致");
        assertEquals(260, AppConstants.DEFAULT_LEFT_PANEL_WIDTH, "资源管理器默认宽度基准应为 260px");
        assertEquals(260, AppConstants.DEFAULT_CLOUD_SYNC_PANEL_WIDTH, "云端同步默认宽度基准应为 260px");
    }

    @Test
    @DisplayName("验证 ToolWindowManager 展开 Explorer 与 CloudSync 时的分栏位置完全一致且等于剧本面板宽度")
    void testToolWindowManagerDividerLocationConsistency() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                JPanel leftAnchor = new JPanel(new BorderLayout());
                JPanel rightAnchor = new JPanel(new BorderLayout());
                JPanel bottomAnchor = new JPanel(new BorderLayout());
                JPanel centerPanel = new JPanel(new BorderLayout());

                JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftAnchor, centerPanel);
                mainSplit.setDividerLocation(AppConstants.DEFAULT_LEFT_PANEL_WIDTH);

                JSplitPane horizSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, mainSplit, rightAnchor);
                horizSplit.setSize(1200, 800);

                JSplitPane verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, horizSplit, bottomAnchor);

                ToolWindowManager manager = new ToolWindowManager(mainSplit, horizSplit, verticalSplit,
                        leftAnchor, rightAnchor, bottomAnchor);

                JPanel dummyExplorer = new JPanel();
                JPanel dummyCloudSync = new JPanel();
                JPanel dummyPlaybook = new JPanel();

                manager.registerToolWindow("Explorer", "left", dummyExplorer);
                manager.registerToolWindow("CloudSync", "left", dummyCloudSync);
                manager.registerToolWindow("Playbook", "right", dummyPlaybook);

                // 1. 展开 Explorer
                manager.showLeft("Explorer");
                assertEquals(AppConstants.DEFAULT_RIGHT_PANEL_WIDTH, mainSplit.getDividerLocation(),
                        "Explorer 展开时分割条位置应与右侧剧本面板默认宽度完全一致");

                // 2. 展开 CloudSync
                manager.showLeft("CloudSync");
                assertEquals(AppConstants.DEFAULT_RIGHT_PANEL_WIDTH, mainSplit.getDividerLocation(),
                        "CloudSync 展开时分割条位置应与右侧剧本面板默认宽度完全一致");

                // 3. 展开 Playbook
                manager.showRight("Playbook");
                int expectedRightWidth = horizSplit.getWidth() - horizSplit.getDividerLocation();
                assertEquals(AppConstants.DEFAULT_RIGHT_PANEL_WIDTH, expectedRightWidth,
                        "Playbook 展开后实际占据的右侧卡片宽度应与左侧卡片默认宽度完全一致");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }
}
