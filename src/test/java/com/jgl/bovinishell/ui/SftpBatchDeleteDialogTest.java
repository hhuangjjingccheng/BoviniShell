package com.jgl.bovinishell.ui;

import com.jgl.bovinishell.ssh.SftpFileItem;
import com.jgl.bovinishell.ui.dialog.DialogTitleBarPanel;
import com.jgl.bovinishell.ui.dialog.SftpBatchDeleteDialog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证 SftpBatchDeleteDialog 批量删除确认弹窗组件属性与交互契约
 */
public class SftpBatchDeleteDialogTest {

    @Test
    @DisplayName("验证空或 null 列表调用 showConfirm 安全返回 false，不阻塞或弹窗")
    void testShowConfirmWithEmptyList() {
        assertFalse(SftpBatchDeleteDialog.showConfirm(null, null));
        assertFalse(SftpBatchDeleteDialog.showConfirm(null, Collections.emptyList()));
    }

    @Test
    @DisplayName("验证 SftpBatchDeleteDialog 构造、组件初始化与默认状态")
    void testDialogInitialization() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        List<SftpFileItem> items = new ArrayList<>();

        SftpFileItem folderItem = new SftpFileItem();
        folderItem.setFilename("assets");
        folderItem.setDirectory(true);
        items.add(folderItem);

        SftpFileItem file1 = new SftpFileItem();
        file1.setFilename("favicon.svg");
        file1.setDirectory(false);
        file1.setSize(1234);
        items.add(file1);

        SftpFileItem file2 = new SftpFileItem();
        file2.setFilename("index.html");
        file2.setDirectory(false);
        file2.setSize(4567);
        items.add(file2);

        SftpBatchDeleteDialog dialog = new SftpBatchDeleteDialog(null, items);
        try {
            assertNotNull(dialog);
            assertFalse(dialog.isConfirmed());
            assertEquals(480, dialog.getWidth());
            assertEquals(400, dialog.getHeight());
            assertFalse(dialog.isResizable());
        } finally {
            dialog.dispose();
        }
    }
}
