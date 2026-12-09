package com.jgl.bovinishell.ui.components;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.AppConfigChangedEvent;
import com.jgl.bovinishell.repository.ConfigRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JFileChooser;
import javax.swing.JList;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.awt.event.ContainerAdapter;
import java.awt.event.ContainerEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntSupplier;
import javax.swing.JComponent;

/**
 * 文件/文件夹选择器 ({@link JFileChooser}) 水平滚动速度控制器 ({@code FileChooserScrollSupport})。
 * <p>
 * 针对 Swing / FlatLaf 文件选择器列表视图（{@code JList.VERTICAL_WRAP}）的三大体验痛点进行底层治理：
 * <ul>
 *   <li><b>恒定速度基准，消除列边界抖动</b>：{@code JList.getScrollableUnitIncrement(HORIZONTAL)} 会随当前滚动偏移在「整列宽 → 1px → 整列宽」之间剧烈震荡，
 *       导致“越滚越慢再猛跳”的顿挫抖动；本组件改为基于恒定列宽计算匀速步进，全程零震荡；</li>
 *   <li><b>macOS 触控板双轴抗干扰锁定</b>：双指横滑时 AppKit 会交替派发横向 ({@code Shift+Wheel}) 与轻微纵向漂移 ({@code !Shift}) 事件；
 *       在仅显示水平滚动条的列表视图中，检测到主动横滑后 350ms 内自动抑制非 Shift 纵向抖动事件，杜绝左右互搏回弹；</li>
 *   <li><b>亚像素平滑累积 + 可配置调速</b>：默认按 50%（原速 1/2）平滑缩放，支持在系统设置中按 10%~200% 实时调节。</li>
 * </ul>
 */
public final class FileChooserScrollSupport {
    private static final Logger log = LoggerFactory.getLogger(FileChooserScrollSupport.class);

    private static final String PROP_WHEEL_HOOKED = "bovini.filechooser.hscroll.hooked";
    private static final String PROP_CONTAINER_HOOKED = "bovini.filechooser.hscroll.container.hooked";
    private static final Object EVENT_SUBSCRIBER_ANCHOR = new Object();
    private static final AtomicBoolean CONFIG_LISTENER_INITIALIZED = new AtomicBoolean(false);

    private static final double MIN_LIST_STABLE_UNIT_PX = 64.0;
    private static final double MAX_LIST_STABLE_UNIT_PX = 140.0;
    private static final double DEFAULT_LIST_COL_WIDTH_PX = 220.0;
    private static final long EXPLICIT_HORIZONTAL_LOCK_MS = 350L;
    private static final long REVERSE_NOISE_GUARD_MS = 120L;

    private static volatile int cachedSpeedPercent = AppConfig.DEFAULT_FILE_CHOOSER_HSCROLL_SPEED;
    private static volatile boolean speedLoadedFromRepo = false;

    private FileChooserScrollSupport() {
    }

    /**
     * 立即同步内存缓存的水平滚动速度百分比（由设置保存或配置变更事件调用，无需重启即时生效）。
     */
    public static void updateCachedSpeedPercent(int speedPercent) {
        if (speedPercent <= 0) {
            cachedSpeedPercent = AppConfig.DEFAULT_FILE_CHOOSER_HSCROLL_SPEED;
        } else {
            cachedSpeedPercent = Math.clamp(
                    speedPercent,
                    AppConfig.MIN_FILE_CHOOSER_HSCROLL_SPEED,
                    AppConfig.MAX_FILE_CHOOSER_HSCROLL_SPEED
            );
        }
        speedLoadedFromRepo = true;
    }

    /**
     * 获取当前生效的水平滚动速度百分比（10 ~ 200，默认 50）。
     */
    public static int getCurrentSpeedPercent() {
        ensureConfigListenerSubscribed();
        if (!speedLoadedFromRepo) {
            try {
                ConfigRepository repo = AppContext.getService(ConfigRepository.class);
                if (repo != null) {
                    AppConfig cfg = repo.loadConfig();
                    if (cfg != null) {
                        updateCachedSpeedPercent(cfg.getFileChooserHorizontalScrollSpeed());
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return cachedSpeedPercent;
    }

    private static void ensureConfigListenerSubscribed() {
        if (CONFIG_LISTENER_INITIALIZED.compareAndSet(false, true)) {
            try {
                EventBusManager.subscribeWeak(EVENT_SUBSCRIBER_ANCHOR, AppConfigChangedEvent.class, event -> {
                    if (event != null && event.getConfig() != null) {
                        updateCachedSpeedPercent(event.getConfig().getFileChooserHorizontalScrollSpeed());
                    }
                });
            } catch (Throwable t) {
                log.trace("订阅文件选择器滚动速度配置变更事件失败: {}", t.getMessage());
            }
        }
    }

    /**
     * 为包含 {@link JFileChooser} 的窗口或容器递归安装水平滚动速度控制（使用全局设置值，实时生效）。
     */
    public static void install(Container root) {
        install(root, FileChooserScrollSupport::getCurrentSpeedPercent);
    }

    /**
     * 为指定容器中的 {@link JFileChooser} 或 {@link JScrollPane} 安装水平滚动速度控制（支持自定义速度提供器以便单元测试）。
     */
    public static void install(Container root, IntSupplier speedPercentSupplier) {
        if (root == null) {
            return;
        }
        IntSupplier supplier = speedPercentSupplier != null
                ? speedPercentSupplier
                : FileChooserScrollSupport::getCurrentSpeedPercent;

        if (root instanceof JFileChooser chooser) {
            attachToFileChooserTree(chooser, supplier);
            return;
        }
        if (root instanceof JScrollPane sp) {
            installOnScrollPane(sp, supplier);
            return;
        }
        for (Component child : root.getComponents()) {
            if (child instanceof JFileChooser chooser) {
                attachToFileChooserTree(chooser, supplier);
            } else if (child instanceof Container container) {
                install(container, supplier);
            }
        }
    }

    private static void attachToFileChooserTree(Container container, IntSupplier speedSupplier) {
        if (container == null) {
            return;
        }
        if (container instanceof JScrollPane sp) {
            installOnScrollPane(sp, speedSupplier);
        }
        if (container instanceof JComponent jc
                && !Boolean.TRUE.equals(jc.getClientProperty(PROP_CONTAINER_HOOKED))) {
            jc.putClientProperty(PROP_CONTAINER_HOOKED, Boolean.TRUE);
            container.addContainerListener(new ContainerAdapter() {
                @Override
                public void componentAdded(ContainerEvent e) {
                    Component added = e.getChild();
                    if (added instanceof Container addedContainer) {
                        attachToFileChooserTree(addedContainer, speedSupplier);
                    }
                }
            });
        }
        for (Component child : container.getComponents()) {
            if (child instanceof Container childContainer) {
                attachToFileChooserTree(childContainer, speedSupplier);
            }
        }
    }

    /**
     * 为目标 {@link JScrollPane} 挂载可调速水平滚轮包装监听器（幂等，自动兼容视图切换与主题重建）。
     */
    public static void installOnScrollPane(JScrollPane scrollPane, IntSupplier speedSupplier) {
        if (scrollPane == null || Boolean.TRUE.equals(scrollPane.getClientProperty(PROP_WHEEL_HOOKED))) {
            return;
        }
        wrapWheelListeners(scrollPane, speedSupplier);
        scrollPane.putClientProperty(PROP_WHEEL_HOOKED, Boolean.TRUE);
        scrollPane.addPropertyChangeListener("UI", evt ->
                SwingUtilities.invokeLater(() -> wrapWheelListeners(scrollPane, speedSupplier)));
    }

    private static void wrapWheelListeners(JScrollPane scrollPane, IntSupplier speedSupplier) {
        MouseWheelListener[] existing = scrollPane.getMouseWheelListeners();
        for (MouseWheelListener l : existing) {
            if (l instanceof HorizontalScrollSpeedWheelListener) {
                return;
            }
        }
        for (MouseWheelListener l : existing) {
            scrollPane.removeMouseWheelListener(l);
        }
        scrollPane.addMouseWheelListener(new HorizontalScrollSpeedWheelListener(scrollPane, existing, speedSupplier));
    }

    /**
     * 解析与当前滚动位置无关的恒定水平单步像素基准。
     * <p>
     * 关键：对于 {@link JList}（文件选择器列表视图），严禁调用 {@code hbar.getUnitIncrement(direction)}，
     * 因为 {@code JList.getScrollableUnitIncrement} 会随 {@code visibleRect.x} 返回“距下一列边界的剩余像素”，
     * 在每列末尾骤降到 1px 又在越界瞬间暴涨回整列宽，造成肉眼可见的卡顿与跳动。
     */
    static double resolveStableHorizontalUnit(JScrollPane scrollPane, JScrollBar hbar, int direction) {
        Component view = (scrollPane != null && scrollPane.getViewport() != null)
                ? scrollPane.getViewport().getView()
                : null;
        if (view instanceof JList<?> list) {
            int colWidth = list.getFixedCellWidth();
            if (colWidth <= 0 && list.getModel() != null && list.getModel().getSize() > 0) {
                Rectangle firstCell = list.getCellBounds(0, 0);
                if (firstCell != null && firstCell.width > 0) {
                    colWidth = firstCell.width;
                }
            }
            double effectiveColWidth = colWidth > 0 ? colWidth : DEFAULT_LIST_COL_WIDTH_PX;
            return Math.clamp(effectiveColWidth * 0.5, MIN_LIST_STABLE_UNIT_PX, MAX_LIST_STABLE_UNIT_PX);
        }
        return Math.max(1.0, hbar.getUnitIncrement(direction));
    }

    static double resolveStableBlockCap(JScrollPane scrollPane, JScrollBar hbar, int direction, double unitPx) {
        if (scrollPane != null && scrollPane.getViewport() != null) {
            int extentWidth = scrollPane.getViewport().getExtentSize().width;
            if (extentWidth > 0) {
                return Math.max(unitPx, extentWidth);
            }
        }
        return Math.max(unitPx, hbar.getBlockIncrement(direction));
    }

    /**
     * 基于恒定水平步进精确计算单次滚轮事件的原始水平像素偏移量（全程匀速，消除位置相关抖动）。
     */
    static double computeRawHorizontalDelta(JScrollPane scrollPane, MouseWheelEvent e, JScrollBar hbar) {
        if (e == null || hbar == null) {
            return 0.0;
        }
        double rotation = e.getPreciseWheelRotation();
        if (rotation == 0.0) {
            rotation = e.getWheelRotation();
        }
        if (rotation == 0.0) {
            return 0.0;
        }
        int direction = rotation < 0 ? -1 : 1;
        double unitPx = resolveStableHorizontalUnit(scrollPane, hbar, direction);
        double blockCap = resolveStableBlockCap(scrollPane, hbar, direction, unitPx);
        if (e.getScrollType() == MouseWheelEvent.WHEEL_BLOCK_SCROLL) {
            return rotation * blockCap;
        }
        int scrollAmount = Math.max(1, e.getScrollAmount());
        double rawMagnitude = Math.min(Math.abs(rotation) * scrollAmount * unitPx, blockCap);
        return direction * rawMagnitude;
    }

    private static final class HorizontalScrollSpeedWheelListener implements MouseWheelListener {
        private final JScrollPane scrollPane;
        private final MouseWheelListener[] delegates;
        private final IntSupplier speedSupplier;

        private double fractionalRemainder = 0.0;
        private int lastDirection = 0;
        private long lastEventTime = 0L;
        private long lastExplicitHorizontalTime = 0L;

        HorizontalScrollSpeedWheelListener(JScrollPane scrollPane,
                                           MouseWheelListener[] delegates,
                                           IntSupplier speedSupplier) {
            this.scrollPane = scrollPane;
            this.delegates = delegates != null ? delegates : new MouseWheelListener[0];
            this.speedSupplier = speedSupplier != null
                    ? speedSupplier
                    : FileChooserScrollSupport::getCurrentSpeedPercent;
        }

        @Override
        public void mouseWheelMoved(MouseWheelEvent e) {
            if (e == null || !scrollPane.isWheelScrollingEnabled()) {
                return;
            }
            JScrollBar hbar = scrollPane.getHorizontalScrollBar();
            JScrollBar vbar = scrollPane.getVerticalScrollBar();
            boolean hVisible = hbar != null && hbar.isVisible();
            boolean vVisible = vbar != null && vbar.isVisible();

            boolean explicitHorizontal = e.isShiftDown();
            boolean isHorizontal = hVisible && (explicitHorizontal || !vVisible);
            if (!isHorizontal) {
                for (MouseWheelListener delegate : delegates) {
                    delegate.mouseWheelMoved(e);
                }
                return;
            }

            long now = e.getWhen() > 0 ? e.getWhen() : System.currentTimeMillis();
            if (explicitHorizontal) {
                lastExplicitHorizontalTime = now;
            } else if (lastExplicitHorizontalTime > 0
                    && Math.abs(now - lastExplicitHorizontalTime) <= EXPLICIT_HORIZONTAL_LOCK_MS) {
                // macOS 双指横滑手势期间会伴生轻微纵向微颤（!Shift）；锁定期间直接抑制，避免左右来回拉扯抖动
                e.consume();
                return;
            }

            double rawDelta = computeRawHorizontalDelta(scrollPane, e, hbar);
            if (rawDelta == 0.0) {
                e.consume();
                return;
            }

            int speedPercent = Math.clamp(
                    speedSupplier.getAsInt(),
                    AppConfig.MIN_FILE_CHOOSER_HSCROLL_SPEED,
                    AppConfig.MAX_FILE_CHOOSER_HSCROLL_SPEED
            );
            double scaledStep = rawDelta * (speedPercent / 100.0);
            int direction = rawDelta < 0 ? -1 : 1;

            // 抑制触控板抬指瞬间的亚像素反向微回弹噪声
            if (lastDirection != 0 && direction != lastDirection
                    && Math.abs(scaledStep) < 1.0
                    && lastEventTime > 0 && Math.abs(now - lastEventTime) <= REVERSE_NOISE_GUARD_MS) {
                e.consume();
                return;
            }

            if (direction != lastDirection || (lastEventTime > 0 && Math.abs(now - lastEventTime) > 250L)) {
                fractionalRemainder = 0.0;
            }
            lastDirection = direction;
            lastEventTime = now;

            double exactDelta = scaledStep + fractionalRemainder;
            int pixelStep = (int) Math.round(exactDelta);
            fractionalRemainder = exactDelta - pixelStep;

            if (pixelStep != 0) {
                int min = hbar.getMinimum();
                int max = Math.max(min, hbar.getMaximum() - hbar.getVisibleAmount());
                int nextValue = Math.clamp(hbar.getValue() + pixelStep, min, max);
                if (nextValue != hbar.getValue()) {
                    hbar.setValue(nextValue);
                }
            }
            e.consume();
        }
    }
}
