---
name: bovinishell-mcp-and-security
description: >-
  Complete embedded MCP HTTP/SSE server (127.0.0.1:1997, Streamable HTTP & SSE, protocol 2024-11-05),
  JSON-RPC 2.0 capability dispatcher, 12 built-in McpToolHandler / Resource / Prompt Guice Multibinder SPIs,
  4-tier McpSecurityPolicy (READ_ONLY, DRAFT_ONLY, GUARDED, AUTO_APPROVE), CommandRiskClassifier,
  DangerousCommandFilter, McpSensitivePathGuard, McpSecretRedactor, and CommandPipeline specification for BoviniShell.
  Use this skill whenever adding or modifying MCP tools/resources/prompts, adjusting MCP server transport or token
  auth, tuning command risk classification or dangerous-command regexes, or reviewing AI gateway security guardrails
  (MCP服务、MCP工具、安全网关、高危命令拦截、McpSecurityGateway、CommandRiskClassifier、DangerousCommandFilter).
---

# BoviniShell 嵌入式 MCP 服务与零信任安全网关规范

BoviniShell 内置完整的 **Model Context Protocol (`2024-11-05`) 服务端与客户端引擎 (`mcp/**`)**，串联底层 **`CommandPipeline` 责任链 (`pipeline/**`)**，为 Claude Code / Cursor / Windsurf / Antigravity 等外部 AI Agent 提供受企业级堡垒机护栏保护的远程运维能力。

> MCP 审计持久化（`mcp.json`）与按天全量日志（`logs/mcp/mcp-yyyy-MM-dd.log`）的存储细节见 `bovinishell-persistence-and-logging` Skill；查看 12 个内置工具清单、4 级策略决策表与 11 类毁灭性命令正则防线，按需阅读：
> - [MCP 12 大内置工具目录、四级审批矩阵与抗绕过防线手册](./references/mcp-tools-and-security-matrix.md)

---

## 1. 嵌入式 MCP 传输层与鉴权契约 (`EmbeddedMcpHttpServer`)

1. **零外部依赖回环绑定**：
   - 基于 JDK 21 原生 `com.sun.net.httpserver.HttpServer` + 虚拟线程执行器构建；
   - **强制仅绑定本地回环地址 `127.0.0.1`**（`DEFAULT_MCP_HOST = "127.0.0.1"`，默认端口 `1997`），**严禁绑定 `0.0.0.0` 暴露至局域网**。
2. **双传输协议同时兼容**：
   - **Streamable HTTP（新版标准）**：`POST /mcp`；
   - **HTTP + SSE（经典标准）**：`GET /sse`（每 `15s` 发送 `: ping\n\n` 保活帧，由 `ReentrantLock` 串行写流）+ `POST /message`。
3. **动态热同步与 Bearer 鉴权**：
   - 订阅 `AppConfigChangedEvent`，在设置页启停或改端口后通过 `syncWithConfig(McpConfig)` 无重启热切换；
   - 所有请求校验随机生成的 Bearer Token（常量时间比对防时序攻击；历史默认占位符 `bs_mcp_default_token_auto_replaced` 在加载配置时自动升级为高熵随机令牌）。

---

## 2. 六道纵深防御安全网关 (`McpSecurityGateway` + `CommandPipeline`)

任何外部 AI 发起的命令执行（`bovini_ssh_exec`、`bovini_terminal_send`）或文件读写（`bovini_sftp_operation`）必须依次穿过以下 6 道防线：

1. **责任链预处理与毁灭性黑名单 (`CommandPipeline` → `DangerousCommandFilter`)**：
   - 经 `VariableInterpolationFilter` 插值后，`DangerousCommandFilter` 硬阻断 **11 类毁灭性指令**（`rm -rf /` 及核心系统目录、`mkfs/wipefs/shred`、`dd` 覆写块设备、Fork 炸弹、`chmod -R 777 /`、`curl/wget | sh` 与 `base64 -d | sh` 管道 RCE、`shutdown/reboot`、`iptables -F / ufw disable`、`DROP DATABASE / FLUSHALL`、`docker system prune -a / kubectl delete ns`），任何策略下均**不可绕过**。
2. **抗绕过静态风险分级 (`CommandRiskClassifier`)**：
   - 引号感知切分复合命令，含嵌套 `$(...)`、反引号、进程替换 `<(...)` 或非 `/dev/null` 文件写入重定向（`>`/`>>`）一律判为 `MUTATING`；
   - 剥离路径前缀与转义（拦截 `/usr/bin/sudo`、`\sudo`、`command`、`eval`、`xargs`、`python/bash/awk` 等 `EXECUTION_WRAPPERS` 及 GNU `sed` 的 `e`/`w` 执行写文件指令）；
   - 对 `git`、`find`、`ip`、`env`、`sed`、`sort` 等两栖命令执行精细子命令/参数白名单校验，同时识别 `tail -f` / `docker logs -f` 等永不退出的流式命令防挂死。
3. **高敏文件路径双生守卫 (`McpSensitivePathGuard`)**：
   - **敏感写入路径**（`/etc/sudoers`、`/etc/passwd`、`/etc/shadow`、`/etc/ssh/`、`/etc/crontab`、`/etc/systemd/system/`、`~/.ssh/` 等）：即使在 `AUTO_APPROVE` 模式下也强制降级为人工弹窗审批；
   - **敏感读取路径**（私钥、`/etc/shadow`、云厂商 AK 凭据、`.env` 密钥文件）：阻断只读模式下的静默窃密外发。
4. **四级安全审批策略 (`McpSecurityPolicy`，默认 `GUARDED`)**：
   - `READ_ONLY`：仅放行 `READ_ONLY` 命令与非敏感读取，拦截一切修改；
   - `DRAFT_ONLY`：修改类命令仅填入终端输入草稿区（不按回车），由工程师核对敲回车；
   - `GUARDED`（默认）：只读自动放行，修改类弹出可视化 `McpApprovalDialog`（支持会话级临时授权租约与写入 Diff 预览）；
   - `AUTO_APPROVE`：常规修改自动放行，但**生产环境会话**（名称匹配 `prod|production|prd|online|生产|线上|核心`）与敏感路径仍强制人工审批。
   - *无头安全兜底*：`GraphicsEnvironment.isHeadless()` 且未注入 `ApprovalCallback` 时绝不阻塞 EDT，自动拒绝未授权修改。
5. **输出凭据脱敏与上下文防爆 (`McpSecretRedactor`)**：
   - 返回大模型前自动将 PEM 私钥块、`AKIA/ASIA`、`sk-*`、`ghp_*`、`glpat-*`、`xoxb-*`、Bearer Token 与明文密码键值替换为 `[REDACTED_BY_BOVINISHELL]`，并按 `maxOutputChars`（默认 `16,384` 字符）安全截断。
6. **双轨联动审计**：在 `120s` 提问轮次窗口内按 `turnId` 聚合写入 `mcp.json`，同时通过 `CorrelationContext` (`traceId` + `turnId`) 向 `mcp-yyyy-MM-dd.log` 写入零截断报文。

---

## 3. 扩展新 MCP 工具 / 资源 / Prompt 的标准步骤

所有能力均通过 Guice `Multibinder` 插件化装配，**严禁在 `McpJsonRpcDispatcher` 内硬编码 `switch` 分支**：

1. 在 `mcp/tools/` 新建类实现 `McpToolHandler`（命名统一前缀 `bovini_<domain>_<action>`，标注 `@Singleton` 与 `@Inject`）：
   - `getSchema()` 返回 `McpToolSchema`（名称、英文清晰描述、JSON Schema 参数定义）；
   - `execute(JsonObject arguments, McpExecutionContext context)`：凡涉及执行命令或写文件**必须先调 `McpSecurityGateway` 校验**，凡返回远端输出**必须经 `McpSecretRedactor.redact(...)` 脱敏**。
2. 在 `core.AppModule` 的 `Multibinder<McpToolHandler>`（或 `McpResourceProvider` / `McpPromptProvider`）追加一行 `addBinding().to(YourNewTool.class)`，`McpCapabilityRegistry` 会自动发现并暴露给 `tools/list`。
3. 在 `src/test/java/com/jgl/bovinishell/mcp/` 补充协议 Schema、审批拦截与脱敏单测。

---

## 4. 验证命令

```bash
# 运行 MCP 协议分发、12 工具集、安全网关抗绕过、审计跳转与日志语法全套单测
./mvnw test -Dtest=McpToolsAndProtocolTest,McpServerAndSecurityTest,McpSecurityHardeningTest,McpAuditPersistenceAndJumpTest,McpOperationFileLoggerTest,McpLogAnalyzerAndSyntaxTest
```
