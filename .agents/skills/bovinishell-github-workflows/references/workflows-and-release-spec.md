# BoviniShell GitHub Workflows 矩阵参数、发版资产与排障手册

本文档补充 `SKILL.md`，提供 `.github/` 全部配置文件的参数明细、Release 产物矩阵、PR 标签归类表及常见 CI/Release 故障定位方法。

---

## 1. GitHub Actions 依赖版本与权限清单

| Workflow | 使用的第三方 Action | 权限 (`permissions`) | 触发与并发策略 |
| :--- | :--- | :--- | :--- |
| `ci.yml` | `actions/checkout@v5`, `actions/setup-java@v5`, `actions/upload-artifact@v4` | 默认（只读） | `push`/`pull_request` on `main`, `master`, `Swing-JediTerm` + `workflow_dispatch`；同 ref 新推取消旧运行 |
| `build-release.yml` | `actions/checkout@v4` (`fetch-depth: 0`), `actions/setup-java@v4`, `softprops/action-gh-release@v2` | `contents: write` | `push.tags: "v*"` + `workflow_dispatch` (`inputs.release_version`) |
| `cleanup-runs.yml` | `Mattraks/delete-workflow-runs@v2` | `actions: write`, `contents: read` | `cron: '0 0 * * *'` + `workflow_dispatch`；`retain_days: 7`, `keep_minimum_runs: 3` |

---

## 2. `build-release.yml` 三平台发版资产矩阵

每次 `v<APP_VERSION>` Tag 构建完成后，三个并行矩阵节点向同一个 GitHub Release 追加以下资产：

| Matrix Runner | 构建工具与参数要点 | 上传至 GitHub Release 的产物 | 特殊 Release 字段 |
| :--- | :--- | :--- | :--- |
| `macos-latest` | `jpackage --type dmg --icon .../bovinishell.icns --mac-package-name BoviniShell --java-options "-Dfile.encoding=UTF-8"` | `target/pkg/*.dmg`<br>`target/pkg/*.dmg.sha256`<br>`target/pkg/BoviniShell-<ver>-fat.jar`<br>`target/pkg/BoviniShell-<ver>-fat.jar.sha256` | 写入 `body`（含 Auto-Update `BoviniShell-<ver>-fat.jar` 与 `SHA256` 校验码） |
| `windows-latest` | `pwsh` 下 `jpackage --type exe --win-shortcut --win-menu --win-dir-chooser --icon .../bovinishell.ico --java-options "-Dfile.encoding=UTF-8"` | `target/pkg/*.exe`<br>`target/pkg/*.exe.sha256` | `generate_release_notes: true` |
| `ubuntu-latest` | `apt-get install -y fakeroot rpm` → `./packing/linux/build-linux-packages.sh "${APP_VERSION}"`（含 11 模块 `jlink` + OpenGL 标志） | `target/pkg/*.deb`<br>`target/pkg/*.deb.sha256`<br>`target/pkg/*.rpm`<br>`target/pkg/*.rpm.sha256` | `generate_release_notes: true` |

> **手动触发 (`workflow_dispatch`) 命名规则**：
> - `tag_name`：`v{APP_VERSION}-build.{github.run_number}`
> - `name`：`BoviniShell v{APP_VERSION} (Build #{github.run_number})`
> - `prerelease`：强制 `true`

---

## 3. 自动更新日志标签映射 (`.github/release.yml`)

| Release Notes 分组标题 | 匹配 PR Labels |
| :--- | :--- |
| 🚀 新增功能 (New Features) | `enhancement`, `feature`, `feat` |
| 🐛 问题修复 (Bug Fixes) | `bug`, `fix`, `bugfix` |
| 🔒 安全与依赖加固 (Security & Dependencies) | `security`, `dependencies` |
| ⚡ 性能与架构优化 (Performance & Refactoring) | `performance`, `refactor` |
| 📝 其他变更 (Other Changes) | `*`（兜底归类） |
| **排除（不写入 Changelog）** | `ignore-for-release`, `duplicate`, `invalid`, `wontfix` |

---

## 4. 常见 CI / Release 故障排查指南

| 现象 | 常见根因 | 排查与修复方案 |
| :--- | :--- | :--- |
| `ci.yml` 在某平台报错 `Failed to close extension context` / `@TempDir` 删除失败 | 后台虚拟线程或 Git 子进程在测试结束后仍持有临时目录文件句柄 | 确保异步写盘通过 `AppExecutors.trackAsyncIoWrite(...)` 登记，交由 `CiTestLifecycleGuardExtension` 在 `afterEach`/`afterAll` 排空 |
| `ci.yml` 抛出 `HeadlessException` | 新增 Swing UI 测试未判断无头环境或直接构造 `JFrame`/`JDialog` 显示 | 在依赖原生显示器的测试入口加 `if (GraphicsEnvironment.isHeadless()) return;`，并在本地用 `-Djava.awt.headless=true` 复现 |
| `ci.yml` 依赖下载极慢或失败 | `CI` 环境变量缺失导致误启用 `aliyun-local-mirror` 或 JetBrains 仓库临时抖动 | 确认未覆盖 `CI=true`；检查 `pom.xml` 中 `intellij-dependencies` 仓库与 `actions/setup-java` 的 Maven 缓存 |
| `build-release.yml` 中 `jpackage` 报错版本号非法 | Tag 为 `v0.x.y` 或包含非数字后缀未经过 `JPACKAGE_VERSION` 清洗 | 检查 `Resolve Version & Sync pom.xml` 步骤的正则输出，保证传给 `--app-version` 的始终为 `JPACKAGE_VERSION` |
| `build-release.yml` 发布的 Windows/Linux/macOS 包无法自动热更新 | `jpackage --main-jar` 指向了带版本号的 JAR 名而非固定 `BoviniShell-fat.jar` | 保持 `cp "${FAT_JAR}" target/jpackage-input/BoviniShell-fat.jar` 与 `--main-jar BoviniShell-fat.jar` 契约一致 |
| Release 上传资产报 403 / 冲突 | `permissions.contents` 未设为 `write`，或同一 Tag 重复触发且多节点上传同名资产 | 检查 `permissions: contents: write`；确认 Fat JAR 仅在 `runner.os == 'macOS'` 分支归档上传 |
