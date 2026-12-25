package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.ui.FlatPopupMenuUI;
import com.formdev.flatlaf.ui.FlatStylingSupport;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.TopBarSearchPopup;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.FileChooserScrollSupport;
import com.jgl.bovinishell.ui.transfer.FolderTransferDetailDialog;
import com.jgl.bovinishell.ui.transfer.TransferProgressPopup;
import com.jgl.bovinishell.utils.MacWindowUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.*;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.awt.event.*;
import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.plaf.UIResource;

/**
 * 全局弹框分类治理与「弹框背景壁纸 ({@link AreaType#DIALOG})」统一渲染引擎。
 * <p>
 * 架构职责：
 * <ol>
 *   <li><b>五级弹框标准分类体系 ({@link PopupCategory})</b>：将全应用所有弹框统一收口为五大类：
 *     <ul>
 *       <li>{@link PopupCategory#MODAL_WINDOW}：核心业务模态窗口（{@link SettingsDialog}、{@link NewSessionDialog}、{@link AboutDialog}、{@link FilePermissionDialog}、{@link SftpBatchDeleteDialog}、{@link FolderTransferDetailDialog}、{@link ExceptionDialog}）；</li>
 *       <li>{@link PopupCategory#FLOATING_POPOVER}：复合悬浮卡片浮窗（{@link TransferProgressPopup}、历史命令检索浮窗、{@link com.jgl.bovinishell.ui.components.DropdownSelectButton} 下拉卡片）；</li>
 *       <li>{@link PopupCategory#CONTEXT_MENU}：上下文菜单与操作下拉菜单（顶栏主菜单、项目菜单、SFTP 上传下拉菜单、本地/远程文件右键菜单、会话树右键菜单、终端标签页与视口右键菜单、命令编辑器菜单）；</li>
 *       <li>{@link PopupCategory#QUICK_PROMPT}：轻量级交互确认与输入弹框（全应用 {@link JOptionPane} 确认框、输入框、警告框）；</li>
 *       <li>{@link PopupCategory#SYSTEM_CHOOSER}：文件与颜色选择器对话框（{@link JFileChooser}、{@link JColorChooser}）。</li>
 *     </ul>
 *   </li>
 *   <li><b>零侵入全局弹框壁纸渲染</b>：
 *     <ul>
 *       <li>针对 {@link JDialog}（含所有核心业务弹窗与 {@link JOptionPane} 动态弹窗），通过 {@link DialogWallpaperContentPane} 与全局 AWT 窗口钩子统一注入壁纸画布并透明化纯布局容器；</li>
 *       <li>针对 {@link JPopupMenu}（含所有右键菜单与下拉菜单），通过自定义 {@link WallpaperPopupMenuUI} 接管底层圆角背景绘制，自动叠加 {@link AreaType#DIALOG} 壁纸与可读性遮罩；</li>
 *       <li>针对 {@link TransferProgressPopup} 等 {@link JWindow} 浮窗，提供 {@link #paintPopupCardBackground(Graphics2D, int, int, int, boolean)} 统一绘制接口。</li>
 *     </ul>
 *   </li>
 * </ol>
 */
public final class DialogWallpaperSupport {
    private static final Logger log = LoggerFactory.getLogger(DialogWallpaperSupport.class);

    /**
     * 全应用弹框五级标准分类枚举
     */
    public enum PopupCategory {
        /**
         * 一类：核心业务独立窗口 (JDialog) -> AreaType.DIALOG
         */
        MODAL_WINDOW("核心业务模态窗口", "Core Modal & Modeless Dialogs", AreaType.DIALOG),
        /**
         * 二类：复合悬浮交互卡片 (JWindow / 复合 Popover) -> AreaType.FLOATING_POPOVER
         */
        FLOATING_POPOVER("复合悬浮交互浮窗", "Floating Interactive Popovers", AreaType.FLOATING_POPOVER),
        /**
         * 三类：上下文菜单与操作下拉菜单 (JPopupMenu) -> AreaType.POPUP_MENU
         */
        CONTEXT_MENU("上下文与操作菜单", "Context & Action Menus", AreaType.POPUP_MENU),
        /**
         * 四类：轻量级确认与输入提示框 (JOptionPane) -> AreaType.DIALOG
         */
        QUICK_PROMPT("轻量确认与输入弹框", "Quick Confirm & Input Prompts", AreaType.DIALOG),
        /**
         * 五类：系统文件与颜色选择器 (JFileChooser / JColorChooser) -> AreaType.DIALOG
         */
        SYSTEM_CHOOSER("文件与颜色选择器", "File & Color Chooser Dialogs", AreaType.DIALOG);

        private final String zhTitle;
        private final String enTitle;
        private final AreaType areaType;

        PopupCategory(String zhTitle, String enTitle, AreaType areaType) {
            this.zhTitle = zhTitle;
            this.enTitle = enTitle;
            this.areaType = areaType;
        }

        public String getZhTitle() {
            return zhTitle;
        }

        public String getEnTitle() {
            return enTitle;
        }

        public AreaType getAreaType() {
            return areaType;
        }
    }

    /**
     * 弹框架构清单元数据项
     */
    public record DialogCatalogEntry(
            PopupCategory category,
            String componentName,
            String sourceClass,
            String description
    ) {
    }

    private static final List<DialogCatalogEntry> DIALOG_CATALOG = List.of(
            // 一类：核心业务模态窗口 (MODAL_WINDOW)
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "SettingsDialog", "com.jgl.bovinishell.ui.dialog.SettingsDialog", "全局设置中心（外观、区域壁纸、快捷键、终端、Java环境、脚本、导入导出、关于）"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "NewSessionDialog", "com.jgl.bovinishell.ui.dialog.NewSessionDialog", "新建与编辑 SSH / 本地终端会话配置对话框"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "AboutDialog", "com.jgl.bovinishell.ui.dialog.AboutDialog", "关于 BoviniShell 与第三方开源许可证声明窗口"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "FilePermissionDialog", "com.jgl.bovinishell.ui.dialog.FilePermissionDialog", "SFTP 远程文件与目录权限 (rwx/八进制) 修改窗口"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "SftpBatchDeleteDialog", "com.jgl.bovinishell.ui.dialog.SftpBatchDeleteDialog", "SFTP 批量删除确认与文件汇总清单预览窗口"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "FolderTransferDetailDialog", "com.jgl.bovinishell.ui.transfer.FolderTransferDetailDialog", "SFTP 文件夹上传/下载子文件传输详情窗口"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "ExceptionDialog", "com.jgl.bovinishell.ui.dialog.ExceptionDialog", "全局异常捕获与堆栈诊断窗口"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "ServerDetailDialog", "com.jgl.bovinishell.ui.dialog.ServerDetailDialog", "独立顶层资深 SRE 服务器深度诊断窗口"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "KeyEditDialog", "com.jgl.bovinishell.ui.dialog.KeyEditDialog", "SSH 密钥属性可视化编辑弹窗"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "HostKeyMismatchDialog", "com.jgl.bovinishell.ui.dialog.HostKeyMismatchDialog", "SSH 主机公钥校验冲突与安全修复对话框"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "SessionReplayDialog", "com.jgl.bovinishell.ui.dialog.SessionReplayDialog", "会话全景录像回放播放器对话框"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "AiDiagnosticDialog", "com.jgl.bovinishell.ui.dialog.AiDiagnosticDialog", "终端 AI 智能诊断交互弹窗"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "PortForwardDialog", "com.jgl.bovinishell.ui.dialog.PortForwardDialog", "SSH 端口转发隧道配置与实时管理对话框"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "PlaybookStepEditDialog", "com.jgl.bovinishell.ui.dialog.PlaybookStepEditDialog", "运维自动化脚本编排步骤编辑对话框"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "GitCommitDialog", "com.jgl.bovinishell.ui.dialog.GitCommitDialog", "IDEA 风格云端同步 Git 提交信息编辑对话框"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "GitDiffDialog", "com.jgl.bovinishell.ui.dialog.GitDiffDialog", "双栏代码差异对比与冲突分析窗口"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "CloudSyncConflictDialog", "com.jgl.bovinishell.ui.sync.CloudSyncConflictDialog", "云同步多设备冲突手动解决对话框"),
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "LanScannerDialog", "com.jgl.bovinishell.ui.dialog.LanScannerDialog", "Ping Test 局域网快速 Ping 扫描、ARP MAC 解析与端口快扫独立顶层窗口"),

            // 二类：复合悬浮交互卡片 (FLOATING_POPOVER)
            new DialogCatalogEntry(PopupCategory.FLOATING_POPOVER, "TransferProgressPopup", "com.jgl.bovinishell.ui.transfer.TransferProgressPopup", "底栏右侧上传记录/下载记录实时进度悬浮卡片"),
            new DialogCatalogEntry(PopupCategory.FLOATING_POPOVER, "TopBarSearchPopup", "com.jgl.bovinishell.ui.TopBarSearchPopup", "顶栏右上角全局快速搜索项目与会话悬浮卡片"),
            new DialogCatalogEntry(PopupCategory.FLOATING_POPOVER, "TerminalHistoryPopover", "com.jgl.bovinishell.ui.TerminalAreaController", "终端底部快捷栏历史命令搜索与列表选择浮窗"),
            new DialogCatalogEntry(PopupCategory.FLOATING_POPOVER, "DropdownSelectPopover", "com.jgl.bovinishell.ui.components.DropdownSelectButton", "通用圆角下拉选择卡片浮窗"),

            // 三类：上下文菜单与操作下拉菜单 (CONTEXT_MENU)
            new DialogCatalogEntry(PopupCategory.CONTEXT_MENU, "TopBarMainMenu", "com.jgl.bovinishell.ui.TopBarPanel", "顶栏右上角三点主菜单（会话录像、设置、关于、关闭）"),
            new DialogCatalogEntry(PopupCategory.CONTEXT_MENU, "ProjectSelectorAndTabMenu", "com.jgl.bovinishell.ui.TopBarPanel", "顶栏项目分类切换菜单与项目标签右键菜单"),
            new DialogCatalogEntry(PopupCategory.CONTEXT_MENU, "SftpUploadActionMenu", "com.jgl.bovinishell.ssh.SftpBrowserWidget", "SFTP 工具栏上传下拉菜单（上传文件、上传文件夹）"),
            new DialogCatalogEntry(PopupCategory.CONTEXT_MENU, "SftpRemoteContextMenu", "com.jgl.bovinishell.ssh.SftpBrowserWidget", "SFTP 远程服务器文件列表右键上下文菜单"),
            new DialogCatalogEntry(PopupCategory.CONTEXT_MENU, "SftpLocalContextMenu", "com.jgl.bovinishell.ui.LocalFileBrowserWidget", "SFTP 本地文件列表右键上下文菜单（打开、上传、显示、重命名、删除）"),
            new DialogCatalogEntry(PopupCategory.CONTEXT_MENU, "ExplorerSessionContextMenu", "com.jgl.bovinishell.ui.ExplorerPanel", "左侧资源管理器会话树右键菜单"),
            new DialogCatalogEntry(PopupCategory.CONTEXT_MENU, "TerminalTabContextMenu", "com.jgl.bovinishell.model.TerminalTab", "终端标签页右键操作菜单"),
            new DialogCatalogEntry(PopupCategory.CONTEXT_MENU, "TerminalViewportAndQuickBarMenu", "com.jgl.bovinishell.ui.TerminalAreaController", "终端视口右键菜单与快捷命令栏选项菜单"),
            new DialogCatalogEntry(PopupCategory.CONTEXT_MENU, "CommandEditorContextMenu", "com.jgl.bovinishell.ui.CommandEditorPanel", "命令编辑器分类菜单、脚本卡片右键菜单与发送选项菜单"),
            new DialogCatalogEntry(PopupCategory.CONTEXT_MENU, "TransferTaskContextMenu", "com.jgl.bovinishell.ui.transfer.TransferTaskRowPanel", "传输任务条目右键菜单与详情表右键菜单"),

            // 四类：轻量级确认与输入提示框 (QUICK_PROMPT)
            new DialogCatalogEntry(PopupCategory.QUICK_PROMPT, "QuickPromptDialog", "com.jgl.bovinishell.ui.dialog.QuickPromptDialog", "无图标居中对齐的轻量下拉选择与单行文本输入对话框"),
            new DialogCatalogEntry(PopupCategory.QUICK_PROMPT, "JOptionPaneConfirmAndInput", "javax.swing.JOptionPane", "全应用轻量级确认框（退出/删除/重启/导入确认）与单行输入框（新建/重命名文件夹、文件、分类、密钥）"),

            // 五类：文件与颜色选择器 (SYSTEM_CHOOSER)
            new DialogCatalogEntry(PopupCategory.SYSTEM_CHOOSER, "WallpaperAndFileChooser", "com.jgl.bovinishell.ui.components.ImageHoverPreviewSupport", "带右侧实时大图预览的壁纸文件选择器及通用文件/目录/颜色选择器")
    );

    private static final String CLIENT_PROP_INSTALLED = "bovini.dialogWallpaper.installed";
    private static final String CLIENT_PROP_AUTO_TITLEBAR = "bovini.dialogWallpaper.autoTitlebar";
    private static final String CLIENT_PROP_GLASS_MANAGED = "bovini.glass.managed";
    private static final String CLIENT_PROP_ORIG_STYLE = "bovini.glass.origStyle";
    private static final String CLIENT_PROP_ORIG_BG = "bovini.glass.origBg";
    private static final String CLIENT_PROP_ORIG_OPAQUE = "bovini.glass.origOpaque";
    private static final String CLIENT_PROP_ORIG_HEADER_BG = "bovini.glass.origHeaderBg";
    private static final String CLIENT_PROP_ORIG_HEADER_OPAQUE = "bovini.glass.origHeaderOpaque";
    private static final String NULL_STYLE_SENTINEL = "__BOVINI_NULL_STYLE__";

    private static final AtomicBoolean GLOBAL_HOOK_INITIALIZED = new AtomicBoolean(false);
    private static final Set<Component> REGISTERED_COMPONENTS = Collections.newSetFromMap(new WeakHashMap<>());

    private DialogWallpaperSupport() {
    }

    /**
     * 获取全应用弹框分类治理清单。
     */
    public static List<DialogCatalogEntry> getDialogCatalog() {
        return DIALOG_CATALOG;
    }

    /**
     * 按分类筛选弹框架构清单。
     */
    public static List<DialogCatalogEntry> getCatalogByCategory(PopupCategory category) {
        if (category == null) return DIALOG_CATALOG;
        return DIALOG_CATALOG.stream().filter(e -> e.category() == category).toList();
    }

    /**
     * 动态识别任意运行时窗口或弹出组件所属的五级弹框分类。
     */
    public static PopupCategory classifyComponent(Component comp) {
        if (comp instanceof TransferProgressPopup || comp instanceof TopBarSearchPopup) {
            return PopupCategory.FLOATING_POPOVER;
        }
        if (comp instanceof JPopupMenu menu) {
            Component invoker = menu.getInvoker();
            if (invoker != null && invoker.getClass().getName().contains("DropdownSelectButton")) {
                return PopupCategory.FLOATING_POPOVER;
            }
            if (containsChildOfType(menu, JTextField.class) || containsChildOfType(menu, JList.class)) {
                return PopupCategory.FLOATING_POPOVER;
            }
            return PopupCategory.CONTEXT_MENU;
        }
        if (comp instanceof JFileChooser || comp instanceof JColorChooser) {
            return PopupCategory.SYSTEM_CHOOSER;
        }
        if (comp instanceof JOptionPane) {
            return PopupCategory.QUICK_PROMPT;
        }
        if (comp instanceof JDialog dialog) {
            if (containsChildOfType(dialog.getContentPane(), JFileChooser.class)
                    || containsChildOfType(dialog.getContentPane(), JColorChooser.class)) {
                return PopupCategory.SYSTEM_CHOOSER;
            }
            if (containsChildOfType(dialog.getContentPane(), JOptionPane.class)) {
                return PopupCategory.QUICK_PROMPT;
            }
            return PopupCategory.MODAL_WINDOW;
        }
        return PopupCategory.MODAL_WINDOW;
    }

    private static boolean containsChildOfType(Container root, Class<?> targetType) {
        if (root == null) return false;
        if (targetType.isInstance(root)) return true;
        for (Component c : root.getComponents()) {
            if (targetType.isInstance(c)) return true;
            if (c instanceof Container child && containsChildOfType(child, targetType)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 初始化全局弹框壁纸监听钩子（自动拦截所有打开的 JDialog，包含 JOptionPane 与 JFileChooser 弹窗）。
     */
    public static void initGlobalSupport() {
        if (GLOBAL_HOOK_INITIALIZED.compareAndSet(false, true)) {
            try {
                Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
                    if (event instanceof HierarchyEvent he) {
                        if ((he.getChangeFlags() & HierarchyEvent.DISPLAYABILITY_CHANGED) != 0
                                && he.getComponent() instanceof JDialog dialog
                                && dialog.isDisplayable()) {
                            install(dialog);
                        }
                    } else if (event instanceof WindowEvent we) {
                        if (we.getID() == WindowEvent.WINDOW_OPENED && we.getWindow() instanceof JDialog dialog) {
                            install(dialog);
                        }
                    }
                }, AWTEvent.WINDOW_EVENT_MASK | AWTEvent.HIERARCHY_EVENT_MASK);
            } catch (Exception e) {
                log.trace("安装全局 AWT 窗口壁纸监听器异常: {}", e.getMessage());
            }
        }
    }

    /**
     * 为指定独立顶层窗口 ({@link JFrame}) 挂载「弹框背景壁纸 ({@link AreaType#DIALOG})」渲染画布、
     * 沉浸式无黑边标题栏与方案 A 微透水晶玻璃样式，同时保持窗口完全独立于主窗口操作。
     */
    public static void install(JFrame frame) {
        if (frame == null) return;
        JRootPane rootPane = frame.getRootPane();
        if (rootPane == null) return;

        MacWindowUtils.applyStandaloneWindowTrafficLights(frame, DialogTitleBarPanel.DEFAULT_HEIGHT);
        wrapContentPaneWithWallpaper(frame);

        Container contentPane = frame.getContentPane();
        syncContainerOpacityForWallpaper(contentPane);

        rootPane.revalidate();
        if (frame.isDisplayable() || frame.getWidth() > 0) {
            frame.validate();
            frame.repaint();
        }

        if (!Boolean.TRUE.equals(rootPane.getClientProperty(CLIENT_PROP_INSTALLED))) {
            rootPane.putClientProperty(CLIENT_PROP_INSTALLED, Boolean.TRUE);
            AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.DIALOG);
            Runnable listener = () -> {
                syncContainerOpacityForWallpaper(frame.getContentPane());
                frame.repaint();
            };
            renderer.addChangeListener(listener);
            frame.addWindowListener(new WindowAdapter() {
                @Override
                public void windowOpened(WindowEvent e) {
                    syncContainerOpacityForWallpaper(frame.getContentPane());
                    frame.repaint();
                }

                @Override
                public void windowClosed(WindowEvent e) {
                    renderer.removeChangeListener(listener);
                }
            });
        }
    }

    private static void wrapContentPaneWithWallpaper(RootPaneContainer container) {
        if (!(container.getContentPane() instanceof DialogWallpaperContentPane)) {
            Container oldContent = container.getContentPane();
            LayoutManager oldLayout = oldContent.getLayout();
            Color oldBg = oldContent.getBackground();
            Rectangle oldBounds = oldContent.getBounds();
            Dimension oldPrefSize = oldContent.isPreferredSizeSet() ? oldContent.getPreferredSize() : null;

            LayoutManager newLayout;
            if (oldLayout instanceof BorderLayout bl) {
                newLayout = new BorderLayout(bl.getHgap(), bl.getVgap());
            } else if (oldLayout != null && !(oldLayout instanceof BoxLayout)) {
                newLayout = oldLayout;
            } else {
                newLayout = new BorderLayout();
            }

            DialogWallpaperContentPane wpPane = new DialogWallpaperContentPane(newLayout);
            wpPane.setBackground(oldBg != null ? oldBg : ThemeUtils.getCardBackgroundColor());
            if (oldBounds.width > 0 && oldBounds.height > 0) {
                wpPane.setBounds(oldBounds);
            }
            if (oldPrefSize != null) {
                wpPane.setPreferredSize(oldPrefSize);
            }
            if (oldContent instanceof JComponent jc && jc.getBorder() != null) {
                wpPane.setBorder(jc.getBorder());
            }

            Component[] children = oldContent.getComponents();
            if (oldLayout instanceof BorderLayout bl) {
                Component north = bl.getLayoutComponent(BorderLayout.NORTH);
                Component south = bl.getLayoutComponent(BorderLayout.SOUTH);
                Component west = bl.getLayoutComponent(BorderLayout.WEST);
                Component east = bl.getLayoutComponent(BorderLayout.EAST);
                Component center = bl.getLayoutComponent(BorderLayout.CENTER);
                for (Component c : children) {
                    oldContent.remove(c);
                    if (c == north) wpPane.add(c, BorderLayout.NORTH);
                    else if (c == south) wpPane.add(c, BorderLayout.SOUTH);
                    else if (c == west) wpPane.add(c, BorderLayout.WEST);
                    else if (c == east) wpPane.add(c, BorderLayout.EAST);
                    else if (c == center) wpPane.add(c, BorderLayout.CENTER);
                    else wpPane.add(c);
                }
            } else {
                for (Component c : children) {
                    oldContent.remove(c);
                    wpPane.add(c);
                }
            }
            container.setContentPane(wpPane);
        }
    }

    /**
     * 为指定 JDialog 挂载「弹框背景壁纸 ({@link AreaType#DIALOG})」渲染画布、沉浸式无黑边标题栏与方案 A 微透水晶玻璃样式。
     */
    public static void install(JDialog dialog) {
        if (dialog == null) return;
        JRootPane rootPane = dialog.getRootPane();
        if (rootPane == null) return;

        // 1. 统一启用 macOS 沉浸式全窗口内容与红绿灯对齐，彻底消除原生深黑标题栏色带
        MacWindowUtils.applyDialogTrafficLights(dialog, DialogTitleBarPanel.DEFAULT_HEIGHT);
        wrapContentPaneWithWallpaper(dialog);

        // 2. 若弹窗尚未挂载 DialogTitleBarPanel（如 JOptionPane 输入/确认弹窗），自动注入沉浸式透明标题栏
        Container contentPane = dialog.getContentPane();
        if (!dialog.isUndecorated()
                && !containsChildOfType(contentPane, DialogTitleBarPanel.class)
                && contentPane.getLayout() instanceof BorderLayout bl) {
            DialogTitleBarPanel titleBar = new DialogTitleBarPanel(dialog, dialog.getTitle());
            dialog.addPropertyChangeListener("title", evt -> titleBar.setTitleText(dialog.getTitle()));
            Component existingNorth = bl.getLayoutComponent(BorderLayout.NORTH);
            if (existingNorth == null) {
                contentPane.add(titleBar, BorderLayout.NORTH);
            } else {
                contentPane.remove(existingNorth);
                JPanel northStack = new JPanel(new BorderLayout());
                northStack.setOpaque(false);
                northStack.add(titleBar, BorderLayout.NORTH);
                northStack.add(existingNorth, BorderLayout.CENTER);
                contentPane.add(northStack, BorderLayout.NORTH);
            }
            if (!Boolean.TRUE.equals(rootPane.getClientProperty(CLIENT_PROP_AUTO_TITLEBAR))) {
                rootPane.putClientProperty(CLIENT_PROP_AUTO_TITLEBAR, Boolean.TRUE);
                if (containsChildOfType(contentPane, JOptionPane.class)
                        || containsChildOfType(contentPane, JColorChooser.class)
                        || containsChildOfType(contentPane, JFileChooser.class)
                        || dialog.getWidth() <= 150
                        || dialog.getHeight() <= 100) {
                    dialog.pack();
                    Window owner = dialog.getOwner();
                    if (owner != null && owner.isShowing()) {
                        dialog.setLocationRelativeTo(owner);
                    }
                } else if (dialog.getHeight() > 0) {
                    dialog.setSize(dialog.getWidth(), dialog.getHeight() + DialogTitleBarPanel.DEFAULT_HEIGHT);
                }
            }
        }

        // 3. 根据当前是否配置了弹框壁纸，同步内部布局面板与控件的「方案 A：微透水晶玻璃风」质感
        syncContainerOpacityForWallpaper(contentPane);

        // 3.5 若弹窗包含文件/文件夹选择器 (JFileChooser)，全局挂载水平滚动速度控制（默认原速 1/2，支持设置实时调节）
        if (containsChildOfType(contentPane, JFileChooser.class)) {
            FileChooserScrollSupport.install(contentPane);
        }

        // 关键修复：若在 WINDOW_OPENED 等已 pack/显示阶段动态替换了 contentPane，必须立即触发 validate 布局重算，
        // 避免新创建的 DialogWallpaperContentPane 尺寸停留在 0x0 导致 JFileChooser 文件列表空白或无法响应鼠标点击
        rootPane.revalidate();
        if (dialog.isDisplayable() || dialog.getWidth() > 0) {
            dialog.validate();
            dialog.repaint();
        }

        if (!Boolean.TRUE.equals(rootPane.getClientProperty(CLIENT_PROP_INSTALLED))) {
            rootPane.putClientProperty(CLIENT_PROP_INSTALLED, Boolean.TRUE);
            AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.DIALOG);
            Runnable listener = () -> {
                syncContainerOpacityForWallpaper(dialog.getContentPane());
                dialog.repaint();
            };
            renderer.addChangeListener(listener);
            dialog.addWindowListener(new WindowAdapter() {
                @Override
                public void windowOpened(WindowEvent e) {
                    syncContainerOpacityForWallpaper(dialog.getContentPane());
                    dialog.repaint();
                }

                @Override
                public void windowClosed(WindowEvent e) {
                    renderer.removeChangeListener(listener);
                }
            });
        }
    }

    /**
     * 将对话框内部的纯结构性布局面板设为非不透明，并同步「方案 A：微透水晶玻璃风」控件样式。
     */
    public static void syncContainerOpacityForWallpaper(Container root) {
        syncAreaGlassStyle(root, AreaType.DIALOG);
    }

    /**
     * 根据指定区域 ({@link AreaType}) 是否开启背景壁纸，递归将容器内的输入框、下拉框、按钮、滚动容器与列表/表格
     * 动态切换为「方案 A：微透水晶玻璃风 (Translucent Crystal Glass)」或恢复原始实心样式。
     */
    public static void syncAreaGlassStyle(Container root, AreaType areaType) {
        if (root == null) return;
        AreaType effectiveArea = areaType != null ? areaType : AreaType.DIALOG;
        boolean hasWallpaper = AreaWallpaperRenderer.forArea(effectiveArea).hasWallpaper()
                || AreaWallpaperRenderer.forArea(effectiveArea).hasWallpaperConfigured();
        syncAreaGlassStyleRecursive(root, hasWallpaper);
    }

    private static void syncAreaGlassStyleRecursive(Container root, boolean hasWallpaper) {
        if (root == null) return;
        for (Component child : root.getComponents()) {
            if (child instanceof JFileChooser fileChooser) {
                fileChooser.setOpaque(false);
            } else if (child instanceof JOptionPane optionPane) {
                optionPane.setOpaque(false);
            } else if (child instanceof JPanel panel && !(panel instanceof DialogWallpaperContentPane)) {
                String className = panel.getClass().getName();
                if (className.startsWith("sun.swing.FilePane")) {
                    panel.setOpaque(false);
                } else {
                    Color bg = panel.getBackground();
                    boolean isDefaultOrCardBg = bg == null
                            || bg instanceof UIResource
                            || bg.equals(ThemeUtils.getCardBackgroundColor())
                            || bg.equals(ThemeUtils.getMainBackgroundColor());
                    if (panel.getClass() == JPanel.class && isDefaultOrCardBg) {
                        panel.setOpaque(false);
                    }
                }
            }

            // 1. 通用下拉按钮 DropdownSelectButton
            if (child instanceof DropdownSelectButton<?> dropdown) {
                dropdown.applyGlassStyle(hasWallpaper);
            }
            // 2. 文本输入框 / 密码框 / 格式化输入框
            else if (child instanceof JTextField textField) {
                applyTextFieldGlassStyle(textField, hasWallpaper);
            }
            // 3. 原生 JComboBox（如 JFileChooser 目录与文件类型下拉框）
            else if (child instanceof JComboBox<?> comboBox) {
                applyComboBoxGlassStyle(comboBox, hasWallpaper);
            }
            // 4. 操作按钮 JButton（区分主按钮、危险按钮、次级按钮与工具栏无边框按钮）
            else if (child instanceof JButton button) {
                applyButtonGlassStyle(button, hasWallpaper);
            }
            // 5. 滚动容器 JScrollPane
            else if (child instanceof JScrollPane scrollPane) {
                if (scrollPane.getViewport() != null) {
                    Component view = scrollPane.getViewport().getView();
                    if (hasWallpaper
                            || view instanceof JPanel
                            || view instanceof JTree
                            || view instanceof JTextArea
                            || view instanceof JTable
                            || view instanceof JList<?>
                            || view instanceof JEditorPane) {
                        scrollPane.setOpaque(false);
                        scrollPane.getViewport().setOpaque(false);
                        if (scrollPane.getColumnHeader() != null) {
                            scrollPane.getColumnHeader().setOpaque(false);
                        }
                    }
                }
            }
            // 6. 表格 JTable 与表头 JTableHeader
            else if (child instanceof JTable table) {
                applyTableGlassStyle(table, hasWallpaper);
            }
            // 7. 列表 JList（如历史命令浮窗列表、JFileChooser 文件列表）
            else if (child instanceof JList<?> list) {
                applyListGlassStyle(list, hasWallpaper);
            }

            if (child instanceof Container subContainer
                    && !(child instanceof JComboBox<?>)
                    && !(child instanceof JTable)
                    && !(child instanceof JList<?>)) {
                syncAreaGlassStyleRecursive(subContainer, hasWallpaper);
            }
        }
    }

    private static void saveOriginalComponentState(JComponent comp) {
        if (!Boolean.TRUE.equals(comp.getClientProperty(CLIENT_PROP_GLASS_MANAGED))) {
            comp.putClientProperty(CLIENT_PROP_GLASS_MANAGED, Boolean.TRUE);
            Object style = comp.getClientProperty(FlatClientProperties.STYLE);
            comp.putClientProperty(CLIENT_PROP_ORIG_STYLE, style != null ? style.toString() : NULL_STYLE_SENTINEL);
            Color bg = comp.getBackground();
            // 仅记录业务代码显式设置的非 UIResource 自定义背景色；
            // Swing LAF 默认 UIResource 背景色不得固化缓存，避免 Light <-> Dark 实时热切换后回写旧主题底色
            if (bg != null && !(bg instanceof UIResource)) {
                comp.putClientProperty(CLIENT_PROP_ORIG_BG, bg);
            }
            comp.putClientProperty(CLIENT_PROP_ORIG_OPAQUE, comp.isOpaque());
        }
    }

    private static void restoreOriginalOrThemeBackground(JComponent comp, String origPropKey, String uiManagerBgKey) {
        Color origBg = (Color) comp.getClientProperty(origPropKey);
        if (origBg != null && !(origBg instanceof UIResource)) {
            comp.setBackground(origBg);
        } else {
            Color themeBg = UIManager.getColor(uiManagerBgKey);
            if (themeBg != null) {
                comp.setBackground(themeBg);
            }
        }
    }

    private static String getSavedOriginalStyle(JComponent comp) {
        Object saved = comp.getClientProperty(CLIENT_PROP_ORIG_STYLE);
        if (saved == null || NULL_STYLE_SENTINEL.equals(saved)) {
            return null;
        }
        return saved.toString();
    }

    private static String mergeStyle(String origStyle, String glassStyle) {
        if (origStyle == null || origStyle.isBlank()) {
            return glassStyle;
        }
        String trimmed = origStyle.trim();
        if (!trimmed.endsWith(";")) {
            trimmed = trimmed + ";";
        }
        return trimmed + " " + glassStyle;
    }

    private static void applyTextFieldGlassStyle(JTextField textField, boolean hasWallpaper) {
        // 跳过无边框或自定义非 FlatLaf 边框的内联输入框（如终端搜索浮层 searchOverlay 内的无边框透明输入框），
        // 避免 FlatTextFieldUI 因缺少 StyleableObject 边框而在解析 borderColor 时抛出 UnknownStyleException
        if (!(textField.getBorder() instanceof FlatStylingSupport.StyleableObject)) {
            return;
        }
        saveOriginalComponentState(textField);
        String origStyle = getSavedOriginalStyle(textField);
        if (hasWallpaper) {
            textField.setOpaque(false);
            textField.setBackground(new ColorUIResource(ThemeUtils.getGlassInputBackground()));
            textField.putClientProperty(FlatClientProperties.STYLE, mergeStyle(origStyle, ThemeUtils.getGlassInputStyle()));
        } else {
            Boolean origOpaque = (Boolean) textField.getClientProperty(CLIENT_PROP_ORIG_OPAQUE);
            textField.setOpaque(origOpaque != null ? origOpaque : true);
            restoreOriginalOrThemeBackground(textField, CLIENT_PROP_ORIG_BG, "TextField.background");
            textField.putClientProperty(FlatClientProperties.STYLE, origStyle);
        }
    }

    private static void applyComboBoxGlassStyle(JComboBox<?> comboBox, boolean hasWallpaper) {
        if (!(comboBox.getBorder() instanceof FlatStylingSupport.StyleableObject)) {
            return;
        }
        saveOriginalComponentState(comboBox);
        String origStyle = getSavedOriginalStyle(comboBox);
        if (hasWallpaper) {
            comboBox.setOpaque(false);
            comboBox.setBackground(new ColorUIResource(ThemeUtils.isDark() ? new Color(255, 255, 255, 26) : new Color(255, 255, 255, 168)));
            comboBox.putClientProperty(FlatClientProperties.STYLE, mergeStyle(origStyle, ThemeUtils.getGlassComboBoxStyle()));
        } else {
            Boolean origOpaque = (Boolean) comboBox.getClientProperty(CLIENT_PROP_ORIG_OPAQUE);
            comboBox.setOpaque(origOpaque != null ? origOpaque : true);
            restoreOriginalOrThemeBackground(comboBox, CLIENT_PROP_ORIG_BG, "ComboBox.background");
            comboBox.putClientProperty(FlatClientProperties.STYLE, origStyle);
        }
    }

    private static void applyButtonGlassStyle(JButton button, boolean hasWallpaper) {
        saveOriginalComponentState(button);
        String origStyle = getSavedOriginalStyle(button);
        Object btnType = button.getClientProperty("JButton.buttonType");

        // 仅在 JDialog 模态/非模态对话框内且按钮标记了 JButton.buttonType = "default" 时，挂载为当前 RootPane 的 DefaultButton
        if ("default".equals(btnType) && SwingUtilities.getWindowAncestor(button) instanceof JDialog) {
            JRootPane rp = SwingUtilities.getRootPane(button);
            if (rp != null && rp.getDefaultButton() == null) {
                rp.setDefaultButton(button);
            }
        }

        // 跳过纯图标工具栏按钮、无边框链接按钮（如「+」「测试连接」「恢复默认设置」）及非 FlatLaf 可样式化边框按钮
        if ("toolbar".equals(btnType)
                || "toolBarButton".equals(btnType)
                || "borderless".equals(btnType)
                || !button.isContentAreaFilled()
                || !(button.getBorder() instanceof FlatStylingSupport.StyleableObject)) {
            return;
        }
        if (origStyle != null && (origStyle.contains("buttonType: toolbar") || origStyle.contains("buttonType: borderless"))) {
            return;
        }

        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        if (hasWallpaper) {
            button.setOpaque(false);
            button.putClientProperty(FlatClientProperties.STYLE, mergeStyle(origStyle, ThemeUtils.getGlassSecondaryButtonStyle()));
        } else {
            Boolean origOpaque = (Boolean) button.getClientProperty(CLIENT_PROP_ORIG_OPAQUE);
            button.setOpaque(origOpaque != null ? origOpaque : true);
            restoreOriginalOrThemeBackground(button, CLIENT_PROP_ORIG_BG, "Button.background");
            button.putClientProperty(FlatClientProperties.STYLE, origStyle);
        }
    }

    private static void applyTableGlassStyle(JTable table, boolean hasWallpaper) {
        saveOriginalComponentState(table);
        JTableHeader header = table.getTableHeader();
        if (header != null && header.getClientProperty(CLIENT_PROP_ORIG_HEADER_OPAQUE) == null) {
            Color headerBg = header.getBackground();
            if (headerBg != null && !(headerBg instanceof UIResource)) {
                header.putClientProperty(CLIENT_PROP_ORIG_HEADER_BG, headerBg);
            }
            header.putClientProperty(CLIENT_PROP_ORIG_HEADER_OPAQUE, header.isOpaque());
        }
        if (hasWallpaper) {
            table.setOpaque(false);
            table.setBackground(new Color(0, 0, 0, 0));
            if (header != null) {
                header.setOpaque(false);
                Boolean origHeaderOpaque = (Boolean) header.getClientProperty(CLIENT_PROP_ORIG_HEADER_OPAQUE);
                header.setBackground(Boolean.FALSE.equals(origHeaderOpaque)
                        ? new Color(0, 0, 0, 0)
                        : ThemeUtils.getGlassCardHeaderBackground());
            }
        } else {
            Boolean origOpaque = (Boolean) table.getClientProperty(CLIENT_PROP_ORIG_OPAQUE);
            table.setOpaque(origOpaque != null ? origOpaque : true);
            restoreOriginalOrThemeBackground(table, CLIENT_PROP_ORIG_BG, "Table.background");
            if (header != null) {
                Boolean origHeaderOpaque = (Boolean) header.getClientProperty(CLIENT_PROP_ORIG_HEADER_OPAQUE);
                header.setOpaque(origHeaderOpaque != null ? origHeaderOpaque : true);
                restoreOriginalOrThemeBackground(header, CLIENT_PROP_ORIG_HEADER_BG, "TableHeader.background");
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void applyListGlassStyle(JList list, boolean hasWallpaper) {
        saveOriginalComponentState(list);
        boolean inComboPopup = SwingUtilities.getAncestorOfClass(BasicComboPopup.class, list) != null;
        ListCellRenderer currentRenderer = list.getCellRenderer();
        if (!(currentRenderer instanceof GlassListCellRendererWrapper) && currentRenderer != null) {
            list.setCellRenderer(new GlassListCellRendererWrapper(currentRenderer));
        }
        if (list.getCellRenderer() instanceof GlassListCellRendererWrapper wrapper) {
            wrapper.setTransparentUnselected(hasWallpaper || inComboPopup);
        }
        if (hasWallpaper) {
            list.setOpaque(false);
            list.setBackground(new Color(0, 0, 0, 0));
        } else if (inComboPopup) {
            // JComboBox 下拉弹层内部列表保持透明并与外层 PopupMenu/ComboBox.popupBackground 统一，
            // 严禁回写为更浅的 List.background，杜绝深色圆角下拉框内出现多余的方形浅灰底块
            list.setOpaque(false);
            Color popupBg = UIManager.getColor("ComboBox.popupBackground");
            if (popupBg == null) {
                popupBg = ThemeUtils.getCardBackgroundColor();
            }
            list.setBackground(popupBg);
        } else {
            Boolean origOpaque = (Boolean) list.getClientProperty(CLIENT_PROP_ORIG_OPAQUE);
            list.setOpaque(origOpaque != null ? origOpaque : true);
            restoreOriginalOrThemeBackground(list, CLIENT_PROP_ORIG_BG, "List.background");
        }
    }

    private static final class GlassListCellRendererWrapper<E> implements ListCellRenderer<E> {
        private static final String CLIENT_PROP_FORCED_TRANSPARENT = "bovini.glass.cellForcedTransparent";

        private final ListCellRenderer<E> delegate;
        private boolean transparentUnselected;

        private GlassListCellRendererWrapper(ListCellRenderer<E> delegate) {
            this.delegate = delegate;
        }

        private void setTransparentUnselected(boolean transparentUnselected) {
            this.transparentUnselected = transparentUnselected;
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends E> list, E value, int index, boolean isSelected, boolean cellHasFocus) {
            Component c = delegate.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (c instanceof JComponent jc) {
                if (transparentUnselected && !isSelected) {
                    if (jc.isOpaque()) {
                        jc.setOpaque(false);
                        jc.putClientProperty(CLIENT_PROP_FORCED_TRANSPARENT, Boolean.TRUE);
                    }
                } else if (Boolean.TRUE.equals(jc.getClientProperty(CLIENT_PROP_FORCED_TRANSPARENT))) {
                    // DefaultListCellRenderer / BasicComboBoxRenderer 复用了单个 JLabel 实例：
                    // 未选中行将其置为透明后，在选中/悬停行或关闭透明模式时必须恢复 opaque=true，
                    // 否则 FlatListUI 的 RoundedSelectionGraphics 无法拦截背景 fillRect，导致圆角灰色悬停背景丢失
                    jc.setOpaque(true);
                    jc.putClientProperty(CLIENT_PROP_FORCED_TRANSPARENT, null);
                }
            }
            return c;
        }
    }

    /**
     * 供悬浮卡片窗口（如 {@link TransferProgressPopup}）在 paintComponent 中统一绘制卡片基底、悬浮卡片背景壁纸 ({@link AreaType#FLOATING_POPOVER}) 与精致边框。
     */
    public static void paintPopupCardBackground(Graphics2D g2, int w, int h, int arc, boolean isDark) {
        if (w <= 0 || h <= 0) return;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // 1. 基础卡片底色
        Color cardBg = ThemeUtils.getCardBackgroundColor();
        g2.setColor(cardBg);
        g2.fillRoundRect(0, 0, w, h, arc, arc);

        // 2. 若配置了悬浮卡片壁纸 (AreaType.FLOATING_POPOVER)，叠加圆角裁剪壁纸与自适应对比度遮罩
        AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.FLOATING_POPOVER);
        if (renderer.hasWallpaper()) {
            renderer.paintWallpaper(g2, w, h, arc, isDark);
        }

        // 3. 外层 1px 圆角精细边框（壁纸开启时升级为冰晶微亮描边）
        Color borderClr = renderer.hasWallpaper()
                ? ThemeUtils.getGlassBorderColor()
                : (isDark ? new Color(0x3C, 0x3F, 0x41) : new Color(0xD0, 0xD2, 0xD5));
        g2.setColor(borderClr);
        g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
    }

    /**
     * 承载 JDialog 全窗口背景壁纸绘制的根内容面板
     */
    public static final class DialogWallpaperContentPane extends JPanel {
        public DialogWallpaperContentPane(LayoutManager layout) {
            super(layout);
            setOpaque(true);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.DIALOG);
            if (renderer.hasWallpaper()) {
                renderer.paintWallpaper(g, getWidth(), getHeight(), 0, ThemeUtils.isDark());
            }
        }
    }

    /**
     * 全局 JPopupMenu 壁纸渲染 UI 实现（继承自 FlatPopupMenuUI）。
     * 使全应用所有右键菜单、顶栏主菜单、上传菜单及复合悬浮浮窗（如历史命令搜索浮窗）零侵入支持壁纸与方案 A 微透水晶玻璃控件。
     */
    public static class WallpaperPopupMenuUI extends FlatPopupMenuUI {
        private Runnable popupWallpaperListener;
        private Runnable popoverWallpaperListener;
        private int lastSyncedChildCount = -1;
        private Component lastSyncedInvoker = null;
        private PopupCategory cachedCategory = null;
        private AreaType lastSyncedArea = null;
        private boolean lastSyncedHasWallpaper = false;
        private boolean lastSyncedDark = false;

        public static ComponentUI createUI(JComponent c) {
            return new WallpaperPopupMenuUI();
        }

        private PopupCategory resolveCategoryCached(JComponent c) {
            int childCount = c.getComponentCount();
            Component invoker = (c instanceof JPopupMenu menu) ? menu.getInvoker() : null;
            if (cachedCategory == null || childCount != lastSyncedChildCount || invoker != lastSyncedInvoker) {
                cachedCategory = classifyComponent(c);
                lastSyncedInvoker = invoker;
            }
            return cachedCategory;
        }

        private AreaType resolveTargetArea(JComponent c) {
            if (resolveCategoryCached(c) == PopupCategory.FLOATING_POPOVER
                    && AreaWallpaperRenderer.forArea(AreaType.FLOATING_POPOVER).hasWallpaper()) {
                return AreaType.FLOATING_POPOVER;
            }
            return AreaType.POPUP_MENU;
        }

        private void syncIfNeeded(JComponent c, AreaType targetArea) {
            int childCount = c.getComponentCount();
            boolean hasWp = AreaWallpaperRenderer.forArea(targetArea).hasWallpaper()
                    || AreaWallpaperRenderer.forArea(targetArea).hasWallpaperConfigured();
            boolean isDark = ThemeUtils.isDark();
            if (childCount != lastSyncedChildCount
                    || targetArea != lastSyncedArea
                    || hasWp != lastSyncedHasWallpaper
                    || isDark != lastSyncedDark) {
                lastSyncedChildCount = childCount;
                lastSyncedArea = targetArea;
                lastSyncedHasWallpaper = hasWp;
                lastSyncedDark = isDark;
                // 纯上下文菜单（PopupCategory.CONTEXT_MENU，仅含 JMenuItem / JLabel / JSeparator）无需递归同步输入框/表格/列表玻璃样式
                if (cachedCategory == PopupCategory.FLOATING_POPOVER) {
                    syncAreaGlassStyle(c, targetArea);
                }
            }
        }

        @Override
        public void installUI(JComponent c) {
            super.installUI(c);
            WeakReference<JComponent> ref = new WeakReference<>(c);
            popupWallpaperListener = () -> {
                JComponent comp = ref.get();
                if (comp == null) {
                    if (popupWallpaperListener != null) {
                        AreaWallpaperRenderer.forArea(AreaType.POPUP_MENU).removeChangeListener(popupWallpaperListener);
                    }
                    return;
                }
                lastSyncedChildCount = -1;
                cachedCategory = null;
                if (comp.isShowing()) {
                    syncIfNeeded(comp, resolveTargetArea(comp));
                    comp.repaint();
                }
            };
            popoverWallpaperListener = () -> {
                JComponent comp = ref.get();
                if (comp == null) {
                    if (popoverWallpaperListener != null) {
                        AreaWallpaperRenderer.forArea(AreaType.FLOATING_POPOVER).removeChangeListener(popoverWallpaperListener);
                    }
                    return;
                }
                lastSyncedChildCount = -1;
                cachedCategory = null;
                if (comp.isShowing()) {
                    syncIfNeeded(comp, resolveTargetArea(comp));
                    comp.repaint();
                }
            };
            AreaWallpaperRenderer.forArea(AreaType.POPUP_MENU).addChangeListener(popupWallpaperListener);
            AreaWallpaperRenderer.forArea(AreaType.FLOATING_POPOVER).addChangeListener(popoverWallpaperListener);
        }

        @Override
        public void uninstallUI(JComponent c) {
            if (popupWallpaperListener != null) {
                AreaWallpaperRenderer.forArea(AreaType.POPUP_MENU).removeChangeListener(popupWallpaperListener);
                popupWallpaperListener = null;
            }
            if (popoverWallpaperListener != null) {
                AreaWallpaperRenderer.forArea(AreaType.FLOATING_POPOVER).removeChangeListener(popoverWallpaperListener);
                popoverWallpaperListener = null;
            }
            super.uninstallUI(c);
        }

        @Override
        public void paint(Graphics g, JComponent c) {
            AreaType targetArea = resolveTargetArea(c);
            syncIfNeeded(c, targetArea);
            AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(targetArea);
            if (renderer.hasWallpaper() && c.getWidth() > 0 && c.getHeight() > 0) {
                int w = c.getWidth();
                int h = c.getHeight();
                int arc = UIManager.getInt("PopupMenu.borderCornerRadius");
                if (arc <= 0) {
                    arc = ThemeUtils.getComponentArc();
                }
                boolean isDark = ThemeUtils.isDark();
                renderer.paintWallpaper(g, w, h, arc, isDark);

                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(ThemeUtils.getGlassBorderColor());
                    g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
                } finally {
                    g2.dispose();
                }
            } else {
                super.paint(g, c);
            }
        }
    }
}
