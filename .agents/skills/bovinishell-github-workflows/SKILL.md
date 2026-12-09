---
name: bovinishell-github-workflows
description: >-
  Complete GitHub Actions CI/CD, multi-OS release automation, Surefire failure diagnostics, workflow run retention,
  and automated release notes categorization specification for BoviniShell (.github/workflows/ & .github/release.yml).
  Use this skill whenever editing, debugging, triggering, or reviewing GitHub Actions workflows (ci.yml, build-release.yml,
  cleanup-runs.yml), troubleshooting cross-OS CI test failures, cutting a v* release tag, configuring release assets/SHA-256
  checksums, or updating PR changelog label categories (.github、workflows、CI、CD、GitHub Actions、发布流水线、发版).
---

# BoviniShell GitHub Actions Workflows 与自动化发布规范 (`.github/`)

BoviniShell 的自动化质量门禁与多平台发版由 `.github/` 下的 **3 条 GitHub Actions 流水线** 与 **1 份自动更新日志配置** 协同驱动，覆盖 `macOS`、`Windows`、`Ubuntu` 三大平台及 `OpenJDK 21 (Temurin)` 运行时。

查看每条流水线的精确步骤拆解、发版资产命名矩阵、失败排查剧本与 PR 标签映射，按需阅读：
- [Workflows 矩阵参数、发版资产清单与排障手册](./references/workflows-and-release-spec.md)

---

## 1. `.github/` 文件拓扑总览

| 文件 | 名称 | 触发条件 | 运行环境与权限 | 核心职责 |
| :--- | :--- | :--- | :--- | :--- |
| `.github/workflows/ci.yml` | `CI (Build & Unit Tests)` | `push` / `pull_request`（`main`, `master`, `Swing-JediTerm`）、`workflow_dispatch` | 3 OS 矩阵 (`macos-latest`, `ubuntu-latest`, `windows-latest`)，默认只读权限 | 全量无头编译与单元测试 + 失败自动解析 Surefire XML / Dump 并上传诊断产物 |
| `.github/workflows/build-release.yml` | `Build & Release` | `push.tags: "v*"`、`workflow_dispatch`（可选 `release_version`） | 3 OS 矩阵，`permissions: contents: write` | 版本号同步 `pom.xml` → 构建 Fat JAR → 打包 macOS `.dmg` / Windows `.exe` / Linux `.deb`&`.rpm` + `.sha256` → 发布 GitHub Release |
| `.github/workflows/cleanup-runs.yml` | `Cleanup Old Workflow Runs` | 定时 `cron: '0 0 * * *'`（每日 UTC 00:00）、`workflow_dispatch` | `ubuntu-latest`，`actions: write`, `contents: read` | 通过 `Mattraks/delete-workflow-runs@v2` 清理 7 天前历史运行记录（每条 workflow 至少保留最近 3 次） |
| `.github/release.yml` | Changelog Categories | 由 `softprops/action-gh-release@v2` (`generate_release_notes: true`) 自动读取 | — | 按 PR 标签自动归类 Release Notes（新增功能/问题修复/安全与依赖/性能重构/其他变更）并排除无效标签 |

---

## 2. CI 质量门禁规范 (`ci.yml`)

1. **并发防堆积**：
   - `concurrency.group: ci-${{ github.workflow }}-${{ github.ref }}`，`cancel-in-progress: true`，同一分支新推送自动取消旧运行。
2. **三平台矩阵与容错**：
   - `fail-fast: false` 确保任一平台失败不会中断其余两平台测试反馈。
   - 统一使用 `actions/setup-java@v5`（`java-version: '21'`、`distribution: 'temurin'`、`cache: 'maven'`）。
3. **无头测试执行契约（必须保持一致）**：
   ```bash
   chmod +x ./mvnw
   ./mvnw test -B -Dbovinishell.test.mode=true -Djava.awt.headless=true
   ```
   - GitHub Actions 自动注入环境变量 `CI=true`，触发 `pom.xml` 关闭 `aliyun-local-mirror`，直接从海外 Maven Central 拉取依赖，避免阿里云镜像超时。
   - `maven-surefire-plugin` 自动挂载 `CiTestLifecycleGuardExtension`（JUnit 5 SPI），防止 Windows/Linux 下异步写盘阻塞 `@TempDir` 回收。
4. **失败诊断自动化**：
   - 仅在 `if: failure()` 执行：打印 `target/surefire-reports/*.dump*` 末尾 120 行 + 内嵌 `python3` 脚本解析全部含失败/错误的 `TEST-*.xml` 打印前 40 行堆栈，并上传 `surefire-reports-${{ matrix.os }}`（`if-no-files-found: ignore`）。

---

## 3. 多平台发版流水线契约 (`build-release.yml`)

### 3.1 版本号解析与回写优先级
1. **Git Tag 触发 (`v*`)**：去除前缀 `v` 得到 `APP_VERSION`（例：`v1.2.0` → `1.2.0`）。
2. **手动触发 (`workflow_dispatch`)**：优先取 `inputs.release_version`（去 `v`），留空则通过 `./mvnw help:evaluate -Dexpression=project.version -q -DforceStdout` 读取 `pom.xml`。
3. **`jpackage` 版本清洗**：`JPACKAGE_VERSION` 剥离 `-suffix` 并将 `0.` 前缀转为 `1.`，非法格式兜底 `1.0.0`。
4. **同步 `pom.xml`**：构建前运行 `./mvnw versions:set -DnewVersion="${APP_VERSION}" -DgenerateBackupPoms=false -q`，确保 Fat JAR 的 `META-INF/MANIFEST.MF` 中 `Implementation-Version` 与 Release Tag 严格一致。

### 3.2 热更新主包与三平台分发分工
- 所有平台均执行 `./mvnw clean package -DskipTests -B`，并将 `target/BoviniShell-${APP_VERSION}-fat.jar` 复制为固定文件名 **`target/jpackage-input/BoviniShell-fat.jar`** 供 `jpackage` 封装（支撑客户端「方案 B」覆写热更新）。
- **macOS 节点**：构建 `.dmg` + `.dmg.sha256`，**同时独家归档跨平台自动更新核心包 `BoviniShell-${APP_VERSION}-fat.jar` 及 `.sha256`**，并将 `SHA256` 摘要写入 GitHub Release 正文 `body`。
- **Windows 节点**：PowerShell 调用 `jpackage --type exe`（含 `--win-shortcut`、`--win-menu`、`--win-dir-chooser`）生成 `.exe` + `.exe.sha256`。
- **Linux 节点**：安装 `fakeroot rpm`，直接委派执行 `./packing/linux/build-linux-packages.sh "${APP_VERSION}"` 生成 `.deb` / `.rpm` 及 `.sha256`。
- **Prerelease 判定**：`prerelease: ${{ github.ref_type != 'tag' || contains(github.ref_name, '-') }}`——手动触发默认生成 `v<ver>-build.<run_number>` 预发布版；含 `-` 的 Tag（如 `v1.2.0-rc.1`）自动标记为 Prerelease。

---

## 4. 修改 Workflows 与发版操作红线

1. **禁止移除 `fetch-depth: 0` (`build-release.yml`)**：Release Notes 自动生成依赖完整 Git 提交历史。
2. **禁止在 `build-release.yml` 多个 OS 节点重复上传 Fat JAR**：仅保留在 `runner.os == 'macOS'` 分支上传，避免多矩阵并发上传同名资产引发 Release 冲突。
3. **跨平台 Shell 一致性**：`ci.yml` 与 `build-release.yml` 的 Unix/通用步骤显式声明 `shell: bash`（保证 Windows Runner 也使用 Git Bash 执行 `chmod`/`python3` 等命令）；Windows 原生 `jpackage` 阶段使用 `shell: pwsh`。
4. **遵循 PR 标签规范**：合并 PR 前按 `.github/release.yml` 打标（`feat`/`bug`/`security`/`performance`/`ignore-for-release`），确保发版日志自动分类清晰。
5. **发版前本地预检**：
   ```bash
   # 1. 与 ci.yml 完全一致的无头全量测试
   ./mvnw test -B -Dbovinishell.test.mode=true -Djava.awt.headless=true

   # 2. 模拟发版打包命令（验证 Shade Fat JAR 无冲突）
   ./mvnw clean package -DskipTests -B

   # 3. 正式发版（推送 v* 标签触发 build-release.yml）
   git tag v1.0.1 && git push origin v1.0.1
   ```
