---
name: bovinishell-github-updater
description: >-
  Complete GitHub Releases in-app auto-update ("Plan B") architecture for BoviniShell covering AutoUpdateService
  (JDK 21 HttpClient + Virtual Threads), ReleaseInfo, SemVer VersionComparator, Fat JAR asset priority scoring,
  dual-source SHA-256 verification (asset.digest / release body), streaming .part download with cache reuse,
  cross-platform apply_update.sh/.bat self-replacement with .bak rollback and jpackage native launcher detection,
  6-second startup silent check, AboutSettingsPanel UI flow, and build-release.yml asset contracts.
  Use this skill whenever modifying, debugging, testing, or reviewing GitHub-based update checking, downloading,
  checksum verification, self-replacing restarts, AboutSettingsPanel update UI, or release-to-client update contracts
  (GitHub 更新、自动更新、热更新、检查更新、方案B、AutoUpdateService、VersionComparator、SHA-256 校验、自替换重启).
---

# BoviniShell GitHub Releases 自动更新规范（方案 B）

BoviniShell 采用**零外部依赖的「方案 B」自动更新体系**：以 **GitHub Releases API** 为版本源，基于 **JDK 21 `java.net.http.HttpClient` + 虚拟线程** 实现应用内版本检测、流式进度下载、SHA-256 完整性校验，以及跨平台外部脚本（`apply_update.sh` / `apply_update.bat`）原子自替换 Fat JAR 并平滑重启。

查看端到端时序图、全部系统属性覆盖钩子、自替换脚本精确模板及常见更新排障，按需阅读：
- [GitHub 更新协议、自替换脚本模板与排障手册](./references/updater-protocol-and-scripts.md)

---

## 1. 核心组件与仓库配置

| 组件 / 常量 | 路径 / 精确值 | 职责 |
| :--- | :--- | :--- |
| `AutoUpdateService` | `updater/AutoUpdateService.java`（单例 `getInstance()`） | 检测版本、解析 Release JSON、流式下载 + SHA-256 校验、生成并拉起跨平台替换重启脚本 |
| `ReleaseInfo` | `updater/ReleaseInfo.java` | 不可变 Release 元数据载体（`tagName`/`version`/`body`/`htmlUrl`/`assetName`/`downloadUrl`/`assetSize`/`sha256`） |
| `VersionComparator` | `updater/VersionComparator.java` | SemVer 规范化（剥离前导 `v`/`V` 与 `+build`）与比较（正式版 `1.1.0 > 1.1.0-beta.1`） |
| `BoviniShellLauncher` | 延迟 **6 秒** 后台任务 | 若 `AppConfig.isAutoCheckUpdate()` 为真且非单测环境，静默检测并在有新版时派发 `INFO` 通知卡片 |
| `AboutSettingsPanel` | `ui/dialog/settings/AboutSettingsPanel.java` | 设置 → 关于页签：回显已检出/已下载版本、手动检查、实时进度条+下载速率、Release Notes、一键重启更新与「前往 GitHub 发布页 ↗」 |
| GitHub 端点常量 (`AppConstants`) | `GITHUB_REPO = "hhuangjjingccheng/BoviniShell"`<br>`GITHUB_LATEST_RELEASE_API`<br>`UPDATES_DIR = APP_DATA_DIR/updates` | 指向 `/repos/hhuangjjingccheng/BoviniShell/releases/latest`；本地版本按 `-Dbovinishell.app.version` > `MANIFEST.MF Implementation-Version` > `"1.0.0"` 解析 |

---

## 2. 端到端 5 阶段更新流水线

### 阶段 1：版本检测 (`checkForUpdates`)
- 通过 `HttpClient`（`Redirect.NORMAL`、12s 建连、15s 请求超时、虚拟线程执行器）请求 `GET /releases/latest`（携带 `Accept: application/vnd.github+json` 与 `User-Agent: BoviniShell-Updater/<ver>`）。
- 支持通过 `-Dbovinishell.update.api.url` 覆盖请求地址（用于单测或私有镜像调试）。
- **HTTP 404 友好处理**：仓库尚未发布任何 Release 时视为 `upToDate`，不弹报错；成功解析后缓存 `lastDetectedRelease`，交由 `VersionComparator.isNewer(remote, current)` 判定。

### 阶段 2：附件优先级打分与双源 SHA-256 提取 (`parseGitHubReleaseJson`)
1. **附件打分（`scoreAssetPriority`）**：
   - **`100`（最优先热更新包）**：`*-fat.jar` / `*-all.jar` / `*-shaded.jar`
   - **`80`**：其他 `*.jar`
   - **`50`**：当前 OS 对应安装包（macOS `.dmg`/`.pkg`、Windows `.exe`/`.msi`）
   - **`30`**：`.zip` / `.tar.gz`；**`10`**：其他；**`-1`（忽略）**：`.sha256` / `.sig` / `.asc`
2. **双源 SHA-256 提取**：
   - 首选资产对象的 `digest` 字段（剥离 `sha256:` 前缀）；
   - 降级从 Release `body` 正文用正则 `(?i)(?:sha-?256\s*[:=]\s*)([a-f0-9]{64})` 提取 64 位小写 Hex 摘要。

### 阶段 3：流式下载、本地缓存复用与强校验 (`downloadUpdate`)
- 下载目录为 `APP_DATA_DIR/updates/`（文件名经 `sanitizeFileName` 清洗非法路径字符）。
- **秒级复用已下载缓存**：若目标文件已存在且本地计算的 SHA-256 与预期摘要一致，直接回调 100% 并复用，不重复拉取。
- **防损坏流式写入**：16 KB 缓冲写入 `<file>.part`（10 分钟超时），边写边累加 `MessageDigest("SHA-256")`，每 `80ms` 节流回调 `DownloadProgress(bytesRead, totalBytes, percent, speedBytesPerSec)`；支持 `cancelDownload()` 中止并删除 `.part`。
- **完整性阻断**：若存在预期 SHA-256 且校验失败，立即删除 `.part` 并抛出 `SecurityException`；校验通过后 `Files.move(partPath, targetPath, REPLACE_EXISTING)`。

### 阶段 4：跨平台外部自替换与平滑重启 (`applyUpdateAndRestart`)
1. 当 `exitProcess == true` 时，先调用 `AppLifecycleManager.prepareForShutdownAndSaveSnapshots()` 保存活跃会话快照并优雅关闭所有终端窗口。
2. 通过 `resolveCurrentRunningJar()`（支持 `-Dbovinishell.running.jar` 覆盖）区分运行形态：
   - **打包运行（存在运行期 JAR）**：在 `updates/` 生成 `apply_update.sh`（macOS/Linux，自动 `setExecutable(true)`）或 `apply_update.bat`（Windows），执行：**等待原 JVM 退出 → 备份旧包 `.bak` → 移动新包覆盖目标 JAR（失败自动从 `.bak` 回滚）→ 删除 `.bak` → 启动新进程**，随后原进程 `System.exit(0)`。
   - **原生 `jpackage` 启动器优先 (`resolveNativeAppLauncher`)**：优先读 `jpackage.app-path`，否则检查 `app/` 上级目录是否存在 `Contents/MacOS/BoviniShell`（macOS `.app`）或 `BoviniShell.exe`（Windows），命中则拉起原生二进制（保留 Dock 图标与原生菜单栏），否则回退 `java -jar <targetJar>`。
   - **IDE 调试态（`targetJar == null`）**：直接 `java -jar <downloadedJar>` 拉起新包，绝不破坏工程 `target/classes`。

### 阶段 5：UI 交互与启动通知流
- **冷启动静默检查**：`BoviniShellLauncher` 在主窗口启动 **6 秒后**自动执行一次静默检查（受 `AppConfig.autoCheckUpdate` 控制，默认开启）；有新版本时通过 `EventBusManager` 发送 `NewNotificationEvent`，点击通知按钮打开设置中心。
- **设置中心「关于」页 (`AboutSettingsPanel`)**：打开即自动回显 `lastDetectedRelease` 与已下载就绪的更新包；按钮状态机为 `检查更新` → `立即下载更新`（伴随进度条 + KB/s 或 MB/s 速率）→ `立即重启并更新`（`#28A745` 绿色确认弹窗）。

---

## 3. 客户端 ↔ GitHub Release 流水线耦合红线

修改更新模块或 `.github/workflows/build-release.yml` 时，**以下 4 条双向契约必须始终对齐**：
1. **固定主包名契约**：`jpackage` 安装包内的 `--main-jar` 必须保持固定名 `BoviniShell-fat.jar`（而非带版本号文件名），确保自替换脚本覆盖原 JAR 后 `.cfg` 配置依然有效。
2. **Release 必须附带 `*-fat.jar`**：`build-release.yml` 的 macOS 节点负责归档上传 `BoviniShell-${APP_VERSION}-fat.jar`，使其以 `100` 最高优先级被所有 OS 客户端选中用于热更新。
3. **版本号严格一致**：发版流水线必须先 `mvnw versions:set` 再打包，保证新 Fat JAR 的 `META-INF/MANIFEST.MF` `Implementation-Version` 与 Git Tag 一致，防止升级重启后反复提示「仍有新版本」。
4. **摘要格式对齐**：Release `body` 中须保留 `SHA256: <64位hex>`（或依赖 GitHub Releases 资产 `digest` 字段），确保客户端能执行防篡改校验。

---

## 4. 验证命令

```bash
# 运行离线端到端自动更新单元测试（内置本地 HttpServer 模拟 GitHub API、流式下载、篡改拦截、跨平台脚本与 UI 控件）
./mvnw test -Dtest=AutoUpdateServiceTest

# 无头 CI 模式验证
./mvnw test -B -Dbovinishell.test.mode=true -Djava.awt.headless=true -Dtest=AutoUpdateServiceTest
```
