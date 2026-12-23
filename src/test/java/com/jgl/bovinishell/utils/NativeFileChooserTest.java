package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.utils.LinuxNativeFileDialog.LinuxBackend;
import com.jgl.bovinishell.utils.NativeFileChooser.FileFilter;
import com.jgl.bovinishell.utils.NativeFileChooser.Mode;
import com.jgl.bovinishell.utils.NativeFileChooser.Platform;
import com.jgl.bovinishell.utils.NativeFileChooser.Request;
import com.jgl.bovinishell.utils.WindowsNativeFileDialog.FilterSpec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.FilenameFilter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 跨平台原生文件/文件夹选择器 ({@link NativeFileChooser}) 单元测试。
 * <p>
 * 覆盖 macOS (Finder)、Windows (COM IFileOpenDialog/IFileSaveDialog)、Linux (zenity/kdialog)
 * 路由规则、参数构建、目录解析、无头安全与零 {@code new JFileChooser} 回潮门禁。
 */
class NativeFileChooserTest {

    @Test
    @DisplayName("1. 跨平台 OS 识别精准路由至 MAC / WINDOWS / LINUX / OTHER")
    void detectPlatformRoutesAccurately() {
        assertEquals(Platform.MAC, NativeFileChooser.detectPlatform("Mac OS X"));
        assertEquals(Platform.MAC, NativeFileChooser.detectPlatform("Darwin"));
        assertEquals(Platform.WINDOWS, NativeFileChooser.detectPlatform("Windows 11"));
        assertEquals(Platform.WINDOWS, NativeFileChooser.detectPlatform("Windows 10"));
        assertEquals(Platform.LINUX, NativeFileChooser.detectPlatform("Linux"));
        assertEquals(Platform.LINUX, NativeFileChooser.detectPlatform("FreeBSD"));
        assertEquals(Platform.OTHER, NativeFileChooser.detectPlatform(""));
        assertEquals(Platform.OTHER, NativeFileChooser.detectPlatform(null));
    }

    @Test
    @DisplayName("2. 初始目录解析支持文件取父目录、缺失路径回溯祖先目录与 fallback")
    void resolveInitialDirectoryHandlesFilesDirsAndMissingPaths(@TempDir Path tempDir) throws IOException {
        Path subDir = Files.createDirectory(tempDir.resolve("keys"));
        Path keyFile = Files.writeString(subDir.resolve("gcp_vm"), "dummy-key", StandardCharsets.UTF_8);

        assertEquals(subDir.toFile(), NativeFileChooser.resolveInitialDirectory(subDir.toString(), null));
        assertEquals(subDir.toFile(), NativeFileChooser.resolveInitialDirectory(keyFile.toString(), null));

        Path missingNested = subDir.resolve("not-exist").resolve("id_ed25519");
        assertEquals(subDir.toFile(), NativeFileChooser.resolveInitialDirectory(missingNested.toString(), null));

        assertEquals(tempDir.toFile(), NativeFileChooser.resolveInitialDirectory("   ", tempDir.toFile()));
        assertEquals("工作目录", NativeFileChooser.cleanTitle("工作目录："));
        assertEquals("Working Directory", NativeFileChooser.cleanTitle("Working Directory: "));
    }

    @Test
    @DisplayName("3. 扩展名过滤器规范化与 macOS FilenameFilter 大小写无关匹配")
    void fileFilterNormalizationAndMacFilenameFilter(@TempDir Path tempDir) throws IOException {
        FileFilter filter = FileFilter.of("图片文件", ".PNG", "*.jpg", " jpeg ", "", null, "png");
        assertEquals(List.of("png", "jpg", "jpeg"), filter.extensions());

        FilenameFilter macFilter = NativeFileChooser.createFilenameFilter(List.of(filter));
        assertNotNull(macFilter);

        Path nestedDir = Files.createDirectory(tempDir.resolve("subfolder"));
        assertTrue(macFilter.accept(tempDir.toFile(), nestedDir.getFileName().toString()), "子目录必须始终允许浏览");
        assertTrue(macFilter.accept(tempDir.toFile(), "wallpaper.PNG"));
        assertTrue(macFilter.accept(tempDir.toFile(), "photo.jpg"));
        assertFalse(macFilter.accept(tempDir.toFile(), "id_ed25519"));
        assertFalse(macFilter.accept(tempDir.toFile(), "archive.zip"));
        assertNull(NativeFileChooser.createFilenameFilter(List.of()));
    }

    @Test
    @DisplayName("4. Windows COM IFileOpenDialog / IFileSaveDialog 选项标志与过滤器结构正确")
    void windowsComOptionsFlagsAndFilterSpecs() {
        Request openKeyReq = NativeFileChooser.builder(Mode.OPEN_FILE)
                .title("选择私钥文件")
                .showHidden(true)
                .build();
        int openKeyFlags = WindowsNativeFileDialog.computeOptionsFlags(0, openKeyReq);
        assertTrue((openKeyFlags & WindowsNativeFileDialog.FOS_FORCEFILESYSTEM) != 0);
        assertTrue((openKeyFlags & WindowsNativeFileDialog.FOS_NOCHANGEDIR) != 0);
        assertTrue((openKeyFlags & WindowsNativeFileDialog.FOS_FILEMUSTEXIST) != 0);
        assertTrue((openKeyFlags & WindowsNativeFileDialog.FOS_FORCESHOWHIDDEN) != 0);
        assertEquals(0, openKeyFlags & WindowsNativeFileDialog.FOS_PICKFOLDERS);
        assertEquals(0, openKeyFlags & WindowsNativeFileDialog.FOS_ALLOWMULTISELECT);

        Request multiDirReq = NativeFileChooser.builder(Mode.OPEN_DIRECTORIES).build();
        int multiDirFlags = WindowsNativeFileDialog.computeOptionsFlags(0, multiDirReq);
        assertTrue((multiDirFlags & WindowsNativeFileDialog.FOS_PICKFOLDERS) != 0);
        assertTrue((multiDirFlags & WindowsNativeFileDialog.FOS_ALLOWMULTISELECT) != 0);

        Request saveJsonReq = NativeFileChooser.builder(Mode.SAVE_FILE)
                .defaultFileName("sessions.json")
                .filter("JSON (*.json)", "json")
                .build();
        int saveFlags = WindowsNativeFileDialog.computeOptionsFlags(0, saveJsonReq);
        assertTrue((saveFlags & WindowsNativeFileDialog.FOS_OVERWRITEPROMPT) != 0);
        assertEquals(0, saveFlags & WindowsNativeFileDialog.FOS_FILEMUSTEXIST);
        assertEquals("json", WindowsNativeFileDialog.resolveDefaultExtension(saveJsonReq));

        List<FilterSpec> specs = WindowsNativeFileDialog.buildFilterSpecs(List.of(
                FileFilter.of("Images", "png", "jpg")
        ));
        assertEquals(2, specs.size());
        assertEquals(new FilterSpec("Images", "*.png;*.jpg"), specs.get(0));
        assertEquals(new FilterSpec("All Files (*.*)", "*.*"), specs.get(1));

        assertTrue(WindowsNativeFileDialog.isUserCancelledHResult(WindowsNativeFileDialog.HRESULT_ERROR_CANCELLED));
        assertFalse(WindowsNativeFileDialog.isUserCancelledHResult(0));
        assertFalse(WindowsNativeFileDialog.isUserCancelledHResult(0x80004005));
    }

    @Test
    @DisplayName("5. Linux 桌面环境探测与 zenity / kdialog 命令构造完全符合原生规范")
    void linuxBackendOrderAndCommandBuilders(@TempDir Path tempDir) {
        // GNOME 优先 zenity，KDE 优先 kdialog
        assertEquals(LinuxBackend.ZENITY,
                LinuxNativeFileDialog.resolveBackendOrder("ubuntu:GNOME", "ubuntu", null, Mode.OPEN_FILE).getFirst());
        assertEquals(LinuxBackend.KDIALOG,
                LinuxNativeFileDialog.resolveBackendOrder("KDE", "plasma", "true", Mode.OPEN_FILE).getFirst());
        assertEquals(LinuxBackend.KDIALOG,
                LinuxNativeFileDialog.resolveBackendOrder("LXQt", "lxqt", null, Mode.OPEN_DIRECTORY).getFirst());
        // 多文件夹选择优先支持 --directory --multiple 的 zenity
        assertEquals(LinuxBackend.ZENITY,
                LinuxNativeFileDialog.resolveBackendOrder("KDE", "plasma", "true", Mode.OPEN_DIRECTORIES).getFirst());

        // Zenity 打开文件（目录末尾补 / 确保进入目录内部）
        Request openFilesReq = NativeFileChooser.builder(Mode.OPEN_FILES)
                .title("上传文件")
                .initialDirectory(tempDir.toFile())
                .filter("ZIP (*.zip)", "zip")
                .build();
        List<String> zenityCmd = LinuxNativeFileDialog.buildZenityCommand("/usr/bin/zenity", openFilesReq);
        assertTrue(zenityCmd.contains("--file-selection"));
        assertTrue(zenityCmd.contains("--multiple"));
        assertTrue(zenityCmd.contains("--separator=\n"));
        assertTrue(zenityCmd.contains("--title=上传文件"));
        assertTrue(zenityCmd.stream().anyMatch(a -> a.startsWith("--filename=") && a.endsWith("/")));
        assertTrue(zenityCmd.contains("--file-filter=ZIP (*.zip) | *.zip *.ZIP"));
        assertTrue(zenityCmd.contains("--file-filter=All files | *"));

        // Zenity 保存文件
        Request saveReq = NativeFileChooser.builder(Mode.SAVE_FILE)
                .title("导出配置")
                .initialDirectory(tempDir.toFile())
                .defaultFileName("backup.zip")
                .filter("ZIP (*.zip)", "zip")
                .build();
        List<String> zenitySaveCmd = LinuxNativeFileDialog.buildZenityCommand("/usr/bin/zenity", saveReq);
        assertTrue(zenitySaveCmd.contains("--save"));
        assertTrue(zenitySaveCmd.contains("--confirm-overwrite"));
        assertTrue(zenitySaveCmd.contains("--filename=" + tempDir.resolve("backup.zip").toAbsolutePath()));

        // KDialog 打开目录与多文件
        Request openDirReq = NativeFileChooser.builder(Mode.OPEN_DIRECTORY)
                .title("选择目录")
                .initialDirectory(tempDir.toFile())
                .build();
        List<String> kdialogDirCmd = LinuxNativeFileDialog.buildKDialogCommand("/usr/bin/kdialog", openDirReq);
        assertTrue(kdialogDirCmd.contains("--getexistingdirectory"));
        assertTrue(kdialogDirCmd.contains(tempDir.toAbsolutePath().toString()));

        List<String> kdialogMultiCmd = LinuxNativeFileDialog.buildKDialogCommand("/usr/bin/kdialog", openFilesReq);
        assertTrue(kdialogMultiCmd.contains("--getopenfilename"));
        assertTrue(kdialogMultiCmd.contains("--multiple"));
        assertTrue(kdialogMultiCmd.contains("--separate-output"));
        assertTrue(kdialogMultiCmd.contains("*.zip|ZIP (*.zip)\n*|All files"));

        // 输出行解析兼容含空格路径与 CRLF
        List<File> parsed = LinuxNativeFileDialog.parseOutputLines("/tmp/my key/id_rsa\r\n/tmp/second file.pem\n\n");
        assertEquals(2, parsed.size());
        assertEquals(new File("/tmp/my key/id_rsa"), parsed.get(0));
        assertEquals(new File("/tmp/second file.pem"), parsed.get(1));
    }

    @Test
    @DisplayName("6. 无头模式下调用 NativeFileChooser 不抛出异常且安全返回空集合")
    void headlessInvocationReturnsEmptySafely() {
        if (!GraphicsEnvironment.isHeadless()) {
            return;
        }
        assertTrue(NativeFileChooser.openFile(null, "Test", null).isEmpty());
        assertTrue(NativeFileChooser.openDirectory(null, "Test", null).isEmpty());
        assertTrue(NativeFileChooser.saveFile(null, "Test", null, "a.json").isEmpty());
    }

    @Test
    @DisplayName("7. 架构防回潮门禁：业务 UI 与 SFTP 层禁止直接 new JFileChooser，统一走 NativeFileChooser")
    void uiAndSshLayersMustUseNativeFileChooserInsteadOfDirectJFileChooser() throws IOException {
        Path mainJavaRoot = Path.of("src/main/java/com/jgl/bovinishell");
        Set<String> allowedFallbackClasses = Set.of(
                "NativeFileChooser.java",
                "ImageHoverPreviewSupport.java"
        );
        List<String> violations = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(mainJavaRoot)) {
            stream.filter(p -> p.toString().endsWith(".java")).forEach(path -> {
                String fileName = path.getFileName().toString();
                if (allowedFallbackClasses.contains(fileName)) {
                    return;
                }
                try {
                    List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
                    for (int i = 0; i < lines.size(); i++) {
                        String trimmed = lines.get(i).trim();
                        if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) {
                            continue;
                        }
                        if (trimmed.contains("new JFileChooser(")) {
                            violations.add(path + ":" + (i + 1) + " -> use NativeFileChooser instead of new JFileChooser");
                        }
                    }
                } catch (IOException e) {
                    violations.add("Failed to read " + path + ": " + e.getMessage());
                }
            });
        }
        assertTrue(violations.isEmpty(),
                "Direct JFileChooser instantiation found in business code:\n" + String.join("\n", violations));
    }
}
