# BoviniShell 编码规范 (中文翻译版)

本文档提供中文版编码规范参考，以便于开发团队阅读。在参与 **BoviniShell** 项目的代码开发、修改和代码审查时，**必须**严格遵守以下规定。违反这些规定将导致构建失败或破坏项目架构。

## 1. Java 类导入规范 (严禁使用全限定类名)

**绝对禁止**在 Java 代码的正文（如方法内、变量声明或代码块中）直接书写类的全限定名（FQN）。

*   **规则**：始终使用简短的类名，并在文件顶部通过 `import` 语句导入。
*   **反面示例**：`javafx.scene.layout.HBox box = new javafx.scene.layout.HBox();`
*   **正确示例**：`HBox box = new HBox();`（并在顶部写明 `import javafx.scene.layout.HBox;`）。
*   **特例**：除非在同一个文件内遇到了不可避免的类名冲突（例如同时导入 `org.w3c.dom.Node` 和 `javafx.scene.Node`），否则一律不允许保留全路径。

## 2. SVG 图标使用规范

**绝对禁止**在 UI 中使用纯文本字符（例如 `"+"`，`"-"`，`"x"`）作为图标。所有的图标都必须通过加载 SVG 文件来渲染。

*   **规则**：使用 `SvgUtils` 从 `src/main/resources/icon/` 目录加载并渲染 SVG 图标。
*   **反面示例**：`new Button("+")`
*   **正确示例**：
    ```java
    Button newFolderBtn = new Button();
    newFolderBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/add-rounded.svg"), "#666666", 14.0));
    newFolderBtn.getStyleClass().add("add-folder-btn");
    ```
*   **样式控制**：尽量避免在 Java 代码中使用内联样式（`setStyle("-fx-padding...")`）。统一将类名提取并在 `base.css` 中控制。

## 3. 注释规范与语言要求

*   **语言要求**：**必须始终使用纯中文（zh-CN）**编写注释。本项目的历史英文注释已被全量翻译为中文。严禁在代码中新增或保留任何无意义的英文注释。
*   **Javadoc**：所有新建的 Controller、核心业务类以及对外暴露的 `public` 方法，都必须包含标准的 Javadoc (`/** ... */`)，清楚说明其职责、参数（`@param`）以及返回值（`@return`）。
*   **内联注释**：使用单行注释（`//`）来解释复杂的逻辑、UI 动态构建过程和事件处理机制。
*   **FXML 注释**：在 `.fxml` 视图文件中使用 `<!-- ... -->` 来说明布局结构（如顶部栏、底部区域）以及具有特殊逻辑绑定的组件。

## 4. 异常处理规范

*   **规则 1**：**绝对禁止**使用 `e.printStackTrace()`。
*   **规则 2**：**绝对禁止**生吞异常（例如写了 `catch (Exception e) {}` 却不处理也不打日志）。
*   **规则 3**：**绝对禁止**为了底层错误到处手动 `new Alert()` 弹窗。
*   **规则 4**：对于无法恢复的业务错误，必须使用 `ErrorCode` 枚举将其包装成 `AppException` 抛出：
    ```java
    throw new AppException(ErrorCode.SSH_CONNECTION_FAILED, "连接服务器失败", e);
    ```
*   **规则 5**：对于可容忍/可恢复的异常，必须打印警告日志：`log.warn("清理失败: {}", path, e);`
*   **规则 6**：让系统全局的 `GlobalExceptionHandler` 和 `ExceptionAlertUtils` 统一接管未知异常的弹窗提示。

## 5. 测试代码规范

*   **命名约定**：任何临时编写的测试脚本或测试类，名称中必须包含 `test` 或 `Test` 关键字（如 `TestScript.java`，`test_script.sh`）。
*   **用后即焚**：在完成功能验证或问题排查后，**必须**立即删除所有临时的测试代码、脚本和产生的文件。绝不允许将垃圾文件残留在工作区中。

## 6. 多语言国际化 (i18n) 规范

**绝对禁止**在代码中写死面向用户的魔法字符串，也禁止私自调用 `ResourceBundle`。本项目采用“强类型常量 + PF4J 插件化级联加载”架构。

*   **配置管理**：所有显示文本必须配置在 `src/main/resources/messages.properties` 中。
*   **自动生成**：添加或修改词条后，**必须**运行 `sh/generate_i18n_keys.py` 脚本，自动生成强类型的 `I18nKeys` 常量。
*   **FXML 用法**：使用 `%key` 语法进行自动绑定。
    *   **正确示例**：`<Button text="%settings.dialog.settings" />`
*   **Java 用法**：使用 `I18nUtils.getString()` 获取文本。
    *   **正确示例**：`alert.setTitle(I18nUtils.getString(I18nKeys.MORE_MENU_UPDATE_CHECK_TITLE));`
