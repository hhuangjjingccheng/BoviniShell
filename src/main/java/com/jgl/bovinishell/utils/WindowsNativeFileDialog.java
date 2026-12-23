package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.utils.NativeFileChooser.BackendResult;
import com.jgl.bovinishell.utils.NativeFileChooser.FileFilter;
import com.jgl.bovinishell.utils.NativeFileChooser.Request;
import com.sun.jna.Function;
import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Window;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/**
 * Windows 10/11 原生文件资源管理器 COM 桥接器 ({@code WindowsNativeFileDialog})。
 * <p>
 * 基于 JNA 直接调用 Windows Vista+ 现代公共项目对话框 COM 接口：
 * <ul>
 *   <li>{@code IFileOpenDialog}（CLSID {@code DC1C5A9C-E88A-4DDE-A5A1-60F82A20AEF7}）：单文件、多文件、
 *       原生文件夹 ({@code FOS_PICKFOLDERS}) 及多文件夹选择；</li>
 *   <li>{@code IFileSaveDialog}（CLSID {@code C0B4E2F3-BA21-4773-8DBA-335EC946EB8B}）：原生文件另存为对话框；</li>
 *   <li>在独立 COM STA 平台线程中执行，配合 Swing {@code SecondaryLoop} 实现父窗口 {@code HWND} 模态与零 UI 卡顿。</li>
 * </ul>
 */
final class WindowsNativeFileDialog {
    private static final Logger log = LoggerFactory.getLogger(WindowsNativeFileDialog.class);

    static final String CLSID_FILE_OPEN_DIALOG = "{DC1C5A9C-E88A-4DDE-A5A1-60F82A20AEF7}";
    static final String CLSID_FILE_SAVE_DIALOG = "{C0B4E2F3-BA21-4773-8DBA-335EC946EB8B}";
    static final String IID_IFILE_OPEN_DIALOG = "{D57C7288-D4AD-4768-BE02-9D969532D960}";
    static final String IID_IFILE_SAVE_DIALOG = "{84BCCD23-5FDE-4CDB-AEA4-AF64B83D78AB}";
    static final String IID_ISHELL_ITEM = "{43826D1E-E718-42EE-BC55-A1E261C37BFE}";

    private static final int CLSCTX_INPROC_SERVER = 0x1;
    private static final int COINIT_APARTMENTTHREADED = 0x2;
    private static final int COINIT_DISABLE_OLE1DDE = 0x4;

    private static final int S_OK = 0;
    private static final int S_FALSE = 1;
    static final int HRESULT_ERROR_CANCELLED = 0x800704C7;
    private static final int SIGDN_FILESYSPATH = 0x80058000;

    // _FILEOPENDIALOGOPTIONS
    static final int FOS_OVERWRITEPROMPT = 0x00000002;
    static final int FOS_NOCHANGEDIR = 0x00000008;
    static final int FOS_PICKFOLDERS = 0x00000020;
    static final int FOS_FORCEFILESYSTEM = 0x00000040;
    static final int FOS_ALLOWMULTISELECT = 0x00000200;
    static final int FOS_PATHMUSTEXIST = 0x00000800;
    static final int FOS_FILEMUSTEXIST = 0x00001000;
    static final int FOS_FORCESHOWHIDDEN = 0x10000000;

    // IUnknown / IModalWindow / IFileDialog / IFileOpenDialog vtable 索引（严格对应 shobjidl_core.h）
    private static final int VTBL_RELEASE = 2;
    private static final int VTBL_SHOW = 3;
    private static final int VTBL_SET_FILE_TYPES = 4;
    private static final int VTBL_SET_FILE_TYPE_INDEX = 5;
    private static final int VTBL_SET_OPTIONS = 9;
    private static final int VTBL_GET_OPTIONS = 10;
    private static final int VTBL_SET_FOLDER = 12;
    private static final int VTBL_SET_FILE_NAME = 15;
    private static final int VTBL_SET_TITLE = 17;
    private static final int VTBL_GET_RESULT = 20;
    private static final int VTBL_SET_DEFAULT_EXTENSION = 22;
    private static final int VTBL_GET_RESULTS = 27;

    // IShellItem / IShellItemArray vtable 索引
    private static final int VTBL_SHELL_ITEM_GET_DISPLAY_NAME = 6;
    private static final int VTBL_SHELL_ITEM_ARRAY_GET_COUNT = 7;
    private static final int VTBL_SHELL_ITEM_ARRAY_GET_ITEM_AT = 8;

    private WindowsNativeFileDialog() {
    }

    /**
     * Windows {@code COMDLG_FILTERSPEC} 过滤器描述符。
     */
    record FilterSpec(String name, String pattern) {
    }

    private interface Ole32 extends Library {
        int CoInitializeEx(Pointer pvReserved, int dwCoInit);

        void CoUninitialize();

        int CoCreateInstance(Pointer rclsid, Pointer pUnkOuter, int dwClsContext, Pointer riid, PointerByReference ppv);

        void CoTaskMemFree(Pointer pv);

        int CLSIDFromString(WString lpsz, Pointer pclsid);
    }

    private interface Shell32 extends Library {
        int SHCreateItemFromParsingName(WString pszPath, Pointer pbc, Pointer riid, PointerByReference ppv);
    }

    private interface Kernel32 extends Library {
        Pointer LoadLibraryW(WString lpLibFileName);

        Pointer GetProcAddress(Pointer hModule, Pointer lpProcName);
    }

    private static final int UXTHEME_ORDINAL_SET_PREFERRED_APP_MODE = 135;
    private static final int UXTHEME_ORDINAL_FLUSH_MENU_THEMES = 136;
    private static final int PREFERRED_APP_MODE_FORCE_DARK = 2;
    private static final int PREFERRED_APP_MODE_FORCE_LIGHT = 3;

    /**
     * 打开 Windows 原生文件资源管理器对话框。
     */
    static BackendResult show(Window owner, Request request) {
        if (!WindowsWindowUtils.isWindows()) {
            return BackendResult.unavailable();
        }
        Pointer hwndOwner = resolveOwnerHwnd(owner);
        // Windows 原生 Show(hwndOwner) 会通过 Win32 原生禁用父窗口，因此无需 AWT 侧再次 disableOwner
        return NativeFileChooser.runBlockingNativeDialog(
                owner,
                false,
                "win-native-file-dialog",
                () -> showOnStaThread(hwndOwner, request)
        );
    }

    /**
     * 计算 COM {@code FILEOPENDIALOGOPTIONS} 位标志（纯函数，便于跨平台单测）。
     */
    static int computeOptionsFlags(int existingOptions, Request request) {
        int opts = existingOptions | FOS_FORCEFILESYSTEM | FOS_NOCHANGEDIR | FOS_PATHMUSTEXIST;
        if (request.showHidden()) {
            opts |= FOS_FORCESHOWHIDDEN;
        }
        if (request.mode().isSaveMode()) {
            opts |= FOS_OVERWRITEPROMPT;
        } else {
            opts |= FOS_FILEMUSTEXIST;
            if (request.mode().isDirectoryMode()) {
                opts |= FOS_PICKFOLDERS;
            }
            if (request.mode().isMultiSelect()) {
                opts |= FOS_ALLOWMULTISELECT;
            }
        }
        return opts;
    }

    /**
     * 判断 HRESULT 是否代表用户点击了取消或关闭按钮。
     */
    static boolean isUserCancelledHResult(int hr) {
        return hr == HRESULT_ERROR_CANCELLED;
    }

    /**
     * 构造 Windows {@code COMDLG_FILTERSPEC} 列表（自动附加 {@code All Files (*.*)} 兜底项）。
     */
    static List<FilterSpec> buildFilterSpecs(List<FileFilter> filters) {
        if (filters == null || filters.isEmpty()) {
            return List.of();
        }
        List<FilterSpec> specs = new ArrayList<>();
        for (FileFilter f : filters) {
            if (f == null || f.isEmpty()) {
                continue;
            }
            StringJoiner sj = new StringJoiner(";");
            for (String ext : f.extensions()) {
                sj.add("*." + ext);
            }
            String pattern = sj.toString();
            String label = f.description().isBlank() ? pattern : f.description();
            specs.add(new FilterSpec(label, pattern));
        }
        if (!specs.isEmpty()) {
            specs.add(new FilterSpec("All Files (*.*)", "*.*"));
        }
        return specs;
    }

    /**
     * 提取保存对话框的默认扩展名（取首个过滤器的首个扩展名）。
     */
    static String resolveDefaultExtension(Request request) {
        if (!request.mode().isSaveMode() || request.filters().isEmpty()) {
            return null;
        }
        FileFilter primary = request.filters().getFirst();
        if (primary == null || primary.isEmpty()) {
            return null;
        }
        return primary.extensions().getFirst();
    }

    private static BackendResult showOnStaThread(Pointer hwndOwner, Request request) {
        syncWindowsExplorerTheme(ThemeUtils.isDark());
        Ole32 ole32;
        Shell32 shell32;
        try {
            ole32 = Native.load("ole32", Ole32.class);
            shell32 = Native.load("shell32", Shell32.class);
        } catch (Throwable t) {
            log.warn("加载 Windows ole32/shell32 原生库失败: {}", t.getMessage());
            return BackendResult.unavailable();
        }

        int coInitHr = ole32.CoInitializeEx(Pointer.NULL, COINIT_APARTMENTTHREADED | COINIT_DISABLE_OLE1DDE);
        boolean shouldUninit = (coInitHr == S_OK || coInitHr == S_FALSE);
        if (coInitHr < 0) {
            log.warn("Windows COM STA 初始化失败: hr=0x{}", Integer.toHexString(coInitHr));
            return BackendResult.unavailable();
        }

        Pointer dialogPtr = null;
        List<Memory> pinnedBuffers = new ArrayList<>();
        try {
            boolean isSave = request.mode().isSaveMode();
            Memory clsid = parseGuid(ole32, isSave ? CLSID_FILE_SAVE_DIALOG : CLSID_FILE_OPEN_DIALOG);
            Memory iid = parseGuid(ole32, isSave ? IID_IFILE_SAVE_DIALOG : IID_IFILE_OPEN_DIALOG);
            if (clsid == null || iid == null) {
                return BackendResult.unavailable();
            }

            PointerByReference dlgRef = new PointerByReference();
            int hr = ole32.CoCreateInstance(clsid, Pointer.NULL, CLSCTX_INPROC_SERVER, iid, dlgRef);
            if (hr < 0 || dlgRef.getValue() == null) {
                log.warn("CoCreateInstance 创建 Windows 原生文件对话框失败: hr=0x{}", Integer.toHexString(hr));
                return BackendResult.unavailable();
            }
            dialogPtr = dlgRef.getValue();

            // 1. 配置选项标志
            IntByReference optsRef = new IntByReference();
            if (invokeComInt(dialogPtr, VTBL_GET_OPTIONS, optsRef) >= 0) {
                int newOpts = computeOptionsFlags(optsRef.getValue(), request);
                invokeComInt(dialogPtr, VTBL_SET_OPTIONS, newOpts);
            }

            // 2. 配置窗口标题
            String title = NativeFileChooser.cleanTitle(request.title());
            if (!title.isBlank()) {
                invokeComInt(dialogPtr, VTBL_SET_TITLE, new WString(title));
            }

            // 3. 配置初始目录
            File startDir = NativeFileChooser.sanitizeInitialDirectory(request.initialDirectory());
            if (startDir != null) {
                setDialogFolder(ole32, shell32, dialogPtr, startDir);
            }

            // 4. 配置保存默认文件名与默认扩展名
            if (isSave && !request.defaultFileName().isBlank()) {
                invokeComInt(dialogPtr, VTBL_SET_FILE_NAME, new WString(request.defaultFileName()));
            }
            String defaultExt = resolveDefaultExtension(request);
            if (defaultExt != null && !defaultExt.isBlank()) {
                invokeComInt(dialogPtr, VTBL_SET_DEFAULT_EXTENSION, new WString(defaultExt));
            }

            // 5. 配置文件类型过滤器（注意：FOS_PICKFOLDERS 模式下严禁调用 SetFileTypes）
            if (!request.mode().isDirectoryMode() && !request.filters().isEmpty()) {
                List<FilterSpec> specs = buildFilterSpecs(request.filters());
                if (!specs.isEmpty()) {
                    Memory filterArray = allocateFilterSpecArray(specs, pinnedBuffers);
                    pinnedBuffers.add(filterArray);
                    int filterHr = invokeComInt(dialogPtr, VTBL_SET_FILE_TYPES, specs.size(), filterArray);
                    if (filterHr >= 0) {
                        invokeComInt(dialogPtr, VTBL_SET_FILE_TYPE_INDEX, 1);
                    }
                }
            }

            // 6. 展示原生资源管理器对话框
            int showHr = invokeComInt(dialogPtr, VTBL_SHOW, hwndOwner != null ? hwndOwner : Pointer.NULL);
            if (isUserCancelledHResult(showHr)) {
                return BackendResult.cancelled();
            }
            if (showHr < 0) {
                log.warn("Windows 原生文件对话框 Show 返回失败: hr=0x{}", Integer.toHexString(showHr));
                return BackendResult.unavailable();
            }

            // 7. 读取单选或多选结果
            List<File> selected = (!isSave && request.mode().isMultiSelect())
                    ? readMultiResults(ole32, dialogPtr)
                    : readSingleResult(ole32, dialogPtr);
            return selected.isEmpty() ? BackendResult.cancelled() : BackendResult.selected(selected);
        } finally {
            releaseComObject(dialogPtr);
            pinnedBuffers.clear();
            if (shouldUninit) {
                ole32.CoUninitialize();
            }
        }
    }

    private static void setDialogFolder(Ole32 ole32, Shell32 shell32, Pointer dialogPtr, File dir) {
        Memory iidShellItem = parseGuid(ole32, IID_ISHELL_ITEM);
        if (iidShellItem == null) {
            return;
        }
        PointerByReference itemRef = new PointerByReference();
        int hr = shell32.SHCreateItemFromParsingName(
                new WString(dir.getAbsolutePath()),
                Pointer.NULL,
                iidShellItem,
                itemRef
        );
        Pointer shellItem = itemRef.getValue();
        if (hr >= 0 && shellItem != null) {
            try {
                invokeComInt(dialogPtr, VTBL_SET_FOLDER, shellItem);
            } finally {
                releaseComObject(shellItem);
            }
        }
    }

    private static List<File> readSingleResult(Ole32 ole32, Pointer dialogPtr) {
        PointerByReference itemRef = new PointerByReference();
        int hr = invokeComInt(dialogPtr, VTBL_GET_RESULT, itemRef);
        Pointer shellItem = itemRef.getValue();
        if (hr < 0 || shellItem == null) {
            return List.of();
        }
        try {
            String path = extractShellItemPath(ole32, shellItem);
            return (path != null && !path.isBlank()) ? List.of(new File(path)) : List.of();
        } finally {
            releaseComObject(shellItem);
        }
    }

    private static List<File> readMultiResults(Ole32 ole32, Pointer dialogPtr) {
        PointerByReference arrayRef = new PointerByReference();
        int hr = invokeComInt(dialogPtr, VTBL_GET_RESULTS, arrayRef);
        Pointer arrayPtr = arrayRef.getValue();
        if (hr < 0 || arrayPtr == null) {
            return List.of();
        }
        List<File> result = new ArrayList<>();
        try {
            IntByReference countRef = new IntByReference();
            if (invokeComInt(arrayPtr, VTBL_SHELL_ITEM_ARRAY_GET_COUNT, countRef) < 0) {
                return List.of();
            }
            int count = countRef.getValue();
            for (int i = 0; i < count; i++) {
                PointerByReference itemRef = new PointerByReference();
                if (invokeComInt(arrayPtr, VTBL_SHELL_ITEM_ARRAY_GET_ITEM_AT, i, itemRef) >= 0) {
                    Pointer itemPtr = itemRef.getValue();
                    if (itemPtr != null) {
                        try {
                            String path = extractShellItemPath(ole32, itemPtr);
                            if (path != null && !path.isBlank()) {
                                result.add(new File(path));
                            }
                        } finally {
                            releaseComObject(itemPtr);
                        }
                    }
                }
            }
        } finally {
            releaseComObject(arrayPtr);
        }
        return result;
    }

    private static String extractShellItemPath(Ole32 ole32, Pointer shellItem) {
        PointerByReference pathPtrRef = new PointerByReference();
        int hr = invokeComInt(shellItem, VTBL_SHELL_ITEM_GET_DISPLAY_NAME, SIGDN_FILESYSPATH, pathPtrRef);
        Pointer wideStrPtr = pathPtrRef.getValue();
        if (hr < 0 || wideStrPtr == null) {
            return null;
        }
        try {
            return wideStrPtr.getWideString(0);
        } finally {
            ole32.CoTaskMemFree(wideStrPtr);
        }
    }

    private static Memory parseGuid(Ole32 ole32, String guidText) {
        Memory mem = new Memory(16);
        int hr = ole32.CLSIDFromString(new WString(guidText), mem);
        return hr >= 0 ? mem : null;
    }

    private static Memory allocateFilterSpecArray(List<FilterSpec> specs, List<Memory> pinnedBuffers) {
        long ptrSize = Native.POINTER_SIZE;
        Memory arrayMem = new Memory((long) specs.size() * 2L * ptrSize);
        for (int i = 0; i < specs.size(); i++) {
            FilterSpec spec = specs.get(i);
            Memory nameBuf = allocWideString(spec.name());
            Memory patternBuf = allocWideString(spec.pattern());
            pinnedBuffers.add(nameBuf);
            pinnedBuffers.add(patternBuf);
            long entryOffset = (long) i * 2L * ptrSize;
            arrayMem.setPointer(entryOffset, nameBuf);
            arrayMem.setPointer(entryOffset + ptrSize, patternBuf);
        }
        return arrayMem;
    }

    private static Memory allocWideString(String text) {
        String safe = text != null ? text : "";
        Memory mem = new Memory((long) (safe.length() + 1) * Native.WCHAR_SIZE);
        mem.setWideString(0, safe);
        return mem;
    }

    private static int invokeComInt(Pointer comObject, int vtableIndex, Object... args) {
        Pointer vtable = comObject.getPointer(0);
        Pointer fnPtr = vtable.getPointer((long) vtableIndex * Native.POINTER_SIZE);
        Function fn = Function.getFunction(fnPtr, Function.ALT_CONVENTION);
        Object[] fullArgs = new Object[args.length + 1];
        fullArgs[0] = comObject;
        System.arraycopy(args, 0, fullArgs, 1, args.length);
        return fn.invokeInt(fullArgs);
    }

    private static void releaseComObject(Pointer comObject) {
        if (comObject == null) {
            return;
        }
        try {
            invokeComInt(comObject, VTBL_RELEASE);
        } catch (Throwable t) {
            log.trace("释放 COM 对象异常: {}", t.getMessage());
        }
    }

    /**
     * 通过 Windows 10 (1903+) / Windows 11 {@code uxtheme.dll} 同步当前进程深浅主题模式，
     * 使系统原生资源管理器 {@code IFileOpenDialog}/{@code IFileSaveDialog} 与 BoviniShell 深浅主题保持一致。
     */
    private static void syncWindowsExplorerTheme(boolean dark) {
        try {
            Kernel32 kernel32 = Native.load("kernel32", Kernel32.class);
            Pointer uxtheme = kernel32.LoadLibraryW(new WString("uxtheme.dll"));
            if (uxtheme == null) {
                return;
            }
            Pointer setPreferredAppModePtr = kernel32.GetProcAddress(
                    uxtheme, Pointer.createConstant(UXTHEME_ORDINAL_SET_PREFERRED_APP_MODE));
            if (setPreferredAppModePtr != null) {
                Function setPreferredAppMode = Function.getFunction(setPreferredAppModePtr, Function.ALT_CONVENTION);
                setPreferredAppMode.invokeInt(new Object[]{
                        dark ? PREFERRED_APP_MODE_FORCE_DARK : PREFERRED_APP_MODE_FORCE_LIGHT
                });
            }
            Pointer flushMenuThemesPtr = kernel32.GetProcAddress(
                    uxtheme, Pointer.createConstant(UXTHEME_ORDINAL_FLUSH_MENU_THEMES));
            if (flushMenuThemesPtr != null) {
                Function flushMenuThemes = Function.getFunction(flushMenuThemesPtr, Function.ALT_CONVENTION);
                flushMenuThemes.invokeVoid(new Object[0]);
            }
        } catch (Throwable t) {
            log.trace("同步 Windows 资源管理器深浅主题跳过: {}", t.getMessage());
        }
    }

    private static Pointer resolveOwnerHwnd(Window owner) {
        if (owner == null || !owner.isDisplayable()) {
            return Pointer.NULL;
        }
        try {
            Pointer ptr = Native.getWindowPointer(owner);
            return ptr != null ? ptr : Pointer.NULL;
        } catch (Throwable t) {
            log.trace("解析 Windows 父窗口 HWND 异常: {}", t.getMessage());
            return Pointer.NULL;
        }
    }
}
