---
name: bovinishell-shortcuts
description: >-
  Complete keyboard shortcuts architecture, 6-category 41-entry SSOT keymap registry (ShortcutManager),
  POSIX TTY zero-conflict routing, modal dialog focus isolation, clean double-Ctrl state machine, JediTerm
  SettingsProvider overrides, component InputMap/ActionMap bindings, Escape dialog closing, and KeymapSettingsPanel
  KeycapBadge rendering for BoviniShell.
  Use this skill whenever adding, changing, debugging, or auditing keyboard shortcuts, resolving terminal Ctrl+*
  conflicts, updating KeymapSettingsPanel/KeycapBadge, wiring WindowUtils.installEscapeCloseOperation, or running
  ShortcutVerificationTest (快捷键、键盘映射、热键、Keymap、ShortcutManager、KeycapBadge、POSIX 冲突、双击 Ctrl).
---

# BoviniShell 快捷键架构与 Keymap 规范

BoviniShell 的快捷键系统以 **`ShortcutManager`** 为全局调度与元数据单一数据源（SSOT），统筹 **6 大分类共 41 项标准快捷键** 及各业务组件的上下文热键，在跨平台（macOS / Windows / Linux）一致性的同时严格保障 **POSIX TTY 零冲突** 与 **模态弹窗防穿透**。

查阅全部 41 项快捷键对照表（macOS / Win-Linux / 源码落点）及 CloudSync、GitLog、内联补全等扩展组件快捷键，按需阅读：
- [全量 41 项快捷键注册表与扩展组件键位手册](./references/keymap-catalog-and-bindings.md)

---

## 1. 四层快捷键路由架构

| 层次 | 核心类 | 管辖范围与机制 |
| :--- | :--- | :--- |
| **L1 全局调度层** | `ui.ShortcutManager` (`implements KeyEventDispatcher`) | 安装在 `KeyboardFocusManager` 上（`MainWindow` 初始化调用 `install()`）；维护 6 分类 41 项 SSOT 目录，负责主窗口导航、6 大工具窗口、终端搜索浮层、字号缩放与双击 `Ctrl` 状态机 |
| **L2 终端引擎层** | `ui.SwingTerminalPanel` (自定义 JediTerm `SettingsProvider`) | 接管终端复制/粘贴/全选/清空回滚缓冲；**禁用 JediTerm 原生英文 Find Bar**（`getFindActionPresentation()` 返回空列表），防止与 BoviniShell 搜索浮层双弹窗冲突 |
| **L3 组件局部层** | `CommandEditorPanel`, `SftpFileEditorPanel`, `ExplorerPanel`, `SftpBrowserWidget`, `TerminalAutocompleteController`, `CloudSyncSidePanel`, `GitLogContextMenuHelper`, `WindowUtils` | 通过 Swing `InputMap` / `ActionMap`、菜单 `setAccelerator` 或专用 `KeyListener` 绑定局部动作；所有 `JDialog` 统一经 `WindowUtils.installEscapeCloseOperation(dialog[, closeAction])` 绑定 `Esc` 关闭 |
| **L4 设置展示层** | `ui.dialog.settings.KeymapSettingsPanel` + `SettingsDialog.KeycapBadge` | 直接读取 `ShortcutManager.getAllKeymapEntries()` 驱动实时多维检索表（按分类/动作/Mac 键/Win 键/中英文关键词）及实体键帽渲染 |

---

## 2. 五大架构防护与冲突隔离红线

### 2.1 顶层窗口归属隔离（严禁模态弹窗穿透）
- `ShortcutManager.dispatchKeyEvent` 首步检查事件源所属顶层窗口 `srcWindow`；若 `srcWindow != null && srcWindow != mainWindow`，立即调用 `resetDoubleCtrlState()` 并 `return false`，彻底阻断在设置弹窗、新建会话、权限弹窗内按键时误触主窗口快捷键。

### 2.2 POSIX TTY 零冲突路由（终端焦点保护）
- 判定交互会话上下文：`inInteractiveSession = isTerminalComponent(src) || isRemoteDesktopComponent(src)`。
- **终端与远程桌面聚焦时严禁劫持原生 Shell / POSIX 控制符**：
  - `Ctrl+C` (SIGINT)、`Ctrl+L` (TTY 清屏 `\x0c`)、`Ctrl+A` (行首)、`Ctrl+W` (删前词 `\x17`)、`Ctrl+N` (下条历史 `\x0e`)、`Ctrl+T` (字符交换 `\x14`)、`Ctrl+F` (光标右移)、`Ctrl+R` (反向历史搜索)、`Ctrl+D` (EOF)。
- **跨平台键位映射原则**：
  - **macOS**：业务热键统一走 `⌘` (`META_DOWN_MASK`)，天然与终端 `Ctrl+*` 零冲突。
  - **Windows / Linux**：终端焦点下统一升格为 **`Ctrl + Shift + *`**（如 `Ctrl+Shift+N/T/W/R/F/C/V/A/K`）或 **`Alt + 1~6`** / **`Ctrl + F4`**；仅在非交互会话焦点（如侧栏/欢迎页）时对 `Ctrl+N`、`Ctrl+W`、`Ctrl+F`（非 `JTextComponent`）做友好兼容。
- **JediTerm 侧显式改绑**：`SwingTerminalPanel` 将「全选」绑至 `⌘A` / `Ctrl+Shift+A`（释放 `Ctrl+A`），将「清空回滚缓冲区」绑至 `⌘K` / `Ctrl+Shift+K`（释放 `Ctrl+L`）。

### 2.3 上下文主动让路（文件编辑器 / 远程桌面 / 历史弹窗）
- **`inFileEditorTab` 或 `inRemoteDesktop`**：`ShortcutManager` 遇到 `⌘F` / `Ctrl+Shift+F` 或 `Esc` 时必须 `return false`，放行给 `SftpFileEditorPanel` 内部搜索栏或 VNC 远端桌面；`inRemoteDesktop` 同时跳过终端字号缩放。
- **历史命令浮窗**：焦点位于 `historySearchField` / `historyListView` 时，`Esc` 放行给历史浮窗自身关闭，不误关搜索浮层。

### 2.4 纯净双击 `Ctrl` 状态机 (`DOUBLE_CTRL_INTERVAL_MS = 350ms`)
- 用于唤醒底部快速命令栏（仅当 `TerminalAreaController.supportsCommandBottomBar(activeTab)` 为真）。
- 严格防误触约束：
  1. 携带 `Alt`/`Meta`/`Shift` 任意修饰键时立刻作废；
  2. 通过 `ctrlDownClean` 标记忽略长按 `Ctrl` 产生的系统自动连发 `KEY_PRESSED`，必须经历一次完整 `KEY_RELEASED` 后在 `350ms` 内再次按下才触发；
  3. 两次 `Ctrl` 之间穿插任何其他键（如 `Ctrl+C`、`Ctrl+V`）立即调用 `resetDoubleCtrlState()` 作废序列。

### 2.5 Headless 安全与可测试性契约
- 获取平台菜单修饰掩码必须使用 **`ShortcutManager.getMenuShortcutMask()`**（在无头 CI 环境下自动退化为 `MacWindowUtils.isMac() ? META_DOWN_MASK : CTRL_DOWN_MASK`，避免调用 `Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()` 抛出 `HeadlessException`）。
- 顶层弹窗/退出动作通过 `setOpenNewSessionHandler`、`setOpenSettingsHandler`、`setExitApplicationHandler` 可插拔注入，且支持 `setMacPlatform(boolean)` 在同一台机器上双向验证 Mac 与 Win/Linux 逻辑。

---

## 3. 新增 / 修改快捷键的标准步骤

1. **确定归属层与键位**：
   - 全局跨面板动作放入 `ShortcutManager.dispatchKeyEvent`，同时实现 `macPlatform == true` 与 `false` 两套分支并核对 POSIX 零冲突；
   - 局部面板动作使用 `InputMap` + `ActionMap`（同时注册 `meta` 与 `ctrl` 双修饰或使用 `ShortcutManager.getMenuShortcutMask()`）。
2. **同步国际化词条**：在 `messages.properties` 与 `messages_zh_CN.properties` 增加 `keymap.action.*`，执行 `sh sh/generate_i18n_keys.sh` 刷新 `I18nKeys.java`。
3. **注册至 SSOT 目录**：在 `ShortcutManager.getAllKeymapEntries()` 添加 `KeymapEntry(categoryKey, actionKey, macShortcut, winShortcut, keywords)`：
   - macOS 快捷键使用 `⌘` / `⌥` / `⇧` / `⌃` / `⌫` 空格分隔（如 `"⌥ ⌘ L"`）；
   - Win/Linux 使用 ` + ` 连接（如 `"Ctrl + Shift + F"`）；`KeymapBadgeRenderer` 会自动把 `⌘ +` / `Ctrl + +` 中的实体 `+` 渲染为 `KeycapBadge` 键帽而非普通连接符。
4. **补充自动化测试**：在 `ShortcutVerificationTest` 更新条目总数断言，并补充 Mac & Win 双模式触发、POSIX 放行与模态隔离测试。

---

## 4. 验证命令

```bash
# 运行全量 41 项快捷键架构完整性、双平台触发、POSIX 零冲突与模态隔离测试
./mvnw test -Dtest=ShortcutVerificationTest

# 无头 CI 模式快速校验（验证 SSOT、双语 I18n、KeycapBadge、JediTerm 绑定与编辑器/SFTP 动作）
./mvnw test -B -Dbovinishell.test.mode=true -Djava.awt.headless=true -Dtest=ShortcutVerificationTest
```
