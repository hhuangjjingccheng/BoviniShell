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
