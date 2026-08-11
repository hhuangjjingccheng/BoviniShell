package com.jgl.bovinishell.controller;

import com.jgl.bovinishell.core.ai.DefaultLLMClient;
import com.jgl.bovinishell.core.ai.LLMClient;
import com.jgl.bovinishell.ssh.JediTerminalWidget;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.VBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.geometry.Insets;

public class AiCommandPaletteController {
    private static final Logger log = LoggerFactory.getLogger(AiCommandPaletteController.class);

    @FXML
    private VBox rootBox;

    @FXML
    private TextField promptInput;

    @FXML
    private VBox resultContainer;

    @FXML
    private Label commandPreview;

    @FXML
    private Label statusLabel;
    
    @FXML
    private ScrollPane historyScrollPane;
    
    @FXML
    private VBox historyContainer;

    private LLMClient llmClient;
    
    private String generatedCommand = "";

    @FXML
    public void initialize() {
        llmClient = new DefaultLLMClient();

        promptInput.setOnKeyPressed(this::handleInputKeyPress);
        
        promptInput.textProperty().addListener((obs, oldVal, newVal) -> {
            if (resultContainer.isVisible()) {
                resultContainer.setVisible(false);
                resultContainer.setManaged(false);
                generatedCommand = "";
            }
        });
        
        // Hide the palette if it loses focus
        rootBox.focusedProperty().addListener((obs, oldVal, newVal) -> {
            if (!newVal && !promptInput.isFocused()) {
                hidePalette();
            }
        });
    }

    private void handleInputKeyPress(KeyEvent event) {
        if (event.getCode() == KeyCode.ESCAPE) {
            hidePalette();
            event.consume();
        } else if (event.getCode() == KeyCode.ENTER) {
            if (resultContainer.isVisible() && !generatedCommand.isEmpty() && statusLabel.getText().startsWith("Done")) {
                // Execute command
                executeCommand(generatedCommand);
                addHistoryItem(promptInput.getText().trim(), generatedCommand);
                
                // Clear state for continuous asking
                promptInput.setText("");
                resultContainer.setVisible(false);
                resultContainer.setManaged(false);
                generatedCommand = "";
            } else if (!promptInput.getText().trim().isEmpty() && !resultContainer.isVisible()) {
                // Generate command
                generateCommand(promptInput.getText().trim());
            }
            event.consume();
        }
    }

    private void generateCommand(String prompt) {
        resultContainer.setVisible(true);
        resultContainer.setManaged(true);
        statusLabel.setText("Generating...");
        commandPreview.setText("");
        generatedCommand = "";

        llmClient.streamChat("Translate this to a Linux bash command (return ONLY the raw bash command, no markdown, no explanation): " + prompt,
                chunk -> Platform.runLater(() -> {
                    generatedCommand += chunk;
                    // filter out markdown backticks if any
                    String cleanCmd = generatedCommand.replace("```bash", "").replace("```", "").trim();
                    commandPreview.setText(cleanCmd);
                    generatedCommand = cleanCmd; // keep it clean
                }),
                error -> Platform.runLater(() -> {
                    Throwable cause = error.getCause();
                    String errText = error.getMessage();
                    if (cause instanceof java.net.ConnectException || errText.contains("ConnectException")) {
                        com.jgl.bovinishell.config.AppConfig config = com.jgl.bovinishell.config.AppConfigManager.loadConfig();
                        if (config.getAi_config().getProxy().isEnabled()) {
                            errText = "Proxy connection failed: " + config.getAi_config().getProxy().getHost() + ":" + config.getAi_config().getProxy().getPort();
                        } else {
                            errText = "Network connection failed. Try enabling Proxy in AI Settings.";
                        }
                    }
                    statusLabel.setText("Error: " + errText);
                }),
                () -> Platform.runLater(() -> {
                    statusLabel.setText("Done. Press Enter to run.");
                }));
    }

    private void addHistoryItem(String prompt, String command) {
        historyScrollPane.setVisible(true);
        historyScrollPane.setManaged(true);
        
        VBox itemBox = new VBox(4.0);
        itemBox.setPadding(new Insets(5, 0, 5, 0));
        
        Label promptLabel = new Label("Q: " + prompt);
        promptLabel.setStyle("-fx-text-fill: #b0b0b0; -fx-font-size: 13px; -fx-wrap-text: true;");
        
        Label cmdLabel = new Label("> " + command);
        cmdLabel.setStyle("-fx-font-family: 'Consolas', 'Courier New', monospace; -fx-font-size: 14px; -fx-text-fill: #ffffff; -fx-wrap-text: true;");
        
        itemBox.getChildren().addAll(promptLabel, cmdLabel);
        historyContainer.getChildren().add(itemBox);
        
        // Auto scroll to bottom
        Platform.runLater(() -> historyScrollPane.setVvalue(1.0));
    }

    private void executeCommand(String command) {
        // Assume TerminalAreaController manages active terminals
        // We will call the active widget to send the command
        TerminalAreaController terminalAreaController = MainController.getInstance() != null ? MainController.getInstance().getTerminalAreaController() : null;
        if (terminalAreaController != null) {
            try {
                // Use reflection or direct method if added
                java.lang.reflect.Method getActive = TerminalAreaController.class.getDeclaredMethod("getActiveTerminalWidget");
                getActive.setAccessible(true);
                JediTerminalWidget widget = (JediTerminalWidget) getActive.invoke(terminalAreaController);
                if (widget != null) {
                    widget.sendCommand(command + "\r");
                }
            } catch (Exception e) {
                log.error("Failed to send command to terminal", e);
            }
        }
    }

    public void showPalette() {
        rootBox.setVisible(true);
        rootBox.setManaged(true);
        promptInput.setText("");
        resultContainer.setVisible(false);
        resultContainer.setManaged(false);
        generatedCommand = "";
        
        historyContainer.getChildren().clear();
        historyScrollPane.setVisible(false);
        historyScrollPane.setManaged(false);
        
        Platform.runLater(() -> promptInput.requestFocus());
    }

    public void hidePalette() {
        // Delegate hiding to MainController so the whole overlay container is hidden, preventing click blocking
        if (MainController.getInstance() != null) {
            MainController.getInstance().hideAiCommandPalette();
        }
        
        // Return focus to terminal
        TerminalAreaController terminalAreaController = MainController.getInstance() != null ? MainController.getInstance().getTerminalAreaController() : null;
        if (terminalAreaController != null) {
            try {
                java.lang.reflect.Method getActive = TerminalAreaController.class.getDeclaredMethod("getActiveTerminalWidget");
                getActive.setAccessible(true);
                JediTerminalWidget widget = (JediTerminalWidget) getActive.invoke(terminalAreaController);
                if (widget != null) {
                    widget.requestFocusInSwing();
                }
            } catch (Exception e) {}
        }
    }
}
