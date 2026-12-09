---
name: bovinishell-settings-layout
description: >-
  Complete Master-Detail Settings dialog layout specification, JetBrains IDEA New UI form grid geometry,
  navigation tree + live search, sticky breadcrumb bar, ScrollableFormWrapper, SettingsSection modular architecture,
  and dirty-state lifecycle for BoviniShell (SettingsDialog).
  Use this skill whenever designing, creating, modifying, refactoring, aligning, or reviewing the Settings dialog,
  adding a new SettingsSection card, adjusting form field alignment/spacing, debugging scrollbars/resize clipping,
  or implementing IntelliJ-style Swing + FlatLaf settings screens (设置布局、设置中心、设置弹窗、SettingsDialog、SettingsSection).
---

# BoviniShell 设置中心（SettingsDialog）布局与表单设计规范

BoviniShell 的系统设置窗口（`com.jgl.bovinishell.ui.dialog.SettingsDialog`）采用 **JetBrains IntelliJ IDEA New UI** 风格的 **Master-Detail 双栏架构**，结合 `DialogTitleBarPanel`（macOS 34px 透明标题栏与红绿灯居中）、`DialogWallpaperSupport`（弹框壁纸与方案 A 水晶玻璃自适应）以及严苛像素级对齐的 `GridBagLayout` 表单栅格系统。

本 Skill 为设置窗口布局、表单控件对齐与新增设置页的唯一权威规范。深入查看全部 13 张卡片注册表、脏检查与事件流，或可复用组件代码模板，按需阅读：
- [导航树、13 张设置卡片清单与交互生命周期](./references/navigation-tree-and-cards.md)
- [标准表单行代码配方与对齐验收红线](./references/form-patterns-and-code-recipes.md)

---

## 1. 整体空间框架与窗口几何

窗口默认尺寸 **`860 × 580`**，最小尺寸 **`760 × 480`**（`ModalityType.APPLICATION_MODAL`，支持 `ESC` 关闭）。主容器为 `BorderLayout`，四块区域全部透明（`setOpaque(false)`）以完整透出 `DialogWallpaperSupport.install(this)` 注入的底层弹框壁纸或主题卡片底色。

```text
+--------------------------------------------------------------------------------------+
| [● ● ●]  设置                                                      DialogTitleBar 34px |  NORTH
+----------------------+---------------------------------------------------------------+
| [ 搜索设置...     (x)] | 外观与行为  ›  外观                         [ 导入主题包* ]  48px |  BreadcrumbBar
|----------------------|---------------------------------------------------------------|
| v 外观与行为          |  主题与语言 ───────────────────────────────────────────────  |
|  [ 外观            ] |  界面主题:         [                Dark  v               ]   |  <- 130px + 12px + 320px
|   v 区域背景         |  显示语言:         [              简体中文  v              ]   |
|       主体           |                                                               |
|       弹框           |  界面字体 ─────────────────────────────────────────────────   |
|     系统与常规       |  界面字体:         [           System Default  v          ]   |
|   快捷键             |  字号大小:         [                 13  v                ]   |
| v 终端设置           |                                                               |
|     显示与字体       |  界面排版 ─────────────────────────────────────────────────   |
|     连接与超时       |  [ ] 紧凑排版模式                                              |
| v 运行环境           |                                                               |
|     Java 环境        |  四边半透明与 RGB 颜色 ────────────────────────────────────   |
| ...  (220px, 1px右线)|  (ScrollableFormWrapper + IDEA 细滚条, 禁用水平滚动)           |  CENTER (CardLayout)
+----------------------+---------------------------------------------------------------+
| [ 恢复默认设置 ]                                             [ 取消 ] [ 应用 ] [ 确定 ] |  SOUTH (1px 顶线)
+--------------------------------------------------------------------------------------+
  * 「导入主题包」按钮仅在「区域背景 > 主体 / 弹框」两页显示；BreadcrumbBar 恒定最小高度 48px 防跳动。
```

---

## 2. 四大区域布局规范

### 2.1 顶部标题栏 (`BorderLayout.NORTH`)
- 使用 `new DialogTitleBarPanel(this, getTitle())`（高度 **`34px`**）。
- 初始化必须调用 `MacWindowUtils.applyDialogTrafficLights(this, DialogTitleBarPanel.DEFAULT_HEIGHT)` 并同步 `FlatClientProperties.TITLE_BAR_BACKGROUND = ThemeUtils.getCardBackgroundColor()`（细节见 `macos-traffic-lights-centering` Skill）。

### 2.2 左侧导航栏 (`BorderLayout.WEST`, 宽度 `220px`)
- **容器**：`leftSidebarPanel`（`BorderLayout`，`preferredWidth = 220`，`opaque = false`），右侧以 `ThemeUtils.createDynamicMatteBorder(0, 0, 0, 1, ThemeUtils::getHeaderSeparatorColor)` 绘制 1px 动态垂直分割线。
- **顶部实时搜索框 (`NORTH`)**：
  - 外容器 `EmptyBorder(12, 12, 8, 12)`。
  - `JTextField` 开启 `PLACEHOLDER_TEXT` + `TEXT_FIELD_SHOW_CLEAR_BUTTON = true`，样式 `"arc: " + ThemeUtils.getComponentArc() + "; margin: 3,6,3,6;"`，字号 `12pt`。
  - 通过 `DocumentListener` 实时递归过滤 `navTree`（按标题、父分类与中英文 `keywords` 匹配），过滤后自动展开全部节点并选中首个结果。
- **分类导航树 (`CENTER`)**：
  - 外容器 `EmptyBorder(0, 12, 8, 12)`，包裹无边框 `JScrollPane` + `ScrollBarUtils.applyIdeaScrollBar(treeScroll)`。
  - 关键 `JTree` 属性：`rootVisible = false`、`showsRootHandles = true`、`rowHeight = 28`、`font = 12.5pt`、`SINGLE_TREE_SELECTION`、`FlatClientProperties.STYLE = "selectionArc: 6;"`、`toggleClickCount = 0`（点击文字行仅切换卡片，仅点击左侧箭头才折叠/展开）。
  - 节点渲染器：`leafIcon = closedIcon = openIcon = null`（无文件夹/文件图标，纯文字+左侧折叠箭头），非选中背景全透明、选中文字纯白、`EmptyBorder(1, 0, 0, 0)` 实现 28px 行高内光学居中。

### 2.3 右侧内容区 (`BorderLayout.CENTER`)
- **顶部面包屑栏 (`NORTH`)**：
  - `EmptyBorder(10, 16, 10, 16)`，复写 `getPreferredSize()` 锁定高度 `Math.max(48, Math.max(labelH, btnH) + insetsH)`，**彻底杜绝右上角上下文按钮（`topImportThemeBtn`）显隐切换时下方表单上下跳动**。
  - 面包屑标签字号 `13.5pt Bold`，层级分隔符统一使用双空格尖角符号 `"  ›  "`（例如 `外观与行为  ›  外观`、`外观与行为  ›  区域背景  ›  主体`）。
- **卡片区 (`CENTER`, `CardLayout`)**：
  - `cardsPanel` 无外边距（`EmptyBorder(0, 0, 0, 0)`），使垂直滚动条紧贴右侧窗口边缘与底部分割线。
  - 表单类卡片必须经由 `createScrollablePanel(...)` 包装：
    - 内部使用 `ScrollableFormWrapper implements Scrollable`：`getScrollableTracksViewportWidth() = true`（强制宽度贴合视口，杜绝横向溢出）、`getScrollableTracksViewportHeight() = false`、单位步长 `20px` / 块步长 `60px`。
    - `JScrollPane` 必须关闭水平滚动条（`HORIZONTAL_SCROLLBAR_NEVER`）、使用 `JViewport.SIMPLE_SCROLL_MODE`（防止透明壁纸下滚动残影）并应用 `ScrollBarUtils.applyIdeaScrollBar(scroll)`。
    - `cardsPanel` 监听 `componentResized`：当视口高度增大超过内容高度时自动复位 `viewPosition` 到 `(0, 0)` 或夹紧至底边，防止拉伸窗口后顶部出现空白。
  - **唯一例外**：自带表格主滚动区的卡片（如 `KeymapSettingsPanel`）直接加入 `cardsPanel`，不套外层 `createScrollablePanel`。

### 2.4 底部操作栏 (`BorderLayout.SOUTH`)
- `BorderLayout`，顶部 1px 动态水平分割线 + `EmptyBorder(10, 16, 10, 16)`，`opaque = false`。
- **左侧 (`WEST`)**：`恢复默认设置`（`JButton.buttonType = "toolBarButton"`，无边框工具栏样式，`12pt Plain`）。
- **右侧 (`EAST`)**：`FlowLayout(FlowLayout.RIGHT, 8, 0)` 依次排列 **`取消`**、**`应用`**、**`确定`**（主按钮 `isDefault = true`，`12.5pt Bold`，`JButton.buttonType = "default"`）；统一由 `createActionButton` 创建，样式 `"borderWidth: 1; default.borderWidth: 1; arc: 8; margin: 2,14,2,14;"` 且 `opaque = false`（适配方案 A 水晶玻璃）。

---

## 3. 严苛对齐的表单栅格体系（Standard Form Grid）

所有表单卡片采用 **2 列 `GridBagLayout`**（第 0 列标签、第 1 列控件）+ 顶部对齐包装容器，确保跨分组、跨页面的所有表单控件**左边缘与右边缘实现 0px 像素级对齐**。

| 尺寸 / 排版令牌 | 精确值 | 用途与强制约束 |
| :--- | :--- | :--- |
| `STANDARD_LABEL_WIDTH` | `130px`（`CloudSync` 独立页为 `140px`） | 第 0 列标签固定宽，`height = 30px`，`font = 12.5pt Plain` |
| `STANDARD_FIELD_WIDTH` | `320px` | 下拉框、满宽输入框、复合行、滑块、RGB 颜色行的统一标准宽度 |
| `MEDIUM_FIELD_WIDTH` / `COMPACT_FIELD_WIDTH` | `200px` / `140px`（端口 `120px`） | 短数字或端口类表单项（左边缘仍与 320px 列严格对齐） |
| 标准控件行高 | `30px`（RGB 颜色行为 `26px`） | `DropdownSelectButton`、`JTextField`、行内按钮、滑块必须同高 |
| 表单单元格间距 | `Insets(6, 0, 6, 12)` | 列间距 `12px`，行间距上下各 `6px`（紧凑区 `4px`） |
| 分组标题分隔线 (`TitledSeparator`) | `gridwidth = 2`, `fill = HORIZONTAL`, `weightx = 1.0` | 首组 `Insets(4, 0, 8, 0)`，后续组 `Insets(18, 0, 8, 0)`；左粗体 `12.5pt` + `10px` 间隙 + 1px 横线 |
| 表单容器内边距 | `EmptyBorder(4, 16, 12, 16)`（独立页 `12, 16, 16, 16`） | 表单置于 `BorderLayout.NORTH` 或底部补 `Box.createGlue()` (`weighty = 1.0`) 防止表单被垂直居中 |
| 字体字号层级 | 面包屑 `13.5pt Bold` / 标签与分组 `12.5pt` / 按钮与搜索 `12pt` / 说明文字 `11.5pt` | 说明文字前景色使用 `UIManager.getColor("Label.disabledForeground")` |

### 关键对齐红线（由自动化测试强制校验）
1. **禁止使用原生 `JComboBox`**：表单下拉项统一使用 `DropdownSelectButton<T>`（`PopupDirection.DOWN`，`320 × 30px`），保持暗/亮色弹出菜单视觉统一。
2. **禁止使用默认 `FlatSliderUI`**：滑块必须安装 `new AlignedSliderUI(true)`（`320 × 30px`），消除左右各 9~10px 轨道缩进并将百分比数值绘制在轨道正中，无需尾部独立 `JLabel`。
3. **路径 + 按钮复合行总宽锁定 `320 × 30px`**：`BorderLayout(6, 0)` 左侧 `JTextField`（`CENTER`）+ 右侧 `GridLayout(1, 2, 6, 0)` 双按钮容器（`134 × 30px`，单按钮 `64 × 30px`），右边缘与 `320px` 下拉框精确对齐。
4. **RGB 颜色行总宽锁定 `320 × 26px`**：左侧 `26×26px` 双重边框色块 + `6px` 间隙 + `64×26px` Hex 标签，右侧 R/G/B 三个 `createRgbSpinner`（同高 `26px`），右边缘与 `320px` 列严格对齐。
5. **切换分类自动回顶**：`cardLayout.show(...)` 后必须调用 `resetActiveCardScroll()` 将当前可见 `JScrollPane` 归位至 `(0, 0)`。

---

## 4. 新增设置页面的标准接入流程

严禁继续向单体 `SettingsDialog.java` 堆砌新表单代码；新设置页必须独立拆分为 `ui/dialog/settings/*SettingsPanel.java` 并实现 `SettingsSection` 接口：

1. **创建面板类**：继承 `JPanel implements SettingsSection`，实现 `getCardKey()`、`createComponent()`、`loadFromConfig(AppConfig)`、`applyToConfig(AppConfig)`、`resetDefaults()`；所有容器 `setOpaque(false)`。
2. **注册卡片与导航节点**：
   - 在 `SettingsDialog` 定义 `CARD_*` 常量并在 `initComponents()` 中注册至 `cardsPanel`（常规表单用 `createScrollablePanel(panel)`，自带滚动表格的直接添加）。
   - 在 `buildNavigationNodes(rootNode)` 注册 `NavNodeUserObject(title, parentCategory, cardKey, bilingualKeywords)`。
3. **接入配置全生命周期**：
   - `loadControlsFromConfig(AppConfig)` → 调用 `panel.loadFromConfig(config)`；
   - `captureComparableConfig()` & `saveSettings(...)` → 调用 `panel.applyToConfig(config)`；
   - `extractCardComparableSlice(AppConfig, cardKey)` → 注册该卡片字段切片，使切换分类时的未保存脏提示（`UnsavedChangesChoice`: 应用 / 放弃 / 取消）生效；
   - `restoreDefaults()` → 调用 `panel.resetDefaults()`；
   - 如含自定义绘制/预览卡片，同步在 `refreshTheme()` 中重绘。

---

## 5. 验证与视觉回归检查

修改任何设置布局、表单控件或新增设置页后，执行以下测试验证对齐与导航流：
```bash
# 运行全部设置中心相关单测（导航流、云同步、设置分段、图标色、对齐与最小尺寸诊断）
./mvnw test -Dtest=SettingsNavigationAndCloudSyncFlowTest,SettingsSectionsUiTest,SettingsDialogResizeTest,SettingsFormAlignmentVisualTest,IconColorCustomizationTest

# 无头 CI 模式回归检查
./mvnw test -B -Dbovinishell.test.mode=true -Djava.awt.headless=true -Dtest=SettingsNavigationAndCloudSyncFlowTest,SettingsSectionsUiTest
```
- 在有图形界面的环境下，`SettingsFormAlignmentVisualTest` 会断言各表单控件的左边缘 X、右边缘 X（`320px` 对齐）、高度一致（`30px` / `26px`）并导出对齐截图；`SettingsDialogResizeTest` 会验证最小尺寸 `760 × 480` 下无控件裁切或重叠。
