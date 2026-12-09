# BoviniShell GitHub 更新协议、自替换脚本模板与排障手册

本文档补充 `SKILL.md`，提供 GitHub Releases 自动更新的端到端时序、全部调试/测试系统属性、生成的跨平台自替换脚本模板与排障指南。

---

## 1. 端到端自动更新时序图

```text
[发版侧: .github/workflows/build-release.yml]
  git push tag v1.2.0
    ├─ mvnw versions:set -DnewVersion=1.2.0  (写入 MANIFEST Implementation-Version)
    ├─ mvnw clean package -> target/BoviniShell-1.2.0-fat.jar
    ├─ jpackage --main-jar BoviniShell-fat.jar (固定名，供热替换)
    └─ GitHub Release 发布资产: BoviniShell-1.2.0-fat.jar + body 含 "SHA256: <64hex>"

[客户端侧: BoviniShellLauncher / AboutSettingsPanel / AutoUpdateService]
  1. 触发检测: 启动 6s 后静默检查 (autoCheckUpdate=true) 或「设置 > 关于」手动点击检查
  2. GET /repos/hhuangjjingccheng/BoviniShell/releases/latest
       └─ parseGitHubReleaseJson() -> 选 100 分 *-fat.jar + 提取 digest/body SHA-256
       └─ VersionComparator.isNewer(remote, AppConstants.APP_VERSION)
  3. 用户点击「立即下载更新」:
       └─ 检查 APP_DATA_DIR/updates/<asset> 是否已有 SHA-256 匹配缓存（有则秒复）
       └─ 否则流式写 <asset>.part (16KB, 80ms 回调进度) -> 校验 SHA-256 -> move 至正式文件
  4. 用户点击「立即重启并更新」并确认:
       ├─ AppLifecycleManager.prepareForShutdownAndSaveSnapshots() (保存会话 + 关终端)
       ├─ resolveCurrentRunningJar() + resolveNativeAppLauncher()
       ├─ 写入并拉起 updates/apply_update.{sh|bat}
       └─ 原 JVM System.exit(0)
  5. 外部脚本等待 1~2s -> 备份 .bak -> mv/move 覆盖原 JAR (失败自动回滚) -> 拉起原生启动器或 java -jar
```

---

## 2. 系统属性与配置覆盖钩子

| 配置 / 系统属性 | 默认值 | 用途 |
| :--- | :--- | :--- |
| `-Dbovinishell.app.version` | `MANIFEST.MF Implementation-Version`（兜底 `1.0.0`） | 覆盖本地当前版本号，便于测试升级触发逻辑 |
| `-Dbovinishell.update.api.url` | `https://api.github.com/repos/hhuangjjingccheng/BoviniShell/releases/latest` | 指向本地 Mock `HttpServer` 或自定义内网镜像接口 |
| `-Dbovinishell.running.jar` | 由 `ProtectionDomain.getCodeSource()` 自动推导 | 强制指定待覆盖的目标 JAR 路径（便于测试脚本生成） |
| `jpackage.app-path`（JVM 自动注入） | `null`（自动探测 `../MacOS/BoviniShell` 或 `../BoviniShell.exe`） | 定位原生 `jpackage` 启动器二进制路径 |
| `AppConfig.autoCheckUpdate` | `true` | 控制冷启动 6 秒后是否自动静默检查更新（在「关于」页与 `SettingsDialog` 持久化） |

---

## 3. 生成的跨平台自替换脚本解剖

### macOS / Linux (`updates/apply_update.sh`)
```sh
#!/bin/sh
sleep 1
cp -f "<curJar>" "<curJar>.bak" 2>/dev/null
if mv -f "<newJar>" "<curJar>"; then
    rm -f "<curJar>.bak"
else
    cp -f "<curJar>.bak" "<curJar>" 2>/dev/null
fi
# 若识别到 jpackage 原生启动器则直接拉起，否则回退 java -jar
nohup "<nativeLauncher 或 javaExec -jar curJar>" >/dev/null 2>&1 &
```
- 路径双引号与反斜杠经 `escapeShDoubleQuotes` 转义，避免含空格路径（如 `Application Support`）断行。

### Windows (`updates/apply_update.bat`)
```bat
@echo off
chcp 65001 >nul
ping 127.0.0.1 -n 2 >nul
copy /Y "<curJar>" "<curJar>.bak" >nul 2>&1
move /Y "<newJar>" "<curJar>" >nul 2>&1
if errorlevel 1 (
    copy /Y "<curJar>.bak" "<curJar>" >nul 2>&1
)
del /F /Q "<curJar>.bak" >nul 2>&1
start "" "<nativeLauncher 或 javaw.exe -jar curJar>"
```
- 使用 `chcp 65001` 兼容中文用户名目录；用 `ping 127.0.0.1 -n 2` 等待原 Windows JVM 彻底释放 JAR 文件锁后再执行 `move /Y`。

---

## 4. 常见更新故障排查指南

| 现象 | 常见根因 | 排查与修复方案 |
| :--- | :--- | :--- |
| 检查更新返回「已是最新」，但 GitHub 上已有 Release | 仅存在 Draft / Prerelease（`/releases/latest` 只返回最新正式版），或当前版本与 Tag 相同 | 确认 GitHub Release 已正式发布且未勾选 Prerelease；核对 Tag 格式 `vX.Y.Z` |
| 升级重启后依然提示发现同一新版本 | 发布构建未执行 `mvnw versions:set` 同步 `pom.xml`，导致新 JAR 的 `Implementation-Version` 仍为旧值 | 检查 `build-release.yml` 版本回写步骤及打包 JAR 的 `META-INF/MANIFEST.MF` |
| 下载完成后报 `SHA-256 完整性校验失败` | 网络劫持/镜像缓存损坏，或 Release `body` 中手工粘贴的 `SHA256:` 与实际 `*-fat.jar` 不匹配 | 确认 `build-release.yml` 自动写入的 `FAT_JAR_SHA256`；清理 `APP_DATA_DIR/updates/` 后重试 |
| 更新后 macOS `.app` 或 Windows 安装版启动失败 | 安装包内 `jpackage` 配置指向了带版本号的 JAR 名而非 `BoviniShell-fat.jar`，或目标安装目录无写权限（如 `/Applications` 权限受限） | 确认安装包遵循 `BoviniShell-fat.jar` 固定名契约；若目录只读，改由「前往 GitHub 发布页 ↗」下载原生 `.dmg`/`.exe` 覆盖安装 |
| 报 `HTTP 403`（GitHub API 限流） | 同出口 IP 未认证请求超过 GitHub 每小时 60 次限额 | 稍后重试或引导用户点击「前往 GitHub 发布页 ↗」直接浏览器下载 |
