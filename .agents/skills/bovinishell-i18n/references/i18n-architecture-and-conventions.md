# BoviniShell 国际化架构细节、命名规范与排障手册

本文档补充 `SKILL.md`，提供中英文切换涉及的全部源码文件索引、词条命名空间约定、完整流转时序及高频问题排障方案。

---

## 1. 涉及源码与脚本全量清单

| 文件 | 职责 |
| :--- | :--- |
| `src/main/java/com/jgl/bovinishell/utils/I18nUtils.java` | 全局国际化工具类：`NO_FALLBACK_CONTROL` 防劫持、`ReentrantLock` 线程安全切换、双格式参数替换（`MessageFormat` / `String.format`）、`!key!` 缺键提示、`isEnglish()` |
| `src/main/java/com/jgl/bovinishell/utils/MergedResourceBundle.java` | 代理包装 `ResourceBundle`，预留多源/插件资源包合并扩展点；缺键时按契约返回 `null` 交父类抛 `MissingResourceException` |
| `src/main/java/com/jgl/bovinishell/config/I18nKeys.java` | 编译期强类型常量接口（由脚本自动生成，严禁手改） |
| `src/main/java/com/jgl/bovinishell/config/AppConstants.java` | 定义 `LANG_ZH_CN = "zh_CN"`、`LANG_EN_US = "en_US"`、`RESOURCE_BUNDLE_NAME = "messages"` |
| `src/main/java/com/jgl/bovinishell/config/AppConfig.java` | 持久化字段 `private String language = AppConstants.LANG_ZH_CN;` |
| `src/main/resources/messages.properties` | 英文默认基准资源包（UTF-8，981 条） |
| `src/main/resources/messages_zh_CN.properties` | 简体中文资源包（UTF-8，981 条，与英文包 1:1 对齐） |
| `sh/generate_i18n_keys.sh` | Plan C 自动脚本：扫描 `messages.properties` 生成排序后的 `I18nKeys.java` |
| `src/main/java/com/jgl/bovinishell/BoviniShellLauncher.java` | 启动最早阶段读取 `AppConfig.getLanguage()` 并调用 `I18nUtils.setLocale(...)` |
| `src/main/java/com/jgl/bovinishell/ui/dialog/SettingsDialog.java` | 提供 `langSelectBtn`（`简体中文` / `English`）、`saveSettings()` 更新 Locale、`SettingsSaveResult.restartNeeded()` 与 `promptRestart()` |
| `src/main/java/com/jgl/bovinishell/core/AppLifecycleManager.java` | 保存活跃会话快照、关闭终端并跨平台重启 JVM（自动区分 Fat JAR 与 classpath，支持 `setExitOnRestart(false)` 单测模式） |
| `src/main/java/com/jgl/bovinishell/config/AppIcons.java` | `IconCategory.getLabel()` 与 `AppIcons.getDisplayLabel()` 通过 `I18nUtils.isEnglish()` 返回中/英文图标名称 |
| `src/test/java/com/jgl/bovinishell/config/I18nSwitchAndRestartTest.java` | 覆盖英文防劫持（`en_US`/`en`/`en_GB`/`reload`）、中文切换、主题热生效 vs 语言重启、重启测试安全及英文版 `SettingsDialog` 渲染 |

---

## 2. 端到端切换时序图

```text
[冷启动]
BoviniShellLauncher.main()
  ├─ ConfigRepository.loadConfig() -> language ("zh_CN" | "en_US")
  ├─ I18nUtils.setLocale(Locale.of(...))
  │    └─ I18N_LOCK -> currentLocale + Locale.setDefault + clearCache + loadBaseBundle(NO_FALLBACK_CONTROL)
  └─ 启动 MainWindow（全部 74 个 UI/业务类通过 I18nUtils.getString(I18nKeys.*) 渲染）

[运行期切换语言]
SettingsDialog（外观 -> 显示语言）
  ├─ 用户选择 "English" / "简体中文" 并点击「应用」或「确定」
  ├─ saveSettings():
  │    ├─ 比较 newLang 与 currentRunningLang (I18nUtils.isEnglish()) -> langChanged
  │    ├─ 写入 AppConfig 并原子落盘 app_config.json
  │    ├─ if (langChanged) I18nUtils.setLocale(targetLocale)  // 立刻切换弹窗语言
  │    └─ return SettingsSaveResult(themeChanged, langChanged)
  ├─ res.restartNeeded() == langChanged == true -> promptRestart()（已用新语言显示）
  └─ 用户点击「立即重启 / Restart Now」
       └─ AppLifecycleManager.restartApplication()
            ├─ prepareForShutdownAndSaveSnapshots()（保存活跃会话 + 关闭终端）
            ├─ ProcessBuilder 启动新 JVM (-jar 或 -cp)
            └─ System.exit(0)
```

---

## 3. 词条 Key 命名空间约定

按功能模块使用 `小写蛇形 + 点号分段` 命名，新增词条须归入对应前缀（当前 Top 20 命名空间）：

| 命名空间前缀 | 覆盖模块 | 示例 Key |
| :--- | :--- | :--- |
| `settings.*` | 系统设置中心全部页签、重启提示、主题包导入 | `settings.dialog.title`, `settings.restart.now` |
| `cloud_sync.*` | 端到端加密云同步与 Git 工作台 | `cloud_sync.nav.title` |
| `sftp.*` | SFTP 双栏浏览、权限、传输队列、在线编辑器 | `sftp.confirm_delete_items` |
| `index.*` | 主窗口标签页、欢迎页、状态栏 | `index.tab.connecting` |
| `mcp.*` | 嵌入式 MCP 服务、安全审批、监控审计 | `mcp.nav.title` |
| `keymap.*` | 快捷键配置与冲突提示 | `keymap.search.hint` |
| `import_export.*` | 配置导入导出与备份迁移 | `import_export.btn.export_all_zip` |
| `rag.*` / `playbook.*` / `serial.*` / `desktop.*` | 本地 RAG 知识库、自动化剧本、串口调试、VNC/RDP | `rag.search.placeholder` |
| `cmd.*` / `key.*` / `port_forward.*` / `server.*` | 命令编辑器、SSH 密钥、端口转发、服务器巡检 | `cmd.editor.add_cr` |
| `error.*` / `notification.*` / `sys.*` / `terminal.*` / `common.*` | 异常、通知、系统信息、终端与通用按钮（确定/取消/删除/重命名） | `common.cancel`, `common.ok` |

---

## 4. 常见国际化问题排障指南

| 现象 | 根因 | 修复方式 |
| :--- | :--- | :--- |
| 中文系统切英文后界面仍显示中文 | 绕过 `I18nUtils` 直接调用了无 `Control` 参数的 `ResourceBundle.getBundle(...)` | 统一通过 `I18nUtils.getString(...)` 读取，保持 `NO_FALLBACK_CONTROL` 生效 |
| 界面出现 `!xxx.yyy!` 文案 | `messages.properties` 或 `messages_zh_CN.properties` 漏写该 key，或仅改了其中一个文件 | 补齐双语文件并运行 `sh sh/generate_i18n_keys.sh` + 键名一致性校验脚本 |
| 英文提示中 `{0}` 原样输出未替换 | 英文词条里写了单个单引号（如 `'{0}'` 或 `don't`），触发 `MessageFormat` 转义吞字符 | 将单引号双写为 `''`（例：`''{0}''`、`don''t`） |
| 修改了 `messages.properties` 但代码找不到 `I18nKeys.XXX` | 尚未重新生成 `I18nKeys.java` | 在项目根目录执行 `sh sh/generate_i18n_keys.sh` |
| 仅切换了深浅主题却弹出重启提示 | 错误修改了 `SettingsSaveResult.restartNeeded()` 返回值 | 保持 `restartNeeded()` 仅返回 `langChanged`（主题已支持实时热生效） |
| 某单测通过后，后续 UI 测试全部因中英文断言失败 | 单测调用 `I18nUtils.setLocale(Locale.of("en", "US"))` 后未在 `@AfterEach` 恢复中文 | 在 `@AfterEach` 显式调用 `I18nUtils.setLocale(Locale.of("zh", "CN"))` |
