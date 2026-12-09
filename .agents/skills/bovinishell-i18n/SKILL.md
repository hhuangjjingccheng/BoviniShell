---
name: bovinishell-i18n
description: >-
  Complete Chinese/English internationalization (i18n) and language switching specification for BoviniShell covering
  I18nUtils (NO_FALLBACK_CONTROL anti-hijacking), MergedResourceBundle, messages.properties (English root) &
  messages_zh_CN.properties (Simplified Chinese) 1:1 parity, compile-time I18nKeys generation (sh/generate_i18n_keys.sh),
  startup locale bootstrap, SettingsDialog language switch + AppLifecycleManager graceful restart, and MessageFormat rules.
  Use this skill whenever adding or editing UI copy, translating features between Chinese and English, modifying
  I18nUtils/I18nKeys/messages*.properties, debugging locale fallback/hijacking issues, or updating language-switch
  restart behavior (中英文切换、国际化、多语言、i18n、语言切换、I18nUtils、I18nKeys、messages.properties).
---

# BoviniShell 中英文切换与国际化（i18n）规范

BoviniShell 采用 **UTF-8 `ResourceBundle`（英文根包 + 简体中文包）+ 强类型自动生成 `I18nKeys`（Plan C）+ 防 JVM 默认 Locale 劫持控制 + 配置持久化与平滑重启** 架构，实现零错拼、零漏译、跨平台一致的中英文双语切换。

查看全部相关类职责、20 大词条命名空间、时序链路与常见故障排查，按需阅读：
- [国际化架构细节、命名规范与排障手册](./references/i18n-architecture-and-conventions.md)

---

## 1. 双语资源包与防劫持核心架构

| 核心要素 | 精确配置 / 实现 | 架构说明 |
| :--- | :--- | :--- |
| 语言常量 (`AppConstants`) | `LANG_ZH_CN = "zh_CN"`（默认）、`LANG_EN_US = "en_US"` | 持久化在 `AppConfig.language`（`app_config.json`） |
| 资源包基名 | `RESOURCE_BUNDLE_NAME = "messages"` | 位于 `src/main/resources/` |
| **英文基准包（根包）** | `src/main/resources/messages.properties` | **所有英文词条直接落根包**（当前 981 条），不额外建 `messages_en_US.properties` |
| **简体中文包** | `src/main/resources/messages_zh_CN.properties` | 与英文根包保持 **100% 1:1 键名对齐**（当前 981 条），纯 UTF-8 编码（Java 21 原生 UTF-8 读取，无需 `\uXXXX` 转义） |
| 强类型键接口 | `com.jgl.bovinishell.config.I18nKeys` | 由 `sh/generate_i18n_keys.sh` 扫描 `messages.properties` 自动生成，**严禁手工修改** |
| 资源访问入口 | `I18nUtils.getString(key[, args...])` / `getMessage(...)` | 内部通过 `ReentrantLock` (`I18N_LOCK`) 保护 `MergedResourceBundle` 缓存 |

### 关键防坑：`NO_FALLBACK_CONTROL` 防中文系统劫持
- 在中文操作系统（JVM 默认 `Locale == zh_CN`）中，标准 `ResourceBundle.getBundle("messages", Locale.of("en", "US"))` 找不到 `messages_en_US` 时会**回退到 JVM 默认 Locale 的 `messages_zh_CN.properties`**，导致切换英文失败（界面仍显示中文）。
- `I18nUtils` 使用 `ResourceBundle.Control.getNoFallbackControl(FORMAT_PROPERTIES)` 彻底禁止 JVM 默认 Locale 回退：当目标为 `en_US` / `Locale.ENGLISH` / `en_GB` 时，直接落到根资源包 `messages.properties`（英文基准），即使运行期 `Locale.setDefault` 被外部改回 `zh_CN` 后执行 `I18nUtils.reload()` 也不会发生中文劫持。

---

## 2. 新增 / 修改双语词条的标准工作流（Plan C）

任何面向用户的按钮、菜单、标题、提示、错误文案均必须走国际化链路，禁止在 UI 代码中直接硬编码中文或英文字符串：

1. **双文件同步增改**：在 `src/main/resources/messages.properties`（英文）与 `src/main/resources/messages_zh_CN.properties`（中文）同步写入完全相同的 key（按模块前缀命名，如 `settings.*`、`sftp.*`、`mcp.*`、`cloud_sync.*`、`common.*`）。
2. **重新生成强类型常量**：
   ```bash
   sh sh/generate_i18n_keys.sh
   ```
   脚本采用双遍扫描原子写入：自动保留既有历史自定义常量名映射（如 `CMDEDITOR_*`、`KEYMANAGER_*`、`FARLEFT_*`），并将新增键名转为全大写 `UPPER_SNAKE_CASE`（例：`button.advanced.settings` → `I18nKeys.BUTTON_ADVANCED_SETTINGS`）排序写入 `I18nKeys.java`，同时自动剔除已从 `messages.properties` 删除的废弃死键。
3. **代码强类型调用**：
   ```java
   label.setText(I18nUtils.getString(I18nKeys.SETTINGS_LABEL_LANGUAGE));
   // 带参数格式化
   String msg = I18nUtils.getString(I18nKeys.TOPBAR_CONFIRM_DELETE_CATEGORY, folderName);
   ```
4. **缺键诊断机制**：若运行时找不到指定 key，`I18nUtils.getString(key)` 返回 `"!" + key + "!"`，便于在界面与测试中一眼定位漏配词条。

---

## 3. 中英文切换与平滑重启全链路

### 3.1 启动阶段冷加载 (`BoviniShellLauncher.main`)
在**任何 AWT/Swing UI、字体与窗体初始化之前**立即完成语言引导：
1. 从 `ConfigRepository` 读取 `AppConfig.getLanguage()`；
2. 若忽略大小写等于 `AppConstants.LANG_EN_US`，构造 `Locale.of("en", "US")`，否则默认 `Locale.of("zh", "CN")`；
3. 调用 `I18nUtils.setLocale(startupLocale)`：在 `I18N_LOCK` 保护下原子更新 `currentLocale`、`Locale.setDefault(locale)`、`ResourceBundle.clearCache()` 并重建 `MergedResourceBundle`。

### 3.2 设置中心切换 (`SettingsDialog`)
- 控件：`外观与行为 > 外观 > 显示语言` 使用 `langSelectBtn = new DropdownSelectButton<>(new String[]{"简体中文", "English"})`（索引 `0` → `zh_CN`，索引 `1` → `en_US`）。
- 保存逻辑（`SettingsDialog.saveSettings`）：
  1. 以当前运行态 `I18nUtils.isEnglish()` 判定是否变更：`langChanged = !newLang.equalsIgnoreCase(currentRunningLang)`；
  2. 写入 `AppConfig` 并原子持久化落盘；
  3. **若 `langChanged == true`，立即调用 `I18nUtils.setLocale(targetLocale)`**——确保紧接着弹出的重启确认弹窗（`promptRestart`）即刻使用切换后的目标语言展示文案；
  4. 返回 `SettingsSaveResult(themeChanged, langChanged)`：**主题切换实时热生效不重启**（`restartNeeded()` 仅返回 `langChanged`），**语言切换触发 `promptRestart`**，提供「立即重启 / Restart Now」与「稍后 / Later」。

### 3.3 平滑重启 (`AppLifecycleManager.restartApplication`)
选择「立即重启」后执行 4 步优雅重启：
1. 调用 `prepareForShutdownAndSaveSnapshots()`：按 `restoreActiveSessions` 配置保存活跃终端会话快照，优雅关闭全部终端连接并销毁 `MainWindow`；
2. 通过 `ProcessHandle.current().info().command()` 定位当前 `java` 可执行路径；
3. 自动判断启动载体：若 `BoviniShellLauncher` 所在 `CodeSource` 为 `.jar` 文件则拼接 `-jar <fat.jar>`，否则 IDE 调试态拼接 `-cp <java.class.path> com.jgl.bovinishell.BoviniShellLauncher`；
4. 启动新 JVM 进程并调用 `System.exit(0)`（单测可通过 `AppLifecycleManager.setExitOnRestart(false)` 安全拦截）。

---

## 4. 编码与翻译红线

1. **`MessageFormat` 单引号必须双写**：`I18nUtils.getString(key, args...)` 检测到 `{0}` / `{1}` / `{2}` 时优先走 `MessageFormat.format`（否则降级 `String.format`）。英文文案中带单引号包裹占位符（如 `delete category ''{0}''`）或缩写（如 `can''t`）时**必须双写单引号 `''`**，否则单引号会被 `MessageFormat` 吞掉并导致 `{0}` 无法替换！
2. **禁止手动编辑 `I18nKeys.java`**：所有常量变更必须修改 `messages.properties` 后通过 `sh sh/generate_i18n_keys.sh` 生成，防止下次运行脚本覆盖丢失。
3. **克制使用 `I18nUtils.isEnglish()`**：仅允许在需要返回内联双语元数据（如 `AppIcons` 的 `labelEn/labelZh`）或长篇结构化说明文档（如 `McpUsageGuideDialog`）时使用；常规 UI 文案必须统一收口至 `.properties` + `I18nKeys`。
4. **测试必须还原 Locale**：任何在单元测试中调用 `I18nUtils.setLocale(Locale.of("en", "US"))` 的用例，**必须在 `@AfterEach` 中恢复为 `Locale.of("zh", "CN")`**（并还原 `AppLifecycleManager.setExitOnRestart(true)`），避免污染同 JVM 后续 UI 测试断言。

---

## 5. 验证与双语一致性检查命令

```bash
# 1. 运行中英文切换、防中文劫持、设置页英文渲染与重启安全自动化测试
./mvnw test -Dtest=I18nSwitchAndRestartTest

# 2. 校验中英文资源包 1:1 键名零差异（only_en 与 only_zh 必须均为 0）
python3 -c '
def keys(p):
    return {l.split("=",1)[0].strip() for l in open(p, encoding="utf-8") if l.strip() and not l.strip().startswith("#") and "=" in l}
en, zh = keys("src/main/resources/messages.properties"), keys("src/main/resources/messages_zh_CN.properties")
print("EN:", len(en), "ZH:", len(zh), "only_en:", sorted(en - zh), "only_zh:", sorted(zh - en))
assert en == zh, "Resource bundle keys out of sync!"
'
```
