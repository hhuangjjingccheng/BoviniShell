package com.jgl.bovinishell.mac;

import com.sun.glass.ui.Window;
import com.sun.jna.Pointer;
import javafx.animation.AnimationTimer;
import javafx.animation.Timeline;
import javafx.animation.KeyFrame;
import javafx.util.Duration;
import javafx.application.Platform;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * 把一个 JavaFX Stage 的底层 NSWindow 改造为「可原生全屏 + 透明标题栏 + 内容铺满」，
 * 并持续守护「红绿灯」按钮的垂直偏移。
 *
 * <h2>架构说明：为什么用「状态调和」而不是「事件补偿」</h2>
 * <p>
 * 进出原生全屏时，JavaFX Glass 会按自己的时序重置窗口的 styleMask /
 * titlebarAppearsTransparent 等属性，AppKit 也会在全屏退场动画结束后的
 * Layout Pass 中按 Auto Layout 约束重建红绿灯容器的 frame。这两套重置的
 * 发生时机由系统掌控，与任何「固定延时后补一刀」的方案都存在竞态：
 * 只要系统的重置发生在补偿之后（或分多次发生），属性就会永久丢失，
 * 红绿灯从此固定在标准标题栏的默认位置（即「顽固复原」）。
 * </p>
 * <p>
 * 因此本类不追逐任何事件、不做任何延时猜测，而是运行一个每帧执行的
 * 调和循环（reconciliation loop）：读取窗口与红绿灯容器的<b>实际状态</b>，
 * 与<b>期望状态</b>做差，只写回缺失的部分。特点：
 * </p>
 * <ul>
 *   <li><b>幂等</b>：稳态下每帧只做几次只读检查，零写入、零副作用，
 *       不会像反复 setStyleMask: 那样诱发额外的标题栏重排；</li>
 *   <li><b>自愈</b>：无论 Glass/AppKit 在哪个时刻、重置了多少次，
 *       最迟下一帧（≤16ms）即被修复，竞态窗口被根本消除；</li>
 *   <li><b>抗 Auto Layout 吸收</b>：窗口模式下偏移施加在
 *       NSTitlebarContainerView 的 frame 上而非 NSTitlebarView 的 boundsOrigin——
 *       取证表明 boundsOrigin 会被后续 Layout Pass 吸收进按钮自身 frame，
 *       造成偏移在视觉上自抵消（「顽固复原」的最终根因）；</li>
 *   <li><b>窗口 frame 几何自愈</b>：styleMask 翻搅（FSC 位被移除又恢复）可能
 *       使 NSThemeFrame 卡在「内容高 + 标题栏高」不再缩回，把整个标题栏顶出
 *       窗口上边缘；守护循环每帧比对 window frame 与 contentView 尺寸，
 *       不一致时固定左下角重设 frame 强制 AppKit 重新铺排；</li>
 *   <li><b>全屏常驻红绿灯（IDEA 风格）</b>：系统默认把红绿灯藏进鼠标悬停才滑出的
 *       全屏标题栏；本类在原生全屏期间把三个原生按钮重定位进窗口 contentView
 *       左上角并隐藏系统滑出容器，退出全屏时恢复回标题栏——按钮外观、悬停与
 *       点击行为（含绿泡泡退出全屏）完全保持原生；</li>
 *   <li><b>指针安全</b>：红绿灯容器每帧动态重查，全屏导致的视图树
 *       迁移/容器更换天然免疫；NSWindow 优先使用缓存的 Glass Window
 *       句柄（原生全屏期间同一 NSWindow 对象保持不变），不依赖
 *       全屏动画过程中不可靠的几何坐标匹配。</li>
 * </ul>
 * <p>
 * 必须在 JavaFX Application Thread（macOS 上即 AppKit 主线程）上、
 * 且 stage.show() 之后调用 {@link #install(double)}。
 * </p>
 */
public final class MacWindowHacker {

    private static final Logger log = LoggerFactory.getLogger(MacWindowHacker.class);

    /** NSWindowCollectionBehaviorFullScreenPrimary：绿泡泡可进原生全屏 */
    public static final long FULL_SCREEN_PRIMARY = 1L << 7;
    /** NSWindowStyleMaskFullScreen：系统在全屏期间置位，用于判断窗口是否处于原生全屏 */
    public static final long FULL_SCREEN_WINDOW_MASK = 1L << 14;
    /** NSWindowStyleMaskFullSizeContentView：内容区延伸到标题栏之下 */
    public static final long FULL_SIZE_CONTENT_VIEW = 1L << 15;
    /** NSWindowTitleVisibilityHidden */
    public static final long TITLE_HIDDEN = 1L;

    private static final long NSWindowCloseButton = 0L;
    private static final long NSWindowMiniaturizeButton = 1L;
    private static final long NSWindowZoomButton = 2L;
    /** 全屏重定位涉及的三个红绿灯按钮（close / miniaturize / zoom） */
    private static final long[] TRAFFIC_LIGHT_BUTTONS = {
            NSWindowCloseButton, NSWindowMiniaturizeButton, NSWindowZoomButton};
    /** 红绿灯按钮尺寸（pt） */
    private static final double BTN_SIZE = 14.0;
    private static Pointer[] trafficLightWrappers = new Pointer[3];
    /** 最左按钮距窗口左边距（与窗口模式默认位置一致） */
    private static final double BTN_LEFT = 9.0;
    /** 相邻按钮水平间距 */
    private static final double BTN_SPACING = 20.0;
    /** 按钮顶边距窗口顶边的距离：窗口模式实测视觉位置 (9, 929)@960 高 → 顶边距 17pt，
     *  全屏时保持一致，使红绿灯与自定义顶部栏组件继续居中对齐 */
    private static final double BTN_TOP_INSET = 17.0;
    /** 恢复按钮到标题栏时的默认 frame.y（NSTitlebarView 内，y 轴向上） */
    private static final double BTN_TITLEBAR_Y = 9.0;
    /** 自愈动作的日志节流间隔（避免 Glass 反复重置时刷屏） */
    private static final long HEAL_LOG_INTERVAL_NS = 1_000_000_000L;
    /** boundsOrigin 比对容差 */
    private static final double ORIGIN_EPSILON = 0.01;
    /** 窗口 frame 与 contentView 尺寸比对容差（吸收动画期亚像素抖动） */
    private static final double FRAME_GEOMETRY_EPSILON = 0.5;
    /** 退出全屏后的 frame 自愈宽限期：原生退场动画期间不介入，避免截断动画 */
    private static final long FULLSCREEN_EXIT_GRACE_NS = 1_500_000_000L;

    private final Stage stage;

    /** 缓存的 Glass 窗口对象：强引用防止 GC；原生全屏切换期间它保持不变，是最可靠的手柄 */
    private Window glassWindow;
    /** 与 glassWindow 对应的 NSWindow 指针 */
    private long nsWindowPtr;

    /** 红绿灯期望的垂直偏移量（pt） */
    private double yOffset;

    /** 每帧调和循环。保持强引用，防止被 GC */
    private AnimationTimer guardTimer;

    /** 上一次观察到的红绿灯容器指针，用于检测全屏导致的容器更换 */
    private long lastContainerPtr;
    /** 自愈日志节流时间戳 */
    private long lastHealLogAt;
    /** 窗口 frame 几何自愈日志节流时间戳（独立，防止被共享节流吞掉关键证据） */
    private long lastFrameHealLogAt;
    /** 最近一次退出全屏的时间戳（nanoTime），用于 frame 自愈宽限期 */
    private long lastFullScreenExitAt;
    /**
     * 缓存的 NSTitlebarView 指针。全屏期间按钮被重定位进 contentView 后，
     * 无法再经按钮反查标题栏视图，靠此缓存定位全屏滑出容器并将其隐藏。
     * NSTitlebarView 与窗口同生命周期（已取证：全屏往返指针不变），
     * 且本实例随 Stage 隐藏销毁，故缓存安全。
     */
    private long cachedTitlebarViewPtr;
    /** 探针日志节流时间戳（独立于自愈节流，避免被其抑制） */
    private long lastProbeLogAt;
    /** 自检专用：在此 nanoTime 之前挂起调和守护（用于隔离测试修复手段，避免守护干扰实验） */
    private long testSuspendGuardUntil;

    /** 内容区铺满修复的节流间隔：往返修复最多每秒一次，避免与 AppKit 高频对抗 */
    private static final long CONTENT_REPAIR_INTERVAL_NS = 1_000_000_000L;
    /** 内容区铺满修复：两阶段状态（false=待检测触发，true=已抖动 +1，下一帧精确还原） */
    private boolean contentRepairAwaitingRestore;
    /** 抖动前保存的 Stage 逻辑尺寸，还原阶段经 Glass 官方 resize 通道精确写回 */
    private double contentRepairRestoreW;
    private double contentRepairRestoreH;
    /** 内容区铺满修复日志节流时间戳（独立） */
    private long lastContentRepairLogAt;

    public MacWindowHacker(Stage stage) {
        this.stage = stage;
    }

    /**
     * 一次性安装：应用全部窗口属性并启动每帧自愈守护。
     * 必须在 stage.show() 之后、FX Application Thread 上调用。
     *
     * @param trafficLightYOffset 红绿灯垂直偏移量（pt），用于与自定义顶部栏居中对齐
     */
    public void install(double trafficLightYOffset) {
        this.yOffset = trafficLightYOffset;

        resolveNativeWindow();
        if (nsWindowPtr == 0L) {
            // 理论上 show() 之后必然能取到；即便取不到，调和循环也会持续重试解析
            log.warn("[MacWindowHacker] install 时暂未解析到 NSWindow，调和循环将持续重试");
        } else {
            Pointer window = new Pointer(nsWindowPtr);
            ensureFullScreenBehavior(window);
            ensureTransparentTitleBar(window);
        }

        startGuardLoop();

        // 记录退出全屏时刻：退场动画期间 frame 几何自愈需避让
        stage.fullScreenProperty().addListener((obs, wasFullScreen, isFullScreen) -> {
            if (Boolean.FALSE.equals(isFullScreen)) {
                lastFullScreenExitAt = System.nanoTime();
            }
        });

        // 窗口关闭时释放守护循环
        stage.setOnHidden(e -> dispose());

        log.info("[MacWindowHacker] 已安装：状态调和守护启动, yOffset={}", trafficLightYOffset);
    }

    /** 停止调和循环，释放资源。 */
    public void dispose() {
        if (guardTimer != null) {
            guardTimer.stop();
            guardTimer = null;
            log.info("[MacWindowHacker] 调和循环已停止");
        }
    }

    /**
     * 程序化进/出原生全屏（sender 传 NULL 即可）。
     */
    public void toggleFullScreen() {
        long ptr = resolveNativeWindow();
        if (ptr != 0L) {
            Objc.msgSendVoid(new Pointer(ptr), Objc.sel("toggleFullScreen:"), Pointer.NULL);
        }
    }

    // ------------------------------------------------------------------
    // 诊断 / 自检（用于验证红绿灯守护行为，不参与正常业务）
    // ------------------------------------------------------------------

    /**
     * Dump 当前原生窗口状态，供测试验证使用。
     * 输出 styleMask 各位、titlebarAppearsTransparent、titleVisibility，
     * 以及红绿灯容器的指针、isFlipped、当前 bounds origin。
     *
     * @param phase 诊断阶段的名称（用于日志标记）
     */
    public void dumpDiagnostics(String phase) {
        try {
            long ptr = resolveNativeWindow();
            if (ptr == 0L) {
                log.info("[SELFTEST][{}] NSWindow=<unresolved>", phase);
                return;
            }
            Pointer window = new Pointer(ptr);
            long mask = Objc.msgSendLong(window, Objc.sel("styleMask"));
            long transparent = Objc.msgSendLong(window, Objc.sel("titlebarAppearsTransparent"));
            long titleVis = Objc.msgSendLong(window, Objc.sel("titleVisibility"));

            String containerInfo = "nil";
            try {
                Pointer closeBtn = Objc.msgSend(window, Objc.sel("standardWindowButton:"), NSWindowCloseButton);
                if (!isNil(closeBtn)) {
                    Pointer container = Objc.msgSend(closeBtn, Objc.sel("superview"));
                    if (!isNil(container)) {
                        long flipped = Objc.msgSendLong(container, Objc.sel("isFlipped"));
                        Objc.NSRect bounds = Objc.msgSendRect(container, Objc.sel("bounds"));
                        StringBuilder sb = new StringBuilder();
                        sb.append(String.format("%s ptr=0x%s flipped=%s boundsOrigin=(%.2f, %.2f)",
                                Objc.className(container),
                                Long.toHexString(Pointer.nativeValue(container)),
                                flipped != 0L, bounds.x, bounds.y));
                        Pointer outer = Objc.msgSend(container, Objc.sel("superview"));
                        if (!isNil(outer)) {
                            Objc.NSRect containerFrame = Objc.msgSendRect(outer, Objc.sel("frame"));
                            sb.append(String.format(" %s.frame.y=%.1f h=%.1f",
                                    Objc.className(outer), containerFrame.y, containerFrame.height));
                        }
                        containerInfo = sb.toString();
                    }
                }
            } catch (Throwable t) {
                containerInfo = "<read failed: " + t + ">";
            }

            log.info("[SELFTEST][{}] NSWindow=0x{} styleMask={} [FullSizeContent={}, InFullScreen={}] "
                            + "transparent={} titleVisibility={} container[{}]",
                    phase, Long.toHexString(ptr), mask,
                    (mask & FULL_SIZE_CONTENT_VIEW) != 0L,
                    (mask & FULL_SCREEN_WINDOW_MASK) != 0L,
                    transparent, titleVis, containerInfo);
        } catch (Throwable t) {
            log.warn("[SELFTEST][{}] dump 失败", phase, t);
        }
    }

    /**
     * 深度取证：dump 红绿灯按钮的视图链（类名/frame/bounds/flipped/needsLayout），
     * 以及按钮在窗口坐标系中的真实视觉位置（convertRect:toView:nil）。
     * 用于定位「诊断读数正常但视觉复位」的偏差来源。
     *
     * @param phase 诊断阶段的名称（用于日志标记）
     */
    public void deepDiagnostics(String phase) {
        try {
            long ptr = resolveNativeWindow();
            if (ptr == 0L) {
                log.info("[DEEPDIAG][{}] NSWindow=<unresolved>", phase);
                return;
            }
            Pointer window = new Pointer(ptr);
            long mask = Objc.msgSendLong(window, Objc.sel("styleMask"));
            long transparent = Objc.msgSendLong(window, Objc.sel("titlebarAppearsTransparent"));
            log.info("[DEEPDIAG][{}] styleMask={} [FullSizeContent={}, InFullScreen={}] transparent={}",
                    phase, mask, (mask & FULL_SIZE_CONTENT_VIEW) != 0L,
                    (mask & FULL_SCREEN_WINDOW_MASK) != 0L, transparent);

            Pointer closeBtn = Objc.msgSend(window, Objc.sel("standardWindowButton:"), NSWindowCloseButton);
            if (isNil(closeBtn)) {
                log.info("[DEEPDIAG][{}] closeBtn=nil", phase);
                return;
            }

            // 按钮在窗口坐标系中的真实位置（frame + bounds 链换算后的渲染位置）
            try {
                Objc.NSRect selfBounds = Objc.msgSendRect(closeBtn, Objc.sel("bounds"));
                Objc.NSRect inWindow = Objc.msgSendRect(closeBtn, Objc.sel("convertRect:toView:"),
                        selfBounds, Pointer.NULL);
                log.info("[DEEPDIAG][{}] closeBtn 窗口内视觉位置=({}, {}) 尺寸={}x{}",
                        phase, inWindow.x, inWindow.y, inWindow.width, inWindow.height);
            } catch (Throwable t) {
                log.info("[DEEPDIAG][{}] convertRect 失败: {}", phase, t.toString());
            }

            // 从按钮向上的视图链，共 4 层
            Pointer v = closeBtn;
            for (int level = 0; level < 4 && !isNil(v); level++) {
                String cls = Objc.className(v);
                Objc.NSRect frame = Objc.msgSendRect(v, Objc.sel("frame"));
                Objc.NSRect bounds = Objc.msgSendRect(v, Objc.sel("bounds"));
                long flipped = Objc.msgSendLong(v, Objc.sel("isFlipped"));
                long needsLayout = Objc.msgSendLong(v, Objc.sel("needsLayout"));
                log.info("[DEEPDIAG][{}] L{} {} frame=({}, {} {}x{}) bounds=({}, {} {}x{}) flipped={} needsLayout={}",
                        phase, level, cls,
                        frame.x, frame.y, frame.width, frame.height,
                        bounds.x, bounds.y, bounds.width, bounds.height,
                        flipped != 0L, needsLayout != 0L);
                v = Objc.msgSend(v, Objc.sel("superview"));
            }
        } catch (Throwable t) {
            log.warn("[DEEPDIAG][{}] 失败", phase, t);
        }
    }

    /**
     * 内容几何取证：对比 JavaFX Stage/Scene 尺寸与原生窗口 frame、contentView 尺寸。
     * 用于追踪「GlassHostView 高度丢失 32pt（标题栏高度）」导致的顶部灰色横带。
     *
     * @param phase 诊断阶段的名称（用于日志标记）
     */
    public void dumpContentGeometry(String phase) {
        try {
            long ptr = resolveNativeWindow();
            if (ptr == 0L) {
                log.info("[CONTENTGEO][{}] NSWindow=<unresolved>", phase);
                return;
            }
            Pointer window = new Pointer(ptr);
            Objc.NSRect winFrame = readRect(window, Objc.sel("frame"));
            Pointer contentView = Objc.msgSend(window, Objc.sel("contentView"));
            Objc.NSRect cvFrame = isNil(contentView) ? null : readRect(contentView, Objc.sel("frame"));
            Objc.NSRect cvBounds = isNil(contentView) ? null : readRect(contentView, Objc.sel("bounds"));

            String firstChild = "<none>";
            if (!isNil(contentView) && subviewCount(contentView) > 0) {
                Pointer child = subviewAt(contentView, 0);
                if (!isNil(child)) {
                    Objc.NSRect cf = readRect(child, Objc.sel("frame"));
                    firstChild = String.format("%s frame=(%.1f,%.1f %.0fx%.0f)", Objc.className(child),
                            cf == null ? -1 : cf.x, cf == null ? -1 : cf.y,
                            cf == null ? -1 : cf.width, cf == null ? -1 : cf.height);
                }
            }

            double stageW = stage.getWidth();
            double stageH = stage.getHeight();
            double sceneW = stage.getScene() == null ? -1 : stage.getScene().getWidth();
            double sceneH = stage.getScene() == null ? -1 : stage.getScene().getHeight();

            log.info("[CONTENTGEO][{}] Stage=({},{} {}x{}) Scene={}x{} window.frame=({},{} {}x{}) "
                            + "contentView={} frame=({},{} {}x{}) bounds=({},{} {}x{}) firstChild[{}]",
                    phase,
                    stage.getX(), stage.getY(), stageW, stageH,
                    sceneW, sceneH,
                    winFrame == null ? -1 : winFrame.x, winFrame == null ? -1 : winFrame.y,
                    winFrame == null ? -1 : winFrame.width, winFrame == null ? -1 : winFrame.height,
                    isNil(contentView) ? "nil" : Objc.className(contentView),
                    cvFrame == null ? -1 : cvFrame.x, cvFrame == null ? -1 : cvFrame.y,
                    cvFrame == null ? -1 : cvFrame.width, cvFrame == null ? -1 : cvFrame.height,
                    cvBounds == null ? -1 : cvBounds.x, cvBounds == null ? -1 : cvBounds.y,
                    cvBounds == null ? -1 : cvBounds.width, cvBounds == null ? -1 : cvBounds.height,
                    firstChild);
        } catch (Throwable t) {
            log.warn("[CONTENTGEO][{}] 取证失败", phase, t);
        }
    }

    /**
     * 顶部横带取证：定位窗口顶部灰色横带由哪个视图绘制。
     * <p>
     * dump 内容：窗口 backgroundColor、contentView 及其全部直接子视图
     * （类名/frame/hidden）、标题栏容器的子视图，以及在顶部横带不同深度
     * 做 hitTest 命中的最上层视图。hitTest 命中 GlassHostView 说明该区域
     * 由 JavaFX 内容覆盖；命中标题栏类视图说明横带由 AppKit 标题栏绘制。
     * </p>
     *
     * @param phase 诊断阶段的名称（用于日志标记）
     */
    public void dumpTopStripForensics(String phase) {
        try {
            long ptr = resolveNativeWindow();
            if (ptr == 0L) {
                log.info("[TOPSTRIP][{}] NSWindow=<unresolved>", phase);
                return;
            }
            Pointer window = new Pointer(ptr);

            String bgColor = "<read failed>";
            try {
                Pointer color = Objc.msgSend(window, Objc.sel("backgroundColor"));
                bgColor = Objc.msgSendString(color, Objc.sel("description"));
            } catch (Throwable ignored) {
            }
            log.info("[TOPSTRIP][{}] window.backgroundColor={}", phase, bgColor);

            Pointer contentView = Objc.msgSend(window, Objc.sel("contentView"));
            if (isNil(contentView)) {
                log.info("[TOPSTRIP][{}] contentView=nil", phase);
                return;
            }
            Objc.NSRect cvb = readRect(contentView, Objc.sel("bounds"));
            log.info("[TOPSTRIP][{}] contentView={} flipped={} bounds=({},{} {}x{})",
                    phase, Objc.className(contentView),
                    Objc.msgSendLong(contentView, Objc.sel("isFlipped")) != 0L,
                    cvb == null ? -1 : cvb.x, cvb == null ? -1 : cvb.y,
                    cvb == null ? -1 : cvb.width, cvb == null ? -1 : cvb.height);
            if (cvb == null) {
                return;
            }

            long n = subviewCount(contentView);
            for (long i = 0; i < n; i++) {
                Pointer v = subviewAt(contentView, i);
                if (isNil(v)) {
                    continue;
                }
                Objc.NSRect f = readRect(v, Objc.sel("frame"));
                long hidden = Objc.msgSendLong(v, Objc.sel("isHidden"));
                log.info("[TOPSTRIP][{}] contentView.subview[{}] {} hidden={} frame=({},{} {}x{})",
                        phase, i, Objc.className(v), hidden,
                        f == null ? -1 : f.x, f == null ? -1 : f.y,
                        f == null ? -1 : f.width, f == null ? -1 : f.height);
            }

            // 标题栏容器自身及其子视图（是否有额外背景视图）
            Pointer closeBtn = Objc.msgSend(window, Objc.sel("standardWindowButton:"), NSWindowCloseButton);
            if (!isNil(closeBtn)) {
                Pointer titlebarView = Objc.msgSend(closeBtn, Objc.sel("superview"));
                if (!isNil(titlebarView)) {
                    Pointer container = Objc.msgSend(titlebarView, Objc.sel("superview"));
                    Objc.NSRect cf = isNil(container) ? null : readRect(container, Objc.sel("frame"));
                    log.info("[TOPSTRIP][{}] 标题栏链: {} in {} frame=({},{} {}x{})",
                            phase, Objc.className(titlebarView),
                            isNil(container) ? "<nil>" : Objc.className(container),
                            cf == null ? -1 : cf.x, cf == null ? -1 : cf.y,
                            cf == null ? -1 : cf.width, cf == null ? -1 : cf.height);
                    if (!isNil(container)) {
                        long m = subviewCount(container);
                        for (long j = 0; j < m; j++) {
                            Pointer v = subviewAt(container, j);
                            if (isNil(v)) {
                                continue;
                            }
                            Objc.NSRect f = readRect(v, Objc.sel("frame"));
                            long hidden = Objc.msgSendLong(v, Objc.sel("isHidden"));
                            log.info("[TOPSTRIP][{}] titlebarContainer.subview[{}] {} hidden={} frame=({},{} {}x{})",
                                    phase, j, Objc.className(v), hidden,
                                    f == null ? -1 : f.x, f == null ? -1 : f.y,
                                    f == null ? -1 : f.width, f == null ? -1 : f.height);
                        }
                    }
                }
            }

            // hitTest：顶部横带内自上而下 4/16/28/44pt 四个采样点（contentView 坐标系，y 轴向上）
            double[] fromTop = {4.0, 16.0, 28.0, 44.0};
            for (double d : fromTop) {
                Objc.NSPoint p = new Objc.NSPoint(600.0, cvb.height - d);
                Pointer hit = Objc.msgSend(contentView, Objc.sel("hitTest:"), p);
                if (isNil(hit)) {
                    log.info("[TOPSTRIP][{}] hitTest(top+{}pt)=nil", phase, d);
                    continue;
                }
                Objc.NSRect hf = readRect(hit, Objc.sel("frame"));
                log.info("[TOPSTRIP][{}] hitTest(距顶 {}pt) -> {} frame=({},{} {}x{}) hidden={}",
                        phase, d, Objc.className(hit),
                        hf == null ? -1 : hf.x, hf == null ? -1 : hf.y,
                        hf == null ? -1 : hf.width, hf == null ? -1 : hf.height,
                        Objc.msgSendLong(hit, Objc.sel("isHidden")));
            }
        } catch (Throwable t) {
            log.warn("[TOPSTRIP][{}] 取证失败", phase, t);
        }
    }

    /**
     * 取证专用：在独立后台线程以固定间隔采样容器 bounds 与按钮视觉位置。
     * <p>
     * JavaFX 脉冲内的读取永远看到「守护刚写入的值」，若 AppKit 在每次绘制前
     * 重置布局，脉冲内诊断无法察觉。跨线程采样与渲染节奏解耦，可捕获帧间重置。
     * 注意：跨线程读取 AppKit 状态仅供诊断取证，不可用于业务路径。
     * </p>
     *
     * @param durationMs 采样的持续时间（毫秒）
     * @param intervalMs 采样的间隔时间（毫秒）
     */
    public void startOffThreadSampler(long durationMs, long intervalMs) {
        // Window.getWindows() 仅允许在事件线程调用：先在 FX 线程解析指针，
        // 采样线程只读取 AppKit 视图状态（诊断取证用途）
        long ptr = resolveNativeWindow();
        if (ptr == 0L) {
            log.warn("[SAMPLER] 无法解析 NSWindow，跳过采样");
            return;
        }
        Thread sampler = new Thread(() -> {
            long t0 = System.currentTimeMillis();
            long deadline = t0 + durationMs;
            log.info("[SAMPLER] 跨线程采样开始: {}ms / 间隔 {}ms", durationMs, intervalMs);
            Pointer window = new Pointer(ptr);
            while (System.currentTimeMillis() < deadline) {
                try {
                    Pointer closeBtn = Objc.msgSend(window, Objc.sel("standardWindowButton:"), NSWindowCloseButton);
                    if (!isNil(closeBtn)) {
                        Pointer container = Objc.msgSend(closeBtn, Objc.sel("superview"));
                        Objc.NSRect bounds = Objc.msgSendRect(container, Objc.sel("bounds"));
                        Objc.NSRect selfB = Objc.msgSendRect(closeBtn, Objc.sel("bounds"));
                        Objc.NSRect inWin = Objc.msgSendRect(closeBtn, Objc.sel("convertRect:toView:"),
                                selfB, Pointer.NULL);
                        Pointer cv = Objc.msgSend(window, Objc.sel("contentView"));
                        double contentH = -1.0;
                        if (!isNil(cv)) {
                            try {
                                contentH = Objc.msgSendRect(cv, Objc.sel("bounds")).height;
                            } catch (Throwable ignored) {
                            }
                        }
                        log.info("[SAMPLER] t+{}ms container.boundsOrigin=({}, {}) closeBtn视觉位置=({}, {}) contentH={}",
                                System.currentTimeMillis() - t0,
                                bounds.x, bounds.y, inWin.x, inWin.y, contentH);
                    }
                    //noinspection BusyWait
                    Thread.sleep(intervalMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (Throwable t) {
                    log.warn("[SAMPLER] 采样异常（仅报告首次）: {}", t.toString());
                    break;
                }
            }
            log.info("[SAMPLER] 采样结束");
        }, "traffic-light-sampler");
        sampler.setDaemon(true);
        sampler.start();
    }

    /**
     * 红绿灯全屏往返自检：自动执行「进入全屏 → 退出全屏 → 故障注入」，并在各关键阶段 dump 原生状态。
     * <p>
     * 故障注入阶段会人为移除 FullSizeContentView、关闭标题栏透明、重置容器偏移，
     * 精确模拟 JavaFX Glass 在受影响系统上对窗口属性的冲刷，用于证明调和守护
     * 能在下一帧自动修复——这正是旧方案「顽固复原」Bug 的对抗场景。
     * 结束后自动退出应用。
     * </p>
     */
    public void runTrafficLightSelfTest() {
        log.info("[SELFTEST] 红绿灯全屏往返自检开始（约 16 秒）");
        Timeline timeline = new Timeline(
                new KeyFrame(Duration.ZERO, e -> {
                    dumpDiagnostics("baseline");
                    deepDiagnostics("baseline");
                    dumpTopStripForensics("baseline");
                    dumpContentGeometry("baseline");
                }),
                new KeyFrame(Duration.millis(1500), e -> {
                    log.info("[SELFTEST] >>> 进入全屏");
                    toggleFullScreen();
                }),
                new KeyFrame(Duration.millis(3500), e ->
                        startOffThreadSampler(1200, 100)),
                new KeyFrame(Duration.millis(5000), e -> {
                    dumpDiagnostics("in-fullscreen");
                    deepDiagnostics("in-fullscreen");
                }),
                new KeyFrame(Duration.millis(6500), e -> {
                    log.info("[SELFTEST] >>> 退出全屏");
                    toggleFullScreen();
                }),
                new KeyFrame(Duration.millis(7500), e ->
                        startOffThreadSampler(4000, 100)),
                new KeyFrame(Duration.millis(11800), e -> {
                    dumpDiagnostics("after-exit");
                    deepDiagnostics("after-exit");
                    dumpTopStripForensics("after-exit");
                    dumpContentGeometry("after-exit");
                }),
                new KeyFrame(Duration.millis(12800), e -> {
                    log.info("[SELFTEST] >>> 注入故障：模拟 Glass 冲刷窗口属性");
                    sabotageForTest();
                }),
                new KeyFrame(Duration.millis(13000), e ->
                        startOffThreadSampler(2400, 100)),
                new KeyFrame(Duration.millis(13800), e -> {
                    dumpDiagnostics("after-sabotage");
                    deepDiagnostics("after-sabotage");
                    dumpContentGeometry("after-sabotage");
                }),
                // 灰带（内容区高度丢失）由守护层 ensureContentFillsWindow 自动修复：
                // 故障注入后观察 after-sabotage / final 两处 CONTENTGEO 是否恢复铺满即可。
                new KeyFrame(Duration.millis(15500), e -> {
                    dumpDiagnostics("final");
                    deepDiagnostics("final");
                    dumpContentGeometry("final");
                    log.info("[SELFTEST] 自检结束，退出应用");
                    Platform.exit();
                })
        );
        timeline.play();
    }

    /**
     * 自检专用：人为破坏窗口状态。
     * 精确复现「全屏退出后」的真实损坏形态：styleMask/透明被冲刷、
     * 容器 frame 被 AppKit tile 重置回自然位置、NSTitlebarView 残留非零 boundsOrigin。
     */
    private void sabotageForTest() {
        try {
            long ptr = resolveNativeWindow();
            if (ptr == 0L) {
                return;
            }
            Pointer window = new Pointer(ptr);
            long mask = Objc.msgSendLong(window, Objc.sel("styleMask"));
            Objc.msgSendVoid(window, Objc.sel("setStyleMask:"), mask & ~FULL_SIZE_CONTENT_VIEW);
            Objc.msgSendVoid(window, Objc.sel("setTitlebarAppearsTransparent:"), 0L);
            Pointer closeBtn = Objc.msgSend(window, Objc.sel("standardWindowButton:"), NSWindowCloseButton);
            if (!isNil(closeBtn)) {
                Pointer titlebarView = Objc.msgSend(closeBtn, Objc.sel("superview"));
                if (!isNil(titlebarView)) {
                    // 残留非零 boundsOrigin（模拟被 Auto Layout 吸收前的状态）
                    Objc.msgSendVoid(titlebarView, Objc.sel("setBoundsOrigin:"), new Objc.NSPoint(0.0, yOffset));
                    // 容器 frame 重置回自然铺排位置（模拟 AppKit tile 抹掉偏移）
                    Pointer containerView = Objc.msgSend(titlebarView, Objc.sel("superview"));
                    Pointer parent = isNil(containerView) ? null
                            : Objc.msgSend(containerView, Objc.sel("superview"));
                    if (!isNil(containerView) && !isNil(parent)) {
                        Objc.NSRect cf = readRect(containerView, Objc.sel("frame"));
                        Objc.NSRect pf = readRect(parent, Objc.sel("frame"));
                        if (cf != null && pf != null) {
                            double naturalY = pf.height - cf.height;
                            Objc.msgSendVoid(containerView, Objc.sel("setFrameOrigin:"),
                                    new Objc.NSPoint(cf.x, naturalY));
                        }
                    }
                }
            }
            log.info("[SELFTEST] 故障已注入：FullSizeContent 移除 / 透明关闭 / 容器 frame 复位 / boundsOrigin 残留");
        } catch (Throwable t) {
            log.warn("[SELFTEST] 故障注入失败", t);
        }
    }

    // ------------------------------------------------------------------
    // 每帧调和循环：读取实际状态 -> 与期望状态做差 -> 只写回差异
    // ------------------------------------------------------------------

    private void startGuardLoop() {
        guardTimer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                try {
                    reconcile();
                } catch (Throwable t) {
                    // 单帧异常不允许终止守护循环
                    log.debug("[MacWindowHacker] 调和帧执行异常", t);
                }
            }
        };
        guardTimer.start();
    }

    private void reconcile() {
        // 自检修复实验期间可临时挂起守护，避免干扰隔离实验
        if (testSuspendGuardUntil != 0L && System.nanoTime() - testSuspendGuardUntil < 0L) {
            return;
        }
        long ptr = resolveNativeWindow();
        if (ptr == 0L) {
            return;
        }
        Pointer window = new Pointer(ptr);

        boolean inNativeFullScreen = ensureWindowAttributes(window);
        if (!inNativeFullScreen) {
            ensureWindowFrameGeometry(window);
            ensureContentFillsWindow(window);
        }
        applyTrafficLightOffset(window, inNativeFullScreen);
    }

    /**
     * 幂等修复被 JavaFX Glass / AppKit 冲刷掉的窗口属性。
     * <p>
     * 只读后写差：稳态下属性齐全时全部走只读分支，不会触发任何重排；
     * 一旦检测到缺失（典型时机：退出全屏动画结束后 Glass 重置 styleMask），
     * 立即写回。原生全屏期间（NSFullScreenWindowMask 置位）窗口形态由系统接管，
     * 此时不动 styleMask / 透明属性，待退出全屏后的第一帧立刻修复。
     * </p>
     *
     * @return 窗口当前是否处于原生全屏
     */
    private boolean ensureWindowAttributes(Pointer window) {
        long mask = Objc.msgSendLong(window, Objc.sel("styleMask"));
        boolean inNativeFullScreen = (mask & FULL_SCREEN_WINDOW_MASK) != 0L;

        if (!inNativeFullScreen) {
            if ((mask & FULL_SIZE_CONTENT_VIEW) == 0L) {
                Objc.msgSendVoid(window, Objc.sel("setStyleMask:"), mask | FULL_SIZE_CONTENT_VIEW);
                logHeal("检测到 styleMask 丢失 FullSizeContentView，已修复");
            }
            if (Objc.msgSendLong(window, Objc.sel("titlebarAppearsTransparent")) == 0L) {
                Objc.msgSendVoid(window, Objc.sel("setTitlebarAppearsTransparent:"), 1L);
                logHeal("检测到 titlebarAppearsTransparent 被重置，已修复");
            }
            if (Objc.msgSendLong(window, Objc.sel("respondsToSelector:"), Objc.sel("titlebarSeparatorStyle")) != 0L) {
                if (Objc.msgSendLong(window, Objc.sel("titlebarSeparatorStyle")) != 1L) { // NSTitlebarSeparatorStyleNone = 1
                    Objc.msgSendVoid(window, Objc.sel("setTitlebarSeparatorStyle:"), 1L);
                    logHeal("检测到 titlebarSeparatorStyle 被重置，已修复");
                }
            }
        }

        if (Objc.msgSendLong(window, Objc.sel("titleVisibility")) != TITLE_HIDDEN) {
            Objc.msgSendVoid(window, Objc.sel("setTitleVisibility:"), TITLE_HIDDEN);
        }

        long behavior = Objc.msgSendLong(window, Objc.sel("collectionBehavior"));
        if ((behavior & FULL_SCREEN_PRIMARY) == 0L) {
            Objc.msgSendVoid(window, Objc.sel("setCollectionBehavior:"), behavior | FULL_SCREEN_PRIMARY);
        }
        return inNativeFullScreen;
    }

    /**
     * 修复 styleMask 翻搅导致的窗口 frame 几何卡死。
     * <p>
     * 取证发现：FullSizeContentView 位被移除又重新置回后（模拟 Glass 冲刷），
     * 窗口 frame 可能卡在错误高度不再缩回（992 而非 960），把整个标题栏顶出
     * 窗口上边缘——此时红绿灯相对主题框架的偏移仍然正确，视觉上却整体错位。
     * </p>
     * <p>
     * 期望尺寸锚定 <b>Stage 尺寸</b>（JavaFX 侧的权威几何）而非 contentView 的
     * 瞬时 bounds：取证测试 5 证明翻搅过渡期 contentView 会短暂处于退化尺寸，
     * 若以它为锚会把窗口压扁（曾把 1200x960 压成 1200x32）。FSC 开启时
     * 窗口 frame 尺寸应精确等于 Stage 尺寸；检测到偏差且窗口既不在原生全屏、
     * 也不在用户拖动缩放中时，固定左下角重设 frame，强制 AppKit 重新铺排。
     * </p>
     */
    private void ensureWindowFrameGeometry(Pointer window) {
        if (stage.isFullScreen() || stage.isIconified()) {
            return;
        }
        // 退出全屏的原生退场动画（约 1s）期间 frame 正在向 Stage 尺寸收敛，
        // 此时写入会截断动画；宽限期内避让，动画结束后若仍卡死再修复
        if (lastFullScreenExitAt != 0L
                && System.nanoTime() - lastFullScreenExitAt < FULLSCREEN_EXIT_GRACE_NS) {
            return;
        }
        if (Objc.msgSendLong(window, Objc.sel("inLiveResize")) != 0L) {
            return;
        }
        double stageW = stage.getWidth();
        double stageH = stage.getHeight();
        if (stageW < 100.0 || stageH < 100.0) {
            return; // Stage 尺寸退化（最小化过渡等），不介入
        }
        Objc.NSRect frame = readRect(window, Objc.sel("frame"));
        if (frame == null) {
            return;
        }
        if (Math.abs(frame.width - stageW) < FRAME_GEOMETRY_EPSILON
                && Math.abs(frame.height - stageH) < FRAME_GEOMETRY_EPSILON) {
            return;
        }
        Objc.msgSendVoid(window, Objc.sel("setFrame:display:"),
                new Objc.NSRect(frame.x, frame.y, stageW, stageH), 1L);
        logHealFrame(String.format("窗口 frame 几何卡死已修复: (%.0fx%.0f) -> (%.0fx%.0f)",
                frame.width, frame.height, stageW, stageH));
    }

    /**
     * 修复「内容区高度丢失 → 顶部灰色横带」。
     * <p>
     * 取证结论：FullSizeContentView（FSC）置位时，contentView（GlassHostView）
     * 本应与窗口 frame 等高、铺满到标题栏之下。但全屏往返 / styleMask 翻搅后，
     * Glass 可能把内容区卡在「窗口高 − 标题栏高(32pt)」不再铺回，顶部空出的
     * 32pt 由 AppKit 按标准标题栏填色——这就是灰色横带。此时窗口属性
     * （FSC/透明）读起来全部正常，属于纯几何层损坏，属性自愈无法覆盖。
     * </p>
     * <p>
     * 修复手段经实验筛选（REPAIR-A/B/C + 取证测试 12/13）：
     * </p>
     * <ul>
     *   <li>A「间隔翻转 FSC」证伪——改 styleMask 会触发 Glass 按其感知的旧内容
     *       尺寸反向压缩窗口 frame，连 Stage 一起污染；</li>
     *   <li>B「调用 delegate windowDidResize:」无效——只通知 JavaFX 而不驱动
     *       AppKit 重铺 contentView；</li>
     *   <li>C「真实 resize 往返」有效——制造一次窗口尺寸的真实变化（+1 再还原），
     *       AppKit 即在 FSC 生效的前提下把内容区重新铺满整窗。</li>
     * </ul>
     * <p>
     * <b>关键（取证测试 12/13）</b>：resize 往返必须经 <b>Glass 官方通道</b>
     * （{@code com.sun.glass.ui.Window#setBounds}）而非直接 JNA {@code setFrame:}。
     * Scene 尺寸跟随 ViewEvent.RESIZE（View 尺寸镜像）、Stage 尺寸跟随
     * WindowEvent.RESIZE（Window 尺寸镜像），两者都只在 Glass 亲自发起/处理
     * resize 时才回传。绕过 Glass 的原生 setFrame 虽然能把 contentView 铺回
     * 960，但 Window/View 镜像与事件都不更新，Scene 会永久停在损坏期的 928
     * （原生 960 / Scene 928 的撕裂）。经 Glass 通道往返则原生内容区与
     * Scene/Stage 尺寸一并复原。
     * </p>
     * <p>
     * 实现为两阶段：本帧经 Glass 通道把窗口高度 +1 制造真实 resize，下一帧
     * 经同一通道精确写回保存的 Stage 逻辑尺寸。与几何自愈同样的门控
     * （全屏/图标化/实时缩放/退全屏宽限期），外加 1s 节流，避免在无法收敛的
     * 场景下高频抖动窗口。
     * </p>
     */
    private void ensureContentFillsWindow(Pointer window) {
        if (stage.isFullScreen() || stage.isIconified()) {
            return;
        }
        if (lastFullScreenExitAt != 0L
                && System.nanoTime() - lastFullScreenExitAt < FULLSCREEN_EXIT_GRACE_NS) {
            return;
        }
        if (Objc.msgSendLong(window, Objc.sel("inLiveResize")) != 0L) {
            return;
        }

        // 第二阶段：上一帧已经 Glass 通道抖动 +1，本帧精确还原 Stage 逻辑尺寸，完成往返。
        // 经 Glass 官方 resize 通道写回，Glass 会同步更新 Window / View 尺寸镜像并
        // 回传 WindowEvent.RESIZE 与 ViewEvent.RESIZE，Scene 尺寸随之复原。
        if (contentRepairAwaitingRestore) {
            contentRepairAwaitingRestore = false;
            Window glass = glassWindow;
            if (glass != null) {
                glass.setBounds(0, 0, false, false,
                        (float) contentRepairRestoreW, (float) contentRepairRestoreH,
                        0, 0, 0, 0);
                logContentRepair(String.format(
                        "resize 往返已还原（Glass 官方通道）: %.0fx%.0f，Scene 尺寸随事件回传同步",
                        contentRepairRestoreW, contentRepairRestoreH));
            }
            return;
        }

        long mask = Objc.msgSendLong(window, Objc.sel("styleMask"));
        if ((mask & FULL_SIZE_CONTENT_VIEW) == 0L) {
            return; // FSC 未置位时内容区本就不铺满，交由属性自愈先修复 FSC
        }

        Objc.NSRect winFrame = readRect(window, Objc.sel("frame"));
        if (winFrame == null) {
            return;
        }
        Pointer contentView = Objc.msgSend(window, Objc.sel("contentView"));
        if (isNil(contentView)) {
            return;
        }
        Objc.NSRect cvBounds = readRect(contentView, Objc.sel("bounds"));
        if (cvBounds == null) {
            return;
        }

        // 内容区应等于窗口高度；明显偏矮（>2pt，排除亚像素舍入）即灰带损坏
        double deficit = winFrame.height - cvBounds.height;
        if (deficit <= 2.0) {
            return;
        }

        // 修复必须经 Glass 官方 resize 通道：直接用 JNA setFrame 会绕过 Glass，
        // 其 Window / View 尺寸镜像与 WindowEvent/ViewEvent.RESIZE 都不回传，
        // Scene 尺寸会停留在损坏期的高度（取证测试 13：原生 960 / Scene 928）。
        Window glass = glassWindow;
        if (glass == null) {
            return;
        }

        long now = System.nanoTime();
        if (now - lastContentRepairLogAt < CONTENT_REPAIR_INTERVAL_NS) {
            return; // 节流：往返修复最多每秒一次
        }
        lastContentRepairLogAt = now;

        // 第一阶段：保存 Stage 逻辑尺寸，经 Glass 通道把窗口高度 +1，制造一次真实
        // resize；AppKit 在 FSC 生效下重铺内容区，Glass 同步回传尺寸事件。
        double stageW = stage.getWidth();
        double stageH = stage.getHeight();
        contentRepairRestoreW = stageW;
        contentRepairRestoreH = stageH;
        contentRepairAwaitingRestore = true;
        glass.setBounds(0, 0, false, false,
                (float) stageW, (float) (stageH + 1.0), 0, 0, 0, 0);
        logContentRepair(String.format(
                "检测到内容区高度丢失 %.0fpt（顶部灰带），经 Glass 通道触发 resize 往返: %.0fx%.0f -> %.0fx%.0f",
                deficit, stageW, stageH, stageW, stageH + 1.0));
    }

    /**
     * 守护红绿灯的位置（三策略）。
     *
     * <h3>为什么不能只用 boundsOrigin（「顽固复原」的真正根因）</h3>
     * <p>
     * 取证发现：对 NSTitlebarView 设置 boundsOrigin 偏移后，任何一次后续的
     * Auto Layout 布局（全屏退出的 Layout Pass、styleMask 变化、窗口缩放）
     * 都会在「已偏移的坐标系」里重新求解红绿灯按钮的约束，把偏移量直接
     * <b>吸收进按钮自身的 frame</b>（例如 frame.y 从 9 变为 9+offset）。
     * 此时 boundsOrigin 与按钮 frame 的偏移互相抵消，渲染位置精确回到默认值；
     * 且 boundsOrigin 本身仍保持为偏移值，一切读起来都「正常」——
     * 这就是偏移在视觉上丢失、而诊断数据始终显示正常的原因。
     * </p>
     *
     * <h3>三策略</h3>
     * <ul>
     *   <li><b>普通窗口模式</b>：偏移施加在 NSTitlebarContainerView 的 FRAME 上。
     *       容器 frame 位于标题栏内部约束系统之外，不会被 Auto Layout 吸收；
     *       AppKit 重新铺排（tile）时 frame 会被重置，守护循环随即重新施加。
     *       同时强制保证 NSTitlebarView 的 boundsOrigin 为 0，一旦清零立即
     *       触发一次布局，把曾被「烤进」按钮 frame 的残留偏移冲洗掉。</li>
     *   <li><b>原生全屏中（IDEA 风格常驻红绿灯）</b>：系统默认把红绿灯藏进
     *       鼠标悬停才滑出的全屏标题栏（NSToolbarFullScreenContentView）。
     *       参照 IDEA/JBR 的做法，把三个原生按钮<b>重定位</b>进窗口 contentView
     *       左上角并隐藏系统的全屏标题栏滑出容器——按钮保持原生外观与行为
     *       （关闭/最小化/退出全屏），全屏期间常驻可见，与自定义顶部栏对齐。</li>
     *   <li><b>退出全屏</b>：把按钮放回 NSTitlebarView 默认位置，
     *       随后由窗口模式策略接管偏移。</li>
     * </ul>
     */
    private void applyTrafficLightOffset(Pointer window, boolean inNativeFullScreen) {
        Pointer closeBtn = Objc.msgSend(window, Objc.sel("standardWindowButton:"), NSWindowCloseButton);
        if (isNil(closeBtn)) {
            return;
        }

        if (inNativeFullScreen) {
            ensureTrafficLightsInContentView(window, closeBtn);
            return;
        }

        // 窗口模式：若按钮仍停留在全屏期间重定位的 contentView 里，先恢复回标题栏
        Pointer sup = Objc.msgSend(closeBtn, Objc.sel("superview"));
        Pointer contentView = Objc.msgSend(window, Objc.sel("contentView"));
        if (!isNil(sup) && !isNil(contentView)
                && Pointer.nativeValue(sup) == Pointer.nativeValue(contentView)) {
            restoreTrafficLightsToTitlebar(window, contentView);
            return; // 恢复完成或层级未归位，下一帧继续
        }

        Pointer titlebarView = sup;
        if (isNil(titlebarView)) {
            return;
        }

        long containerPtr = Pointer.nativeValue(titlebarView);
        if (containerPtr != lastContainerPtr) {
            log.info("[MacWindowHacker] 红绿灯容器(NSTitlebarView)变化: {} -> {}",
                    lastContainerPtr == 0L ? "<none>" : "0x" + Long.toHexString(lastContainerPtr),
                    "0x" + Long.toHexString(containerPtr));
            lastContainerPtr = containerPtr;
        }
        cachedTitlebarViewPtr = containerPtr;

        applyWindowedFrameOffset(titlebarView);
    }

    /**
     * 全屏中：把三个红绿灯按钮重定位进窗口 contentView 左上角（IDEA 风格）。
     * <p>
     * 按钮保留原生类实例（_NSThemeCloseWidget 等），关闭/最小化/缩放（退出全屏）
     * 行为与悬停效果完全由系统维持，与所在视图层级无关。每帧幂等调和：
     * 不在 contentView 就搬入、位置不符就纠正、被后续加入的子视图盖住就置顶。
     * 同时隐藏系统的全屏标题栏滑出容器，避免鼠标悬停顶部时滑出一条空标题栏。
     * </p>
     */
    private void ensureTrafficLightsInContentView(Pointer window, Pointer closeBtn) {
        // 按钮尚在标题栏时缓存 NSTitlebarView（退出全屏恢复与隐藏滑出容器都要用）
        Pointer currentSup = Objc.msgSend(closeBtn, Objc.sel("superview"));
        if (!isNil(currentSup) && "NSTitlebarView".equals(Objc.className(currentSup))) {
            cachedTitlebarViewPtr = Pointer.nativeValue(currentSup);
        }

        Pointer contentView = Objc.msgSend(window, Objc.sel("contentView"));
        if (isNil(contentView)) {
            return;
        }
        Objc.NSRect cb = readRect(contentView, Objc.sel("bounds"));
        if (cb == null || cb.width < 100.0 || cb.height < 100.0) {
            return; // 全屏过渡期几何未稳定
        }

        if (trafficLightWrappers[0] == null) {
            for (int i = 0; i < 3; i++) {
                Pointer nsViewClass = Objc.getClass("NSView");
                Pointer alloc = Objc.msgSend(nsViewClass, Objc.sel("alloc"));
                trafficLightWrappers[i] = Objc.msgSend(alloc, Objc.sel("initWithFrame:"), new Objc.NSRect(0, 0, BTN_SIZE, BTN_SIZE));
            }
        }

        boolean flipped = Objc.msgSendLong(contentView, Objc.sel("isFlipped")) != 0L;
        double targetY = flipped ? BTN_TOP_INSET : cb.height - BTN_TOP_INSET - BTN_SIZE;

        for (int i = 0; i < TRAFFIC_LIGHT_BUTTONS.length; i++) {
            Pointer btn = Objc.msgSend(window, Objc.sel("standardWindowButton:"), TRAFFIC_LIGHT_BUTTONS[i]);
            if (isNil(btn)) continue;

            Pointer wrapper = trafficLightWrappers[i];
            Pointer sup = Objc.msgSend(btn, Objc.sel("superview"));
            if (isNil(sup) || Pointer.nativeValue(sup) != Pointer.nativeValue(wrapper)) {
                Objc.msgSendVoid(btn, Objc.sel("removeFromSuperview"));
                Objc.msgSendVoid(btn, Objc.sel("setTranslatesAutoresizingMaskIntoConstraints:"), 0L);
                Objc.msgSendVoid(wrapper, Objc.sel("addSubview:"), btn);
            }

            Pointer wrapperSup = Objc.msgSend(wrapper, Objc.sel("superview"));
            if (isNil(wrapperSup) || Pointer.nativeValue(wrapperSup) != Pointer.nativeValue(contentView)) {
                Objc.msgSendVoid(wrapper, Objc.sel("removeFromSuperview"));
                Objc.msgSendVoid(contentView, Objc.sel("addSubview:"), wrapper);
                if (i == 0) {
                    log.info("[MacWindowHacker] 全屏：启用逆向坐标系容器 (Wrapper) 隔离，防抖等级 MAX");
                }
            }

            Pointer layer = Objc.msgSend(btn, Objc.sel("layer"));
            if (!isNil(layer)) {
                Objc.msgSendVoid(layer, Objc.sel("removeAllAnimations"));
            }

            double targetX = BTN_LEFT + BTN_SPACING * i;
            Objc.NSRect f = readRect(btn, Objc.sel("frame"));
            if (f != null) {
                // 核心修复：不修改原生按钮 frame (避免互拉扯)，而是通过 Wrapper 的 boundsOrigin 做逆向抵消
                Objc.msgSendVoid(wrapper, Objc.sel("setFrame:"),
                        new Objc.NSRect(targetX, targetY, f.width, f.height));
                Objc.msgSendVoid(wrapper, Objc.sel("setBoundsOrigin:"),
                        new Objc.NSPoint(f.x, f.y));
            }
        }

        // 置顶守护
        Pointer last = lastSubview(contentView);
        boolean isTopOurs = false;
        if (!isNil(last)) {
            for (int i = 0; i < 3; i++) {
                if (trafficLightWrappers[i] != null && Pointer.nativeValue(last) == Pointer.nativeValue(trafficLightWrappers[i])) {
                    isTopOurs = true;
                    break;
                }
            }
            if (!isTopOurs) {
                for (int i = 0; i < 3; i++) {
                    Pointer wrapper = trafficLightWrappers[i];
                    if (wrapper != null) {
                        Objc.msgSendVoid(wrapper, Objc.sel("removeFromSuperview"));
                        Objc.msgSendVoid(contentView, Objc.sel("addSubview:"), wrapper);
                    }
                }
            }
        }

        hideFullscreenTitlebarChrome();
    }

    /**
     * 隐藏全屏标题栏的滑出容器（NSToolbarFullScreenContentView）。
     * <p>
     * 按钮已搬入 contentView，系统悬停顶部滑出的标题栏变成空条；
     * 每帧保持其隐藏，与系统的滑出动画对抗时以隐藏为准。
     * 经缓存的 NSTitlebarView 向上两级定位：NSTitlebarView →
     * NSTitlebarContainerView → NSToolbarFullScreenContentView。
     * </p>
     */
    private void hideFullscreenTitlebarChrome() {
        if (cachedTitlebarViewPtr == 0L) {
            return;
        }
        Pointer titlebarView = new Pointer(cachedTitlebarViewPtr);
        Pointer container = Objc.msgSend(titlebarView, Objc.sel("superview"));
        if (isNil(container)) {
            return;
        }
        Pointer chrome = Objc.msgSend(container, Objc.sel("superview"));
        if (isNil(chrome)) {
            return;
        }
        if (!"NSToolbarFullScreenContentView".equals(Objc.className(chrome))) {
            return; // 层级与预期不符（窗口模式或结构变化），不动
        }
        if (Objc.msgSendLong(chrome, Objc.sel("isHidden")) == 0L) {
            Objc.msgSendVoid(chrome, Objc.sel("setHidden:"), 1L);
            log.info("[MacWindowHacker] 全屏：已隐藏系统标题栏滑出容器，避免空条滑出");
        }
    }

    /**
     * 退出全屏后：把按钮从 contentView 放回 NSTitlebarView 默认位置。
     * <p>
     * 需等待视图层级归位（标题栏容器重新挂回非 flipped 的 NSThemeFrame），
     * 未归位时下一帧重试。恢复后由窗口模式策略接管垂直偏移。
     * </p>
     */
    private void restoreTrafficLightsToTitlebar(Pointer window, Pointer contentView) {
        // 全屏期间 contentView 是 GlassHostView，标题栏层级可能挂在其父视图 NSThemeFrame 下，
        // 两层都扫描；实证中系统退场时会自行收回按钮，此路径为跨版本兜底
        Pointer titlebarView = findTitlebarView(contentView);
        if (isNil(titlebarView)) {
            titlebarView = findTitlebarView(Objc.msgSend(contentView, Objc.sel("superview")));
        }
        if (isNil(titlebarView)) {
            logProbe("红绿灯恢复等待中：标题栏层级尚未归位（contentView 子树未找到 NSTitlebarView）");
            return;
        }
        Pointer container = Objc.msgSend(titlebarView, Objc.sel("superview"));
        Pointer chromeParent = isNil(container) ? null : Objc.msgSend(container, Objc.sel("superview"));
        if (!isNil(chromeParent) && Objc.msgSendLong(chromeParent, Objc.sel("isFlipped")) != 0L) {
            logProbe("红绿灯恢复等待中：容器仍挂在全屏层级 {} 下", Objc.className(chromeParent));
            return;
        }

        for (int i = 0; i < TRAFFIC_LIGHT_BUTTONS.length; i++) {
            Pointer btn = Objc.msgSend(window, Objc.sel("standardWindowButton:"), TRAFFIC_LIGHT_BUTTONS[i]);
            if (isNil(btn)) {
                continue;
            }
            Objc.msgSendVoid(btn, Objc.sel("removeFromSuperview"));
            Objc.msgSendVoid(btn, Objc.sel("setTranslatesAutoresizingMaskIntoConstraints:"), 1L);
            Objc.msgSendVoid(titlebarView, Objc.sel("addSubview:"), btn);
            Objc.msgSendVoid(btn, Objc.sel("setFrame:"),
                    new Objc.NSRect(BTN_LEFT + BTN_SPACING * i, BTN_TITLEBAR_Y, BTN_SIZE, BTN_SIZE));
            
            if (trafficLightWrappers[i] != null) {
                Objc.msgSendVoid(trafficLightWrappers[i], Objc.sel("removeFromSuperview"));
            }
        }
        cachedTitlebarViewPtr = Pointer.nativeValue(titlebarView);
        log.info("[MacWindowHacker] 退出全屏：红绿灯已恢复到标题栏，窗口模式守护接管");
    }

    /**
     * 在 contentView（NSThemeFrame）子树中查找 NSTitlebarView：
     * NSThemeFrame → NSTitlebarContainerView → NSTitlebarView。
     * 用于按钮被重定位后无法经按钮反查标题栏的场景。
     */
    private Pointer findTitlebarView(Pointer root) {
        if (isNil(root)) {
            return null;
        }
        long n = subviewCount(root);
        for (long i = 0; i < n; i++) {
            Pointer v = subviewAt(root, i);
            if (isNil(v)) {
                continue;
            }
            if (!"NSTitlebarContainerView".equals(Objc.className(v))) {
                continue;
            }
            long m = subviewCount(v);
            for (long j = 0; j < m; j++) {
                Pointer t = subviewAt(v, j);
                if (!isNil(t) && "NSTitlebarView".equals(Objc.className(t))) {
                    return t;
                }
            }
            return null;
        }
        return null;
    }

    /** 子视图数量（NSArray count），失败返回 0。 */
    private long subviewCount(Pointer view) {
        try {
            Pointer arr = Objc.msgSend(view, Objc.sel("subviews"));
            if (isNil(arr)) {
                return 0L;
            }
            return Objc.msgSendLong(arr, Objc.sel("count"));
        } catch (Throwable t) {
            return 0L;
        }
    }

    /** 指定下标的子视图，失败返回 null。 */
    private Pointer subviewAt(Pointer view, long index) {
        try {
            Pointer arr = Objc.msgSend(view, Objc.sel("subviews"));
            if (isNil(arr)) {
                return null;
            }
            return Objc.msgSend(arr, Objc.sel("objectAtIndex:"), index);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 最后一个子视图（最上层），无则返回 null。 */
    private Pointer lastSubview(Pointer view) {
        long n = subviewCount(view);
        return n <= 0 ? null : subviewAt(view, n - 1);
    }

    /** 普通窗口模式：容器 frame 偏移 + boundsOrigin 清零防吸收。 */
    private void applyWindowedFrameOffset(Pointer titlebarView) {
        Pointer containerView = Objc.msgSend(titlebarView, Objc.sel("superview"));
        if (isNil(containerView)) {
            return;
        }

        // 退出全屏动画未结束时，容器仍挂在全屏视图层级（flipped 的全屏内容视图）下，
        // 此时等待层级回归常规 NSThemeFrame，避免与退场动画对抗。
        Pointer parent = Objc.msgSend(containerView, Objc.sel("superview"));
        if (isNil(parent)) {
            logProbe("跳过偏移：容器无父视图（可能正在重建视图层级）");
            return;
        }
        if (Objc.msgSendLong(parent, Objc.sel("isFlipped")) != 0L) {
            logProbe("跳过偏移：父视图 {} 为 flipped（全屏层级未回归）", Objc.className(parent));
            return;
        }

        // 1) boundsOrigin 必须为 0：非零值会被下一次布局吸收进按钮 frame，造成偏移自抵消
        Objc.NSRect bounds = readRect(titlebarView, Objc.sel("bounds"));
        if (bounds != null
                && (Math.abs(bounds.x) > ORIGIN_EPSILON || Math.abs(bounds.y) > ORIGIN_EPSILON)) {
            Objc.msgSendVoid(titlebarView, Objc.sel("setBoundsOrigin:"), new Objc.NSPoint(0.0, 0.0));
            // 立即按干净的坐标系重新布局，把曾被吸收进按钮 frame 的残留偏移冲洗掉
            Objc.msgSendVoid(titlebarView, Objc.sel("setNeedsLayout:"), 1L);
            Objc.msgSend(titlebarView, Objc.sel("layout"));
            logHeal("检测到 NSTitlebarView boundsOrigin 残留，已清零并重新布局（防 Auto Layout 吸收）");
        }

        // 2) 容器 frame 施加偏移。期望位置由当前几何无状态推导：
        //    AppKit 铺排时容器恒贴父视图(NSThemeFrame)顶边，
        //    故 期望y = 父高 - 容器高 - 偏移（y 轴向上）。
        //    不依赖任何历史状态，免疫 styleMask 切换期间过渡 frame 的污染。
        Objc.NSRect frame = readRect(containerView, Objc.sel("frame"));
        Objc.NSRect parentFrame = readRect(parent, Objc.sel("frame"));
        if (frame == null || parentFrame == null) {
            return;
        }
        // 退化几何防护：styleMask 切换过渡期容器可能瞬时塌缩（height=0），
        // 此时按它推导期望位置会把错误值锁进 frame（如 960-0-8=952），跳过等待几何稳定
        if (frame.height < ORIGIN_EPSILON || parentFrame.height < ORIGIN_EPSILON) {
            logProbe("跳过偏移：几何退化（容器 h={} 父视图 h={}，可能处于 styleMask 过渡期）",
                    frame.height, parentFrame.height);
            return;
        }
        boolean parentFlipped = Objc.msgSendLong(parent, Objc.sel("isFlipped")) != 0L;
        double expectedY = parentFlipped
                ? yOffset
                : parentFrame.height - frame.height - yOffset;

        if (Math.abs(frame.y - expectedY) < ORIGIN_EPSILON) {
            return; // 偏移仍在
        }

        Objc.msgSendVoid(containerView, Objc.sel("setFrameOrigin:"),
                new Objc.NSPoint(frame.x, expectedY));
        logHeal(String.format("红绿灯容器 frame 偏移已施加: %.1f -> %.1f", frame.y, expectedY));
        dumpTopStripForensics("GREY_LINE_DEBUG");
    }

    /** 读取视图的 frame / bounds，失败返回 null（由调用方退化处理）。 */
    private Objc.NSRect readRect(Pointer view, Pointer selector) {
        try {
            return Objc.msgSendRect(view, selector);
        } catch (Throwable t) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // NSWindow 解析
    // ------------------------------------------------------------------

    /**
     * 可靠解析 Stage 对应的 NSWindow 指针。
     * <p>
     * 优先级：缓存的 Glass 窗口句柄 &gt; 几何精确匹配 &gt; 尺寸匹配 &gt; 第一个可见窗口。
     * 缓存路径最关键：原生全屏切换期间 NSWindow 对象保持不变，但 Stage 与
     * 原生窗口的几何坐标在动画过程中并不同步，逐坐标匹配会失败甚至命中
     * 错误窗口——这正是旧实现「找不到窗口/找错窗口」的来源。
     * </p>
     */
    private long resolveNativeWindow() {
        List<Window> windows = Window.getWindows();

        // 快路径：缓存的 Glass 窗口在原生全屏切换中存活，是最可靠的手柄
        if (glassWindow != null && windows.contains(glassWindow)) {
            long ptr = glassWindow.getNativeWindow();
            if (ptr != 0L) {
                nsWindowPtr = ptr;
                return ptr;
            }
        }

        int sx = (int) stage.getX();
        int sy = (int) stage.getY();
        int sw = (int) stage.getWidth();
        int sh = (int) stage.getHeight();

        Window sizeMatch = null;
        Window firstVisible = null;
        for (Window w : windows) {
            if (!w.isVisible()) {
                continue;
            }
            if (w.getX() == sx && w.getY() == sy && w.getWidth() == sw && w.getHeight() == sh) {
                glassWindow = w;
                nsWindowPtr = w.getNativeWindow();
                return nsWindowPtr;
            }
            if (sizeMatch == null && w.getWidth() == sw && w.getHeight() == sh) {
                sizeMatch = w;
            }
            if (firstVisible == null) {
                firstVisible = w;
            }
        }

        Window fallback = sizeMatch != null ? sizeMatch : firstVisible;
        if (fallback != null) {
            glassWindow = fallback;
            nsWindowPtr = fallback.getNativeWindow();
        } else {
            nsWindowPtr = 0L;
        }
        return nsWindowPtr;
    }

    // ------------------------------------------------------------------
    // 基础属性设置（幂等）
    // ------------------------------------------------------------------

    /** 绿泡泡可进原生全屏；按位或保留系统已有的其它 behavior 位。 */
    private void ensureFullScreenBehavior(Pointer window) {
        long behavior = Objc.msgSendLong(window, Objc.sel("collectionBehavior"));
        if ((behavior & FULL_SCREEN_PRIMARY) == 0L) {
            Objc.msgSendVoid(window, Objc.sel("setCollectionBehavior:"), behavior | FULL_SCREEN_PRIMARY);
        }
    }

    /** 透明标题栏 + 内容铺满到顶（自定义顶部栏位于 y=0）。 */
    private void ensureTransparentTitleBar(Pointer window) {
        Objc.msgSendVoid(window, Objc.sel("setTitleVisibility:"), TITLE_HIDDEN);
        Objc.msgSendVoid(window, Objc.sel("setTitlebarAppearsTransparent:"), 1L);
        if (Objc.msgSendLong(window, Objc.sel("respondsToSelector:"), Objc.sel("setTitlebarSeparatorStyle:")) != 0L) {
            Objc.msgSendVoid(window, Objc.sel("setTitlebarSeparatorStyle:"), 1L);
        }
        
        // 消除由于 NSTitlebarContainerView 偏移导致暴露的底层 Window Background 灰色线
        Pointer clearColor = Objc.msgSend(Objc.getClass("NSColor"), Objc.sel("clearColor"));
        Objc.msgSendVoid(window, Objc.sel("setBackgroundColor:"), clearColor);
        Objc.msgSendVoid(window, Objc.sel("setOpaque:"), 0L);
        
        long mask = Objc.msgSendLong(window, Objc.sel("styleMask"));
        if ((mask & FULL_SIZE_CONTENT_VIEW) == 0L) {
            Objc.msgSendVoid(window, Objc.sel("setStyleMask:"), mask | FULL_SIZE_CONTENT_VIEW);
        }
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    private static boolean isNil(Pointer p) {
        return p == null || Pointer.nativeValue(p) == 0L;
    }

    /** 自愈动作日志，按时间节流，防止 Glass 连续重置时刷屏。 */
    private void logHeal(String message) {
        long now = System.nanoTime();
        if (now - lastHealLogAt > HEAL_LOG_INTERVAL_NS) {
            log.info("[MacWindowHacker] {}", message);
            lastHealLogAt = now;
        }
    }

    /** 探针日志（提前返回路径诊断），独立节流，不与自愈日志互相抑制。 */
    private void logProbe(String format, Object... args) {
        long now = System.nanoTime();
        if (now - lastProbeLogAt > HEAL_LOG_INTERVAL_NS) {
            log.info("[MacWindowHacker] " + format, args);
            lastProbeLogAt = now;
        }
    }

    /** 窗口 frame 几何自愈日志，独立节流——共享节流曾吞掉同一脉冲内的第二次自愈证据。 */
    private void logHealFrame(String message) {
        long now = System.nanoTime();
        if (now - lastFrameHealLogAt > HEAL_LOG_INTERVAL_NS) {
            log.info("[MacWindowHacker] {}", message);
            lastFrameHealLogAt = now;
        }
    }

    /** 内容区铺满修复日志：修复动作本身已按 1s 节流，日志直接输出。 */
    private void logContentRepair(String message) {
        log.info("[MacWindowHacker] {}", message);
    }
}
