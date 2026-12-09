# BoviniShell 全量 41 项快捷键注册表与扩展组件键位手册

本文档补充 `SKILL.md`，提供 `ShortcutManager.getAllKeymapEntries()` 定义的全部 **6 大分类 41 项标准快捷键** 精确对照表，以及局部扩展组件键位与 `KeycapBadge` 视觉规范。

---

## 1. 全量 41 项标准快捷键 SSOT 对照表

### 分类 1：主菜单与窗口导航（9 项，`ShortcutManager`）

| # | 动作 (`I18nKeys`) | macOS | Windows / Linux | 实现与兼容细节 |
| :-: | :--- | :--- | :--- | :--- |
| 1 | 新建 SSH / 会话连接 (`KEYMAP_ACTION_NEW_SESSION`) | `⌘ N` | `Ctrl + Shift + N` | 非终端/远程桌面焦点下 Win/Linux 兼容 `Ctrl + N` |
| 2 | 新建本地终端 (`KEYMAP_ACTION_NEW_LOCAL_TERM`) | `⌘ T` | `Ctrl + Shift + T` | 继承当前活跃项目分类发布 `OpenSessionEvent` |
| 3 | 关闭当前标签页 (`KEYMAP_ACTION_CLOSE_TAB`) | `⌘ W` | `Ctrl + F4` / `Ctrl + Shift + W` | 非交互会话焦点或文件编辑标签下 Win/Linux 兼容 `Ctrl + W` |
| 4 | 切换下一标签 (`KEYMAP_ACTION_NEXT_TAB`) | `⌘ ]` / `Ctrl + Tab` | `Ctrl + Tab` | macOS 兼容 `⌘ ⇧ ]` |
| 5 | 切换上一标签 (`KEYMAP_ACTION_PREV_TAB`) | `⌘ [` / `Ctrl + Shift + Tab` | `Ctrl + Shift + Tab` | macOS 兼容 `⌘ ⇧ [` |
| 6 | 重新连接当前会话 (`KEYMAP_ACTION_RECONNECT`) | `⌘ ⇧ R` | `Ctrl + Shift + R` | 调用 `tac.reconnectCurrentSession()` |
| 7 | 切换多终端平铺/单标签 (`KEYMAP_ACTION_TOGGLE_TILED`) | `⌥ ⌘ T` | `Alt + Shift + T` | 调用 `tac.toggleArrangeMode()` |
| 8 | 打开系统设置 (`KEYMAP_ACTION_SETTINGS`) | `⌘ ,` | `Ctrl + Alt + S` | 与 `TopBarPanel` 更多菜单加速器保持一致 |
| 9 | 退出应用程序 (`KEYMAP_ACTION_EXIT_APP`) | `⌘ Q` | `Alt + F4` | 调用 `mainWindow.handleWindowClosing()`（含退出确认） |

### 分类 2：工具窗口与视图切换（6 项，`ShortcutManager`）

| # | 动作 | macOS | Windows / Linux | 目标工具窗口 ID (`ToolWindowManager`) |
| :-: | :--- | :--- | :--- | :--- |
| 10 | 资源管理器（会话列表） | `⌘ 1` | `Alt + 1` | `Explorer`（左侧停靠） |
| 11 | SFTP 文件传输管理器 | `⌘ 2` | `Alt + 2` | `Sftp`（底部停靠） |
| 12 | 命令脚本编辑器 | `⌘ 3` | `Alt + 3` | `CommandEditor`（底部停靠） |
| 13 | 系统信息监控 | `⌘ 4` | `Alt + 4` | `SystemInfo`（右侧停靠，走 `farRightBarPanel.toggleSystemInfo()`） |
| 14 | 通知中心 | `⌘ 5` | `Alt + 5` | `Notification`（右侧停靠） |
| 15 | SSH 密钥管理 | `⌘ 6` | `Alt + 6` | `KeyManager`（右侧停靠） |

### 分类 3：终端交互与查找（13 项，`ShortcutManager` + `SwingTerminalPanel` + `TerminalAreaController`）

| # | 动作 | macOS | Windows / Linux | 归属层与说明 |
| :-: | :--- | :--- | :--- | :--- |
| 16 | 打开终端内容查找 | `⌘ F` | `Ctrl + Shift + F` | `ShortcutManager`；文件编辑页与 VNC 桌面主动让路；非终端非文本框兼容 `Ctrl+F` |
| 17 | 关闭终端搜索浮层 | `Esc` | `Esc` | `ShortcutManager`（历史浮窗/编辑器/VNC 聚焦时放行） |
| 18 | 查找下一处匹配 | `↓` / `Enter` | `↓` / `Enter` | `TerminalAreaController` 搜索框 `KeyListener` |
| 19 | 查找上一处匹配 | `↑` / `Shift + Enter` | `↑` / `Shift + Enter` | `TerminalAreaController` 搜索框 `KeyListener` |
| 20 | 终端复制 | `⌘ C` | `Ctrl + Shift + C` / `Ctrl + Insert` | JediTerm `SettingsProvider` |
| 21 | 终端粘贴 | `⌘ V` | `Ctrl + Shift + V` / `Shift + Insert` | JediTerm `SettingsProvider` |
| 22 | 终端全选 | `⌘ A` | `Ctrl + Shift + A` | `SwingTerminalPanel` 显式覆盖（绝不占用 `Ctrl+A`） |
| 23 | 放大终端字体 | `⌘ =` / `⌘ +` | `Ctrl + =` / `Ctrl + +` | `ShortcutManager` (`VK_EQUALS` / `VK_PLUS` / `VK_ADD`) |
| 24 | 缩小终端字体 | `⌘ -` | `Ctrl + -` | `ShortcutManager` (`VK_MINUS` / `VK_SUBTRACT`) |
| 25 | 重置终端字号 | `⌘ 0` | `Ctrl + 0` | `ShortcutManager` (`VK_0` / `VK_NUMPAD0`) |
| 26 | 清空回滚缓冲区 | `⌘ K` | `Ctrl + Shift + K` | `SwingTerminalPanel` 显式覆盖（释放 `Ctrl+L`） |
| 27 | Shell 终端清屏 | `Ctrl + L` | `Ctrl + L` | **放行至底层 POSIX TTY (`\x0c`)** |
| 28 | 中断当前进程 (SIGINT) | `Ctrl + C` | `Ctrl + C` | **放行至底层 POSIX TTY (`\x03`)** |

### 分类 4：脚本与远程文件编辑（4 项，`CommandEditorPanel` + `SftpFileEditorPanel`）

| # | 动作 | macOS | Windows / Linux | 绑定方式 |
| :-: | :--- | :--- | :--- | :--- |
| 29 | 发送脚本至终端 | `⌘ Enter` | `Ctrl + Enter` | `CommandEditorPanel` (`sendCmd`，双修饰注册) |
| 30 | 保存脚本 / 远程文件 | `⌘ S` | `Ctrl + S` | `CommandEditorPanel` (`saveScript`) & `SftpFileEditorPanel` (`saveAction`, `WHEN_IN_FOCUSED_WINDOW`) |
| 31 | 格式化 Shell 脚本 | `⌥ ⌘ L` | `Ctrl + Alt + L` | `CommandEditorPanel` (`formatScript`, `shfmt` / 内置格式化) |
| 32 | 撤销 / 重做 | `⌘ Z` / `⌘ ⇧ Z` | `Ctrl + Z` / `Ctrl + Y` (`Ctrl+Shift+Z`) | `SftpFileEditorPanel` (`undoAction` / `redoAction`，另支持 `⌘F` 内部查找与 `Esc` 关闭查找) |

### 分类 5：底部快速命令栏（5 项，`ShortcutManager` + `TerminalAreaController`）

| # | 动作 | macOS | Windows / Linux | 绑定方式 |
| :-: | :--- | :--- | :--- | :--- |
| 33 | 聚焦底部快速命令栏 | `Ctrl Ctrl` | `Ctrl Ctrl` | `ShortcutManager` 纯净双击 `Ctrl` 状态机（`350ms` 窗口） |
| 34 | 执行命令 | `Enter` | `Enter` | 命令输入框发送至当前/广播终端 |
| 35 | 上一条历史命令 | `↑` | `↑` | 命令历史回溯 |
| 36 | 下一条历史命令 | `↓` | `↓` | 命令历史前进 |
| 37 | 取消聚焦并返回终端 | `Esc` | `Esc` | 关闭历史浮窗并将焦点交回当前终端 |

### 分类 6：会话、文件传输与弹窗（4 项，`ExplorerPanel` + `SftpBrowserWidget` + `WindowUtils`）

| # | 动作 | macOS | Windows / Linux | 绑定方式 |
| :-: | :--- | :--- | :--- | :--- |
| 38 | 连接选中服务器 | `Enter` | `Enter` | `ExplorerPanel` (`connectSelectedSession`) |
| 39 | 刷新 SFTP 目录 | `⌘ R` / `F5` | `Ctrl + R` / `F5` | `SftpBrowserWidget` & `LocalFileBrowserWidget` (`refreshDirectory`) |
| 40 | 删除选中文件 / 会话 | `⌘ ⌫` / `⌫` / `Delete` | `Delete` / `Backspace` | `ExplorerPanel` (`deleteSelectedSession`) & `SftpBrowserWidget` (`deleteSelected`) |
| 41 | 关闭当前对话框 / 浮窗 | `Esc` | `Esc` | `WindowUtils.installEscapeCloseOperation(dialog)`（覆盖全量弹窗与传输浮窗） |

---

## 2. 扩展组件上下文快捷键（独立工作台内生效）

除 41 项核心 Keymap 外，以下专业子工作台内建 IDEA 风格上下文热键：

- **终端内联自动补全 (`TerminalAutocompleteController`)**：补全浮窗可见时，`↑`/`↓` 选择候选、`Tab`/`Enter` 采纳补全、`Esc` 关闭浮窗。
- **云端同步 Commit 面板 (`CloudSyncSidePanel`)**：`⌘ Enter` / `Ctrl + Enter` 提交（`ideaCommitShortcut`）、`⌘ D` 对比 Diff、`⌥ ⌘ Z` 回滚变更、`⌥ ⌘ A` 暂存、`⌘ R` 刷新、`⌘ ↓` 跳转、`Backspace` 移除。
- **Git 版本历史 (`GitLogContextMenuHelper`)**：`⌘ ⇧ K` Push、`F2` 重命名分支、`Backspace` 删除分支、`Enter` 查看详情。
- **密钥管理 (`KeyManagerPanel`)**：`Esc` 清除表格选中态。
- **新建 Runbook 弹窗 (`NewRunbookDialog`)**：`⌘ Enter` / `Ctrl + Enter` 快速创建保存。

---

## 3. 设置中心 Keymap 表格与 `KeycapBadge` 视觉规范

- **容器特性**：`KeymapSettingsPanel` (`BorderLayout(0, 10)`, `EmptyBorder(6, 16, 12, 16)`) 直接挂载至 `SettingsDialog.cardsPanel`（**不套外层 `createScrollablePanel`**，由内部 `JTable` 独占滚条）。
- **表格几何**：行高 `36px`、无网格线、`selectionArc: 6`、偶数行透明 / 奇数行斑马纹（暗色 `#FFFFFF10` / 亮色 `#0000000C`）；左列 `330px`（左粗体 `12pt` 动作名 + 右弱化 `10.5pt` 分类名），右列 `210px`（右对齐 `KeycapBadge` 键帽流）。
- **`KeycapBadge` 键帽尺寸**：高 `22px`，宽 `Math.max(20, textWidth + 12)`，圆角 `6px`，字体 `11pt Bold`，自动适配暗/亮主题、选中高亮态与弹框壁纸水晶玻璃态。
