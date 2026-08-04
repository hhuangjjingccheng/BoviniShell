package com.jgl.bovinishell.ssh;
import com.jediterm.terminal.model.JediTerminal;
import java.awt.Container;
import com.jediterm.terminal.model.TerminalTextBuffer;
import com.jediterm.terminal.TerminalDisplay;
import java.awt.Component;
import com.jediterm.terminal.model.StyleState;
import org.slf4j.Logger;
import java.awt.Dimension;
import javax.swing.JScrollBar;
import org.slf4j.LoggerFactory;


import com.jediterm.terminal.ui.JediTermWidget;
import com.jediterm.terminal.ui.settings.DefaultSettingsProvider;
import com.jediterm.terminal.ui.TerminalPanel;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.exception.AppException;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ExceptionAlertUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import javafx.application.Platform;
import javafx.embed.swing.SwingNode;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.StackPane;

import javax.swing.*;

/**
 * 基于 JetBrains JediTerm 的工业级终端组件。
 * 抛弃了 pty4j，完全依靠纯 Java 实现跨平台和 SSH 连接。
 * 使用 SwingNode 将 Swing 的终端组件无缝嵌入到 JavaFX 界面中。
 */
public class JediTerminalWidget extends StackPane {
    private static final Logger log = LoggerFactory.getLogger(JediTerminalWidget.class);

    private static final java.util.Set<JediTerminalWidget> ALL_WIDGETS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static void updateAllThemes() {
        for (JediTerminalWidget widget : ALL_WIDGETS) {
            widget.updateTheme();
        }
    }

    /**
     * 表示 sshService 的字段。
     */
    private final SshService sshService;
    /**
     * 表示 config 的字段。
     */
    private final SessionConfig config;
    /**
     * 表示 swingNode 的字段。
     */
    private final SwingNode swingNode;
    /**
     * 表示 jediTermWidget 的字段。
     */
    private JediTermWidget jediTermWidget;
    /**
     * 表示 ttyConnector 的字段。
     */
    private SshTtyConnector ttyConnector;
    private com.jediterm.terminal.model.StyleState styleState;
    
    private boolean isImeComposing = false;
    
    private javafx.scene.control.Label disconnectOverlay;

    /**
     * 构造一个新的 JediTerminalWidget 实例。
     * @param config 会话配置
     * @param sshService SSH 服务实例
     * @param connector 已在后台线程创建好的 SshTtyConnector（内含阻塞式 channel.open()，
     *                  必须在非 EDT 线程提前完成），EDT 仅负责 Swing 组装。
     */
    public JediTerminalWidget(SessionConfig config, SshService sshService, SshTtyConnector connector) {
        this.config = config;
        this.sshService = sshService;
        this.swingNode = new SwingNode();
        
        ALL_WIDGETS.add(this);
        
        // 仅将 swingNode 放入容器中，因为我们现在让 JediTerm 原生渲染拼音
        this.getChildren().addAll(swingNode);

        // ==== 核心修复：允许 JavaFX 容器获取键盘焦点 ====
        // StackPane 默认是不可获取焦点的，如果不设置为 true，键盘事件永远进不来
        this.setFocusTraversable(true);
        this.swingNode.setFocusTraversable(true);

        this.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            this.requestFocus();
            if (swingNode != null) swingNode.requestFocus();
            requestFocusInSwing();
        });

        // 针对 macOS 焦点丢失（IMK detach）的 Workaround：鼠标进入区域时自动请求一次焦点
        this.addEventFilter(MouseEvent.MOUSE_ENTERED, event -> {
            if (!this.isFocused()) {
                this.requestFocus();
                if (swingNode != null) swingNode.requestFocus();
                requestFocusInSwing();
            }
        });
        
        // ==== 修复中文输入法 (IME) 原生按键泄漏问题 ====
        // 当 JediTerminalWidget (StackPane) 获得焦点时，如果它不实现 InputMethodRequests，
        // 操作系统（特别是 macOS）会认为该组件不支持内联输入法。
        // 导致的结果是：系统会回退到底层模式，直接将拼音字母作为 KeyEvent 发送给程序，
        // 从而引发终端收到 "ceshi测试" 这种既有拼音又有中文的冗余输入。
        // 解决方法：重写 getInputMethodRequests 并返回自定义实现，主动声明我们支持 IME，
        // 配合 EventFilter 拦截遗漏的 KEY_TYPED 事件。
        
        this.swingNode.addEventFilter(javafx.scene.input.KeyEvent.ANY, event -> {
            if (isImeComposing && event.getEventType() == javafx.scene.input.KeyEvent.KEY_TYPED) {
                // 如果处于输入法组合状态，拦截由于 JDK Bug 导致的重复 KEY_TYPED 事件
                event.consume();
            }
        });

        this.swingNode.setOnInputMethodTextChanged(event -> {
            StringBuilder sb = new StringBuilder();
            if (event.getComposed() != null) {
                for (javafx.scene.input.InputMethodTextRun run : event.getComposed()) {
                    sb.append(run.getText());
                }
            }
            String composedStr = sb.toString();
            String committed = event.getCommitted();
            
            boolean hasCommitted = (committed != null && !committed.isEmpty());
            if (!composedStr.isEmpty()) {
                isImeComposing = true;
            } else if (!hasCommitted) {
                isImeComposing = false; // 用户按 ESC 取消打字
            }
            if (hasCommitted) {
                isImeComposing = false;
            }

            // --- 核心修复：将 JavaFX IME 事件无缝桥接到底层的 JediTerm ---
            String fullText = (committed == null ? "" : committed) + composedStr;
            int commitCount = (committed == null ? 0 : committed.length());

            javax.swing.SwingUtilities.invokeLater(() -> {
                if (jediTermWidget != null && jediTermWidget.getTerminalPanel() != null) {
                    java.awt.Component target = jediTermWidget.getTerminalPanel();
                    
                    java.text.AttributedCharacterIterator iterator = null;
                    if (!fullText.isEmpty()) {
                        java.text.AttributedString as = new java.text.AttributedString(fullText);
                        iterator = as.getIterator();
                    }

                    java.awt.event.InputMethodEvent awtEvent = new java.awt.event.InputMethodEvent(
                            target,
                            java.awt.event.InputMethodEvent.INPUT_METHOD_TEXT_CHANGED,
                            System.currentTimeMillis(),
                            iterator,
                            commitCount,
                            java.awt.font.TextHitInfo.leading(commitCount),
                            null
                    );
                    target.dispatchEvent(awtEvent);
                }
            });
        });

        // 初始化 Swing 组件必须在 AWT 的事件调度线程 (EDT) 中进行
        // connector 已由调用方在后台线程创建完毕（含阻塞式 channel.open()）
        createAndSetSwingContent(connector);

        // 声明支持内联 IME 以防止 macOS 发送冗余的 raw key events
        // 关键点：必须设置在 swingNode 上，因为它是实际拥有焦点的 Node！
        this.swingNode.setInputMethodRequests(new javafx.scene.input.InputMethodRequests() {
            @Override
            public javafx.geometry.Point2D getTextLocation(int offset) {
                // 1. 尝试直接从底层 JediTerm 获取精确的像素级光标坐标（屏幕绝对坐标）
                if (jediTermWidget != null && jediTermWidget.getTerminalPanel() != null) {
                    try {
                        if (jediTermWidget.getTerminalPanel().isShowing()) {
                            java.awt.im.InputMethodRequests awtRequests = jediTermWidget.getTerminalPanel().getInputMethodRequests();
                            if (awtRequests != null) {
                                java.awt.Rectangle rect = awtRequests.getTextLocation(java.awt.font.TextHitInfo.leading(offset));
                                if (rect != null) {
                                    // 返回光标所在行的底部偏下位置（加 5 像素缓冲），完美满足“根据当前输入行的下一行”的需求
                                    return new javafx.geometry.Point2D(rect.x, rect.y + rect.height + 5);
                                }
                            }
                        }
                    } catch (Exception ignored) {
                        // ignore IllegalComponentStateException when component is not showing
                    }
                }
                
                // 2. 兜底坐标：如果由于某种原因获取失败，放在终端底部
                javafx.geometry.Bounds bounds = swingNode.localToScreen(swingNode.getBoundsInLocal());
                if (bounds != null) {
                    return new javafx.geometry.Point2D(bounds.getMinX() + 20, bounds.getMaxY() - 30);
                }
                return new javafx.geometry.Point2D(100, 100);
            }

            @Override
            public int getLocationOffset(int x, int y) {
                return 0;
            }

            @Override
            public void cancelLatestCommittedText() {
            }

            @Override
            public String getSelectedText() {
                return "";
            }
        });

        // ── AI 右键菜单 ──────────────────────────────────────────────────────────
        javafx.scene.control.ContextMenu aiContextMenu = new javafx.scene.control.ContextMenu();

        javafx.scene.control.MenuItem explainItem = new javafx.scene.control.MenuItem("✦ 用 AI 解释选中内容");
        explainItem.setStyle("-fx-font-size: 13px;");
        explainItem.setOnAction(e -> {
            String selected = getSelectedText();
            if (selected != null && !selected.trim().isEmpty()) {
                if (com.jgl.bovinishell.controller.MainController.getInstance() != null) {
                    com.jgl.bovinishell.controller.MainController.getInstance().ensureAiChatSidebarVisible();
                }
                com.jgl.bovinishell.core.EventBusManager.post(
                    new com.jgl.bovinishell.core.event.AiExplainEvent(selected));
            }
        });

        javafx.scene.control.MenuItem screenItem = new javafx.scene.control.MenuItem("✦ 用 AI 分析当前屏幕输出");
        screenItem.setStyle("-fx-font-size: 13px;");
        screenItem.setOnAction(e -> {
            String screenText = getVisibleText();
            if (screenText != null && !screenText.trim().isEmpty()) {
                if (com.jgl.bovinishell.controller.MainController.getInstance() != null) {
                    com.jgl.bovinishell.controller.MainController.getInstance().ensureAiChatSidebarVisible();
                }
                com.jgl.bovinishell.core.EventBusManager.post(
                    new com.jgl.bovinishell.core.event.AiExplainEvent(screenText));
            }
        });

        aiContextMenu.getItems().addAll(
            explainItem,
            new javafx.scene.control.SeparatorMenuItem(),
            screenItem
        );
        this.setOnContextMenuRequested(event -> {
            aiContextMenu.show(this, event.getScreenX(), event.getScreenY());
            event.consume();
        });
    }

    /**
     * 向 Swing 组件内部的终端面板请求输入焦点。
     * 由于终端是在 SwingNode 中渲染的，需要通过 SwingUtilities.invokeLater 异步调用。
     */
    public void requestFocusInSwing() {
        if (!this.isVisible()) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            if (jediTermWidget != null && this.isVisible()) {
                jediTermWidget.setFocusable(true);
                jediTermWidget.requestFocus(); // 强制焦点，替代 requestFocusInWindow
                com.jediterm.terminal.ui.TerminalPanel panel = jediTermWidget.getTerminalPanel();
                if (panel != null) {
                    panel.setFocusable(true);
                    panel.requestFocus(); // 强制焦点
                    panel.repaint();
                }
                jediTermWidget.revalidate();
                jediTermWidget.repaint();
            }
        });
    }

    /**
     * 获取终端当前选中的文本。
     * 通过反射调用 JediTerm TerminalPanel 的 getSelection() 方法。
     * @return 选中的文本，若无选中则返回 null
     */
    public String getSelectedText() {
        if (jediTermWidget == null) return null;
        try {
            com.jediterm.terminal.ui.TerminalPanel panel = jediTermWidget.getTerminalPanel();
            if (panel == null) return null;
            // JediTerm TerminalPanel 提供 getSelection 方法
            java.lang.reflect.Method m = panel.getClass().getMethod("getSelectedText");
            Object result = m.invoke(panel);
            if (result != null) return result.toString();
        } catch (NoSuchMethodException e) {
            // 尝试通过 getSelection() + TerminalSelection
            try {
                com.jediterm.terminal.ui.TerminalPanel panel = jediTermWidget.getTerminalPanel();
                java.lang.reflect.Method m2 = panel.getClass().getMethod("getSelection");
                Object sel = m2.invoke(panel);
                if (sel != null) {
                    // TerminalSelection.makeString(TerminalTextBuffer)
                    java.lang.reflect.Method toStr = sel.getClass().getMethod("makeString", jediTermWidget.getTerminalTextBuffer().getClass());
                    return (String) toStr.invoke(sel, jediTermWidget.getTerminalTextBuffer());
                }
            } catch (Exception ex) {
                log.debug("Could not get selected text via reflection", ex);
            }
        } catch (Exception e) {
            log.debug("Could not get selected text", e);
        }
        return null;
    }

    /**
     * 获取终端当前屏幕可见的全部文本内容（最近数行）。
     * @return 可见区域的文本，最多 50 行
     */
    public String getVisibleText() {
        if (jediTermWidget == null) return null;
        try {
            com.jediterm.terminal.model.TerminalTextBuffer buffer = jediTermWidget.getTerminalTextBuffer();
            if (buffer == null) return null;
            int height = buffer.getHeight();
            int start = Math.max(0, height - 50);
            StringBuilder sb = new StringBuilder();
            for (int i = start; i < height; i++) {
                String line = buffer.getLine(i).getText();
                if (line != null) {
                    sb.append(line.stripTrailing()).append("\n");
                }
            }
            return sb.toString().trim();
        } catch (Exception e) {
            log.debug("Could not get visible text from terminal", e);
            return null;
        }
    }

    private boolean checkDarkTheme() {
        try {
            String theme = com.jgl.bovinishell.utils.ThemeUtils.getEffectiveTheme();
            return theme != null && theme.toLowerCase().contains("dark");
        } catch (Exception e) {
            return false;
        }
    }

    private com.jediterm.core.Color invokePaletteIndexMethod(com.jediterm.terminal.emulator.ColorPalette palette, String methodName, int index) {
        if (palette == null) return null;
        try {
            java.lang.reflect.Method m = com.jediterm.terminal.emulator.ColorPalette.class.getDeclaredMethod(methodName, int.class);
            m.setAccessible(true);
            return (com.jediterm.core.Color) m.invoke(palette, index);
        } catch (Exception e) {
            return null;
        }
    }

    private void invalidateTerminalPanelBuffer(com.jediterm.terminal.ui.TerminalPanel panel) {
        if (panel == null) return;
        try {
            Class<?> clazz = panel.getClass();
            while (clazz != null && clazz.getName().startsWith("com.jediterm")) {
                for (java.lang.reflect.Field field : clazz.getDeclaredFields()) {
                    if (java.awt.Image.class.isAssignableFrom(field.getType())) {
                        field.setAccessible(true);
                        field.set(panel, null);
                    }
                }
                clazz = clazz.getSuperclass();
            }
        } catch (Exception ignored) {}
    }

    /**
     * 动态实时无缝刷新终端屏幕背景色、文本调色板与 Swing 滚动条轨道的颜色。
     */
    public void updateTheme() {
        boolean isDark = checkDarkTheme();
        SwingUtilities.invokeLater(() -> {
            if (jediTermWidget != null) {
                java.awt.Color bg = isDark ? new java.awt.Color(0, 0, 0) : java.awt.Color.WHITE;
                java.awt.Color fg = isDark ? new java.awt.Color(223, 225, 229) : new java.awt.Color(30, 30, 30);
                
                jediTermWidget.setBackground(bg);
                
                com.jediterm.terminal.ui.TerminalPanel panel = jediTermWidget.getTerminalPanel();
                if (panel != null) {
                    panel.setBackground(bg);
                    invalidateTerminalPanelBuffer(panel);
                    panel.repaint();
                }
                
                com.jediterm.terminal.TextStyle newStyle = new com.jediterm.terminal.TextStyle(
                    new com.jediterm.terminal.TerminalColor(isDark ? new com.jediterm.core.Color(223, 225, 229) : new com.jediterm.core.Color(30, 30, 30)),
                    new com.jediterm.terminal.TerminalColor(isDark ? new com.jediterm.core.Color(0, 0, 0) : new com.jediterm.core.Color(255, 255, 255))
                );
                
                if (styleState != null) {
                    styleState.setDefaultStyle(newStyle);
                    styleState.reset();
                }

                // 强制对 jediTermWidget 和 panel 内部所有的 TextStyle / Color 字段进行深层动态更新
                updateAllInternalStyles(jediTermWidget, newStyle, bg, fg, isDark);
                
                // 实时动态刷新 Swing JScrollBar 滚动条、JScrollPane 与 Viewport 背景色
                applyModenaScrollBar(jediTermWidget);
                
                // 遍历并更新文本缓冲区已有字符行样式
                if (jediTermWidget.getTerminalTextBuffer() != null) {
                    try {
                        com.jediterm.terminal.model.TerminalTextBuffer textBuffer = jediTermWidget.getTerminalTextBuffer();
                        updateLinesBufferStyle(textBuffer.getScreenBuffer(), isDark);
                        updateLinesBufferStyle(textBuffer.getHistoryBuffer(), isDark);
                    } catch (Exception ignored) {}
                }
                
                if (panel != null) {
                    panel.revalidate();
                    panel.repaint();
                }
                jediTermWidget.revalidate();
                jediTermWidget.repaint();
            }
        });
    }

    private void updateAllInternalStyles(Object root, com.jediterm.terminal.TextStyle newStyle, java.awt.Color bg, java.awt.Color fg, boolean isDark) {
        if (root == null) return;
        java.util.Set<Object> visited = new java.util.HashSet<>();
        updateObjectFields(root, newStyle, bg, fg, isDark, visited, 0);
    }

    private void updateObjectFields(Object obj, com.jediterm.terminal.TextStyle newStyle, java.awt.Color bg, java.awt.Color fg, boolean isDark, java.util.Set<Object> visited, int depth) {
        if (obj == null || depth > 5 || visited.contains(obj)) return;
        Package pkgObj = obj.getClass().getPackage();
        String pkg = pkgObj != null ? pkgObj.getName() : "";
        if (!pkg.isEmpty() && !pkg.startsWith("com.jediterm") && !pkg.startsWith("com.jgl.bovinishell")) return;
        visited.add(obj);

        if (obj instanceof java.awt.Component) {
            try {
                ((java.awt.Component) obj).setBackground(bg);
                ((java.awt.Component) obj).setForeground(fg);
            } catch (Exception ignored) {}
        }

        Class<?> clazz = obj.getClass();
        while (clazz != null && (clazz.getName().startsWith("com.jediterm") || clazz.getName().startsWith("com.jgl.bovinishell"))) {
            for (java.lang.reflect.Field field : clazz.getDeclaredFields()) {
                try {
                    field.setAccessible(true);
                    Object val = field.get(obj);
                    if (val instanceof com.jediterm.terminal.TextStyle) {
                        field.set(obj, newStyle);
                    } else if (val != null && !field.getType().isPrimitive() && !field.getType().getName().startsWith("java.lang")) {
                        updateObjectFields(val, newStyle, bg, fg, isDark, visited, depth + 1);
                    }
                } catch (Exception ignored) {}
            }
            clazz = clazz.getSuperclass();
        }
    }

    private void updateLinesBufferStyle(com.jediterm.terminal.model.LinesBuffer buffer, boolean isDark) {
        if (buffer == null) return;
        try {
            com.jediterm.terminal.TerminalColor newBg = new com.jediterm.terminal.TerminalColor(isDark ? new com.jediterm.core.Color(0, 0, 0) : new com.jediterm.core.Color(255, 255, 255));
            com.jediterm.terminal.TerminalColor newFg = new com.jediterm.terminal.TerminalColor(isDark ? new com.jediterm.core.Color(223, 225, 229) : new com.jediterm.core.Color(30, 30, 30));
            com.jediterm.terminal.TextStyle newDefaultStyle = new com.jediterm.terminal.TextStyle(newFg, newBg);

            int lineCount = buffer.getLineCount();
            java.util.Set<Object> visited = new java.util.HashSet<>();
            for (int i = 0; i < lineCount; i++) {
                com.jediterm.terminal.model.TerminalLine line = buffer.getLine(i);
                if (line != null) {
                    replaceTextStyleInObject(line, newDefaultStyle, visited);
                }
            }
        } catch (Exception ignored) {}
    }

    private void replaceTextStyleInObject(Object obj, com.jediterm.terminal.TextStyle newStyle, java.util.Set<Object> visited) {
        if (obj == null || visited.contains(obj)) return;
        Package pkgObj = obj.getClass().getPackage();
        String pkg = pkgObj != null ? pkgObj.getName() : "";
        if (!pkg.isEmpty() && !pkg.startsWith("com.jediterm") && !pkg.startsWith("java.util")) return;
        visited.add(obj);

        if (obj instanceof java.lang.Iterable) {
            for (Object item : (java.lang.Iterable<?>) obj) {
                replaceTextStyleInObject(item, newStyle, visited);
            }
            return;
        }
        if (obj.getClass().isArray()) {
            int len = java.lang.reflect.Array.getLength(obj);
            for (int i = 0; i < len; i++) {
                replaceTextStyleInObject(java.lang.reflect.Array.get(obj, i), newStyle, visited);
            }
            return;
        }

        Class<?> clazz = obj.getClass();
        while (clazz != null && clazz.getName().startsWith("com.jediterm")) {
            for (java.lang.reflect.Field field : clazz.getDeclaredFields()) {
                try {
                    field.setAccessible(true);
                    Object val = field.get(obj);
                    if (val instanceof com.jediterm.terminal.TextStyle) {
                        field.set(obj, newStyle);
                    } else if (val != null && !field.getType().isPrimitive()) {
                        replaceTextStyleInObject(val, newStyle, visited);
                    }
                } catch (Exception ignored) {}
            }
            clazz = clazz.getSuperclass();
        }
    }

    /**
     * 在 AWT EDT 上组装 Swing 终端组件。
     * 
     * 核心约束：connector 必须在调用本方法之前、由后台线程创建完毕（其构造内含阻塞式
     * channel.open() 网络 I/O）。本方法仅负责纯 Swing 组件组装，绝不在 EDT 上执行阻塞 I/O，
     * 否则会冻结所有共享该 EDT 的 SwingNode 终端。
     *
     * @param connector 已在后台线程创建好的 SshTtyConnector 实例
     */
    private void createAndSetSwingContent(SshTtyConnector connector) {
        SwingUtilities.invokeLater(() -> {
                ttyConnector = connector;
                boolean isDark = checkDarkTheme();
            jediTermWidget = new JediTermWidget(120, 40, new DefaultSettingsProvider() {
                @Override
                public java.awt.Font getTerminalFont() {
                    String os = System.getProperty("os.name").toLowerCase();
                    String fontName = os.contains("win") ? java.awt.Font.MONOSPACED : (os.contains("mac") ? "Menlo" : java.awt.Font.MONOSPACED);
                    return new java.awt.Font(fontName, java.awt.Font.PLAIN, (int) getTerminalFontSize());
                }
                
                @Override
                public float getTerminalFontSize() {
                    return 14f;
                }

                @Override
                public com.jediterm.terminal.TextStyle getDefaultStyle() {
                    if (checkDarkTheme()) {
                        return new com.jediterm.terminal.TextStyle(
                            new com.jediterm.terminal.TerminalColor(new com.jediterm.core.Color(223, 225, 229)),
                            new com.jediterm.terminal.TerminalColor(new com.jediterm.core.Color(0, 0, 0))
                        );
                    }
                    return new com.jediterm.terminal.TextStyle(
                        new com.jediterm.terminal.TerminalColor(new com.jediterm.core.Color(30, 30, 30)),
                        new com.jediterm.terminal.TerminalColor(new com.jediterm.core.Color(255, 255, 255))
                    );
                }

                @Override
                public com.jediterm.terminal.emulator.ColorPalette getTerminalColorPalette() {
                    com.jediterm.terminal.emulator.ColorPalette basePalette = super.getTerminalColorPalette();
                    return new com.jediterm.terminal.emulator.ColorPalette() {
                        @Override
                        public com.jediterm.core.Color getBackgroundByColorIndex(int index) {
                            boolean isDark = checkDarkTheme();
                            com.jediterm.core.Color c = invokePaletteIndexMethod(basePalette, "getBackgroundByColorIndex", index);
                            if (c == null) {
                                return isDark ? new com.jediterm.core.Color(0, 0, 0) : new com.jediterm.core.Color(255, 255, 255);
                            }
                            return c;
                        }

                        @Override
                        public com.jediterm.core.Color getForegroundByColorIndex(int index) {
                            boolean isDark = checkDarkTheme();
                            com.jediterm.core.Color c = invokePaletteIndexMethod(basePalette, "getForegroundByColorIndex", index);
                            if (c == null) {
                                return isDark ? new com.jediterm.core.Color(223, 225, 229) : new com.jediterm.core.Color(30, 30, 30);
                            }
                            return c;
                        }

                        @Override
                        public com.jediterm.core.Color getBackground(com.jediterm.terminal.TerminalColor color) {
                            boolean isDark = checkDarkTheme();
                            if (color == null) {
                                return isDark ? new com.jediterm.core.Color(0, 0, 0) : new com.jediterm.core.Color(255, 255, 255);
                            }
                            com.jediterm.core.Color c = basePalette != null ? basePalette.getBackground(color) : null;
                            if (c == null) {
                                return isDark ? new com.jediterm.core.Color(0, 0, 0) : new com.jediterm.core.Color(255, 255, 255);
                            }
                            if (isDark && (c.getRed() > 240 && c.getGreen() > 240 && c.getBlue() > 240)) {
                                return new com.jediterm.core.Color(0, 0, 0);
                            }
                            if (!isDark && (c.getRed() == 0 && c.getGreen() == 0 && c.getBlue() == 0)) {
                                return new com.jediterm.core.Color(255, 255, 255);
                            }
                            return c;
                        }

                        @Override
                        public com.jediterm.core.Color getForeground(com.jediterm.terminal.TerminalColor color) {
                            boolean isDark = checkDarkTheme();
                            if (color == null) {
                                return isDark ? new com.jediterm.core.Color(223, 225, 229) : new com.jediterm.core.Color(30, 30, 30);
                            }
                            com.jediterm.core.Color c = basePalette != null ? basePalette.getForeground(color) : null;
                            if (c == null) {
                                return isDark ? new com.jediterm.core.Color(223, 225, 229) : new com.jediterm.core.Color(30, 30, 30);
                            }
                            if (isDark && (c.getRed() < 35 && c.getGreen() < 35 && c.getBlue() < 35)) {
                                return new com.jediterm.core.Color(223, 225, 229);
                            }
                            if (!isDark && (c.getRed() == 223 && c.getGreen() == 225 && c.getBlue() == 229)) {
                                return new com.jediterm.core.Color(30, 30, 30);
                            }
                            return c;
                        }
                    };
                }
            }) {
                @Override
                protected com.jediterm.terminal.ui.TerminalPanel createTerminalPanel(
                        com.jediterm.terminal.ui.settings.SettingsProvider settingsProvider,
                        com.jediterm.terminal.model.StyleState styleState,
                        com.jediterm.terminal.model.TerminalTextBuffer textBuffer) {
                    JediTerminalWidget.this.styleState = styleState;

                    try {
                        Class<?> tpClass = Class.forName("com.jediterm.terminal.ui.TerminalPanel");
                        for (java.lang.reflect.Method m : tpClass.getDeclaredMethods()) {
                            if (java.lang.reflect.Modifier.isProtected(m.getModifiers()) || java.lang.reflect.Modifier.isPublic(m.getModifiers())) {
                                log.info("TerminalPanel Overridable Method: " + m.getName() + " " + java.util.Arrays.toString(m.getParameterTypes()));
                            }
                        }
                    } catch (Exception ignored) {}

                    com.jediterm.terminal.ui.TerminalPanel panel = new com.jediterm.terminal.ui.TerminalPanel(settingsProvider, textBuffer, styleState) {
                        @Override
                        public java.awt.Color getBackground() {
                            return checkDarkTheme() ? new java.awt.Color(0, 0, 0) : java.awt.Color.WHITE;
                        }

                        @Override
                        public void setBounds(int x, int y, int width, int height) {
                            // 暴力拦截所有对 TerminalPanel 的高度设置，强制扣减 50 像素。
                            // 这样无论 JediTerm 内部如何重新布局，文字区域永远比外部容器短 50px。
                            // 这不仅让 Swing 的底层裁剪 (clip) 生效，还能让 JediTerm 计算行列数时使用缩小后的高度，
                            // 从而保证 Prompt 也被往上推，完美避开悬浮工具栏。
                            super.setBounds(x, y, width, Math.max(0, height - 50));
                        }

                        @Override
                        public void setBounds(java.awt.Rectangle r) {
                            super.setBounds(r.x, r.y, r.width, Math.max(0, r.height - 50));
                        }
                    };
                    return panel;
                }

                @Override
                protected JediTerminal createTerminal(
                        TerminalDisplay display, 
                        TerminalTextBuffer textBuffer, 
                        StyleState styleState) {
                    return new JediTerminal(display, textBuffer, styleState) {
                        @Override
                        public void eraseInDisplay(int arg) {
                            if (arg == 2 || (arg == 0 && getCursorX() <= 1 && getCursorY() <= 1)) { 
                                textBuffer.moveScreenLinesToHistory();
                            }
                            super.eraseInDisplay(arg);
                        }
                    };
                }
            };
            
            if (isDark) {
                jediTermWidget.setBackground(new java.awt.Color(0, 0, 0));
            } else {
                jediTermWidget.setBackground(java.awt.Color.WHITE);
            }
            
            // 将终端的后端连接器设置为我们的桥接器（connector 已在后台线程创建完毕）
            jediTermWidget.setTtyConnector(ttyConnector);
            
            // 核心修复：防止 Windows High-DPI 缩放下 JavaFX 初始布局时给出极小的 bounds (如高度变为 2 行)，
            // 导致 JediTerm 内部的 CyclicBufferLinesStorage 初始化容量过小（发生 IndexOutOfBoundsException）
            jediTermWidget.setMinimumSize(new Dimension(400, 300));
            jediTermWidget.setPreferredSize(new Dimension(800, 600));
            
            jediTermWidget.start();

            // 将 Swing 组件挂载到 JavaFX 的 SwingNode 上
            swingNode.setContent(jediTermWidget);
            
            // 延迟请求焦点（仅在当前 Widget 处于可见显示状态时）
            if (this.isVisible()) {
                jediTermWidget.requestFocusInWindow();
            }
            
            // 替换滚动条样式以匹配 JavaFX 风格
            applyModenaScrollBar(jediTermWidget);
        });
    }

    /**
     * 执行 applyModenaScrollBar 相关的操作逻辑。*/
    private void applyModenaScrollBar(Component c) {
        boolean isDark = checkDarkTheme();
        java.awt.Color bgColor = isDark ? new java.awt.Color(0, 0, 0) : java.awt.Color.WHITE;
        
        if (c instanceof JScrollBar) {
            JScrollBar sb = (JScrollBar) c;
            sb.setUI(new ModenaScrollBarUI());
            sb.setPreferredSize(new Dimension(6, 0));
            sb.setOpaque(true); // 让 ScrollBar 能够绘制我们指定的背景色
            sb.setBackground(bgColor);
        } else if (c instanceof JScrollPane) {
            JScrollPane sp = (JScrollPane) c;
            sp.setOpaque(true);
            sp.setBackground(bgColor);
            sp.getViewport().setOpaque(true);
            sp.getViewport().setBackground(bgColor);
            sp.setBorder(BorderFactory.createEmptyBorder()); // 移除可能的边框
            for (Component child : sp.getComponents()) {
                applyModenaScrollBar(child);
            }
        } else if (c instanceof Container) {
            if (c instanceof JPanel) {
                ((JPanel) c).setOpaque(true);
                c.setBackground(bgColor);
            }
            for (Component child : ((Container) c).getComponents()) {
                applyModenaScrollBar(child);
            }
        }
    }

    /**
     * 关闭终端并释放连接
     */
    public void close() {
        ALL_WIDGETS.remove(this);
        if (ttyConnector != null) {
            ttyConnector.close();
        }
        if (jediTermWidget != null) {
            jediTermWidget.close();
        }
    }

    public boolean isConnected() {
        return sshService != null && sshService.getSession() != null && sshService.getSession().isOpen();
    }

    public void printDisconnectMessage() {
        if (jediTermWidget != null && jediTermWidget.getTerminal() != null) {
            try {
                jediTermWidget.getTerminal().newLine();
                jediTermWidget.getTerminal().carriageReturn();
                jediTermWidget.getTerminal().writeUnwrappedString("========== 连接断开 ==========");
                jediTermWidget.getTerminal().newLine();
                jediTermWidget.getTerminal().carriageReturn();
                if (jediTermWidget.getTerminalPanel() != null) {
                    jediTermWidget.getTerminalPanel().repaint();
                }
            } catch (Exception e) {
                log.warn("Failed to print disconnect message", e);
            }
        }
        
        javafx.application.Platform.runLater(() -> {
            if (disconnectOverlay == null) {
                disconnectOverlay = new javafx.scene.control.Label("连接断开");
                disconnectOverlay.setStyle("-fx-text-fill: #FF0000; -fx-font-size: 14px; -fx-font-weight: bold; -fx-background-color: rgba(30,30,30,0.8); -fx-padding: 5px 10px; -fx-background-radius: 4px;");
                StackPane.setAlignment(disconnectOverlay, javafx.geometry.Pos.TOP_RIGHT);
                StackPane.setMargin(disconnectOverlay, new javafx.geometry.Insets(20, 40, 20, 20));
            }
            if (!this.getChildren().contains(disconnectOverlay)) {
                this.getChildren().add(disconnectOverlay);
            }
        });
    }

    public void removeDisconnectMessage() {
        javafx.application.Platform.runLater(() -> {
            if (disconnectOverlay != null) {
                this.getChildren().remove(disconnectOverlay);
            }
        });
    }

    public void disconnect() {
        if (sshService != null) {
            sshService.disconnect();
            com.jgl.bovinishell.core.EventBusManager.post(new com.jgl.bovinishell.core.event.SshSessionStatusEvent(config, com.jgl.bovinishell.core.event.SshSessionStatusEvent.Status.DISCONNECTED, sshService));
        }
    }

    /**
     * 重新连接终端
     */
    public void reconnect() {
        new Thread(() -> {
            if (ttyConnector != null) {
                try { ttyConnector.close(); } catch (Exception e) {}
            }
            if (jediTermWidget != null) {
                try {
                    javax.swing.SwingUtilities.invokeLater(() -> {
                        if (jediTermWidget != null) {
                            jediTermWidget.close();
                        }
                    });
                } catch (Exception e) {}
            }
            if (sshService != null) {
                sshService.disconnect();
                try {
                    if (sshService.connect(config)) {
                        removeDisconnectMessage();
                        // 在当前后台线程创建 connector（含阻塞式 channel.open()），
                        // 然后 createAndSetSwingContent 仅在 EDT 做纯 Swing 组装
                        SshTtyConnector newConnector = new SshTtyConnector(config, sshService);
                        createAndSetSwingContent(newConnector);
                        Platform.runLater(() -> {
                            this.requestFocus();
                            swingNode.requestFocus();
                            scheduleDelayedRepaint(100);
                            scheduleDelayedRepaint(300);
                        });
                    } else {
                        log.error("Failed to reconnect SSH session");
                    }
                } catch (Exception e) {
                    log.error("Error during reconnect", e);
                }
            }
        }).start();
    }

    public com.jediterm.terminal.SubstringFinder.FindResult findTextInTerminal(String text, boolean ignoreCase) {
        if (jediTermWidget != null) {
            try {
                java.lang.reflect.Method m = Class.forName("com.jediterm.terminal.ui.TerminalSearchUtil")
                        .getDeclaredMethod("searchInTerminalTextBuffer", com.jediterm.terminal.model.TerminalTextBuffer.class, String.class, boolean.class);
                m.setAccessible(true);
                com.jediterm.terminal.SubstringFinder.FindResult results = 
                    (com.jediterm.terminal.SubstringFinder.FindResult) m.invoke(null, jediTermWidget.getTerminalTextBuffer(), text, ignoreCase);
                
                javax.swing.SwingUtilities.invokeLater(() -> {
                    jediTermWidget.getTerminalPanel().setFindResult(results);
                    jediTermWidget.repaint();
                });
                return results;
            } catch (Exception e) {
                log.error("Failed to search in terminal", e);
            }
        }
        return null;
    }

    public com.jediterm.terminal.SubstringFinder.FindResult findNext() {
        if (jediTermWidget != null) {
            final com.jediterm.terminal.SubstringFinder.FindResult[] res = new com.jediterm.terminal.SubstringFinder.FindResult[1];
            try {
                javax.swing.SwingUtilities.invokeAndWait(() -> {
                    res[0] = jediTermWidget.getTerminalPanel().selectNextFindResultItem();
                    jediTermWidget.repaint();
                });
            } catch (Exception e) {
                log.error("Error in findNext", e);
            }
            return res[0];
        }
        return null;
    }

    public com.jediterm.terminal.SubstringFinder.FindResult findPrev() {
        if (jediTermWidget != null) {
            final com.jediterm.terminal.SubstringFinder.FindResult[] res = new com.jediterm.terminal.SubstringFinder.FindResult[1];
            try {
                javax.swing.SwingUtilities.invokeAndWait(() -> {
                    res[0] = jediTermWidget.getTerminalPanel().selectPrevFindResultItem();
                    jediTermWidget.repaint();
                });
            } catch (Exception e) {
                log.error("Error in findPrev", e);
            }
            return res[0];
        }
        return null;
    }

    public void clearSearch() {
        if (jediTermWidget != null) {
            javax.swing.SwingUtilities.invokeLater(() -> {
                jediTermWidget.getTerminalPanel().setFindResult(null);
                jediTermWidget.repaint();
            });
        }
    }

    /**
     * 用于批量发送命令给当前终端
     */
    public void sendCommand(String command) {
        if (ttyConnector != null && command != null && !command.isEmpty()) {
            try {
                // 确保命令以回车结尾，否则 SSH 服务端不会执行。
                String toSend = (command.endsWith("\r") || command.endsWith("\n")) ? command : command + "\r";
                // 向远端发送命令，模拟用户敲击键盘
                ttyConnector.write(toSend);

                // ===================================================================
                // 修复：非活动 Tab 的终端输出不实时显示问题
                //
                // 根因：JediTerm TerminalPanel 使用 WeakRedrawTimer 定期检查
                // needRepaint 标志并调用 doRepaint() → JComponent.repaint()。
                // 但 JComponent.repaint() 最终走 RepaintManager.addDirtyRegion()，
                // 该方法内部会调用 Component.isShowing()，当 Tab 未被选中时该方法
                // 返回 false，RepaintManager 直接 return，导致像素更新被跳过。
                //
                // 解决方案：在命令发出后等待 300ms（SSH 数据回包时间），然后在
                // Swing EDT 上调用 paintImmediately()，该方法绕过 RepaintManager，
                // 直接写入组件的离屏 buffer，SwingNode 会感知到内容变化并更新
                // 其 JavaFX 图层纹理，从而实现不可见 Tab 的终端内容实时刷新。
                // ===================================================================
                scheduleDelayedRepaint(300);
            } catch (Exception e) {
                log.error("Failed to write to terminal: " + e.getMessage());
                String errorMsg = String.format(I18nUtils.getString(I18nKeys.TERMINAL_WRITE_ERROR_CONTENT), e.getMessage());
                com.jgl.bovinishell.exception.ServerException serverException = new com.jgl.bovinishell.exception.ServerException(ErrorCode.SERVER_SSH_CONNECT_FAILED, errorMsg, e);
                ExceptionAlertUtils.showErrorDialog(serverException);
            }
        }
    }

    /**
     * 在 Swing EDT 上延迟调度一次强制重绘。
     *
     * <p>注意：<b>不能使用</b> {@code paintImmediately()}，原因如下：<br>
     * {@code JComponent.paintImmediately} 会向上遍历组件树，找到第一个不透明祖先组件
     * （即整个 JScrollPane/JediTermWidget），然后对其调用 {@code paint()}。
     * 这导致全高度（无 50px 裁剪）的绘制结果被写入 AWT Graphics，
     * SwingNode 拿到超出安全区的帧纹理并显示在最顶 Z 层，覆盖 JavaFX 命令栏，
     * 造成内容遮挡重叠。
     *
     * <p>正确做法：调用 {@code repaint()}。SwingNode 把所有 JediTermWidget 维护在
     * 同一个隐藏的 AWT 重量级容器里，组件对 AWT 而言始终是 {@code isShowing() == true}，
     * 所以 RepaintManager 可以正常处理请求，不会跳过不可见组件。
     * 当 Tab 被选中时，{@code scheduleDelayedRepaint(50)} 额外触发一次，
     * 确保积压内容立即显示。
     *
     * @param delayMs 延迟毫秒数，Tab 切换时传 50，发送命令后传 300
     */
    public void scheduleDelayedRepaint(int delayMs) {
        if (jediTermWidget == null) return;
        final JediTermWidget widget = jediTermWidget;
        // 使用一次性 Swing Timer，在 EDT 上延迟执行
        javax.swing.Timer timer = new javax.swing.Timer(delayMs, e -> {
            com.jediterm.terminal.ui.TerminalPanel panel = widget.getTerminalPanel();
            if (panel != null) {
                panel.setFocusable(true);
                panel.requestFocusInWindow();
                panel.repaint();
                widget.repaint();
            }
        });
        timer.setRepeats(false);
        timer.start();
    }






    /**
     * 获取与当前终端组件绑定的 SSH 服务实例。
     * @return 绑定的 SshService 对象
     */
    public SshService getSshService() {
        return sshService;
    }

    /**
     * 获取 SessionConfig 的值。*/
    public SessionConfig getSessionConfig() {
        return config;
    }

    @Override
    public void requestFocus() {
        super.requestFocus();
        if (swingNode != null) {
            swingNode.requestFocus();
        }
        requestFocusInSwing();
    }
}
