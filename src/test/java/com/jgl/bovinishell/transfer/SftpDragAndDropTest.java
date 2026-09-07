package com.jgl.bovinishell.transfer;

import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ssh.SftpFileItem;
import com.jgl.bovinishell.ssh.SftpTransferHandler;
import com.jgl.bovinishell.ssh.SftpTransferable;
import com.jgl.bovinishell.ssh.SshService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.JTable;
import javax.swing.TransferHandler;
import java.awt.datatransfer.DataFlavor;
import java.io.File;
import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class SftpDragAndDropTest {

    @Test
    @DisplayName("测试 SftpTransferable 支持 javaFileListFlavor 与 SFTP 内部契约")
    void testSftpTransferableFlavors() throws Exception {
        File dummyFile = File.createTempFile("sftp-test-", ".txt");
        dummyFile.deleteOnExit();

        SftpFileItem item = new SftpFileItem();
        item.setFilename(dummyFile.getName());
        item.setDirectory(false);
        item.setSize(1024);

        SftpTransferable transferable = new SftpTransferable("/usr/local", List.of(item), List.of(dummyFile));

        assertTrue(transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor), "必须支持 OS 文件列表协议");
        assertTrue(transferable.isDataFlavorSupported(DataFlavor.stringFlavor), "必须支持纯文本路径协议");
        assertTrue(transferable.isDataFlavorSupported(SftpTransferable.SFTP_ITEMS_FLAVOR), "必须支持 SFTP 内部条目元数据");

        Object fileListData = transferable.getTransferData(DataFlavor.javaFileListFlavor);
        assertTrue(fileListData instanceof List);
        assertEquals(1, ((List<?>) fileListData).size());
        assertEquals(dummyFile, ((List<?>) fileListData).get(0));

        Object strData = transferable.getTransferData(DataFlavor.stringFlavor);
        assertNotNull(strData);
        assertTrue(strData.toString().contains(dummyFile.getAbsolutePath()));

        Object internalData = transferable.getTransferData(SftpTransferable.SFTP_ITEMS_FLAVOR);
        assertTrue(internalData instanceof SftpTransferable.SftpTransferData);
        SftpTransferable.SftpTransferData data = (SftpTransferable.SftpTransferData) internalData;
        assertEquals("/usr/local", data.getSourceRemoteDir());
        assertEquals(1, data.getItems().size());
        assertEquals(dummyFile.getName(), data.getItems().get(0).getFilename());
    }

    @Test
    @DisplayName("测试 SftpTransferHandler 对外输出 COPY_OR_MOVE 动作契约")
    void testSourceActions() {
        SshService sshService = new SshService();
        SftpBrowserWidget widget = new SftpBrowserWidget(sshService);
        JTable table = new JTable();
        SftpTransferHandler handler = new SftpTransferHandler(widget, table);

        assertEquals(TransferHandler.COPY_OR_MOVE, handler.getSourceActions(table));
        assertEquals(TransferHandler.NONE, handler.getSourceActions(new javax.swing.JPanel()));
    }

    @Test
    @DisplayName("测试字符串形式拖拽数据（Linux URI / 路径）的安全解析")
    void testParseFilesFromString() throws Exception {
        SshService sshService = new SshService();
        SftpBrowserWidget widget = new SftpBrowserWidget(sshService);
        SftpTransferHandler handler = new SftpTransferHandler(widget, new JTable());

        Method parseMethod = SftpTransferHandler.class.getDeclaredMethod("parseFilesFromString", String.class);
        parseMethod.setAccessible(true);

        String sample = "file:///tmp/test1.txt\n/tmp/test2.txt\n";
        @SuppressWarnings("unchecked")
        List<File> files = (List<File>) parseMethod.invoke(handler, sample);

        assertEquals(2, files.size());
        assertEquals(new File("/tmp/test1.txt"), files.get(0));
        assertEquals(new File("/tmp/test2.txt"), files.get(1));
    }

    @Test
    @DisplayName("测试本地占位文件与文件夹自动安全创建以供外部资源管理器接收")
    void testEnsureLocalPlaceholderFile() throws Exception {
        SshService sshService = new SshService();
        SftpBrowserWidget widget = new SftpBrowserWidget(sshService);
        SftpTransferHandler handler = new SftpTransferHandler(widget, new JTable());

        Method ensureMethod = SftpTransferHandler.class.getDeclaredMethod("ensureLocalPlaceholderFile", File.class, boolean.class);
        ensureMethod.setAccessible(true);

        File tempDir = new File(System.getProperty("java.io.tmpdir"), "sftp_dnd_test_dir_" + System.currentTimeMillis());
        File tempFile = new File(System.getProperty("java.io.tmpdir"), "sftp_dnd_test_file_" + System.currentTimeMillis() + ".txt");
        tempDir.deleteOnExit();
        tempFile.deleteOnExit();

        ensureMethod.invoke(handler, tempDir, true);
        assertTrue(tempDir.exists() && tempDir.isDirectory(), "文件夹占位应当成功创建");

        ensureMethod.invoke(handler, tempFile, false);
        assertTrue(tempFile.exists() && tempFile.isFile(), "文件占位应当成功创建");

        tempDir.delete();
        tempFile.delete();
    }
}
