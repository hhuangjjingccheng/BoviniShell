package com.jgl.bovinishell.transfer;

import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.jgl.bovinishell.core.transfer.TransferManager;
import com.jgl.bovinishell.core.transfer.TransferTask;
import com.jgl.bovinishell.ui.transfer.TransferProgressPopup;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

public class TransferProgressPopupTest {

    @BeforeAll
    static void initLaf() {
        try {
            FlatMacDarkLaf.setup();
            ThemeUtils.initLookAndFeel();
        } catch (Exception ignored) {
        }
    }

    @Test
    @DisplayName("验证任务数 <= 8 时无滚动条，> 8 时开启垂直滚动条")
    void testScrollThreshold() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        TransferManager tm = TransferManager.getInstance();
        tm.clearCompleted();
        tm.cancelAll();
        tm.clearCompleted();

        JFrame dummyFrame = new JFrame();
        JPanel dummyInvoker = new JPanel();
        dummyFrame.add(dummyInvoker);
        dummyFrame.setSize(400, 400);

        TransferProgressPopup popup = new TransferProgressPopup(dummyFrame, dummyInvoker);

        Field scrollPaneField = TransferProgressPopup.class.getDeclaredField("scrollPane");
        scrollPaneField.setAccessible(true);
        JScrollPane scrollPane = (JScrollPane) scrollPaneField.get(popup);

        // 场景 1: 5 个任务 (<= 8) -> 不展示滚动条
        for (int i = 1; i <= 5; i++) {
            TransferTask task = new TransferTask("task-" + i + ".txt", TransferTask.Type.UPLOAD, "/l", "/r", 100, false);
            tm.submitTask(task, t -> {});
        }
        Thread.sleep(100);
        popup.rebuildTaskList();

        assertEquals(JScrollPane.VERTICAL_SCROLLBAR_NEVER, scrollPane.getVerticalScrollBarPolicy(),
                "当任务数 <= 8 时，滚动条策略应为 NEVER");

        // 场景 2: 9 个任务 (> 8) -> 滚动条开启
        for (int i = 6; i <= 9; i++) {
            TransferTask task = new TransferTask("task-" + i + ".txt", TransferTask.Type.UPLOAD, "/l", "/r", 100, false);
            tm.submitTask(task, t -> {});
        }
        Thread.sleep(100);
        popup.rebuildTaskList();

        assertEquals(JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, scrollPane.getVerticalScrollBarPolicy(),
                "当任务数 > 8 时，滚动条策略应为 AS_NEEDED");

        dummyFrame.dispose();
        popup.dispose();
    }
}
