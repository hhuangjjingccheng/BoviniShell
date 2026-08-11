package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.ai.DefaultLLMClient;
import com.jgl.bovinishell.core.ai.LLMClient;
import com.jgl.bovinishell.core.event.AiExplainEvent;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * AI 对话侧边栏控制器。
 * 提供多轮对话能力，支持用户直接发送文本或接收来自终端的"AI 解释"事件。
 */
public class AiChatSidebarController {
    private static final Logger log = LoggerFactory.getLogger(AiChatSidebarController.class);

    @FXML private VBox rootVBox;
    @FXML private ScrollPane chatScrollPane;
    @FXML private VBox messageContainer;
    @FXML private VBox welcomeHint;
    @FXML private TextArea inputArea;
    @FXML private javafx.scene.layout.Region sendIconBtn;
    @FXML private javafx.scene.layout.Region micIconBtn;
    @FXML private Label currentEnvLabel;
    @FXML private javafx.scene.layout.Region extractIconBtn;
    
    private com.jgl.bovinishell.ssh.JediTerminalWidget currentTerminalWidget;
    private boolean isGenerating = false;

    private LLMClient llmClient;
    /** 保存多轮对话的消息历史（role + content），用于 system prompt 拼接 */
    private final java.util.List<String[]> conversationHistory = new java.util.ArrayList<>();

    // ── 样式常量 ─────────────────────────────────────────────────────────────
    /** 用户气泡：蓝色背景（对应品牌色），与现有通知/系统信息面板的蓝色按钮一致 */
    private static final String USER_BUBBLE_STYLE =
            "-fx-background-color: #0000FF; -fx-background-radius: 10 10 2 10; " +
            "-fx-padding: 8 12 8 12;";
    private static final String USER_TEXT_STYLE =
            "-fx-text-fill: white; -fx-font-size: 13px; -fx-wrap-text: true;";
    /** AI 气泡：使用 notification-item 卡片背景色（透明 + 边框），融入纯黑卡片风格 */
    private static final String AI_BUBBLE_STYLE =
            "-fx-background-color: transparent; -fx-background-radius: 6; " +
            "-fx-border-color: -fx-color-border-default; " +
            "-fx-border-radius: 6; -fx-border-width: 1; -fx-padding: 8 12 8 12;";
    private static final String AI_TEXT_STYLE =
            "-fx-text-fill: -fx-color-text-default; -fx-font-size: 13px; -fx-wrap-text: true;";
    private static final String AI_NAME_STYLE =
            "-fx-text-fill: -fx-color-text-muted; -fx-font-size: 11px; -fx-font-weight: bold;";

    @FXML
    public void initialize() {
        llmClient = new DefaultLLMClient();

        // 监听来自终端右键菜单的 "AI 解释" 事件
        EventBusManager.subscribe(AiExplainEvent.class, this::onExplainRequest);
        
        // 监听终端 Session 切换事件
        com.jgl.bovinishell.core.EventBusManager.subscribe(com.jgl.bovinishell.core.event.ActiveSessionChangedEvent.class, this::onActiveSessionChanged);
        com.jgl.bovinishell.core.EventBusManager.subscribe(com.jgl.bovinishell.core.event.TerminalErrorDetectedEvent.class, this::onTerminalErrorDetected);

        // Enter 发送，Shift+Enter 换行
        inputArea.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER && !event.isShiftDown()) {
                event.consume();
                onSendMessage();
            }
        });


        
        if (currentEnvLabel != null) {
            currentEnvLabel.setTooltip(createFastTooltip(currentEnvLabel.getText()));
        }

        // 初始化时获取当前已有的激活终端（如果有）
        javafx.application.Platform.runLater(() -> {
            try {
                com.jgl.bovinishell.controller.MainController mainController = com.jgl.bovinishell.controller.MainController.getInstance();
                if (mainController != null && mainController.getTerminalAreaController() != null) {
                    com.jgl.bovinishell.ssh.JediTerminalWidget widget = mainController.getTerminalAreaController().getActiveTerminalWidget();
                    if (widget != null) {
                        String ip = widget.getSessionConfig() != null ? widget.getSessionConfig().getHost() : null;
                        onActiveSessionChanged(new com.jgl.bovinishell.core.event.ActiveSessionChangedEvent(ip, widget));
                    }
                }
            } catch (Exception e) {
                log.error("Failed to fetch initial active terminal", e);
            }
        });
    }
    
    private void onActiveSessionChanged(com.jgl.bovinishell.core.event.ActiveSessionChangedEvent event) {
        javafx.application.Platform.runLater(() -> {
            this.currentTerminalWidget = event.getTerminalWidget();
            if (currentEnvLabel != null) {
                if (event.getIp() != null) {
                    currentEnvLabel.setText(event.getIp());
                    currentEnvLabel.setTooltip(createFastTooltip(event.getIp()));
                    currentEnvLabel.setStyle("-fx-text-fill: #3574f0; -fx-font-size: 10px; -fx-background-color: #2b2d31; -fx-padding: 1 5 1 5; -fx-background-radius: 4;");
                } else {
                    currentEnvLabel.setText("无连接");
                    currentEnvLabel.setTooltip(createFastTooltip("无连接"));
                    currentEnvLabel.setStyle("-fx-text-fill: #737b83; -fx-font-size: 10px; -fx-background-color: #2b2d31; -fx-padding: 1 5 1 5; -fx-background-radius: 4;");
                }
            }
        });
    }

    private void onTerminalErrorDetected(com.jgl.bovinishell.core.event.TerminalErrorDetectedEvent event) {
        javafx.application.Platform.runLater(() -> {
            // Only show prompt if the active terminal matches the error IP
            if (currentTerminalWidget != null && currentTerminalWidget.getSessionConfig() != null) {
                if (event.getIp().equals(currentTerminalWidget.getSessionConfig().getHost())) {
                    showErrorPromptCard(event.getErrorSummary(), event.getErrorContext());
                }
            }
        });
    }

    private void showErrorPromptCard(String summary, String contextText) {
        javafx.scene.layout.VBox card = new javafx.scene.layout.VBox(8);
        card.setStyle("-fx-background-color: #2b2d31; -fx-background-radius: 8; -fx-padding: 12; -fx-border-color: #3f4147; -fx-border-radius: 8; -fx-border-width: 1;");
        
        javafx.scene.control.Label title = new javafx.scene.control.Label("💡 发现终端异常");
        title.setStyle("-fx-text-fill: #e5c07b; -fx-font-weight: bold; -fx-font-size: 13px;");
        
        javafx.scene.control.Label desc = new javafx.scene.control.Label(summary);
        desc.setStyle("-fx-text-fill: #abb2bf; -fx-font-size: 12px;");
        desc.setWrapText(true);
        
        javafx.scene.control.Button analyzeBtn = new javafx.scene.control.Button("分析并解决");
        analyzeBtn.setStyle("-fx-background-color: transparent !important; -fx-border-color: #3574f0 !important; -fx-border-radius: 4 !important; -fx-text-fill: #FF0000 !important; -fx-cursor: hand !important; -fx-background-radius: 4 !important; -fx-padding: 5 10 !important;");
        analyzeBtn.setOnAction(e -> {
            messageContainer.getChildren().remove(card.getParent());
            String prompt = "终端出现异常，请帮我分析原因并提供解决建议。\n\n异常上下文：\n" + contextText;
            sendMessage(prompt);
        });
        
        javafx.scene.layout.HBox btnContainer = new javafx.scene.layout.HBox(analyzeBtn);
        btnContainer.setAlignment(javafx.geometry.Pos.CENTER);
        
        card.getChildren().addAll(title, desc, btnContainer);
        
        javafx.scene.layout.HBox row = new javafx.scene.layout.HBox(card);
        row.setAlignment(javafx.geometry.Pos.CENTER);
        row.setMaxWidth(Double.MAX_VALUE);
        
        messageContainer.getChildren().add(row);
        scrollToBottom();
    }

    @FXML
    private void onExtractTerminalContext() {
        if (currentTerminalWidget == null) {
            com.jgl.bovinishell.controller.MainController mainController = com.jgl.bovinishell.controller.MainController.getInstance();
            if (mainController != null && mainController.getTerminalAreaController() != null) {
                currentTerminalWidget = mainController.getTerminalAreaController().getActiveTerminalWidget();
                if (currentTerminalWidget != null) {
                    String ip = currentTerminalWidget.getSessionConfig() != null ? currentTerminalWidget.getSessionConfig().getHost() : null;
                    onActiveSessionChanged(new com.jgl.bovinishell.core.event.ActiveSessionChangedEvent(ip, currentTerminalWidget));
                }
            }
        }
        
        if (currentTerminalWidget == null) {
            log.info("Extract terminal context triggered, currentTerminalWidget is STILL null");
            return;
        }
        String selected = currentTerminalWidget.getSelectedText();
        String contextText = (selected != null && !selected.trim().isEmpty()) ? selected.trim() : currentTerminalWidget.getVisibleText();
        
        if (contextText != null && !contextText.trim().isEmpty()) {
            String currentText = inputArea.getText();
            if (currentText.isEmpty()) {
                inputArea.setText("请分析以下终端输出：\n```\n" + contextText.trim() + "\n```\n");
            } else {
                inputArea.setText(currentText + "\n\n请参考以下终端内容：\n```\n" + contextText.trim() + "\n```\n");
            }
            inputArea.positionCaret(inputArea.getText().length());
        }
    }

    /**
     * 初始化方法，由 MainController 或 ToolWindowFactory 调用。
     */
    public void init() {
        // 暂无需要额外初始化的内容
    }

    /**
     * 外部调用：当面板显示时，自动将焦点置于输入框
     */
    public void focusInput() {
        Platform.runLater(() -> inputArea.requestFocus());
    }

    // ── 事件处理 ──────────────────────────────────────────────────────────────



    @FXML
    public void onSendIconClicked() {
        if (isGenerating) {
            // Cancel generation logic could go here if supported
            // For now, it just shows stop icon during generation.
            // If user clicks stop, we might just clear input area or log it.
            log.info("Cancel generation clicked (not fully implemented in client)");
        } else {
            onSendMessage();
        }
    }

    @FXML
    public void onSendMessage() {
        if (isGenerating) return;
        String text = inputArea.getText().trim();
        if (text.isEmpty()) return;
        inputArea.clear();
        sendMessage(text);
    }

    @FXML
    public void onClearChat() {
        conversationHistory.clear();
        messageContainer.getChildren().clear();
        messageContainer.getChildren().add(welcomeHint);
        welcomeHint.setVisible(true);
        welcomeHint.setManaged(true);
    }

    /**
     * 接收来自终端的 "解释" 事件（通过 EventBus 触发）。
     */
    private void onExplainRequest(AiExplainEvent event) {
        Platform.runLater(() -> {
            String prompt = "请帮我解释以下终端输出或报错内容，给出原因分析和修复建议：\n\n```\n" + event.getText() + "\n```";
            inputArea.clear();
            sendMessage(prompt);
        });
    }

    /**
     * 核心发送方法：追加用户消息气泡 → 调用 LLM → 流式追加 AI 回复。
     */
    private void sendMessage(String userText) {
        // 隐藏欢迎提示
        welcomeHint.setVisible(false);
        welcomeHint.setManaged(false);

        // 添加用户气泡
        appendUserBubble(userText);

        // 构建历史 + 当前消息的完整 Prompt
        conversationHistory.add(new String[]{"user", userText});
        String fullPrompt = buildPromptWithHistory();

        // 显示思考中状态
        setThinking(true);

        // 创建 AI 回复气泡 (流式填充)
        VBox aiBubble = createAiBubble();
        
        // 插入占位符
        Label thinkingPlaceholder = new Label("AI 正在思考...");
        thinkingPlaceholder.setStyle("-fx-text-fill: #8c8c8c; -fx-font-style: italic; -fx-padding: 8 12 8 12;");
        aiBubble.getChildren().add(thinkingPlaceholder);
        
        HBox aiRow = createAiRow(aiBubble);
        Platform.runLater(() -> messageContainer.getChildren().add(aiRow));

        // 用于流式追加文本
        final StringBuilder aiReply = new StringBuilder();

        llmClient.streamChat(fullPrompt,
                chunk -> Platform.runLater(() -> {
                    if (aiBubble.getChildren().contains(thinkingPlaceholder)) {
                        aiBubble.getChildren().remove(thinkingPlaceholder);
                    }
                    aiReply.append(chunk);
                    String textToRender = aiReply.toString().replaceAll("^\\s+", "");
                    updateMarkdownView(aiBubble, textToRender);
                    scrollToBottom();
                }),
                error -> Platform.runLater(() -> {
                    setThinking(false);
                    if (aiBubble.getChildren().contains(thinkingPlaceholder)) {
                        aiBubble.getChildren().remove(thinkingPlaceholder);
                    }
                    String errText = "⚠️ 请求失败：" + error.getMessage();
                    Throwable cause = error.getCause();
                    if (cause instanceof java.net.ConnectException || error.getMessage().contains("ConnectException")) {
                        com.jgl.bovinishell.config.AppConfig config = com.jgl.bovinishell.config.AppConfigManager.loadConfig();
                        if (config.getAi_config().getProxy().isEnabled()) {
                            errText = "⚠️ 网络连接失败：无法连接到代理服务器 " + config.getAi_config().getProxy().getHost() + ":" + config.getAi_config().getProxy().getPort() + "。请检查代理工具是否已开启并监听该端口，或者在「AI 设置」中关闭代理。";
                        } else {
                            errText = "⚠️ 网络连接失败：无法连接到 AI 服务商接口。请检查网络状态或考虑在「AI 设置」中开启代理。";
                        }
                    }
                    aiReply.append("\n\n").append(errText);
                    String textToRender = aiReply.toString().replaceAll("^\\s+", "");
                    updateMarkdownView(aiBubble, textToRender);
                    log.error("AI sidebar error", error);
                    conversationHistory.add(new String[]{"assistant", textToRender});
                    scrollToBottom();
                }),
                () -> Platform.runLater(() -> {
                    setThinking(false);
                    if (aiBubble.getChildren().contains(thinkingPlaceholder)) {
                        aiBubble.getChildren().remove(thinkingPlaceholder);
                    }
                    // 将 AI 回复加入历史
                    String textToRender = aiReply.toString().replaceAll("^\\s+", "");
                    conversationHistory.add(new String[]{"assistant", textToRender});
                    scrollToBottom();
                })
        );
    }

    // ── 构建 Prompt ──────────────────────────────────────────────────────────

    /**
     * 将历史对话（最多保留最近 10 轮）拼接成单个 prompt 字符串传给 LLM。
     * 注意：DefaultLLMClient 本身只接受单个 prompt，此处通过文本拼接模拟多轮上下文。
     */
    private String buildPromptWithHistory() {
        if (conversationHistory.size() <= 1) {
            // 只有当前这条消息，直接返回
            return conversationHistory.get(conversationHistory.size() - 1)[1];
        }
        // 截取最近 10 轮对话
        int start = Math.max(0, conversationHistory.size() - 10);
        StringBuilder sb = new StringBuilder();
        sb.append("以下是我们的对话历史，请在此基础上继续回答：\n\n");
        for (int i = start; i < conversationHistory.size() - 1; i++) {
            String[] entry = conversationHistory.get(i);
            String role = "user".equals(entry[0]) ? "用户" : "AI";
            sb.append(role).append(": ").append(entry[1]).append("\n\n");
        }
        // 最后一条是当前问题
        sb.append("用户: ").append(conversationHistory.get(conversationHistory.size() - 1)[1]);
        return sb.toString();
    }

    // ── UI 构建辅助 ────────────────────────────────────────────────────────────

    private void appendUserBubble(String text) {
        Label textLabel = new Label(text);
        textLabel.setStyle(USER_TEXT_STYLE);
        textLabel.setWrapText(true);
        textLabel.setMaxWidth(Double.MAX_VALUE);

        VBox bubble = new VBox(textLabel);
        bubble.setStyle(USER_BUBBLE_STYLE);
        // 让气泡最大宽度随侧边栏宽度动态变化，减去两侧留白和滚动条等安全边距 (约 45px)
        bubble.maxWidthProperty().bind(messageContainer.widthProperty().subtract(45));

        HBox row = new HBox(bubble);
        row.setAlignment(Pos.CENTER_RIGHT);
        row.setMaxWidth(Double.MAX_VALUE);

        // 设置左侧边距约一个中文字符的宽度（14px），当内容过长时距离左侧有 14px 的空隙
        HBox.setMargin(bubble, new Insets(0, 0, 0, 14));

        Platform.runLater(() -> {
            messageContainer.getChildren().add(row);
            scrollToBottom();
        });
    }

    private VBox createAiBubble() {
        VBox bubble = new VBox(2.0);
        bubble.setStyle(AI_BUBBLE_STYLE);
        return bubble;
    }

    private void updateMarkdownView(VBox container, String markdown) {
        java.util.List<Block> blocks = parseMarkdown(markdown);
        for (int i = 0; i < blocks.size(); i++) {
            Block b = blocks.get(i);
            if (i < container.getChildren().size()) {
                javafx.scene.control.TextArea area = (javafx.scene.control.TextArea) container.getChildren().get(i);
                if (!area.getText().equals(b.text)) {
                    area.setText(b.text);
                }
            } else {
                javafx.scene.control.TextArea area = createSelectableTextArea(b.isCode, b.language);
                area.setText(b.text);
                container.getChildren().add(area);
            }
        }
        while (container.getChildren().size() > blocks.size()) {
            container.getChildren().remove(container.getChildren().size() - 1);
        }
    }

    private static class Block {
        boolean isCode;
        String text;
        String language;
        Block(boolean isCode, String text, String language) {
            this.isCode = isCode;
            this.text = text;
            this.language = language;
        }
    }

    private java.util.List<Block> parseMarkdown(String markdown) {
        java.util.List<Block> blocks = new java.util.ArrayList<>();
        String[] parts = markdown.split("```", -1);
        for (int i = 0; i < parts.length; i++) {
            boolean isCode = (i % 2 != 0);
            String text = parts[i];
            String language = "";
            if (isCode) {
                int firstNewline = text.indexOf('\n');
                if (firstNewline != -1 && firstNewline < 20) {
                    String firstLine = text.substring(0, firstNewline).trim();
                    if (!firstLine.contains(" ")) {
                        language = firstLine;
                        text = text.substring(firstNewline + 1);
                    }
                }
            }
            blocks.add(new Block(isCode, text, language));
        }
        return blocks;
    }

    private javafx.scene.control.TextArea createSelectableTextArea(boolean isCode, String language) {
        javafx.scene.control.TextArea area = new javafx.scene.control.TextArea();
        area.setEditable(false);
        area.setWrapText(!isCode);
        area.getStyleClass().add("notification-selectable-textarea");
        // Ensure TextArea can shrink horizontally without overflowing its parent
        area.setMinWidth(10);
        area.setPrefColumnCount(1);
        
        String baseStyle = "-fx-background-color: transparent !important; -fx-background-insets: 0 !important; -fx-background-radius: 0 !important; -fx-border-width: 0 !important; -fx-border-color: transparent !important; -fx-border-style: none !important; -fx-padding: 0 !important; -fx-box-border: transparent !important;";
        
        if (isCode) {
            area.setStyle(baseStyle + "-fx-text-fill: #A6ACCD !important; -fx-font-family: 'Monospaced' !important; -fx-font-size: 13px !important; -fx-background-color: #1a1b26 !important; -fx-padding: 8 !important; -fx-background-radius: 6 !important;");
        } else {
            area.setStyle(baseStyle + "-fx-text-fill: #D4D4D4 !important; -fx-font-size: 13px !important;");
        }

        area.widthProperty().addListener((obs, oldW, newW) -> {
            if (newW.doubleValue() > 0) {
                adjustSize(area, isCode, newW.doubleValue());
            }
        });
        
        area.textProperty().addListener((obs, oldV, newV) -> {
            if (area.getWidth() > 0) {
                adjustSize(area, isCode, area.getWidth());
            } else {
                adjustSize(area, isCode, 0);
            }
        });
        
        return area;
    }

    private void adjustSize(javafx.scene.control.TextArea area, boolean isCode, double width) {
        javafx.scene.text.Text helper = new javafx.scene.text.Text(area.getText());
        helper.setFont(area.getFont() != null ? area.getFont() : javafx.scene.text.Font.font(13));
        
        // 1. Calculate and set prefWidth based on unbounded text
        helper.setWrappingWidth(0);
        double unboundedWidth = helper.getLayoutBounds().getWidth();
        double paddingX = isCode ? 20.0 : 10.0;
        double desiredWidth = unboundedWidth + paddingX + 5.0; // slight buffer
        area.setPrefWidth(desiredWidth);
        
        // 2. Calculate and set prefHeight based on ACTUAL current width (or desired if 0)
        // Subtract a safety margin (e.g. 15px) for internal padding/scrollbars so helper calculates a taller height, preventing auto-scrolling
        double wrapWidth = (width > 0 ? width : desiredWidth) - 15.0;
        if (wrapWidth < 10) wrapWidth = 10;
        if (area.isWrapText()) {
            helper.setWrappingWidth(wrapWidth);
        }
        
        double paddingY = isCode ? 25.0 : 10.0;
        double h = Math.max(18.0, helper.getLayoutBounds().getHeight() + paddingY);
        
        if (isCode) {
            int lines = area.getText().split("\r\n|\r|\n", -1).length;
            // 为每一行代码预留充足的高度 (约 19px)，并加上上下内边距及横向滚动条的高度 (约 25px)
            h = Math.max(h, lines * 19.0 + 25.0);
        }
        
        area.setPrefHeight(h);
        area.setMinHeight(h);
    }

    private HBox createAiRow(Node bubble) {
        Label nameLabel = new Label("✦ AI 助手");
        nameLabel.setStyle(AI_NAME_STYLE);

        VBox col = new VBox(2.0, nameLabel, bubble);
        // 让 col 的宽度由其内容决定（shrink-wrap），但限制最大宽度
        col.setMaxWidth(Double.MAX_VALUE);
        
        HBox row = new HBox(col);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setMaxWidth(Double.MAX_VALUE);
        
        // 设置右侧边距约一个中文字符的宽度（14px），当内容过长时距离右侧有 14px 的空隙
        HBox.setMargin(col, new Insets(0, 14, 0, 0));

        return row;
    }

    private void setThinking(boolean thinking) {
        this.isGenerating = thinking;
        
        if (sendIconBtn != null) {
            if (thinking) {
                // Soft red rounded square stop icon
                sendIconBtn.setStyle("-fx-shape: 'M8 6a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2H8z'; -fx-background-color: #e06c75; -fx-min-width: 22px; -fx-min-height: 22px; -fx-max-width: 22px; -fx-max-height: 22px; -fx-cursor: hand;");
            } else {
                // Grey arrow icon
                sendIconBtn.setStyle("-fx-shape: 'M12 22c5.523 0 10-4.477 10-10S17.523 2 12 2S2 6.477 2 12s4.477 10 10 10m.47-13.53a.75.75 0 0 1 1.06 0l3 3a.75.75 0 0 1 0 1.06l-3 3a.75.75 0 1 1-1.06-1.06l1.72-1.72H8a.75.75 0 0 1 0-1.5h6.19l-1.72-1.72a.75.75 0 0 1 0-1.06'; -fx-background-color: #8c8c8c; -fx-min-width: 22px; -fx-min-height: 22px; -fx-max-width: 22px; -fx-max-height: 22px; -fx-cursor: hand;");
            }
        }
    }

    private void scrollToBottom() {
        chatScrollPane.layout();
        chatScrollPane.setVvalue(1.0);
    }

    // ── 外部调用接口 ──────────────────────────────────────────────────────────

    /**
     * 外部调用：向侧边栏发送一段文本（例如终端选中的报错内容）并触发解释。
     */
    public void explainText(String text) {
        if (text == null || text.trim().isEmpty()) return;
        String prompt = "请帮我解释以下终端输出或报错内容，给出原因分析和修复建议：\n\n```\n" + text.trim() + "\n```";
        sendMessage(prompt);
    }

    private Tooltip createFastTooltip(String text) {
        Tooltip tooltip = new Tooltip(text);
        tooltip.setShowDelay(javafx.util.Duration.millis(200));
        return tooltip;
    }
}
