package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.progress.ProgressTask;
import com.jgl.bovinishell.ui.dialog.FilePermissionDialog;
import com.jgl.bovinishell.utils.I18nUtils;
import org.apache.sshd.client.keyverifier.AcceptAllServerKeyVerifier;
import org.apache.sshd.client.keyverifier.ServerKeyVerifier;
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.common.SftpConstants;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JTable;
import javax.swing.ListCellRenderer;
import javax.swing.SwingUtilities;
import javax.swing.border.CompoundBorder;
import javax.swing.border.MatteBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SFTP 多选右键批量权限修改与权限对话框多文件清单展示单元测试。
 */
class SftpBatchPermissionTest {

    @AfterEach
    void restoreLocale() {
        I18nUtils.setLocale(Locale.of("zh", "CN"));
    }

    private static SftpFileItem newItem(String name, boolean dir, long size, int perms) {
        SftpFileItem item = new SftpFileItem();
        item.setFilename(name);
        item.setDirectory(dir);
        item.setSize(size);
        item.setPermissions(perms);
        item.setOwner("root");
        item.setGroup("root");
        return item;
    }

    @Test
    @DisplayName("1. 验证多选两个文件打开 FilePermissionDialog 时完整显示选中的两个文件及当前 rwx 权限")
    void testMultiSelectedFilesDisplayedInFilePermissionDialog() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless environment cannot instantiate top-level JDialog");

        SftpFileItem file1 = newItem("dm8_20261109_x86_CentOS7_64.iso", false, 1024L, 0644);
        SftpFileItem file2 = newItem("dm8_20261109_x86_CentOS7_64.sha256", false, 128L, 0644);

        FilePermissionDialog dialog = FilePermissionDialog.forSftpItems(null, List.of(file1, file2));
        try {
            assertEquals(
                    List.of("dm8_20261109_x86_CentOS7_64.iso", "dm8_20261109_x86_CentOS7_64.sha256"),
                    dialog.getSelectedFileNames(),
                    "弹窗必须完整记录并按序展示选中的两个文件"
            );
            assertTrue(dialog.getFileNameLabel().getText().contains("2"), "多选顶部摘要必须包含选中数量 2");
            assertFalse(dialog.isRecursiveOptionEnabled(), "全为普通文件时应禁用递归设置子目录复选框");

            JList<FilePermissionDialog.PermissionTarget> list = dialog.getSelectedFilesList();
            assertNotNull(list, "多选模式下必须构建选中文件清单组件");
            assertEquals(2, list.getModel().getSize(), "清单行数必须等于选中的 2 个文件");

            ListCellRenderer<? super FilePermissionDialog.PermissionTarget> renderer = list.getCellRenderer();
            for (int i = 0; i < 2; i++) {
                FilePermissionDialog.PermissionTarget target = list.getModel().getElementAt(i);
                Component cell = renderer.getListCellRendererComponent(list, target, i, false, false);
                assertNotNull(cell);
                cell.setSize(330, 26);
                cell.doLayout();
                BufferedImage rowImg = new BufferedImage(330, 26, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = rowImg.createGraphics();
                try {
                    cell.paint(g2);
                } finally {
                    g2.dispose();
                }
            }
            assertDialogNoBottomClippingAndHasFooterDivider(dialog);
        } finally {
            dialog.dispose();
        }
    }

    @Test
    @DisplayName("2. 验证文件与文件夹混合多选时自动启用递归设置子目录选项")
    void testMixedFileAndDirectoryEnablesRecursiveOption() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(),
                "Headless environment cannot instantiate top-level JDialog");

        SftpFileItem file = newItem("deploy_dm8.sh", false, 512L, 0755);
        SftpFileItem dir = newItem("scripts", true, 4096L, 0755);

        FilePermissionDialog dialog = FilePermissionDialog.forSftpItems(null, List.of(file, dir));
        try {
            assertTrue(dialog.isRecursiveOptionEnabled(), "混合选中包含目录时必须启用递归设置子目录选项");
            assertEquals(List.of("deploy_dm8.sh", "scripts"), dialog.getSelectedFileNames());
            assertDialogNoBottomClippingAndHasFooterDivider(dialog);
        } finally {
            dialog.dispose();
        }
    }

    private static void assertDialogNoBottomClippingAndHasFooterDivider(FilePermissionDialog dialog) throws Exception {
        dialog.validate();
        dialog.doLayout();

        Container contentPane = dialog.getContentPane();
        assertTrue(contentPane.getLayout() instanceof BorderLayout, "contentPane 必须使用 BorderLayout");
        BorderLayout bl = (BorderLayout) contentPane.getLayout();
        Component southComp = bl.getLayoutComponent(BorderLayout.SOUTH);
        assertTrue(southComp instanceof JPanel, "底部按钮栏必须直接位于 contentPane SOUTH");
        JPanel bottomBar = (JPanel) southComp;
        assertTrue(bottomBar.getBorder() instanceof CompoundBorder, "底栏必须包含 CompoundBorder 顶部分割线");
        CompoundBorder cb = (CompoundBorder) bottomBar.getBorder();
        assertTrue(cb.getOutsideBorder() instanceof MatteBorder, "底栏外边框必须为 1px 顶部 MatteBorder 分割线");
        assertEquals(1, ((MatteBorder) cb.getOutsideBorder()).getBorderInsets().top, "底栏顶部分割线高度必须为 1px");

        Field dirsRbField = FilePermissionDialog.class.getDeclaredField("applyDirsOnlyRb");
        dirsRbField.setAccessible(true);
        JRadioButton applyDirsOnlyRb = (JRadioButton) dirsRbField.get(dialog);
        assertNotNull(applyDirsOnlyRb);
        assertTrue(applyDirsOnlyRb.getHeight() > 0, "最底部单选项高度必须大于 0");

        // 将 applyDirsOnlyRb 与底栏坐标统一换算到 contentPane 坐标系，确保递归卡片完全处于底栏分割线之上、零遮挡
        Point rbBottom = SwingUtilities.convertPoint(applyDirsOnlyRb, 0, applyDirsOnlyRb.getHeight(), contentPane);
        Point barTop = SwingUtilities.convertPoint(bottomBar, 0, 0, contentPane);
        assertTrue(rbBottom.y + 10 <= barTop.y,
                "最底部选项（只应用到目录）底部 Y=" + rbBottom.y + " 必须留足间距位于底栏顶部 Y=" + barTop.y + " 之上，绝不能被遮挡");
    }

    @Test
    @DisplayName("3. 验证 SftpBrowserWidget 多选提取自动剔除 .. 导航项并保留选中的多个文件")
    @SuppressWarnings("unchecked")
    void testSftpBrowserWidgetExtractsMultiSelectedValidItems() throws Exception {
        SftpBrowserWidget widget = new SftpBrowserWidget(new SshService());

        Field currentPathField = SftpBrowserWidget.class.getDeclaredField("currentPath");
        currentPathField.setAccessible(true);
        currentPathField.set(widget, "/usr/local/dm8");

        Field listField = SftpBrowserWidget.class.getDeclaredField("currentFileList");
        listField.setAccessible(true);
        List<SftpFileItem> currentList = (List<SftpFileItem>) listField.get(widget);
        currentList.clear();
        currentList.add(newItem("..", true, 0L, 0755));
        currentList.add(newItem("deploy_dm8.sh", false, 200L, 0755));
        currentList.add(newItem("dm8_20261109_x86_1.iso", false, 1024L, 0644));
        currentList.add(newItem("dm8_20261109_x86_2.iso", false, 2048L, 0644));

        Field tableField = SftpBrowserWidget.class.getDeclaredField("fileTable");
        tableField.setAccessible(true);
        JTable table = (JTable) tableField.get(widget);
        DefaultTableModel model = (DefaultTableModel) table.getModel();
        model.setRowCount(0);
        for (SftpFileItem it : currentList) {
            model.addRow(new Object[]{it.getFilename(), "", "", "", "rw-r--r--", "root:root"});
        }

        // 同时框选 ".." 与两个目标文件，应自动剔除 ".." 并返回两个有效文件
        table.getSelectionModel().setSelectionInterval(2, 3);
        table.getSelectionModel().addSelectionInterval(0, 0);

        List<SftpFileItem> selected = widget.getSelectedValidItems();
        assertEquals(2, selected.size(), "必须精准过滤 .. 并保留选中的两个文件");
        assertEquals("dm8_20261109_x86_1.iso", selected.get(0).getFilename());
        assertEquals("dm8_20261109_x86_2.iso", selected.get(1).getFilename());
    }

    @Test
    @DisplayName("4. 验证 chmodSingleTarget 在文件与目录混合递归时不会对普通文件误调 readDir，且严格遵循 targetFlag")
    void testChmodSingleTargetHandlesMixedFileAndDirectorySafely() throws IOException {
        SftpClient.Attributes fileAttrs = new SftpClient.Attributes();
        fileAttrs.setPermissions(SftpConstants.S_IFREG | 0644);
        fileAttrs.setType(SftpConstants.SSH_FILEXFER_TYPE_REGULAR);

        SftpClient.Attributes dirAttrs = new SftpClient.Attributes();
        dirAttrs.setPermissions(SftpConstants.S_IFDIR | 0755);
        dirAttrs.setType(SftpConstants.SSH_FILEXFER_TYPE_DIRECTORY);

        SftpClient.Attributes subFileAttrs = new SftpClient.Attributes();
        subFileAttrs.setPermissions(SftpConstants.S_IFREG | 0600);
        subFileAttrs.setType(SftpConstants.SSH_FILEXFER_TYPE_REGULAR);

        Map<String, SftpClient.Attributes> statMap = Map.of(
                "/usr/local/dm8/a.iso", fileAttrs,
                "/usr/local/dm8/sub", dirAttrs,
                "/usr/local/dm8/sub/inner.sh", subFileAttrs
        );
        List<String> readDirCalls = new ArrayList<>();
        Map<String, Integer> setStatPerms = new LinkedHashMap<>();

        SftpClient proxyClient = (SftpClient) Proxy.newProxyInstance(
                SftpClient.class.getClassLoader(),
                new Class<?>[]{SftpClient.class},
                (proxy, method, args) -> {
                    String mName = method.getName();
                    if ("stat".equals(mName) && args != null && args.length == 1) {
                        return statMap.get((String) args[0]);
                    }
                    if ("readDir".equals(mName) && args != null && args.length == 1) {
                        String p = (String) args[0];
                        readDirCalls.add(p);
                        if ("/usr/local/dm8/sub".equals(p)) {
                            return List.of(
                                    new SftpClient.DirEntry(".", ".", dirAttrs),
                                    new SftpClient.DirEntry("inner.sh", "inner.sh", subFileAttrs)
                            );
                        }
                        throw new IOException("Not a directory: " + p);
                    }
                    if ("setStat".equals(mName) && args != null && args.length == 2) {
                        SftpClient.Attributes a = (SftpClient.Attributes) args[1];
                        setStatPerms.put((String) args[0], a.getPermissions());
                        return null;
                    }
                    if ("close".equals(mName)) {
                        return null;
                    }
                    throw new UnsupportedOperationException("Unexpected call: " + mName);
                }
        );

        // 递归模式 + 只应用到文件 (targetFlag = 1)：普通文件与子目录内文件更新权限，目录自身不更新，且不对普通文件调用 readDir
        SftpServiceImpl.chmodSingleTarget(proxyClient, "/usr/local/dm8/a.iso", 0755, true, 1);
        SftpServiceImpl.chmodSingleTarget(proxyClient, "/usr/local/dm8/sub", 0755, true, 1);

        assertEquals(List.of("/usr/local/dm8/sub"), readDirCalls, "绝不能对普通文件调用 readDir");
        assertEquals(0755, setStatPerms.get("/usr/local/dm8/a.iso"));
        assertFalse(setStatPerms.containsKey("/usr/local/dm8/sub"), "只应用到文件模式下不应修改目录本身权限");
        assertEquals(0755, setStatPerms.get("/usr/local/dm8/sub/inner.sh"));
        assertEquals("rwxr-xr-x", FilePermissionDialog.formatPermissions(0755));
    }

    @Test
    @DisplayName("5. 验证 SftpService chmodBatch 容错聚合：部分条目失败不阻断其余条目完成权限更新")
    void testChmodBatchPartialFailureResilience() {
        List<String> touched = new ArrayList<>();
        SftpService stub = new StubChmodOnlySftpService(touched);

        BatchChmodResult res = stub.chmodBatch(
                List.of("/usr/local/dm8/file1.iso", "/usr/local/dm8/denied.iso", "/usr/local/dm8/file2.iso"),
                0640,
                false,
                3
        ).join();

        assertTrue(res.isPartialSuccess());
        assertEquals(2, res.successCount());
        assertEquals(1, res.failureCount());
        assertEquals(List.of("/usr/local/dm8/file1.iso", "/usr/local/dm8/file2.iso"), res.succeededPaths());
        assertTrue(res.failedPaths().containsKey("/usr/local/dm8/denied.iso"));
        assertEquals(List.of("/usr/local/dm8/file1.iso", "/usr/local/dm8/file2.iso"), touched);
    }

    @Test
    @DisplayName("6. 端到端验证 SftpServiceImpl.chmodBatch 复用单条 SFTP 通道真实批量修改选中文件权限")
    void testEndToEndChmodBatchOverEmbeddedSftpServer(@TempDir Path tempDir) throws Exception {
        Path sftpRoot = Files.createDirectories(tempDir.resolve("sftp_root"));
        Path dm8Dir = Files.createDirectories(sftpRoot.resolve("dm8"));
        Path iso1 = Files.writeString(dm8Dir.resolve("dm8_20261109_x86_1.iso"), "iso1", StandardCharsets.UTF_8);
        Path iso2 = Files.writeString(dm8Dir.resolve("dm8_20261109_x86_2.iso"), "iso2", StandardCharsets.UTF_8);

        // 隔离全局 SshClient 的 known_hosts 文件至 @TempDir，避免污染本机 ~/.ssh/known_hosts 及临时端口复用触发模态弹窗挂起超时
        ServerKeyVerifier previousVerifier = SshClientManager.getClient().getServerKeyVerifier();
        SshClientManager.getClient().setServerKeyVerifier(
                new BoviniServerKeyVerifier(AcceptAllServerKeyVerifier.INSTANCE, false, tempDir.resolve("chmod-test-known-hosts"))
        );

        SshServer server = SshServer.setUpDefaultServer();
        server.setHost("127.0.0.1");
        server.setPort(0);
        server.setKeyPairProvider(new SimpleGeneratorHostKeyProvider(tempDir.resolve("chmod-hostkey.ser")));
        server.setPasswordAuthenticator((u, p, s) -> "sftpuser".equals(u) && "sftppass".equals(p));
        server.setSubsystemFactories(Collections.singletonList(new SftpSubsystemFactory()));
        server.setFileSystemFactory(new VirtualFileSystemFactory(sftpRoot));

        SshService sshService = new SshService();
        try {
            server.start();
            SessionConfig cfg = new SessionConfig();
            cfg.setHost("127.0.0.1");
            cfg.setPort(server.getPort());
            cfg.setUsername("sftpuser");
            cfg.setPassword("sftppass");
            sshService.connect(cfg);

            SftpServiceImpl sftpService = new SftpServiceImpl(sshService);
            BatchChmodResult result = sftpService.chmodBatch(
                    List.of("/dm8/dm8_20261109_x86_1.iso", "/dm8/dm8_20261109_x86_2.iso"),
                    0750,
                    false,
                    3
            ).get();

            assertTrue(result.isAllSuccess(), "批量修改权限应全部成功，实际失败: " + result.failedPaths());
            assertEquals(2, result.successCount());

            if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                Set<PosixFilePermission> p1 = Files.getPosixFilePermissions(iso1);
                Set<PosixFilePermission> p2 = Files.getPosixFilePermissions(iso2);
                assertTrue(p1.contains(PosixFilePermission.OWNER_EXECUTE));
                assertFalse(p1.contains(PosixFilePermission.OTHERS_READ));
                assertEquals(p1, p2);
            }
        } finally {
            sshService.disconnect();
            server.stop(true);
            if (previousVerifier != null) {
                SshClientManager.getClient().setServerKeyVerifier(previousVerifier);
            }
        }
    }

    private static final class StubChmodOnlySftpService implements SftpService {
        private final List<String> touched;

        StubChmodOnlySftpService(List<String> touched) {
            this.touched = touched;
        }

        @Override
        public CompletableFuture<Void> chmod(String path, int permissions, boolean recursive, int targetFlag) {
            if (path.contains("denied")) {
                return CompletableFuture.failedFuture(new IOException("Permission denied"));
            }
            touched.add(path);
            return CompletableFuture.completedFuture(null);
        }

        @Override public CompletableFuture<String> canonicalPath(String path) { return CompletableFuture.completedFuture(path); }
        @Override public CompletableFuture<List<SftpFileItem>> listDir(String path) { return CompletableFuture.completedFuture(List.of()); }
        @Override public CompletableFuture<Void> mkdir(String path) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<Void> delete(String path) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<BatchDeleteResult> deleteBatch(List<String> paths) { return CompletableFuture.completedFuture(new BatchDeleteResult()); }
        @Override public CompletableFuture<BatchDeleteResult> deleteBatch(List<String> paths, BatchDeleteListener listener) { return CompletableFuture.completedFuture(new BatchDeleteResult()); }
        @Override public CompletableFuture<Void> rename(String oldPath, String newPath) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<Void> uploadFiles(List<File> localFiles, String remoteDir) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<Void> uploadFiles(List<File> localFiles, String remoteDir, ProgressTask parentTask) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<Void> downloadFiles(List<SftpFileItem> remoteFiles, String remoteBaseDir, File localBaseDir) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<Void> downloadFiles(List<SftpFileItem> remoteFiles, String remoteBaseDir, File localBaseDir, ProgressTask parentTask) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<String> readTextFile(String remotePath) { return CompletableFuture.completedFuture(""); }
        @Override public CompletableFuture<Void> writeTextFile(String remotePath, String content) { return CompletableFuture.completedFuture(null); }
        @Override public CompletableFuture<Long> calculateSize(String remotePath) { return CompletableFuture.completedFuture(0L); }
        @Override public void shutdown() {}
    }
}
