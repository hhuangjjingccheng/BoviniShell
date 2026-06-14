---
name: java-import-guidelines
description: >-
  Java 开发规范：严禁在代码块中使用全限定包名，必须在文件顶部使用 import。
---

# Java Import Guidelines

## Overview
在编写、修改或重构 Java 代码时，必须遵循 import 规范。绝对不允许在代码正文中直接写出诸如 `com.jgl.mobaxtermfx.utils.SvgUtils` 这样带有包全路径的类名。

## Workflow
### 1. 导入检查 (Import Check)
在准备向代码文件中插入新的类引用时，必须先检查该文件的顶部 `import` 区域。

### 2. 顶层导入 (Top-level Import)
如果该类尚未被导入，必须将其对应的 `import` 语句写在 `package` 声明下方、类的定义上方。例如：`import com.jgl.mobaxtermfx.utils.SvgUtils;`。

### 3. 简写调用 (Short Name Usage)
在类文件的主体逻辑、变量声明、方法调用中，只能使用短类名（例如 `SvgUtils`），绝对不能出现全限定名。

## Common Mistakes
- **直接粘贴全名**：在 IDE 提示或者复制其他地方的代码时，直接连同包名一起粘贴进方法体内。
- **动态生成类实例**：例如 `new com.jgl.mobaxtermfx.config.SessionConfig()` 是不允许的，应该改为 `new SessionConfig()` 并提前 Import。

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
