package com.jgl.mobaxtermfx.components;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import javafx.scene.input.InputMethodEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.util.Duration;

import java.util.function.Consumer;

/**
 * A reusable search box component that expands from an icon button into a TextField.
 *
 * <p>IME-safe for macOS Chinese pinyin input: after the user picks a Chinese candidate from
 * the floating popup, the leftover ASCII pinyin letters are automatically stripped from the
 * TextField using a {@code Platform.runLater} cleanup pass.
 *
 * <p>Usage:
 * <pre>
 *   ExpandableSearchBox box = new ExpandableSearchBox();
 *   box.setPromptText("搜索...");
 *   box.setOnSearch(query -> doFilter(query));
 *   box.setOnCancel(() -> resetFilter());
 * </pre>
 */
public class ExpandableSearchBox extends HBox {

    // ── State ──────────────────────────────────────────────────────────────
    private Button searchBtn;
    private TextField searchField;

    private Consumer<String> onSearch;
    private Consumer<String> onCommit;
    private Runnable onCancel;

    private String promptText = "搜索...";

    /** True while the IME candidate window is open. Used only to suppress debounce. */
    private boolean isComposing = false;
    /** Caret offset at the moment IME composition started. */
    private int startPositionOfCompose = -1;

    // 300 ms debounce for responsiveness; reset to false if stuck
    private final PauseTransition debounce = new PauseTransition(Duration.millis(300));

    // ── Constructor ────────────────────────────────────────────────────────

    public ExpandableSearchBox() {
        setAlignment(Pos.CENTER_RIGHT);
        debounce.setOnFinished(e -> fireSearch());
        initSearchButton();
    }

    // ── Private helpers ────────────────────────────────────────────────────

    private void initSearchButton() {
        getChildren().clear();
        searchField = null;
        searchBtn = new Button();
        searchBtn.setGraphic(com.jgl.mobaxtermfx.utils.SvgUtils.createSvgIconNode(
                com.jgl.mobaxtermfx.utils.SvgUtils.parseSvg("/icon/search.svg"), "#7a7a7a", 14.0));
        searchBtn.getStyleClass().add("cmd-editor-btn");
        searchBtn.setMinWidth(Region.USE_PREF_SIZE);
        searchBtn.setOnAction(e -> expandToTextField());
        getChildren().add(searchBtn);
    }

    private void expandToTextField() {
        getChildren().clear();

        searchField = new TextField();
        searchField.setPromptText(promptText);
        searchField.setPrefWidth(110);
        searchField.setMinWidth(80);
        searchField.setStyle("-fx-background-radius: 6; -fx-border-radius: 6; "
                + "-fx-border-color: #c0c0c0; -fx-border-width: 1; "
                + "-fx-font-size: 11px; -fx-padding: 2 6;");

        getChildren().add(searchField);
        searchField.requestFocus();

        // ── IME tracking ───────────────────────────────────────────────────
        // On macOS "floating popup" pinyin:
        //   • keystrokes "c","s"… are committed as plain ASCII into the TextField
        //   • InputMethodEvent fires with composed=["cs"] → we record start position
        //   • When user picks a candidate, composed=[] + committed="测试"
        //   • JavaFX appends "测试" → TextField = "cs测试"
        //   • Platform.runLater strips the ASCII prefix → TextField = "测试"
        searchField.addEventFilter(InputMethodEvent.INPUT_METHOD_TEXT_CHANGED, event -> {
            if (!event.getComposed().isEmpty()) {
                // Composition in progress
                if (!isComposing) {
                    startPositionOfCompose = searchField.getCaretPosition();
                }
                isComposing = true;
                debounce.stop();

            } else {
                // Composition ended (or never was in IME mode)
                final String committed = event.getCommitted();
                final int    saveStart = startPositionOfCompose;
                isComposing            = false;
                startPositionOfCompose = -1;

                if (!committed.isEmpty()) {
                    // Strip leftover pinyin after JavaFX's own handler has inserted committed text
                    Platform.runLater(() -> {
                        if (searchField == null) return;
                        String text = searchField.getText();
                        if (text.endsWith(committed)) {
                            String before = text.substring(0, text.length() - committed.length());
                            int pinyinStart = (saveStart >= 0 && saveStart <= before.length())
                                    ? saveStart
                                    : findTrailingAsciiStart(before);
                            String cleaned = before.substring(0, pinyinStart) + committed;
                            if (!cleaned.equals(text)) {
                                searchField.setText(cleaned);
                                searchField.positionCaret(cleaned.length());
                                return; // textProperty listener will restart debounce
                            }
                        }
                        debounce.playFromStart(); // text was already clean
                    });
                } else {
                    debounce.playFromStart();
                }
            }
        });

        // ── Plain-text input debounce ──────────────────────────────────────
        searchField.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!isComposing) {
                debounce.playFromStart();
            }
        });

        // ── Key bindings ───────────────────────────────────────────────────
        searchField.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                debounce.stop();
                isComposing = false;
                collapse();
                if (onCancel != null) onCancel.run();

            } else if (event.getCode() == KeyCode.ENTER) {
                debounce.stop();
                isComposing = false;
                String text = searchField.getText();
                if (onCommit != null) {
                    onCommit.accept(text);
                } else if (onSearch != null) {
                    onSearch.accept(text);
                }
                collapse();
            }
        });
    }

    /**
     * Called when the debounce timer fires. Always invokes onSearch regardless of
     * isComposing (which might have been left stuck true by an incomplete IME cycle).
     * Resets isComposing as a safety measure.
     */
    private void fireSearch() {
        isComposing = false; // reset in case it got stuck
        if (onSearch != null && searchField != null) {
            onSearch.accept(searchField.getText());
        }
    }

    /** Finds the index at which trailing ASCII (pinyin) letters begin in {@code s}. */
    private static int findTrailingAsciiStart(String s) {
        int i = s.length();
        while (i > 0) {
            char c = s.charAt(i - 1);
            if (c < 128 && Character.isLetter(c)) i--;
            else break;
        }
        return i;
    }

    // ── Lifecycle ──────────────────────────────────────────────────────────

    public void collapse() {
        debounce.stop();
        isComposing = false;
        startPositionOfCompose = -1;
        initSearchButton();
    }

    // ── Public API ─────────────────────────────────────────────────────────

    /** Fired (after 300 ms debounce) whenever confirmed search text changes. */
    public void setOnSearch(Consumer<String> onSearch) {
        this.onSearch = onSearch;
    }

    /** Fired when the user presses Enter to select the top result. */
    public void setOnCommit(Consumer<String> onCommit) {
        this.onCommit = onCommit;
    }

    /** Fired when the user presses Escape to dismiss. */
    public void setOnCancel(Runnable onCancel) {
        this.onCancel = onCancel;
    }

    /** Sets the placeholder text shown in the search field. */
    public void setPromptText(String prompt) {
        this.promptText = prompt;
        if (searchField != null) searchField.setPromptText(prompt);
    }
}
