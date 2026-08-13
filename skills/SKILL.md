---
name: bovinishell-coding-guidelines
description: >-
  Trigger this skill whenever you are generating, refactoring, modifying, or reviewing Java code or FXML files in the BoviniShell project. It enforces strict guidelines for imports, SVG icons, commenting, exception handling, testing, and internationalization.
---

# BoviniShell Coding Guidelines

You are an AI agent working on the **BoviniShell** project. You **MUST** strictly adhere to the following guidelines whenever you read, write, modify, or review code in this repository. Failure to follow these rules will break the build or violate project architecture.

## 1. Java Import Guidelines (No Fully Qualified Names)

You **MUST NEVER** use Fully Qualified Names (FQNs) directly in the body of Java code (e.g., inside methods, variable declarations, or blocks).

*   **Rule**: Always use the short class name and place the `import` statement at the top of the file.
*   **BAD**: `javafx.scene.layout.HBox box = new javafx.scene.layout.HBox();`
*   **GOOD**: `HBox box = new HBox();` (with `import javafx.scene.layout.HBox;` at the top).
*   **Exception**: Only use an FQN if there is an unavoidable name collision (e.g., importing both `org.w3c.dom.Node` and `javafx.scene.Node` in the same file).

## 2. SVG Icon Guidelines

You **MUST NEVER** use plain text strings (like `"+"`, `"-"`, `"x"`) as icons in the UI. All icons must be rendered using SVG files.

*   **Rule**: Use `SvgUtils` to load and render SVG icons from `src/main/resources/icon/`.
*   **BAD**: `new Button("+")`
*   **GOOD**: 
    ```java
    Button newFolderBtn = new Button();
    newFolderBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/add-rounded.svg"), "#666666", 14.0));
    newFolderBtn.getStyleClass().add("add-folder-btn");
    ```
*   **Styling**: Avoid inline Java styles (`setStyle("-fx-padding...")`). Always use CSS classes mapped in `base.css`.

## 3. Commenting Guidelines & Language Requirement

*   **Language Requirement**: You **MUST ALWAYS** write comments in **Chinese (zh-CN)**. The entire project's comments have been translated to Chinese. You are strictly forbidden from leaving or adding any English comments.
*   **Javadoc**: All new Controllers, core classes, and `public` methods must have standard Javadoc (`/** ... */`) explaining their responsibility, `@param`, and `@return`.
*   **Inline Comments**: Use single-line comments (`//`) to explain complex logic, UI dynamic building, and event handling.
*   **FXML Comments**: Use `<!-- ... -->` in `.fxml` files to explain layout structure (e.g., top bar, bottom area) and special bindings.

## 4. Exception Handling

*   **Rule 1**: **NEVER** use `e.printStackTrace()`.
*   **Rule 2**: **NEVER** swallow exceptions (e.g., `catch (Exception e) {}` without handling or logging).
*   **Rule 3**: **NEVER** manually create `new Alert()` for low-level errors.
*   **Rule 4**: Wrap unrecoverable business errors in `AppException` using the `ErrorCode` enum:
    ```java
    throw new AppException(ErrorCode.SSH_CONNECTION_FAILED, "连接服务器失败", e);
    ```
*   **Rule 5**: Log recoverable exceptions: `log.warn("清理失败: {}", path, e);`
*   **Rule 6**: Let the `GlobalExceptionHandler` and `ExceptionAlertUtils` handle unknown exceptions globally.

## 5. Test Code Guidelines

*   **Naming**: Any temporary test script or class must contain `test` or `Test` in its name (e.g., `TestScript.java`, `test_script.sh`).
*   **Cleanup**: You **MUST** delete all temporary test code, scripts, and files immediately after you finish verifying the functionality. Do not leave garbage files in the workspace.

## 6. Internationalization (i18n)

You **MUST NEVER** hardcode user-facing strings or manually call `ResourceBundle`. The project uses a strict typed-constant + PF4J plugin cascade architecture.

*   **Properties**: Define all display text in `src/main/resources/messages.properties`.
*   **Script Generation**: After adding keys to `messages.properties`, you **MUST** run `sh/generate_i18n_keys.py` to auto-generate the `I18nKeys` class constants.
*   **FXML Usage**: Use the `%key` syntax.
    *   **GOOD**: `<Button text="%settings.dialog.settings" />`
*   **Java Usage**: Use `I18nUtils.getString()`.
    *   **GOOD**: `alert.setTitle(I18nUtils.getString(I18nKeys.MORE_MENU_UPDATE_CHECK_TITLE));`
