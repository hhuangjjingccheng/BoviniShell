package com.jgl.bovinishell.keymanager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;
import javafx.fxml.FXMLLoader;
import javafx.scene.layout.VBox;
import com.jgl.bovinishell.utils.ThemeUtils;
import com.jgl.bovinishell.ui.MacThemeHelper;
import javafx.stage.Window;
import javafx.stage.Stage;
import javafx.stage.Modality;
import javafx.application.Platform;
import javafx.scene.Scene;

import java.io.IOException;

/**
 * 密钥管理对话框 (Key Manager Dialog)。
 * 负责展示已导入的 SSH 密钥列表，提供导入、移除、复制公钥以及生成新密钥等功能。
 * 支持"再次点击图标即关闭"的切换行为（Toggle-to-close）。
 */
public class KeyManagerDialog {
    private static final Logger log = LoggerFactory.getLogger(KeyManagerDialog.class);

    /** 当前打开的对话框 Stage，用于支持"再次点击即关闭"的切换行为。 */
    private static Stage currentStage;

    /**
     * 检查对话框是否当前处于显示状态。
     * @return true 表示对话框已打开
     */
    public static boolean isShowing() {
        return currentStage != null && currentStage.isShowing();
    }

    /**
     * 若对话框当前处于打开状态，则关闭它。
     * 供外部调用以实现"再次点击图标即关闭弹框"的切换逻辑。
     */
    public static void closeIfOpen() {
        if (isShowing()) {
            currentStage.close();
        }
    }

    /**
     * 显示密钥管理主对话框。
     * @param owner 所属窗口
     */
    public static void show(Window owner) {
        try {
            FXMLLoader loader = new FXMLLoader(KeyManagerDialog.class.getResource("/fxml/key-manager-dialog.fxml"));
            loader.setResources(I18nUtils.getBundle());
            VBox content = loader.load();

            // 在 Scene 创建前先获取 Controller 并设置好环境（按钮文字等），
            // 使其在第一次布局测量时就已经是最终状态，避免文字改变引发二次重排
            KeyManagerDialogController controller = loader.getController();
            controller.setEnvironment(I18nUtils.getBundle());

            Stage dialogStage = new Stage();
            if (owner != null) {
                dialogStage.initOwner(owner);
            }
            // 使用 Modality.NONE（非模态）而非 WINDOW_MODAL。
            // WINDOW_MODAL 会在 OS 层建立模态屏障，拦截主窗口的所有鼠标/键盘事件，
            // 导致用户无法再次点击 keyManagerBtn，"再次点击关闭"功能完全失效。
            // Modality.NONE 保持主窗口可交互，配合 showAndWait() 的嵌套事件循环，
            // 仍可正常阻塞调用线程直至对话框关闭，同时允许再次点击图标触发关闭逻辑。
            dialogStage.initModality(Modality.NONE);
            dialogStage.setTitle(I18nUtils.getString(I18nKeys.KEYMANAGER_TITLE));

            Scene scene = new Scene(content);
            ThemeUtils.applyCurrentTheme(scene);
            if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
                boolean isDark = AppConstants.THEME_DARK.equalsIgnoreCase(ThemeUtils.getEffectiveTheme());
                MacThemeHelper.setAppearance(isDark);
            }
            dialogStage.setScene(scene);
            controller.setDialogStage(dialogStage);

            // 在 showAndWait() 前强制完成 CSS 计算与布局测量。
            // JavaFX 的 CSS 与 layout 默认是惰性触发（下一个 pulse 执行），
            // 若不提前强制执行，Stage 第一帧会以"未主题化 + 默认最小尺寸"渲染，
            // 随后才 resize 并重绘，用户会看到明显的"闪一下"。
            scene.getRoot().applyCss();
            scene.getRoot().layout();

            // 记录当前打开的 Stage，以便外部调用 closeIfOpen() 关闭。
            // 对话框关闭时（无论用户点关闭按钮还是外部调用 close()）自动清空引用。
            currentStage = dialogStage;
            dialogStage.setOnHidden(e -> currentStage = null);

            // ====== 消除 macOS 原生窗口首帧白色闪烁 ======
            // 根因：showAndWait() 调用时，macOS 先在 OS 合成器层创建 NSWindow（默认白色底色），
            // 等 JavaFX Metal 渲染上下文初始化完成并画出第一帧之前，用户会短暂看到白色背景。
            // applyCss()/layout() 只能预计算场景图，无法阻止 NSWindow 层级的原生白色底色。
            //
            // 解决方案：showAndWait() 前将 Stage 透明度设为 0（NSWindow.alphaValue=0 → 完全不可见），
            // 在 showAndWait() 启动的嵌套事件循环中，Platform.runLater 队列的任务会在
            // 首个 pulse 的渲染步骤前执行，届时恢复透明度，确保用户只看到已完整渲染的深色内容。
            dialogStage.setOpacity(0.0);
            Platform.runLater(() -> dialogStage.setOpacity(1.0));
            dialogStage.showAndWait();
        } catch (IOException e) {
            log.error("Exception occurred: ", e);
        }
    }
}
