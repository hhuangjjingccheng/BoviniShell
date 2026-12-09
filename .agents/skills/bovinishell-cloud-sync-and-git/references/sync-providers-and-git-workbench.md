# 云同步多后端矩阵、E2EE 信封协议与 Git 工作台组件手册

本文档补充 `SKILL.md`，提供云同步同步范围、三路冲突解决模型及 `ui/sync/` 全部 14 个 UI 类的架构分工。

---

## 1. 云同步纳入 vs 排除的数据边界

| 数据项 | 是否纳入云同步 | 处理策略 |
| :--- | :---: | :--- |
| `sessions.json`、`key_management.json`、`project_management.json`、`command_management.json`、`history.json` | **是**（可按模块勾选） | 统一由 `SyncSnapshotAssembler` 采集并通过 `ConfigImportExportService` 导入恢复 |
| SSH 私钥与 `.pub` 公钥文件 | **可选** | 单私钥 ≤ `128 KB`，异机自动恢复至 `synced-keys/` (`0600`) 并重映射路径 |
| `playbooks.json`、`runbooks/*.md` | **是**（`GIT_NATIVE` 工作区跟踪） | 随 Git 工作区跨设备版本化共享；恢复后触发 `HybridRagQueryEngine` 刷新索引 |
| `.master.key`、`synced-keys/`、`*.pem`、`*.key` | **严禁纳入** | `.gitignore` 强排除 + `git rm --cached` 自动脱敏防泄漏 |
| `app_config.json`、`active_sessions.json`、`notifications.json`、`mcp.json` | **否（本机专属）** | 避免异机窗口分辨率、本地 `JAVA_HOME`、壁纸绝对路径与同步游标互相覆盖 |
| `logs/`、`rag/`、`scrollback-cache/`、`recordings/`、`updates/`、`sync-backups/` | **否（运行态/派生缓存）** | 本机动态生成，`.gitignore` 全部排除 |

---

## 2. 三路修订号与冲突决策 (`ConflictResolution`)

`CloudSyncConfig` 维护本地已同步基线 `lastSyncedRevision` 与 `lastSyncedSha256`：
1. **远端无变更 & 本地有变更** → 自动递增 `revision + 1` 封装推送；
2. **本地无变更 & 远端 `revision` 更新** → 先打 `sync-backups/*.zip` 还原点，再静默拉取应用；
3. **双端并发修改（`remote.revision > lastSyncedRevision` 且本地 `canonicalSha256 != lastSyncedSha256`）**：
   - 若双端 `canonicalSha256` 实际相同 → 自动对齐游标免弹窗；
   - 否则弹出 `CloudSyncConflictDialog`，支持三种 `ConflictResolution`：
     - **`SMART_MERGE`（推荐）**：调用 `ImportStrategy.MERGE` 按会话/密钥/脚本主键增量合并双端数据后推送新修订版；
     - **`KEEP_LOCAL`**：以本机快照强制覆盖远端（远端修订号 + 1）；
     - **`USE_REMOTE`**：备份本机还原点后全量采用远端快照（`ImportStrategy.OVERWRITE`）。

---

## 3. `ui/sync/` 14 个桌面组件职责索引

| 组件类 | 所属视图 | 核心职责 |
| :--- | :--- | :--- |
| `CloudSyncSettingsPanel` | 设置中心 (`card_cloud_sync`) | 8 种后端动态表单、连接测试、一键拉取/推送、加密套件选择与基线同步回调 |
| `CloudSyncSidePanel` | 左侧停靠 (`CloudSync`) | IDEA Commit 风格变更树、双击查看双栏 Diff、填写 Commit Message 提交并推送 |
| `CloudSyncConflictDialog` | 模态弹窗 | 双端版本时间/设备/摘要对比与 `SMART_MERGE` / `KEEP_LOCAL` / `USE_REMOTE` 决策 |
| `CloudSyncNotificationHelper` | 通知辅助 | 统一生成云同步成功/冲突/异常的本地化 `NotificationItem` 与 Toast |
| `GitLogPanel` / `GitLogView` / `GitLogPresenter` | 底部停靠 (`GitLog`) | MVP 分层：左分支树 + 中提交历史表 + 右提交变更文件列表 + 控制台输出切换 |
| `BranchTreeCellRenderer` | `GitLogPanel` 左栏 | 本地/远端分支、HEAD 标记与文件夹层级矢量渲染 |
| `CommitLogTableModel` / `GitGraphSubjectCellRenderer` | `GitLogPanel` 中栏 | 多分支彩色拓扑连线图（Commit Graph）、分支/Tag 胶囊徽标与提交主题混排绘制 |
| `CommitFileListCellRenderer` / `HoverableList` | `GitLogPanel` 右栏 | A/M/D 状态色标渲染、悬停高亮与双击打开历史版本对比弹窗 |
| `GitLogContextMenuHelper` | `GitLogPanel` 右键菜单 | Checkout、新建/重命名 (`F2`)/删除分支 (`Backspace`)、Cherry-pick、Reset、Push (`⌘⇧K`) |
| `GitTaskStatusBarWidget` | 底部 `StatusBarPanel` | 订阅 `GitTaskProgressEvent` 展示后台 `git fetch/pull/push` 旋转动画与实时进度文案 |
