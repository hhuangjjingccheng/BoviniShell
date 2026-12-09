---
name: bovinishell-cloud-sync-and-git
description: >-
  Complete serverless end-to-end encrypted (E2EE) Cloud Sync and IDEA-style Native Git Workbench architecture for
  BoviniShell covering 8 CloudSyncProviderType backends (GitNative, GitHub/Gitee/GitLab Repo API, GitHub/Gitee Gist,
  WebDAV, LocalFolder), SyncVaultCrypto (GZIP + AES-256-GCM / GM-SM4-GCM + AEAD AAD + 64MB decompression guard),
  SyncSnapshotAssembler (vault-key:// cross-OS canonical SHA-256, synced-keys/ 0600 restore, sync-backups/ 5-ZIP
  restore points, .master.key Git-history self-healing), 5s debounce auto-push, and CloudSyncSidePanel / GitLogPanel.
  Use this skill whenever modifying, debugging, or extending cloud sync providers, vault encryption, conflict resolution,
  cross-device credential/SSH-key sync, .gitignore safety, Commit drawer, or GitLog commit graph UI
  (云同步、云端同步、Git同步、坚果云、WebDAV、Gist、SyncVaultCrypto、CloudSyncSidePanel、GitLogPanel).
---

# BoviniShell 无服务器端到端加密云同步与 Git 工作台规范

BoviniShell 的跨设备同步与版本控制体系由 **编排核心 (`sync/**`，20 个文件)** 与 **IDEA 风格 Git 工作台 (`ui/sync/**`，14 个文件)** 组成，在零自建服务器前提下实现跨 macOS / Windows / Linux 的会话、密钥、脚本、项目、历史与 Runbook 安全同步。

查看 8 种同步后端对照表、E2EE 信封结构、冲突解决分支与 Git 工作台 UI 组件分工，按需阅读：
- [云同步多后端矩阵、E2EE 信封协议与 Git 工作台组件手册](./references/sync-providers-and-git-workbench.md)

---

## 1. 多后端架构与 Guice `Multibinder` 装配

通过 `Multibinder<CloudSyncProvider>` 注册 **5 个 Provider 实现类**，覆盖 **8 种 `CloudSyncProviderType`**（默认 `GIT_NATIVE`）：

| Provider 实现类 | 支持的 `CloudSyncProviderType` | 传输方式与核心特性 |
| :--- | :--- | :--- |
| `GitNativeSyncProvider` | `GIT_NATIVE`（默认） | 调用本机 `git` CLI（`GitEnvironmentService`，超时 `15s`），**直接以 `APP_DATA_DIR` 作为工作区**（自动迁移旧版 `git-vault/` 子目录），支持 SSH/HTTPS 任意私有仓库 |
| `GitRepoContentsSyncProvider` | `GITHUB_REPO`, `GITEE_REPO`, `GITLAB_REPO` | 纯 JDK `HttpClient` 调用仓库 Contents / Repository Files REST API（支持自建 GitLab v4） |
| `GistCloudSyncProvider` | `GITHUB_GIST`, `GITEE_GIST` | 纯 JDK `HttpClient` 读写 Secret Gist 内 `bovinishell-vault.json` |
| `WebDavCloudSyncProvider` | `WEBDAV` | 标准 WebDAV `MKCOL`/`GET`/`PUT`（兼容坚果云、Nextcloud、群晖、Alist，默认远端目录 `/BoviniShell`） |
| `LocalFolderCloudSyncProvider` | `LOCAL_FOLDER` | 本地挂载网盘目录（iCloud Drive / OneDrive / Dropbox）原子文件同步 |

---

## 2. 零知识加密、跨平台去伪冲突与安全防线

### 2.1 `SyncVaultCrypto` 认证加密信封 (`bovinishell-vault.json`)
1. **先压缩后加密**：明文快照 JSON 先经 `GZIP` 压缩；解压时强制限制上限 **`64 MB`**（`CLOUD_SYNC_MAX_UNCOMPRESSED_BYTES`），防御恶意压缩炸弹。
2. **双密码套件支持**：
   - 国际标准 **`AES_256_GCM`**：`PBKDF2WithHmacSHA256`（默认 `210,000` 次迭代，范围 `10,000 ~ 2,000,000`）+ 16B 随机盐 + 12B 随机 IV + 128-bit Tag；
   - 国密标准 **`GM_SM4_GCM`**：`PBKDF2-HMAC-SM3` + `SM4-128-GCM`。
3. **AEAD AAD 防篡改绑定**：将信封版本号、`revision` 与 `canonicalSha256` 绑定为 GCM 附加认证数据（AAD），任何元数据篡改或降级重放均在解密期直接触发 `AEADBadTagException` 阻断。
4. **Git 仓库模式免二次口令体验**：`isGitRepositoryMode()` 为真且用户未填额外主密码时，内部敏感凭据由 `PasswordCrypto`（本机 `.master.key` 或跨机共享口令 PBKDF2）实现字段级加密。

### 2.2 跨 OS 路径无关指纹与私钥 `0600` 重映射 (`SyncSnapshotAssembler`)
- **消除跨平台伪冲突**：计算 `canonicalSha256` 时，将本机 SSH 私钥绝对路径统一归一化为逻辑 URI `vault-key://<keyName>` 并使用有序键序列化，避免 macOS `/Users/...` 与 Windows `C:\Users\...` 路径差异引发无意义三路冲突。
- **私钥随箱托管与恢复**：可选打包私钥（单文件上限 `128 KB`）与伴生公钥（上限 `32 KB`）；异机拉取时若原路径不存在，自动落盘至 `APP_DATA_DIR/synced-keys/`，强制设置 POSIX `0600` 权限并自动重映射 `SessionConfig` 与 `KeyConfig` 路径。
- **拉取前强制本地还原点**：每次应用远端快照前，自动在 `APP_DATA_DIR/sync-backups/` 生成时间戳 ZIP 备份，滚动保留最近 **`5` 份**（`CLOUD_SYNC_MAX_LOCAL_BACKUPS`）。
- **重装 `.master.key` 变更自愈**：若重装系统导致 `.master.key` 重置使拉取的部分密码出现 GCM Tag mismatch，`SyncSnapshotAssembler` 支持从本地 Git 工作区与历史提交链自愈找回凭据。

---

## 3. 防回环自动推送与 Git 工作台 UI 护栏

1. **事件驱动 5 秒防抖与防死循环 (`CloudSyncServiceImpl`)**：
   - 监听 `LocalDataSavedEvent` 后延迟 **`5 秒`**（`CLOUD_SYNC_DEBOUNCE_SECONDS`）合并防抖自动推送；启动 **4 秒**后静默检查远端更新。
   - **防回环红线**：应用远端快照写回本地仓储期间，必须将 `applyingRemoteSnapshot` 置为 `true`，屏蔽由此产生的 `LocalDataSavedEvent`，严禁引发「拉取 → 落盘 → 自动重推」无限风暴！
2. **机密隔离红线 (`GitEnvironmentService.ensureGitIgnore`)**：
   - `APP_DATA_DIR` 初始化或同步前必须强制校验 `.gitignore` 排除 `.master.key`、`synced-keys/`、`*.pem`、`*.key`、`app_config.json`、`active_sessions.json`、`notifications.json`、`logs/`、`rag/`、`*.mmap`、`updates/`、`sync-backups/`；若检测到 `.master.key` 误入 Git 索引，立即自动执行 `git rm --cached -f .master.key`（保留本地文件）。
3. **双工作台面板与未配置导航守卫 (`ui/sync/**`)**：
   - 左侧 `CloudSyncSidePanel`（IDEA Commit 暂存/提交/Diff 面板）与底部 `GitLogPanel`（MVP 架构 `GitLogPresenter` + `GitLogView`：分支树 + 拓扑图谱 `GitGraphSubjectCellRenderer` + 提交文件列表）在未配置云同步时由守卫拦截，引导跳转 `SettingsDialog.showDialog(mainWindow, SettingsDialog.CARD_CLOUD_SYNC)`；后台 Git 任务进度通过 `GitTaskProgressEvent` 实时驱动底部状态栏 `GitTaskStatusBarWidget`。

---

## 4. 验证命令

```bash
# 运行云同步全后端、E2EE 信封加解密、跨机私钥重映射、根目录迁移、导航守卫与 GitLog 工作台单测
./mvnw test -Dtest=SyncVaultCryptoTest,CloudSyncProvidersAndServiceTest,SyncSnapshotKeyRemapTest,GitVaultRootMigrationTest,CloudSyncNavGuardTest,GitEnvironmentServiceTest,GitNativeSyncProviderTest,GitLogAndConsoleOperationTest,GitTaskStatusBarWidgetTest
```
