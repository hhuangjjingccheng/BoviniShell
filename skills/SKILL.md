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

绝对不允许在代码正文（方法体内、代码块中）直接写出诸如 `com.jgl.mobaxtermfx.utils.SvgUtils` 或 `javafx.scene.layout.HBox` 这样带有包全路径的全限定类名。

### Workflow
1. **导入检查 (Import Check)**：在准备向代码文件中插入新的类引用时，必须先检查该文件的顶部 `import` 区域。
2. **顶层导入 (Top-level Import)**：如果该类尚未被导入，必须将其对应的 `import` 语句写在 `package` 声明下方、类的定义上方。例如：`import com.jgl.mobaxtermfx.utils.SvgUtils;`。
3. **简写调用 (Short Name Usage)**：在类文件的主体逻辑、变量声明、方法调用中，只能使用短类名（例如 `SvgUtils`），绝对不能出现全限定名。

### Common Mistakes
- **直接粘贴全名**：在 IDE 提示或者复制其他地方的代码时，直接连同包名一起粘贴进方法体内。
- **动态生成类实例**：例如 `new com.jgl.mobaxtermfx.config.SessionConfig()` 是不允许的，应该改为 `new SessionConfig()` 并提前 Import。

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

## 4. Test Code Guidelines (测试代码规范)

在开发或排查问题时，如果需要编写临时测试代码（包括 Java 测试类、Shell 脚本等），必须严格遵守以下约定：

### Workflow
1. **统一命名规则**：测试类名或脚本名称必须明确包含 `test` 或 `Test` 关键字（例如：`TestScript.java`、`test_script.sh`、`NetworkTest.java`）。这可以确保测试代码在文件系统中具有极高的辨识度。
2. **用后即焚 (Delete After Use)**：所有的临时测试代码在完成功能验证或问题排查后，**必须及时删除**。绝对不允许将临时测试代码和排查脚本残留在工程源代码或工作区目录中。

### Common Mistakes
- **随意命名测试文件**：创建诸如 `temp.java`、`a.sh` 等无明显特征的文件，这会增加后续识别和清理的困难。
- **忘记清理文件**：测试通过后直接进行下一步工作，导致无用的测试代码被不小心提交到版本控制库或一直遗留在用户的本地环境中。
