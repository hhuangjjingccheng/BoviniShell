package com.jgl.bovinishell.ui.dialog;

import com.formdev.flatlaf.ui.FlatPopupMenuUI;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.transfer.FolderTransferDetailDialog;
import com.jgl.bovinishell.ui.transfer.TransferProgressPopup;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.*;
import javax.swing.plaf.ComponentUI;
import java.awt.*;
import java.awt.event.*;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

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
            new DialogCatalogEntry(PopupCategory.MODAL_WINDOW, "KeyManagerDialog", "com.jgl.bovinishell.ui.dialog.KeyManagerDialog", "独立 SSH 密钥管理对话框（兼容模式）"),

            // 二类：复合悬浮交互卡片 (FLOATING_POPOVER)
            new DialogCatalogEntry(PopupCategory.FLOATING_POPOVER, "TransferProgressPopup", "com.jgl.bovinishell.ui.transfer.TransferProgressPopup", "底栏右侧上传记录/下载记录实时进度悬浮卡片"),
            new DialogCatalogEntry(PopupCategory.FLOATING_POPOVER, "TerminalHistoryPopover", "com.jgl.bovinishell.ui.TerminalAreaController", "终端底部快捷栏历史命令搜索与列表选择浮窗"),
            new DialogCatalogEntry(PopupCategory.FLOATING_POPOVER, "DropdownSelectPopover", "com.jgl.bovinishell.ui.components.DropdownSelectButton", "通用圆角下拉选择卡片浮窗"),

            // 三类：上下文菜单与操作下拉菜单 (CONTEXT_MENU)
            new DialogCatalogEntry(PopupCategory.CONTEXT_MENU, "TopBarMainMenu", "com.jgl.bovinishell.ui.TopBarPanel", "顶栏右上角三点主菜单（新建本地终端、设置、关于、关闭）"),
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
            new DialogCatalogEntry(PopupCategory.QUICK_PROMPT, "JOptionPaneConfirmAndInput", "javax.swing.JOptionPane", "全应用轻量级确认框（退出/删除/重启/导入确认）与单行输入框（新建/重命名文件夹、文件、分类、密钥）"),

            // 五类：文件与颜色选择器 (SYSTEM_CHOOSER)
            new DialogCatalogEntry(PopupCategory.SYSTEM_CHOOSER, "WallpaperAndFileChooser", "com.jgl.bovinishell.ui.components.ImageHoverPreviewSupport", "带右侧实时大图预览的壁纸文件选择器及通用文件/目录/颜色选择器")
    );

    private static final String CLIENT_PROP_INSTALLED = "bovini.dialogWallpaper.installed";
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
        if (comp instanceof TransferProgressPopup) {
            return PopupCategory.FLOATING_POPOVER;
        }
        if (comp instanceof JPopupMenu menu) {
            Component invoker = menu.getInvoker();
            if (invoker != null && invoker.getClass().getName().contains("DropdownSelectButton")) {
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
                    if (event instanceof WindowEvent we) {
                        if (we.getID() == WindowEvent.WINDOW_OPENED && we.getWindow() instanceof JDialog dialog) {
                            install(dialog);
                        }
                    }
                }, AWTEvent.WINDOW_EVENT_MASK);
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * 为指定 JDialog 挂载「弹框背景壁纸 ({@link AreaType#DIALOG})」渲染画布与动态热更新监听。
     */
    public static void install(JDialog dialog) {
        if (dialog == null) return;
        JRootPane rootPane = dialog.getRootPane();
        if (rootPane == null) return;

        if (!(dialog.getContentPane() instanceof DialogWallpaperContentPane)) {
            Container oldContent = dialog.getContentPane();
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

            // 迁移原有子组件与布局约束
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
            dialog.setContentPane(wpPane);
        }

        // 根据当前是否配置了弹框壁纸，同步内部纯布局容器的透明度
        syncContainerOpacityForWallpaper(dialog.getContentPane());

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
                if (dialog.isDisplayable()) {
                    syncContainerOpacityForWallpaper(dialog.getContentPane());
                    dialog.repaint();
                }
            };
            renderer.addChangeListener(listener);
            dialog.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosed(WindowEvent e) {
                    renderer.removeChangeListener(listener);
                }
            });
        }
    }

    /**
     * 将对话框内部的纯结构性布局面板设为非不透明 (opaque = false)，使底层 DialogWallpaperContentPane 壁纸自然透出。
     */
    public static void syncContainerOpacityForWallpaper(Container root) {
        if (root == null) return;
        for (Component child : root.getComponents()) {
            // 保护 JFileChooser 内部核心文件列表面板 (sun.swing.FilePane)，避免破坏文件视图与滚动区域绘制
            if (child.getClass().getName().startsWith("sun.swing.FilePane")) {
                continue;
            }
            if (child instanceof JFileChooser fileChooser) {
                fileChooser.setOpaque(false);
            } else if (child instanceof JPanel panel) {
                // 仅将未重写 paintComponent 的纯布局 JPanel 设为透明，保留自定义底色胶囊与预览卡片
                Color bg = panel.getBackground();
                boolean isDefaultOrCardBg = bg == null
                        || bg instanceof javax.swing.plaf.UIResource
                        || bg.equals(ThemeUtils.getCardBackgroundColor());
                if (panel.getClass() == JPanel.class && isDefaultOrCardBg) {
                    panel.setOpaque(false);
                }
            } else if (child instanceof JOptionPane optionPane) {
                optionPane.setOpaque(false);
            } else if (child instanceof JScrollPane scrollPane) {
                if (scrollPane.getViewport() != null) {
                    Component view = scrollPane.getViewport().getView();
                    if (view instanceof JPanel || view instanceof JTree || view instanceof JTextArea) {
                        scrollPane.setOpaque(false);
                        scrollPane.getViewport().setOpaque(false);
                    }
                }
            }
            if (child instanceof Container subContainer
                    && !(child instanceof JComboBox<?>)
                    && !(child instanceof JTable)
                    && !(child instanceof JList<?>)) {
                syncContainerOpacityForWallpaper(subContainer);
            }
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

        // 3. 外层 1px 圆角精细边框
        Color borderClr = isDark ? new Color(0x3C, 0x3F, 0x41) : new Color(0xD0, 0xD2, 0xD5);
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
     * 使全应用所有右键菜单、顶栏主菜单、上传菜单及下拉选择浮窗零侵入支持独立的「操作菜单背景壁纸 ({@link AreaType#POPUP_MENU})」。
     */
    public static class WallpaperPopupMenuUI extends FlatPopupMenuUI {
        private Runnable wallpaperListener;

        public static ComponentUI createUI(JComponent c) {
            return new WallpaperPopupMenuUI();
        }

        @Override
        public void installUI(JComponent c) {
            super.installUI(c);
            AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.POPUP_MENU);
            wallpaperListener = () -> {
                if (c.isShowing()) {
                    c.repaint();
                }
            };
            renderer.addChangeListener(wallpaperListener);
        }

        @Override
        public void uninstallUI(JComponent c) {
            if (wallpaperListener != null) {
                AreaWallpaperRenderer.forArea(AreaType.POPUP_MENU).removeChangeListener(wallpaperListener);
                wallpaperListener = null;
            }
            super.uninstallUI(c);
        }

        @Override
        public void paint(Graphics g, JComponent c) {
            super.paint(g, c);
            AreaWallpaperRenderer renderer = AreaWallpaperRenderer.forArea(AreaType.POPUP_MENU);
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
                    Color borderClr = ThemeUtils.getHeaderSeparatorColor();
                    g2.setColor(borderClr);
                    g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
                } finally {
                    g2.dispose();
                }
            }
        }
    }
}
