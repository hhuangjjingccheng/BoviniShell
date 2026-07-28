package com.jgl.bovinishell.core;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.ssh.SftpBrowserWidget;
import com.jgl.bovinishell.ssh.SshService;
import com.jgl.bovinishell.utils.I18nUtils;
import javafx.application.Platform;
import javafx.scene.control.Tab;
import javafx.scene.control.TextArea;
import javafx.scene.input.KeyCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.concurrent.CompletableFuture;

/**
 * 负责组装和生成 SFTP 文件编辑器面板。
 */
public class TerminalEditorFactory {
    private static final Logger log = LoggerFactory.getLogger(TerminalEditorFactory.class);

    public static Tab createEditorTab(String serverName, String filename, String content, 
                                      SftpBrowserWidget sftpBrowser, SshService sshService,
                                      Function<String, CompletableFuture<Void>> saveFn, Runnable onClose) {
        Tab editorTab = new Tab(filename);
        editorTab.getProperties().put("tabType", com.jgl.bovinishell.config.AppConstants.TAB_TYPE_EDITOR);
        editorTab.getProperties().put("serverName", serverName);
        editorTab.getProperties().put("sftpBrowser", sftpBrowser);
        editorTab.getProperties().put("sshService", sshService);
        
        TextArea textArea = new TextArea(content);
        textArea.getStyleClass().add("editor-area");
        textArea.setWrapText(false);
        
        TextArea lineNumbers = new TextArea();
        lineNumbers.getStyleClass().add("line-number-area");
        lineNumbers.setEditable(false);
        lineNumbers.setPrefWidth(50);
        lineNumbers.setWrapText(false);
        
        Runnable updateLineNumbers = () -> {
            int lines = textArea.getParagraphs().size();
            int currentLines = lineNumbers.getParagraphs().size();
            if (lines != currentLines || lineNumbers.getText().isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i <= lines; i++) {
                    sb.append(i);
                    if (i < lines) {
                        sb.append("\n");
                    }
                }
                
                javafx.scene.control.ScrollPane sp1 = (javafx.scene.control.ScrollPane) textArea.lookup(".scroll-pane");
                javafx.scene.control.ScrollPane sp2 = (javafx.scene.control.ScrollPane) lineNumbers.lookup(".scroll-pane");
                
                if (sp1 != null && sp2 != null) {
                    double v1 = sp1.getVvalue();
                    sp2.vvalueProperty().unbindBidirectional(sp1.vvalueProperty());
                    lineNumbers.setText(sb.toString());
                    sp1.setVvalue(v1);
                    sp2.setVvalue(v1);
                    sp2.vvalueProperty().bindBidirectional(sp1.vvalueProperty());
                } else {
                    lineNumbers.setText(sb.toString());
                }
            }
        };
        
        updateLineNumbers.run();
        textArea.textProperty().addListener((obs, oldV, newV) -> updateLineNumbers.run());
        
        textArea.skinProperty().addListener((obs, oldSkin, newSkin) -> {
            if (newSkin != null) {
                Platform.runLater(() -> {
                    javafx.scene.control.ScrollPane sp1 = (javafx.scene.control.ScrollPane) textArea.lookup(".scroll-pane");
                    javafx.scene.control.ScrollPane sp2 = (javafx.scene.control.ScrollPane) lineNumbers.lookup(".scroll-pane");
                    if (sp1 != null && sp2 != null) {
                        sp2.vvalueProperty().bindBidirectional(sp1.vvalueProperty());
                        sp2.setVbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.NEVER);
                        sp2.setHbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.NEVER);
                        sp2.setPadding(new javafx.geometry.Insets(0, 0, 0, 5));
                    }
                });
            }
        });
        
        javafx.scene.layout.HBox editorBox = new javafx.scene.layout.HBox(lineNumbers, textArea);
        javafx.scene.layout.HBox.setHgrow(textArea, javafx.scene.layout.Priority.ALWAYS);
        editorTab.setContent(editorBox);
        
        textArea.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.S && event.isShortcutDown()) {
                saveFn.apply(textArea.getText()).thenRun(() -> {
                    Platform.runLater(() -> com.jgl.bovinishell.utils.ToastUtils.showToast(textArea, "保存成功", true));
                }).exceptionally(e -> {
                    Platform.runLater(() -> com.jgl.bovinishell.utils.ToastUtils.showToast(textArea, "保存失败: " + e.getMessage(), false));
                    return null;
                });
                log.info(I18nUtils.getString(I18nKeys.INDEX_MSG_SAVE_REQUESTED));
                event.consume();
            }
        });
        
        editorTab.setOnClosed(e -> onClose.run());
        
        return editorTab;
    }
}
