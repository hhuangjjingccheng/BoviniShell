package com.jgl.bovinishell.utils;

import javafx.geometry.Bounds;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.input.MouseEvent;

/**
 * 提示框工具类。
 * 用于提供自定义的提示框渲染逻辑。
 */
public class TooltipUtils {

    private static final String OVERLAY_KEY = "BOVINI_TOOLTIP_OVERLAY";

    /**
     * 配置侧边栏/顶栏的 Tooltip，使其呈现类似 IDE 的瞬间弹出、固定位置的效果。
     * <p>
     * 解决 macOS 系统下原生 NSPopupWindow 窗口无法跨越 Y < 25 (系统菜单栏)
     * 导致顶栏 Tooltip 被 macOS 强制下推到按钮下方的物理机制限制。
     * 通过在 Scene 根 StackPane 绑定并挂载全屏透明 Scene Overlay，
     * 并使用 applyCss() + autosize() 即时测量节点精确宽高，
     * 实现提示语与按钮在同一水平线上 100% 像素级对齐。
     * </p>
     *
     * @param control 需要绑定提示框的控件
     * @param tooltip 要绑定的提示框
     * @param position 提示框弹出的位置
     */
    public static void setupSidebarTooltip(Control control, Tooltip tooltip, Pos position) {
        setupSidebarTooltip(control, tooltip, position, 0, 0);
    }

    /**
     * 配置侧边栏/顶栏的 Tooltip，支持 X 轴偏移。
     *
     * @param control 需要绑定提示框的控件
     * @param tooltip 要绑定的提示框
     * @param position 提示框弹出的位置
     * @param xOffset X轴偏移量
     */
    public static void setupSidebarTooltip(Control control, Tooltip tooltip, Pos position, double xOffset) {
        setupSidebarTooltip(control, tooltip, position, xOffset, 0);
    }

    /**
     * 配置侧边栏/顶栏的 Tooltip，支持 X 轴和 Y 轴偏移。
     *
     * @param control 需要绑定提示框的控件
     * @param tooltip 要绑定的提示框
     * @param position 提示框弹出的位置
     * @param xOffset X轴偏移量
     * @param yOffset Y轴偏移量
     */
    public static void setupSidebarTooltip(Control control, Tooltip tooltip, Pos position, double xOffset, double yOffset) {
        if (tooltip == null || control == null) return;

        // 解除 JavaFX 原生 Tooltip 绑定
        Tooltip.uninstall(control, tooltip);
        control.setTooltip(null);

        control.addEventHandler(MouseEvent.MOUSE_ENTERED, event -> {
            Scene scene = control.getScene();
            if (scene == null) return;

            Pane overlayPane = getOrCreateOverlayPane(scene);
            if (overlayPane == null) return;

            Bounds bounds = control.localToScene(control.getBoundsInLocal());
            if (bounds == null) return;

            Label tooltipNode = new Label(tooltip.getText());
            tooltipNode.getStyleClass().add("sidebar-tooltip-node");
            tooltipNode.setStyle(
                "-fx-background-color: #2D3139; " +
                "-fx-text-fill: #FFFFFF; " +
                "-fx-background-radius: 6px; " +
                "-fx-padding: 4px 10px; " +
                "-fx-font-size: 12px; " +
                "-fx-effect: dropshadow(three-pass-box, rgba(0,0,0,0.4), 4, 0, 0, 2);"
            );
            tooltipNode.setMouseTransparent(true);
            tooltipNode.setManaged(false);

            // 1. 先加入 Scene Overlay 层，确保挂载到 Scene 节点树
            overlayPane.getChildren().add(tooltipNode);
            overlayPane.toFront();
            tooltipNode.toFront();

            // 2. 挂载后同步应用 CSS 样式并进行控件自适应测量 (autosize)
            tooltipNode.applyCss();
            tooltipNode.autosize();

            double w = tooltipNode.getWidth();
            double h = tooltipNode.getHeight();
            if (w <= 0) w = tooltipNode.prefWidth(-1);
            if (h <= 0) h = tooltipNode.prefHeight(-1);

            double gap = 7;
            double finalX = 0;
            double finalY = 0;

            if (position == Pos.CENTER_RIGHT) {
                finalX = bounds.getMaxX() + gap + xOffset;
                finalY = bounds.getMinY() + (bounds.getHeight() / 2.0) - (h / 2.0) + yOffset;
            } else if (position == Pos.CENTER_LEFT) {
                finalX = bounds.getMinX() - w - gap + xOffset;
                finalY = bounds.getMinY() + (bounds.getHeight() / 2.0) - (h / 2.0) + yOffset;
            } else if (position == Pos.BOTTOM_CENTER) {
                finalX = bounds.getMinX() + (bounds.getWidth() / 2.0) - (w / 2.0) + xOffset;
                finalY = bounds.getMaxY() + gap + yOffset;
            }

            tooltipNode.setLayoutX(finalX);
            tooltipNode.setLayoutY(finalY);

            control.getProperties().put("ACTIVE_TOOLTIP_NODE", tooltipNode);
        });

        control.addEventHandler(MouseEvent.MOUSE_EXITED, event -> {
            Object activeNode = control.getProperties().remove("ACTIVE_TOOLTIP_NODE");
            if (activeNode instanceof Node) {
                Scene scene = control.getScene();
                if (scene != null) {
                    Pane overlayPane = getOrCreateOverlayPane(scene);
                    if (overlayPane != null) {
                        overlayPane.getChildren().remove((Node) activeNode);
                    }
                }
            }
        });
    }

    /**
     * 获取或创建用于挂载提示框的覆盖层面板。
     *
     * @param scene 当前的场景
     * @return 覆盖层面板
     */
    private static Pane getOrCreateOverlayPane(Scene scene) {
        Parent root = scene.getRoot();
        if (root == null) return null;

        Pane overlay = null;
        if (root instanceof StackPane) {
            StackPane stackPane = (StackPane) root;
            overlay = (Pane) stackPane.getProperties().get(OVERLAY_KEY);
            if (overlay == null) {
                overlay = new Pane();
                overlay.setMouseTransparent(true);
                overlay.setPickOnBounds(false);
                overlay.prefWidthProperty().bind(scene.widthProperty());
                overlay.prefHeightProperty().bind(scene.heightProperty());
                StackPane.setAlignment(overlay, Pos.TOP_LEFT);
                stackPane.getChildren().add(overlay);
                stackPane.getProperties().put(OVERLAY_KEY, overlay);
            }
        } else if (root instanceof Pane) {
            Pane paneRoot = (Pane) root;
            overlay = (Pane) paneRoot.getProperties().get(OVERLAY_KEY);
            if (overlay == null) {
                overlay = new Pane();
                overlay.setMouseTransparent(true);
                overlay.setPickOnBounds(false);
                overlay.prefWidthProperty().bind(scene.widthProperty());
                overlay.prefHeightProperty().bind(scene.heightProperty());
                paneRoot.getChildren().add(overlay);
                paneRoot.getProperties().put(OVERLAY_KEY, overlay);
            }
        }
        if (overlay != null) {
            overlay.toFront();
        }
        return overlay;
    }
}
