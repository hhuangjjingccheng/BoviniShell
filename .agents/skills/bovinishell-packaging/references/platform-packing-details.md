# BoviniShell 全平台打包脚本、清单配置与签名公证手册

本文档补充 `SKILL.md`，提供 `packing/` 目录下全部 19 个文件的精确职责、启动器 JRE 探测链路、JVM 调优参数及各平台清单关键配置。

---

## 1. `packing/` 全量文件清单

| 路径 | 平台 | 类型 | 核心职责 |
| :--- | :--- | :--- | :--- |
| `packing/build-mac-app.sh` | macOS | 自包含 `jpackage` | 构建 Fat JAR → `jpackage` + `jlink`（11 模块）产出 `.pkg` 或 `.dmg`，注入 Metal/ScreenMenuBar/G1GC 参数 |
| `packing/build-mac-local-jre.sh` | macOS | 极简本机 JRE | 组装 `BoviniShell.app`（无内置 JRE）→ 生成 `target/dist/mac/*-mac-arm64.{zip,dmg}`（含 `/Applications` 软链） |
| `packing/mac/Info.plist` | macOS | Bundle 清单 | `CFBundleIdentifier=com.jgl.bovinishell`、`LSMinimumSystemVersion=11.0`、Retina 高分屏、桌面/下载/文稿隐私说明 |
| `packing/mac/entitlements.plist` | macOS | Hardened Runtime 权限 | 8 项必备权限（见第 2 节） |
| `packing/mac/launcher.sh` | macOS | 本机 JRE 引导脚本 | 6 级 Java 21+ 自动探测 + 低内存 SerialGC JVM 参数 + 未检测到时 `osascript` 弹窗引导下载 Temurin 21 |
| `packing/mac/notarize-mac-app.sh` | macOS | 签名与公证流水线 | `codesign --force --deep --options runtime --timestamp` → `xcrun notarytool submit --wait` → `xcrun stapler staple` |
| `packing/build-win-exe.sh` | Windows | Git Bash / WSL 桥接 | 通过 `powershell.exe` 调 `./mvnw.cmd` + `jpackage --type app-image`（含 11 模块与 `jlink`）+ 校验 `jli.dll`/`jvm.dll` + 可选 Inno Setup |
| `packing/build-win-exe.ps1` | Windows | PowerShell 原生 | 自动检测 `JAVA_HOME` → `mvnw.cmd` → `jpackage --type app-image`（默认 `jdeps` 自动模块探测）+ 可选 Inno Setup |
| `packing/build-win-local-jre.sh` | Windows | 极简本机 JRE | 组装 `target/dist/win/`（Fat JAR + `.bat` + `.vbs` + `.ico`）→ ZIP + 可选 `setup-local-jre.iss` |
| `packing/setup.iss` | Windows | Inno Setup（自包含） | 打包 `target\pkg\BoviniShell\*`，LZMA2 ultra64 固实压缩，产出 `target\pkg\BoviniShell-1.0.0-setup.exe` |
| `packing/win/setup-local-jre.iss` | Windows | Inno Setup（本机 JRE） | 仅打包 Fat JAR + `BoviniShell.vbs/bat` + `.ico`，中英双语向导，快捷方式通过 `wscript.exe` 静默启动 `.vbs` |
| `packing/win/BoviniShell.vbs` | Windows | 静默启动器（无黑框） | 4 级 Java 21+ 探测，`shell.Run ..., 0, False` 无控制台窗口启动；缺失时 `MsgBox` 引导下载 |
| `packing/win/BoviniShell.bat` | Windows | 批处理启动器 | 4 级 Java 21+ 探测，`start "" "%TARGET_JAVA%" ...` 启动（便于排障） |
| `packing/win/build-win-msix.ps1` | Windows | MSIX / 商店打包 | 复用或构建 `jpackage app-image`（主包固定 `BoviniShell-fat.jar`）→ 注入四位版本号至 `AppxManifest.xml` → `makeappx.exe` → 可选 `signtool.exe` SHA256 签名 → `.sha256` |
| `packing/win/AppxManifest.xml` | Windows | MSIX 应用清单 | `Identity Name="JGL.BoviniShell"`、`runFullTrust`、MinWin10 `10.0.17763.0`、注册 `ssh://` 与 `sftp://` 协议处理器 |
| `packing/linux/build-linux-packages.sh` | Linux | `.deb` & `.rpm` 构建 | CI 与本地通用：`mvnw` → 固定 `BoviniShell-fat.jar` → 11 模块 `jlink` → `jpackage --type deb/rpm`（OpenGL 加速）→ `sha256sum` |
| `packing/linux/com.jgl.BoviniShell.desktop` | Linux | XDG Desktop Entry | `Exec=/opt/bovinishell/bin/BoviniShell %U`、`StartupWMClass=BoviniShell`、`MimeType=x-scheme-handler/ssh;x-scheme-handler/sftp;` |
| `packing/linux/com.jgl.BoviniShell.metainfo.xml` | Linux | AppStream 元数据 | Flatpak / 软件商店展示描述、Apache-2.0 许可、`oars-1.1` 分级与发布日志 |
| `packing/linux/com.jgl.BoviniShell.yml` | Linux | Flatpak Manifest | `org.freedesktop.Platform:23.08` + `openjdk21` 扩展，开启 `network`/`ipc`/`x11`/`wayland`/`pulseaudio`/`device=all`/`host`/`~/.ssh:ro` |

---

## 2. macOS Hardened Runtime 8 项必备权限 (`entitlements.plist`)

| Entitlement Key | 作用与关联模块 |
| :--- | :--- |
| `com.apple.security.cs.allow-jit` | JDK 21 HotSpot JIT 即时编译 |
| `com.apple.security.cs.allow-unsigned-executable-memory` | JVM、Pty4J、JNA 与 `MmapScrollbackBuffer` 堆外可执行内存映射 |
| `com.apple.security.cs.disable-library-validation` | 加载 Fat JAR 释放的原生库（`libpty.dylib`、`libjnidispatch.jnilib`、`libjSerialComm.jnilib`）及外部 PKCS#11 驱动（`opensc-pkcs11.dylib`） |
| `com.apple.security.cs.allow-dyld-environment-variables` | 允许终端子进程继承 `DYLD_*` 环境变量 |
| `com.apple.security.network.client` | SSH / SFTP / 云同步 / AI / 自动更新出站网络 |
| `com.apple.security.network.server` | 嵌入式 MCP HTTP Server 本地环回监听 |
| `com.apple.security.smartcard` | PKCS#11 / YubiKey 硬件安全密钥与智能卡认证 |
| `com.apple.security.device.usb` | USB 硬件令牌与串口调试（`jSerialComm`）访问 |

---

## 3. 本机 JRE 模式的 Java 21+ 探测顺序与 JVM 调优参数

### macOS (`packing/mac/launcher.sh`) 6 级探测顺序
1. 应用配置 `app_config.json` 中的自定义 `javaHome`（优先 `~/Library/Application Support/BoviniShell/app_config.json`，回退 `~/.bovinishell/app_config.json`，自动展开 `~` 与 `Contents/Home`）
2. 环境变量 `$JAVA_HOME/bin/java`
3. `/usr/libexec/java_home -v 21+`
4. Homebrew 路径（优先 Apple Silicon `/opt/homebrew/opt/openjdk@21`，次选 `/usr/local/opt/...`）
5. SDKMAN (`~/.sdkman/candidates/java/*`)
6. `/Library/Java/JavaVirtualMachines/*/Contents/Home` → 最终回退 `which java`

### Windows (`BoviniShell.vbs` / `BoviniShell.bat`) 4 级探测顺序
1. `%APPDATA%\BoviniShell\app_config.json`（回退 `%USERPROFILE%\.bovinishell\app_config.json`）中的 `javaHome`（优先 `javaw.exe`）
2. `%JAVA_HOME%\bin\javaw.exe`
3. 扫描 `C:\Program Files\` 下 `Eclipse Adoptium`、`Java`、`Microsoft`、`Amazon Corretto`、`Zulu` 中的 Java 21+ 目录
4. `where.exe javaw.exe`

### 桌面端 JVM 启动参数差异对照
- **Local-JRE 极致低内存配置（`launcher.sh` / `BoviniShell.vbs`）**：
  `-XX:+UseSerialGC -Xms16m(Win:24m) -Xmx512m -XX:MinHeapFreeRatio=15 -XX:MaxHeapFreeRatio=40 -XX:-ShrinkHeapInSteps -Xss384k -XX:CICompilerCount=2`（macOS 附加 `-XX:ReservedCodeCacheSize=48m -Dsun.java2d.metal.cacheSize=16m -Xdock:name=BoviniShell -Dapple.laf.useScreenMenuBar=true`）。
- **macOS `jpackage` 自包含配置（`build-mac-app.sh`）**：
  `-Dfile.encoding=UTF-8 -Dapple.awt.application.appearance=system -Dapple.laf.useScreenMenuBar=true -XX:+UseG1GC -XX:+UseStringDeduplication`。
- **Linux `jpackage` / Flatpak 配置**：
  `-Dfile.encoding=UTF-8 -Dsun.java2d.opengl=true`。
