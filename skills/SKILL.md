---
name: coding-guidelines
description: >-
  MobaxtermFX 编码规范：包含类导入规范（严禁使用全限定包名）和 SVG 图标使用规范。
---

# 编码规范 (Coding Guidelines)

## Overview
在编写、修改或重构 MobaxtermFX 项目代码时，必须遵循本项目制定的编码规范。本规范主要涵盖两大核心部分：**Java 类导入规范** 和 **SVG 图标使用规范**。

---

## 1. Java Import Guidelines (类导入规范)

绝对不允许在代码正文（方法体内、代码块中）直接写出诸如 `com.jgl.fxshell.utils.SvgUtils` 或 `javafx.scene.layout.HBox` 这样带有包全路径的全限定类名。

### Workflow
1. **导入检查 (Import Check)**：在准备向代码文件中插入新的类引用时，必须先检查该文件的顶部 `import` 区域。
2. **顶层导入 (Top-level Import)**：如果该类尚未被导入，必须将其对应的 `import` 语句写在 `package` 声明下方、类的定义上方。例如：`import com.jgl.fxshell.utils.SvgUtils;`。
3. **简写调用 (Short Name Usage)**：在类文件的主体逻辑、变量声明、方法调用中，只能使用短类名（例如 `SvgUtils`），绝对不能出现全限定名。

### Common Mistakes
- **直接粘贴全名**：在 IDE 提示或者复制其他地方的代码时，直接连同包名一起粘贴进方法体内。
- **动态生成类实例**：例如 `new com.jgl.fxshell.config.SessionConfig()` 是不允许的，应该改为 `new SessionConfig()` 并提前 Import。

---

## 2. SVG 图标使用规范 (SVG Icon Guidelines)

在 UI 组件中需要使用图标（如加号、文件夹、设置等）时，严禁使用纯文本字符（如 `"+"` 或 `"-"`），必须统一使用 `SvgUtils` 来加载 SVG 图标。

### Workflow
1. **确认图标路径**：所有的 SVG 图标统一放置在 `src/main/resources/icon/` 目录下（如 `/icon/add-rounded.svg`）。
2. **使用 SvgUtils 渲染**：调用 `SvgUtils.parseSvg()` 解析数据，并通过 `SvgUtils.createSvgIconNode()` 创建图标节点。
3. **统一示例写法**：
   ```java
   Button newFolderBtn = new Button();
   // 必须通过 SvgUtils 加载 SVG，指定颜色和大小
   newFolderBtn.setGraphic(SvgUtils.createSvgIconNode(
           SvgUtils.parseSvg("/icon/add-rounded.svg"), "#666666", 14.0));
   
   // 尽量使用 CSS 类来控制按钮样式，避免在 Java 代码中直接 setStyle
   newFolderBtn.getStyleClass().add("add-folder-btn");
   ```

### Common Mistakes
- **使用文本替代图标**：例如 `new Button("+")` 或者 `new Label("+")` 是严重不合规的，必须替换为 SVG 图标渲染。
- **Java 代码内联样式**：避免在 Java 类中写类似 `btn.setStyle("-fx-padding: 2;");` 的代码，应尽量将样式抽离至 `.css` 文件中，贯彻视图与样式分离原则。

---

## 3. Commenting Guidelines (代码注释规范)

为了保证代码的可读性和长期可维护性，新增或修改的代码必须包含清晰的注释，包含以下三个层面：

### Language Requirement (语言要求)
本项目历史遗留的 `.java` 源文件英文注释，已统一利用谷歌翻译（Google Translate）等自动化工具进行了深度遍历并全部翻译为中文。基于此基准，**本项目强制要求所有新增、修改的代码注释都必须使用纯中文编写**，严禁新增或残留任何无意义的英文注释，以确保全工程注释语言的绝对统一。

### Workflow
1. **Java 类与方法级注释 (Javadoc)**：
   - 所有新建的 Controller、核心业务类，以及对外暴露的 `public` 方法，必须使用标准 Javadoc (`/** ... */`) 格式进行注释。
   - 必须说明该类的核心职责、方法的功能、参数 (`@param`) 以及返回值 (`@return`) 的具体含义。
2. **Java 方法内联注释 (Inline Comments)**：
   - 对于方法内部复杂的逻辑分支、UI 组件的动态构建过程、以及事件处理（如弹窗等待、状态流转），必须使用单行注释 (`//`) 明确解释“这一步在做什么”以及“为什么要这么做”。
3. **FXML 视图注释 (XML Comments)**：
   - 对于所有的 `.fxml` 文件，必须使用 XML 注释 (`<!-- ... -->`)。
   - 需要在根节点说明该视图绑定的 Controller 和样式表。
   - 需要对布局划分（如顶部标题区、底部按钮区）及具有特殊逻辑绑定的组件（如动态填充的多语言 Label、主色调按钮）进行明确说明。

---

## 4. Exception Handling Guidelines (异常处理规范)

为了保证整个应用的代码质量、健壮性以及用户体验，必须严格遵守以下异常处理规范。

### 核心架构说明

当前的异常处理体系由以下几个核心组件构成：

*   **`ErrorCode` (错误码枚举)**：定义了所有已知的业务错误类型（如 `SSH_CONNECTION_FAILED`, `FILE_IO_ERROR`）。
*   **`AppException` (业务异常基类)**：项目中所有抛出的自定义异常都必须是此类的实例，它封装了 `ErrorCode` 和底层的堆栈信息。
*   **`GlobalExceptionHandler` (全局兜底处理器)**：在 `MobaxtermFXApplication` 启动时注册的全局未捕获异常处理器。它会自动拦截任何漏网之鱼，并将其转化为 UI 弹窗。
*   **`ExceptionAlertUtils` (异常弹窗工具)**：负责将异常（特别是未知 RuntimeException）展示为带有国际化标题和可折叠堆栈（StackTrace）的 JavaFX 优雅对话框。

### 异常编写“三要三不要”原则

#### 🔴 不要：
1.  **绝对禁止使用 `e.printStackTrace()`**：打包后运行时没有控制台，错误信息会完全丢失。
2.  **不要生吞异常（Swallow Exception）**：例如 `catch (Exception e) { }`。除非极其特殊的已知场景，否则必须处理或向上抛出。
3.  **不要到处手动写 `new Alert()` 报底层错误**：UI 弹窗代码和业务逻辑会严重耦合。

#### 🟢 要：
1.  **要将无法处理的致命错误转化为 `AppException` 抛出**：
    ```java
    try {
        session.connect();
    } catch (JSchException e) {
        throw new AppException(ErrorCode.SSH_CONNECTION_FAILED, "连接服务器失败", e);
    }
    ```
2.  **要在捕获并容忍异常的地方留下日志**：
    ```java
    try {
        Files.delete(tempPath);
    } catch (IOException e) {
        log.warn("清理临时文件失败: {}", tempPath, e);
    }
    ```
3.  **要优先在 `ErrorCode` 注册新错误类型**：保持错误码的统一收口。

---

## Utility Scripts
如果在接手遗留代码时发现大量全限定名，可以使用以下 Python 脚本自动清理（建议在项目根目录下运行）。
这个脚本会自动扫描所有的 `.java` 文件，将全限定名替换为短类名，并在文件顶部自动追加 `import`。

```python
import os
import re

directory = "/Users/hhuangjjingccheng/Projects/mobaxterm/MobaxtermFX/src/main/java"

class_pattern = re.compile(r'\b((?:javafx|java\.util|java\.io|java\.nio|java\.net|java\.text|java\.time|com\.jgl\.mobaxtermfx)\.(?:[a-z0-9_]+\.)*([A-Z][a-zA-Z0-9_]*))\b')

for root, dirs, files in os.walk(directory):
    for file in files:
        if file.endswith(".java"):
            path = os.path.join(root, file)
            with open(path, "r", encoding="utf-8") as f:
                lines = f.readlines()
            
            imports_to_add = set()
            new_lines = []
            modified = False
            
            for line in lines:
                if line.strip().startswith("package ") or line.strip().startswith("import "):
                    new_lines.append(line)
                    continue
                
                # find all matches
                matches = class_pattern.findall(line)
                new_line = line
                for full_class, class_name in set(matches):
                    new_line = new_line.replace(full_class, class_name)
                    imports_to_add.add(full_class)
                    modified = True
                
                new_lines.append(new_line)
                
            if modified:
                # Find the package line to insert imports after
                insert_idx = 0
                for i, line in enumerate(new_lines):
                    if line.strip().startswith("package "):
                        insert_idx = i + 1
                        break
                
                existing_imports = [line for line in new_lines if line.strip().startswith("import ")]
                
                import_statements = []
                for imp in imports_to_add:
                    imp_stmt = f"import {imp};\n"
                    already_imported = any(imp_stmt.strip() == el.strip() for el in existing_imports)
                    if not already_imported:
                        import_statements.append(imp_stmt)
                        
                if import_statements:
                    new_lines[insert_idx:insert_idx] = import_statements + ["\n"]
                    
                with open(path, "w", encoding="utf-8") as f:
                    f.writelines(new_lines)

print("FQN replacement complete.")
```

---

## 5. Test Code Guidelines (测试代码规范)

在开发或排查问题时，如果需要编写临时测试代码（包括 Java 测试类、Shell 脚本等），必须严格遵守以下约定：

### Workflow
1. **统一命名规则**：测试类名或脚本名称必须明确包含 `test` 或 `Test` 关键字（例如：`TestScript.java`、`test_script.sh`、`NetworkTest.java`）。这可以确保测试代码在文件系统中具有极高的辨识度。
2. **用后即焚 (Delete After Use)**：所有的临时测试代码在完成功能验证或问题排查后，**必须及时删除**。绝对不允许将临时测试代码和排查脚本残留在工程源代码或工作区目录中。

### Common Mistakes
- **随意命名测试文件**：创建诸如 `temp.java`、`a.sh` 等无明显特征的文件，这会增加后续识别和清理的困难。
- **忘记清理文件**：测试通过后直接进行下一步工作，导致无用的测试代码被不小心提交到版本控制库或一直遗留在用户的本地环境中。

---

## 6. i18n Internationalization Guidelines (多语言国际化规范)

为了保证 MobaXtermFX 具有企业级的本地化扩展性、编译期安全性以及零侵入的多语言插件支持能力，项目采用了**“强类型常量 + PF4J 插件化级联加载”**的底层架构。严禁在代码中写死魔法字符串或原生调用 `ResourceBundle`。

### Workflow
1. **魔法字符串与常量的统一管理**：
   - 所有的显示文本必须先在 `src/main/resources/messages.properties` 及其相关语言包中定义。
   - **禁止手写 Key**：严禁在 Java 代码里直接写类似 `"more.menu.update"` 的字符串。而是必须运行 `sh/generate_i18n_keys.py` 脚本，自动生成强类型的 `com.jgl.fxshell.config.I18nKeys` 常量。

2. **FXML 中的使用**：
   - 在 `.fxml` 文件中，必须使用 `%key` 语法进行文本绑定。底层会自动通过 `I18nUtils.getBundle()` 解析。
   - 正确示例：`<Button text="%settings.dialog.settings" />`

3. **Java 代码中的强类型调用**：
   - 在 Java 代码中动态生成的文本，必须统一通过 `I18nUtils.getString(I18nKeys.XXX)` 获取。它内置了防崩溃降级机制（Fallback）和插件级联加载能力。
   - **严禁**：私自声明 `private static final ResourceBundle BUNDLE = ...;` 并调用 `BUNDLE.getString("key")`。
   - 正确示例：
     ```java
     import com.jgl.fxshell.utils.I18nUtils;
     import com.jgl.fxshell.config.I18nKeys;
     
     // ...
     Alert alert = new Alert(Alert.AlertType.INFORMATION);
     alert.setTitle(I18nUtils.getString(I18nKeys.MORE_MENU_UPDATE_CHECK_TITLE));
     ```

4. **语言包插件化扩展 (Language Plugins)**：
   - 本项目通过 PF4J 实现了多语言的插件化。如果要新增语言（例如德语、法语），**不要修改核心代码**。
   - 请创建一个独立的 PF4J 插件，实现 `com.jgl.fxshell.i18n.LanguageExtensionPoint` 接口，并提供该语言的 `ResourceBundle`。主程序会自动拦截并在全系统优先渲染该插件的词条。
