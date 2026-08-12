package com.jgl.bovinishell.components;

import com.jgl.bovinishell.utils.I18nUtils;


import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.utils.SvgUtils;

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

import com.jgl.bovinishell.config.I18nKeys;
import java.util.function.Consumer;

/**
 * 一个可复用的搜索框组件，可从图标按钮展开为文本输入框。
 *
 * <p>对 macOS 的中文拼音输入法安全：当用户从浮动弹窗中选择中文候选词后，
 * 遗留的 ASCII 拼音字母会自动通过 {@code Platform.runLater} 清理操作从 TextField 中移除。
 *
 * <p>用法:
 * <pre>
 *   ExpandableSearchBox box = new ExpandableSearchBox();
 *   box.setPromptText(I18nUtils.getString(I18nKeys.SEARCH_PROMPT));
 *   box.setOnSearch(query -> doFilter(query));
 *   box.setOnCancel(() -> resetFilter());
 * </pre>
 */
public class ExpandableSearchBox extends HBox {

    // ── 状态 ──────────────────────────────────────────────────────────────
    /**
     * 搜索按钮组件。
     */
    private Button searchBtn;
    /**
     * 搜索输入框组件。
     */
    private TextField searchField;

    /**
     * 触发搜索的回调函数。
     */
    private Consumer<String> onSearch;
    /**
     * 用户确认提交时的回调函数。
     */
    private Consumer<String> onCommit;
    /**
     * 用户取消输入时的回调函数。
     */
    private Runnable onCancel;

    /**
     * 搜索框的占位符文本。
     */
    private String promptText = I18nUtils.getString(I18nKeys.SEARCH_PROMPT);
    /**
     * 标识搜索框是否始终处于展开状态。
     */
    private boolean alwaysExpanded = false;

    /** 当输入法候选窗口打开时为 true。仅用于抑制防抖动。 */
    private boolean isComposing = false;
    /** 开始输入法组合时的光标偏移量。 */
    private int startPositionOfCompose = -1;

    /**
     * 300 毫秒的防抖动定时器，用于优化输入响应性能。
     */
    private final PauseTransition debounce = new PauseTransition(Duration.millis(300));

    // ── 构造函数 ────────────────────────────────────────────────────────

    /**
     * 构造一个新的 ExpandableSearchBox 实例。
     */
    public ExpandableSearchBox() {
        setAlignment(Pos.CENTER_RIGHT);
        debounce.setOnFinished(e -> fireSearch());
        initSearchButton();
    }

    // ── 私有辅助方法 ────────────────────────────────────────────────────

    /**
     * 初始化搜索按钮的默认状态及样式。
     */
    private void initSearchButton() {
        getChildren().clear();
        searchField = null;
        searchBtn = new Button();
        searchBtn.setGraphic(SvgUtils.createSvgIconNode(
                SvgUtils.parseSvg("/icon/search.svg"), AppConstants.COLOR_ICON_NORMAL, 14.0));
        searchBtn.getStyleClass().addAll("search-icon-btn", "icon-button");
        searchBtn.setMinWidth(Region.USE_PREF_SIZE);
        searchBtn.setOnAction(e -> expandToTextField());
        getChildren().add(searchBtn);
    }

    /**
     * 将按钮展开为文本输入框，并配置输入法兼容及快捷键处理逻辑。
     */
    private void expandToTextField() {
        getChildren().clear();

        searchField = new TextField();
        searchField.setPromptText(promptText);
        searchField.setPrefWidth(110);
        searchField.setMinWidth(80);
        searchField.getStyleClass().add("search-field-custom");

        getChildren().add(searchField);
        searchField.requestFocus();

        // ── 输入法状态追踪 ───────────────────────────────────────────────────
        // 在 macOS 的“浮动弹窗”拼音输入法中：
        //   • 击键 "c","s"… 作为普通 ASCII 被提交到 TextField 中
        //   • 触发 InputMethodEvent，composed=["cs"] → 我们记录开始位置
        //   • 当用户选择一个候选词时，composed=[] + committed=I18nUtils.getString(I18nKeys.SEARCH_TEST)
        //   • JavaFX 附加 I18nUtils.getString(I18nKeys.SEARCH_TEST) → TextField = I18nUtils.getString(I18nKeys.SEARCH_TEST2)
        //   • Platform.runLater 剥离 ASCII 前缀 → TextField = I18nUtils.getString(I18nKeys.SEARCH_TEST)
        searchField.addEventFilter(InputMethodEvent.INPUT_METHOD_TEXT_CHANGED, event -> {
            if (!event.getComposed().isEmpty()) {
                // 正在组合输入法文本
                if (!isComposing) {
                    startPositionOfCompose = searchField.getCaretPosition();
                }
                isComposing = true;
                debounce.stop();

            } else {
                // 输入法组合结束（或从未处于输入法模式）
                final String committed = event.getCommitted();
                final int    saveStart = startPositionOfCompose;
                isComposing            = false;
                startPositionOfCompose = -1;

                if (!committed.isEmpty()) {
                    // 在 JavaFX 自身的处理器插入提交文本后剥离遗留的拼音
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
                                return; // textProperty 监听器会重启防抖动
                            }
                        }
                        debounce.playFromStart(); // 文本已经是干净的了
                    });
                } else {
                    debounce.playFromStart();
                }
            }
        });

        // ── 纯文本输入防抖动 ──────────────────────────────────────
        searchField.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!isComposing) {
                debounce.playFromStart();
            }
        });

        // ── 快捷键绑定 ───────────────────────────────────────────────────
        searchField.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                debounce.stop();
                isComposing = false;
                if (!alwaysExpanded) {
                    collapse();
                }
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
                if (!alwaysExpanded) {
                    collapse();
                }
            }
        });
    }

    /**
     * 当防抖动定时器触发时调用。无论 isComposing 状态如何（可能被未完成的输入法周期卡住为 true），
     * 总是调用 onSearch。作为一种安全措施，它会重置 isComposing。
     */
    private void fireSearch() {
        isComposing = false; // 重置以防它卡住
        if (onSearch != null && searchField != null) {
            onSearch.accept(searchField.getText());
        }
    }

    /**
     * 寻找 {@code s} 中尾随的 ASCII（拼音）字母开始的索引。
     *
     * @param s 要搜索的输入字符串
     * @return 尾随的 ASCII 字母开始的索引
     */
    private static int findTrailingAsciiStart(String s) {
        int i = s.length();
        while (i > 0) {
            char c = s.charAt(i - 1);
            if (c < 128 && Character.isLetter(c)) i--;
            else break;
        }
        return i;
    }

    // ── 生命周期 ──────────────────────────────────────────────────────────

    /**
     * 将搜索框收起折叠（除非设置为一直展开）。
     */
    public void collapse() {
        if (alwaysExpanded) return;
        debounce.stop();
        isComposing = false;
        startPositionOfCompose = -1;
        initSearchButton();
    }

    // ── 公开 API ─────────────────────────────────────────────────────────

    /**
     * 只要确认的搜索文本发生更改（经过 300 毫秒防抖后）即触发回调。
     *
     * @param onSearch 文本改变时触发的回调函数
     */
    public void setOnSearch(Consumer<String> onSearch) {
        this.onSearch = onSearch;
    }

    /**
     * 当用户按回车键确认选择结果时触发。
     *
     * @param onCommit 用户按回车键时触发的回调函数
     */
    public void setOnCommit(Consumer<String> onCommit) {
        this.onCommit = onCommit;
    }

    /**
     * 当用户按 Esc 键取消搜索时触发。
     *
     * @param onCancel 用户取消操作时触发的回调函数
     */
    public void setOnCancel(Runnable onCancel) {
        this.onCancel = onCancel;
    }

    /**
     * 设置在搜索框中显示的占位符文本。
     *
     * @param prompt 要显示的占位符文本
     */
    public void setPromptText(String prompt) {
        this.promptText = prompt;
        if (searchField != null) searchField.setPromptText(prompt);
    }

    /**
     * 获取当前搜索框的占位符文本。
     *
     * @return 占位符文本字符串
     */
    public String getPromptText() {
        return promptText;
    }

    /**
     * 设置搜索框是否始终处于展开状态。
     *
     * @param alwaysExpanded 若为 true，则搜索框始终展开
     */
    public void setAlwaysExpanded(boolean alwaysExpanded) {
        this.alwaysExpanded = alwaysExpanded;
        if (alwaysExpanded) {
            expandToTextField();
        } else {
            collapse();
        }
    }

    /**
     * 判断搜索框是否被设置为始终展开状态。
     * @return 如果始终展开则返回 true
     */
    public boolean isAlwaysExpanded() {
        return alwaysExpanded;
    }
}
