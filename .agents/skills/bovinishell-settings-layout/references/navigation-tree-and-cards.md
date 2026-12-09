# 设置中心导航树、13 张卡片清单与交互生命周期

本文档补充 `SKILL.md`，完整记录 `SettingsDialog` 的全部 13 张卡片注册关系、树形导航层级、实时过滤机制、按卡片粒度的未保存变更守卫及主题/壁纸同步流。

---

## 1. 左侧导航树与 13 张卡片全量注册表

导航树由 `SettingsDialog.buildNavigationNodes(DefaultMutableTreeNode root)` 构建，所有节点默认全展开（`expandAllNodes(navTree)`），点击父节点时默认激活其主关联卡片：

| 导航树路径 | 顶部面包屑展示 | 卡片键名 (`CARD_*`) | 实现类 / 构造方式 | 滚动包装 | 特殊交互与备注 |
| :--- | :--- | :--- | :--- | :---: | :--- |
| **外观与行为** (父节点) | `外观与行为` | `card_appearance` | `SettingsDialog.createAppearancePanel()` | `createScrollablePanel` | 含 `IconColorSettingsSection` 嵌入段 |
| └─ **外观** | `外观与行为  ›  外观` | `card_appearance` | 同上 | `createScrollablePanel` | 主题/语言/UI字体/紧凑模式/四边半透明/全局选中高亮/60个SVG图标颜色 |
| └─ **区域背景** (二级父节点) | `外观与行为  ›  区域背景` | `card_area_wallpapers` | `SettingsDialog.createAreaWallpapersPanel()` | `createScrollablePanel` | 触发右上角 **`导入主题包`** 按钮显示 |
| &nbsp;&nbsp;&nbsp;&nbsp;└─ **主体** | `外观与行为  ›  区域背景  ›  主体` | `card_area_wallpapers` | 同上 | `createScrollablePanel` | 1:1 窗口 Mini-Map（左/中/右/下 4 区联动）+ 四边半透明双向同步 |
| &nbsp;&nbsp;&nbsp;&nbsp;└─ **弹框** | `外观与行为  ›  区域背景  ›  弹框` | `card_dialog_wallpaper` | `SettingsDialog.createDialogWallpaperPanel()` | `createScrollablePanel` | 弹框 Mini-Map（独立对话框/右键菜单/悬浮卡片 3 区）+ 显示 `导入主题包` |
| └─ **系统与常规** | `外观与行为  ›  系统与常规` | `card_system` | `SystemGeneralSettingsPanel` (`SettingsSection`) | `createScrollablePanel` | 启动恢复、退出确认、文件选择器横滚速度、可点击打开的数据目录 |
| **快捷键** | `快捷键` | `card_keymap` | `KeymapSettingsPanel` (`SettingsSection`) | **直接添加（不外包）** | 内部自带搜索框与 `JTable` 滚动区，避免双重滚动条 |
| **终端设置** (父节点) | `终端设置` | `card_terminal_display` | `SettingsDialog.createTerminalDisplayPanel()` | `createScrollablePanel` | 默认指向「显示与字体」 |
| └─ **显示与字体** | `终端设置  ›  显示与字体` | `card_terminal_display` | 同上 | `createScrollablePanel` | 终端字体、光标形态/闪烁、内联补全、关键词高亮、Mmap 回滚、AI 拦截、选区效果 |
| └─ **连接与超时** | `终端设置  ›  连接与超时` | `card_terminal_conn` | `TerminalConnectionSettingsPanel` (`SettingsSection`) | `createScrollablePanel` | 默认端口、连接超时、心跳间隔、空闲超时（含自定义分钟内联输入）、主机密钥策略 |
| **运行环境** → **Java 环境** | `运行环境  ›  Java 环境` | `card_java_env` | `JavaRuntimeSettingsPanel` (`SettingsSection`) | `createScrollablePanel` | 自动探测本机 JDK/JRE、手动浏览 `JAVA_HOME` 与运行态诊断 |
| **编辑器与脚本** → **脚本选项** | `编辑器与脚本  ›  脚本选项` | `card_script_editor` | `ScriptEditorSettingsPanel` (`SettingsSection`) | `createScrollablePanel` | 发送后清空、附加回车、`shfmt` 路径检测、Playbook 失败策略 |
| **MCP 服务** | `MCP 服务` | `card_mcp_server` | `McpSettingsPanel` (`SettingsSection`) | `createScrollablePanel` | 回调 `syncMcpBaselineIfReady` 避免外部自动同步误触脏提示 |
| **导入导出** | `导入导出` | `card_import_export` | `ImportExportSettingsPanel` (`SettingsSection`) | `createScrollablePanel` | JSON / ZIP 配置备份迁移（无需脏状态切片） |
| **云端同步** | `云端同步` | `card_cloud_sync` (`public`) | `CloudSyncSettingsPanel` (`ui/sync`) | `createScrollablePanel` | 支持 `SettingsDialog.showDialog(owner, CARD_CLOUD_SYNC)` 深链直达；回调 `refreshCloudSyncBaselineIfUnmodified` |
| **关于** | `关于` | `card_about` | `AboutSettingsPanel` (`SettingsSection`) | `createScrollablePanel` | 版本信息、第三方许可、自动更新检查/下载/应用进度与 Release Notes |

> **深链打开入口**：任意业务模块均可通过 `SettingsDialog.showDialog(owner, SettingsDialog.CARD_CLOUD_SYNC)` 打开设置窗口并由 `selectCard(cardKey)` 静默定位（`suppressNavDirtyPrompt = true`）到目标分类。

---

## 2. 实时搜索过滤算法 (`filterNavigationTree`)

1. `searchField` 绑定 `DocumentListener`（覆盖 `insertUpdate` / `removeUpdate` / `changedUpdate`）。
2. 每次输入变动时重建一棵完整 `fullRoot`，对每个一级分类递归调用 `filterNode(catNode, query)`：
   - 节点匹配条件（`NavNodeUserObject.matches(query)`）：命中 `title`、`keywords`（中英文同义词，如 `"translucency transparency 毛玻璃 透明度"`）或 `parentCategory`（大小写不敏感）。
   - 若父节点或任意子节点命中，则保留该分支并重构子树。
3. 执行 `treeModel.reload()` → `expandAllNodes(navTree)` → `selectFirstNode()` 自动展示首个命中分类。

---

## 3. 按卡片粒度的未保存变更守卫（Dirty-State Guard）

切换左侧导航树节点前，`navTree` 的 `TreeSelectionListener` 会精确判断当前所在卡片是否有未应用的改动：

1. **基线快照**：初始化数据完成及每次点击 `应用` 或放弃更改后，通过 `captureComparableConfig()` 捕获 `baselineComparableConfig`（`settingsBaselineReady = true`）。
2. **卡片级切片比对 (`extractCardComparableSlice`)**：
   - 使用 `COMPARABLE_GSON.toJson(...)` 仅序列化当前 `lastSelectedCardKey` 管辖的配置字段，防止其他后台/跨卡片状态干扰误报。
   - **无脏提示卡片**：`card_keymap`、`card_import_export`、`card_about` 返回 `null` 切片（因为它们属于即时生效动作或只读展示页）。
3. **三选一弹窗 (`UnsavedChangesChoice`)**：
   - `APPLY`：调用 `saveSettings(this)`；若 `res.restartNeeded()` 则提示重启，否则弹 `ToastUtils` 成功提示并切换到目标卡片。
   - `DISCARD`：重新加载已落盘配置，回滚实时预览色（`ThemeUtils.applySelectionColors` + `IconUtils.applyIconColorConfig` + `repaintAllOpenWindows()`），刷新基线并切换。
   - `CANCEL`：在 `suppressNavDirtyPrompt = true` 保护下还原 `navTree.setSelectionPath(lastSelectedNavPath)`，停留在原页面。
   - **无头测试注入点**：单测可通过 `setUnsavedChangesPromptHandler(Function<String, UnsavedChangesChoice>)` 拦截交互决策，避免阻塞 CI。

---

## 4. 实时预览、保存热生效与取消回滚策略

| 操作 | 行为契约 |
| :--- | :--- |
| **编辑期实时联动** | 「外观」与「区域背景 > 主体」共享四边半透明/RGB 状态（通过 `frameTranslucencyUiSyncCallbacks` + `suppressFrameTranslucencySync` 防重入循环）；主题切换实时联动选区预览与图标色预览 |
| **点击「应用」(`applyBtn`)** | 落盘并发布 `AppConfigChangedEvent`；**主题切换实时热生效不重启**，仅**界面语言变更**（`SettingsSaveResult.restartNeeded()`）触发重启提示；随后刷新 `DialogWallpaperSupport.syncContainerOpacityForWallpaper(getContentPane())` |
| **点击「确定」(`okBtn`)** | 执行 `saveSettings(getOwner())`，按需提示重启并 `dispose()` |
| **点击「取消」或窗口关闭按钮** | 必须从 `ConfigRepository` 恢复已保存配置并调用 `ThemeUtils.applySelectionColors(saved)` + `IconUtils.applyIconColorConfig(saved)` + `repaintAllOpenWindows()`，彻底撤销未保存的实时色板预览 |
| **点击「恢复默认设置」** | 二次 `JOptionPane.YES_NO_OPTION` 确认 → 重置所有内置表单与全部 `SettingsSection.resetDefaults()` → 弹出 `ToastUtils` 提示（不自动保存，允许用户检查后再点应用/确定） |
| **主题切换 (`refreshTheme()`)** | 实现 `ThemeRefreshable`：更新 `contentPane`/`leftSidebarPanel`/`TITLE_BAR_BACKGROUND` 底色、重置 `breadcrumbLabel`/`titleLabel` 前景色、重绘 `navTree` 及全部预览卡片与图标预览 |
