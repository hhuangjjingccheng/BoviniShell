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
 * <p>IME-safe design for macOS Chinese pinyin input:
 * <ul>
 *   <li>Tracks the caret position at the moment composition begins.</li>
 *   <li>After the IME commits Chinese characters, uses {@code Platform.runLater} to remove
 *       the leftover ASCII pinyin letters from the TextField before triggering a search.</li>
 *   <li>During IME composition the debounce timer is stopped, preventing spurious searches.</li>
 * </ul>
 */
public class ExpandableSearchBox extends HBox {

    private Button searchBtn;
    private TextField searchField;
    private Consumer<String> onSearch;
    private Consumer<String> onCommit;
    private Runnable onCancel;

    private boolean isComposing = false;
    /** Caret offset in the TextField when IME composition started. */
    private int startPositionOfCompose = -1;

    private final PauseTransition debounce = new PauseTransition(Duration.millis(500));

    public ExpandableSearchBox() {
        setAlignment(Pos.CENTER_RIGHT);
        initSearchButton();
    }

    // ── Private helpers ────────────────────────────────────────────────────

    private void initSearchButton() {
        getChildren().clear();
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
        searchField.setPromptText("搜索...");
        searchField.setPrefWidth(110);
        searchField.setMinWidth(80);
        searchField.setStyle("-fx-background-radius: 6; -fx-border-radius: 6; "
                + "-fx-border-color: #c0c0c0; -fx-border-width: 1; "
                + "-fx-font-size: 11px; -fx-padding: 2 6;");

        getChildren().add(searchField);
        searchField.requestFocus();

        // ── IME tracking + pinyin cleanup ──────────────────────────────────
        //
        // On macOS "floating popup" pinyin mode:
        //   - The user's keystrokes ("c","s"…) are committed as plain ASCII into the TextField.
        //   - The IME shows a floating candidate window above.
        //   - When the user picks a candidate, InputMethodEvent fires with composed=[] and
        //     committed="测试", and JavaFX appends the committed text → "cs测试".
        //
        // Fix: capture the caret position when the first key triggers an InputMethodEvent
        // with a non-empty composed list. After the commit (Platform.runLater), remove the
        // ASCII pinyin prefix left between that position and the committed characters.
        searchField.addEventFilter(InputMethodEvent.INPUT_METHOD_TEXT_CHANGED, event -> {
            if (!event.getComposed().isEmpty()) {
                // Composition in progress – record start position and suppress search.
                if (!isComposing) {
                    startPositionOfCompose = searchField.getCaretPosition();
                }
                isComposing = true;
                debounce.stop();

            } else {
                // Composition ended.
                final String committed  = event.getCommitted();
                final int    saveStart  = startPositionOfCompose;
                isComposing             = false;
                startPositionOfCompose  = -1;

                if (!committed.isEmpty()) {
                    // After JavaFX's own IME handler has updated the TextField text,
                    // strip the pinyin that was injected before the committed characters.
                    Platform.runLater(() -> {
                        String text = searchField.getText();

                        if (text.endsWith(committed)) {
                            String before = text.substring(0, text.length() - committed.length());
                            int pinyinStart;

                            if (saveStart >= 0 && saveStart <= before.length()) {
                                // We know exactly where the pinyin started.
                                pinyinStart = saveStart;
                            } else {
                                // Fallback: scan back for trailing ASCII letters.
                                pinyinStart = findTrailingAsciiStart(before);
                            }

                            String cleaned = before.substring(0, pinyinStart) + committed;
                            if (!cleaned.equals(text)) {
                                searchField.setText(cleaned);
                                searchField.positionCaret(cleaned.length());
                            }
                        }

                        debounce.playFromStart();
                    });
                } else {
                    debounce.playFromStart();
                }
            }
        });

        // ── Plain text debounce (non-IME input) ────────────────────────────
        searchField.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!isComposing) {
                debounce.playFromStart();
            }
        });

        debounce.setOnFinished(e -> {
            if (onSearch != null && !isComposing) {
                onSearch.accept(searchField.getText());
            }
        });

        // ── Key bindings ───────────────────────────────────────────────────
        searchField.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                debounce.stop();
                collapse();
                if (onCancel != null) onCancel.run();
            } else if (event.getCode() == KeyCode.ENTER) {
                debounce.stop();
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
     * Finds the index at which trailing ASCII (pinyin) letters begin in {@code s}.
     * E.g. "prefix cs" → returns index of 'c'.
     */
    private static int findTrailingAsciiStart(String s) {
        int i = s.length();
        while (i > 0) {
            char c = s.charAt(i - 1);
            if (c < 128 && Character.isLetter(c)) {
                i--;
            } else {
                break;
            }
        }
        return i;
    }

    public void collapse() {
        debounce.stop();
        isComposing = false;
        startPositionOfCompose = -1;
        initSearchButton();
    }

    // ── Public API ─────────────────────────────────────────────────────────

    /** Fired (after debounce) whenever the confirmed search text changes. */
    public void setOnSearch(Consumer<String> onSearch) {
        this.onSearch = onSearch;
    }

    /** Fired when the user presses Enter to select the top result. */
    public void setOnCommit(Consumer<String> onCommit) {
        this.onCommit = onCommit;
    }

    /** Fired when the user presses Escape to dismiss the search. */
    public void setOnCancel(Runnable onCancel) {
        this.onCancel = onCancel;
    }

    public void setPromptText(String prompt) {
        if (searchField != null) searchField.setPromptText(prompt);
    }
}
