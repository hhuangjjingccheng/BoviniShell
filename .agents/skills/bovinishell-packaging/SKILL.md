---
name: bovinishell-packaging
description: >-
  Complete cross-platform desktop packaging specification for BoviniShell covering Maven Shaded Fat JAR,
  JDK 21 jpackage + jlink trimmed runtime installers (macOS .dmg/.pkg, Windows .exe/Inno Setup/MSIX, Linux .deb/.rpm/Flatpak),
  ultra-slim Local-JRE distribution launchers, Apple Hardened Runtime signing & notarization, and hot-update JAR contracts.
  Use this skill whenever building local installers, modifying packing/ scripts or manifests (Info.plist, entitlements.plist,
  setup.iss, AppxManifest.xml, .desktop, Flatpak), adjusting jlink modules or JVM launch flags, signing/notarizing macOS/Windows
  builds, or debugging native packaging failures (打包、安装包、jpackage、jlink、DMG、EXE、MSIX、DEB、RPM、Flatpak、签名公证).
---

# BoviniShell 跨平台原生打包与分发规范 (`packing/`)

BoviniShell 基于 **Maven Shaded Fat JAR** 与 **JDK 21 `jpackage` / `jlink`** 构建全平台安装包，同时提供 **自包含精简运行时（Self-Contained）** 与 **依赖本机 JRE 极简版（Local-JRE，~15 MB）** 两条分发轨道。

本 Skill 作为 `packing/` 目录全部脚本、签名公证配置与跨平台清单的唯一维护指南。查看所有脚本明细、Entitlements / Info.plist 字段、本机 JRE 探测链路与 Windows/Linux 清单细节，按需阅读：
- [全平台打包脚本、清单配置与签名公证手册](./references/platform-packing-details.md)

---

## 1. 双轨打包架构与核心产物总览

所有打包流程均以 `./mvnw clean package -DskipTests` 产出的 `target/BoviniShell-<version>-fat.jar`（主类 `com.jgl.bovinishell.BoviniShellLauncher`）为唯一上游输入：

| 目标平台 | 分发模式 | 入口脚本 / 清单 | 最终产物与输出目录 |
| :--- | :--- | :--- | :--- |
| **macOS** | 自包含精简 JRE (`jpackage + jlink`) | `packing/build-mac-app.sh [pkg\|dmg] [ver]` | `target/pkg/BoviniShell-<ver>.pkg` 或 `.dmg` |
| **macOS** | 极简本机 JRE（~15 MB） | `packing/build-mac-local-jre.sh` + `mac/{Info.plist, launcher.sh}` | `target/dist/mac/BoviniShell-1.0.0-mac-arm64.{zip,dmg}` |
| **macOS** | Hardened Runtime 签名与公证 | `packing/mac/notarize-mac-app.sh` + `mac/entitlements.plist` | 已签名/公证/Stapled 的 `.app` 或 `.dmg` |
| **Windows** | 自包含精简 JRE (`app-image` + Inno Setup) | `packing/build-win-exe.sh`（Git Bash） / `build-win-exe.ps1` + `setup.iss` | `target/pkg/BoviniShell/` + `BoviniShell-1.0.0-setup.exe` |
| **Windows** | Microsoft Store / MSIX 现代包 | `packing/win/build-win-msix.ps1` + `win/AppxManifest.xml` | `target/pkg/BoviniShell-<ver>.msix` + `.sha256` |
| **Windows** | 极简本机 JRE（~14 MB） | `packing/build-win-local-jre.sh` + `win/{BoviniShell.vbs, .bat, setup-local-jre.iss}` | `target/dist/win/BoviniShell-1.0.0-windows-x64.{zip,setup.exe}` |
| **Linux** | 自包含精简 JRE (`.deb` / `.rpm`) | `packing/linux/build-linux-packages.sh [ver]` | `target/pkg/*.{deb,rpm}` + `.sha256` |
| **Linux** | Flatpak / XDG 桌面标准 | `packing/linux/com.jgl.BoviniShell.{yml,desktop,metainfo.xml}` | Flatpak 应用包（`org.freedesktop.Platform 23.08` + `openjdk21`） |

**应用图标资产**统一存放在 `src/main/resources/icon/app/`：
- `bovinishell.icns`（macOS）、`bovinishell.ico`（Windows）、`bovinishell.png`（Linux & MSIX 磁贴）、`bovinishell.svg`（源文件）。

---

## 2. 不可违背的打包工程红线

### 2.1 `jlink` 精简运行时 11 个必需模块
所有启用 `jlink` 瘦身的脚本（`build-mac-app.sh`、`build-win-exe.sh`、`build-linux-packages.sh`）必须锁定以下 11 个 JDK 21 模块，缺一不可：
```text
java.base,java.desktop,java.net.http,jdk.httpserver,java.naming,java.management,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.charsets,jdk.localedata,jdk.unsupported
```
- `java.net.http` / `jdk.httpserver`：AI 诊断、云同步、自动更新与嵌入式 MCP HTTP Server（零外部 HTTP 依赖）；
- `jdk.crypto.ec` / `jdk.crypto.cryptoki`：ECDSA/TLS 与 PKCS#11 硬件安全密钥（YubiKey）；
- `jdk.charsets` / `jdk.localedata`：GBK/CJK 终端编码与国际化；
- `jdk.unsupported`：`sun.misc.Unsafe` / `DirectBufferCleaner` 堆外内存回收。
- 配套 `--jlink-options` 统一为：`--strip-debug --no-header-files --no-man-pages --compress=zip-6`。

### 2.2 自动更新「方案 B」固定 JAR 名称契约
- 客户端自动更新通过校验 SHA-256 并覆盖安装目录下的主 JAR 实现热升级。
- **正式发布包**（CI `build-release.yml`、`build-linux-packages.sh`、`build-win-msix.ps1`、`com.jgl.BoviniShell.yml`）必须先将带版本号的 Fat JAR 拷贝为固定名 **`BoviniShell-fat.jar`** 再传给 `jpackage --main-jar BoviniShell-fat.jar`，确保 `BoviniShell.cfg` 永不随版本号漂移。
- 注意：部分本地脚本目前硬编码了 `BoviniShell.jar`（`build-mac-app.sh`）或 `BoviniShell-1.0.0-fat.jar`（`build-win-exe.*`、`*-local-jre.sh`、`setup*.iss`、`launcher.sh`、`BoviniShell.bat/vbs`），**升级主版本号或调整热更新路径时须同步核对**。

### 2.3 `jpackage` 与 MSIX 版本号规范化规则
- `jpackage` 拒绝 `0.x.y`（macOS/MSI 要求主版本 ≥ 1）及 `-beta.1` 等预发布后缀，必须先规范化：
  ```bash
  JPACKAGE_VERSION=$(echo "${APP_VERSION}" | sed -E 's/-.*$//' | sed -E 's/^0\./1./')
  ```
- Windows MSIX (`AppxManifest.xml`) 强制要求四段式纯数字版本号 `X.Y.Z.0`。

### 2.4 macOS Hardened Runtime 签名与公证红线
- 签名必须附带 `packing/mac/entitlements.plist` 中的 8 项权限，否则 JVM JIT、Pty4J/JNA 堆外映射、`libpty.dylib` / `opensc-pkcs11.dylib` 动态库加载、嵌入式 MCP 监听或 YubiKey 智能卡访问会在公证后崩溃。
- `notarize-mac-app.sh` 自动区分 `.app`（用 `ditto -c -k --keepParent` 打包暂存 zip 提交）与 `.dmg`（直接提交），完成后必须执行 `xcrun stapler staple` + `validate`。

### 2.5 Windows `jpackage` 运行时校验红线
- `jpackage` 默认 `--strip-native-commands` 会移除 `runtime/bin/java.exe`，这是正常行为；校验独立应用完整性应检查 **`runtime/bin/jli.dll`** 与 **`runtime/bin/server/jvm.dll`**（而非 `java.exe`）。

---

## 3. 常用本地打包与验证命令

```bash
# 1. 构建前置 Fat JAR（全平台通用）
./mvnw clean package -DskipTests -B

# 2. macOS：精简自包含 DMG / PKG
./packing/build-mac-app.sh dmg 1.0.0
./packing/build-mac-app.sh pkg 1.0.0

# 3. macOS：本机 JRE 极简分发包（ZIP + DMG）
./packing/build-mac-local-jre.sh

# 4. macOS：签名与 Apple 公证（需配置 Developer ID 与 notarytool keychain profile）
./packing/mac/notarize-mac-app.sh target/pkg/BoviniShell-1.0.0.dmg "$DEVELOPER_ID_APPLICATION" "$NOTARY_KEYCHAIN_PROFILE"

# 5. Linux：构建 .deb / .rpm 及 .sha256（需安装 dpkg-deb / fakeroot / rpmbuild）
./packing/linux/build-linux-packages.sh 1.0.0

# 6. Windows：PowerShell 构建独立 app-image + Inno Setup / MSIX
pwsh -File packing/build-win-exe.ps1
pwsh -File packing/win/build-win-msix.ps1 -AppVersion 1.0.0
```

### 打包产物验收清单
1. 校验 Fat JAR 是否包含正确 `Implementation-Version` 与 6 份合并 SPI（`META-INF/services/*`）。
2. 检查目标安装包对应的 `.sha256` 摘要文件是否生成且与产物匹配。
3. 在干净环境启动安装后的二进制：确认中文 UTF-8 渲染、FlatLaf 原生装饰、本地 Pty4J 终端、SSH Ed25519 连接、嵌入式 MCP 端口监听与设置页「关于」版本号均正常。
