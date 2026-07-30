# BoviniShell 重构回归测试清单

> 覆盖 Phase 1–3 全部改动，按功能模块分组。
> 生成日期：2026-07-30

---

## 一、SSH 终端核心（优先级 P0）

| # | 测试项 | 操作步骤 | 预期结果 | 涉及改动 |
|---|--------|----------|----------|----------|
| 1.1 | 新建 SSH 连接 | 点击"新建会话"→ 填写 IP/用户名/密码 → 保存并连接 | 终端 Tab 出现，显示远程 Shell 提示符 | TerminalSessionManager 拆分 |
| 1.2 | 连接失败提示 | 填写错误 IP 或错误密码 → 连接 | 显示错误面板（含失败原因），不崩溃 | TerminalSessionManager.showConnectionError |
| 1.3 | 断开连接 | 在远端执行 `exit` 或关闭服务器 | 终端显示"连接断开"横幅 + 通知弹窗 | TerminalAreaController I18n |
| 1.4 | 重连 | 断开后点击底部栏闪电图标 | 后台线程重建连接，终端恢复可用 | TerminalReconnectHandler |
| 1.5 | 手动断开 | 点击底部栏闪电图标（已连接状态） | 连接断开，图标变红，按钮状态更新 | TerminalBottomBar.updateButtonState |
| 1.6 | 多 Tab 切换 | 打开 3+ 个终端 Tab，来回切换 | 各 Tab 内容独立，焦点正确，无画面串扰 | TerminalAreaController 组合模式 |
| 1.7 | 关闭 Tab | 关闭一个终端 Tab | 资源释放（SSH 断开、SFTP 关闭），无内存泄漏 | TerminalSessionManager.registerTabCloseCallback |
| 1.8 | 文件夹隔离 | 在两个不同文件夹各开一个终端，切换文件夹 | 各文件夹只显示自己的 Tab | TerminalSessionManager.switchFolder |
| 1.9 | 私钥认证 | 配置私钥路径 → 连接 | 免密登录成功 | SshService（无改动，确认不受影响） |
| 1.10 | TOFU 密钥验证 | 首次连接一台新服务器 | 连接成功，known_hosts.properties 生成指纹记录 | TofuServerKeyVerifier |
| 1.11 | TOFU 密钥变更 | 连接后模拟服务器密钥变更（重装 SSH）→ 再次连接 | 连接被拒绝，日志输出 HOST KEY CHANGED 告警 | TofuServerKeyVerifier |

---

## 二、终端交互（优先级 P0）

| # | 测试项 | 操作步骤 | 预期结果 | 涉及改动 |
|---|--------|----------|----------|----------|
| 2.1 | 底部栏命令发送 | 在底部输入框输入 `ls -la` → 回车 | 命令在终端执行，输入框清空 | TerminalBottomBar |
| 2.2 | 发送后不清空 | 选项菜单 → 取消勾选"发送后清空" → 发送命令 | 命令执行后输入框保留内容 | TerminalBottomBar I18n |
| 2.3 | 历史命令 | 发送几条命令后点击历史按钮 | 历史覆盖层弹出，显示命令列表 | TerminalHistoryOverlay |
| 2.4 | 历史搜索 | 在历史覆盖层搜索框输入关键字 | 列表实时过滤 | TerminalHistoryOverlay |
| 2.5 | 历史键盘导航 | 在输入框按上/下箭头 | 循环浏览历史命令 | TerminalHistoryOverlay.navigateUp/Down |
| 2.6 | 历史删除 | 右键历史条目 → 删除 | 条目移除，持久化更新 | TerminalHistoryOverlay I18n |
| 2.7 | 终端搜索 | 点击搜索按钮 → 输入关键字 | 搜索覆盖层出现，匹配项高亮 | TerminalSearchOverlay |
| 2.8 | 搜索导航 | 点击上一个/下一个按钮 | 高亮在匹配项间跳转，计数器更新 | TerminalSearchOverlay |
| 2.9 | 双击 Ctrl 聚焦 | 快速双击 Ctrl 键 | 焦点跳转到命令输入框 | TerminalAreaController |
| 2.10 | 点击外部关闭历史 | 打开历史覆盖层 → 点击终端区域 | 历史覆盖层关闭 | TerminalAreaController |
| 2.11 | 中文输入法 | 在终端中使用拼音输入法输入中文 | 中文正确显示，无拼音残留 | JediTerminalWidget IME（确认不受影响） |
| 2.12 | 批量发送命令 | 命令编辑器 → 选择"全部会话" → 发送 | 所有打开的终端同时执行命令 | TerminalAreaController.onSendCommand |

---

## 三、主题切换（优先级 P1）

| # | 测试项 | 操作步骤 | 预期结果 | 涉及改动 |
|---|--------|----------|----------|----------|
| 3.1 | 暗色主题切换 | 设置 → 主题 → 暗色 | 终端背景变深色(43,45,48)，文字变浅色，滚动条同步 | TerminalThemeApplier |
| 3.2 | 亮色主题切换 | 设置 → 主题 → 亮色 | 终端背景变白色，文字变深色 | TerminalThemeApplier |
| 3.3 | 多 Tab 主题同步 | 打开 3 个终端 Tab → 切换主题 | 所有 Tab 同时更新，无遗漏 | updateAllThemes → TerminalThemeApplier |
| 3.4 | 已有内容主题刷新 | 终端有历史输出 → 切换主题 | 已渲染的文字颜色也更新 | TerminalThemeApplier.updateLinesBufferStyle |
| 3.5 | 重连后主题保持 | 切换暗色 → 断开 → 重连 | 重连后终端仍为暗色 | TerminalReconnectHandler + ThemeApplier |

---

## 四、SFTP 文件浏览器（优先级 P1）

| # | 测试项 | 操作步骤 | 预期结果 | 涉及改动 |
|---|--------|----------|----------|----------|
| 4.1 | 打开 SFTP | 双击终端 Tab 或右键 → Open SFTP | 左侧面板切换到 SFTP 视图，显示远端文件列表 | SftpBrowserWidget（确认不受影响） |
| 4.2 | 目录导航 | 双击文件夹进入 → 点击返回上级 | 路径正确切换，文件列表刷新 | SftpBrowserWidget.loadDirectory |
| 4.3 | 新建文件夹 | 右键 → 新建文件夹 → 输入名称 | 文件夹创建成功，列表刷新 | SftpOperationExecutor.createFolder |
| 4.4 | 新建文件 | 右键 → 新建文件 → 输入名称 | 文件创建成功，列表刷新 | SftpOperationExecutor.createFile |
| 4.5 | 重命名 | 右键 → 重命名 → 输入新名称 | 重命名成功，列表刷新 | SftpOperationExecutor.rename |
| 4.6 | 修改权限 | 右键 → 修改权限 → 设置 755 | 权限修改成功 | SftpOperationExecutor.chmod |
| 4.7 | 删除文件 | 右键 → 删除 → 确认 | 文件删除，列表刷新 | SftpContextMenuHandler（确认不受影响） |
| 4.8 | 拖拽上传 | 从 Finder 拖文件到 SFTP 列表 | 文件上传成功，进度显示 | SftpTransferManager（确认不受影响） |
| 4.9 | 下载到桌面 | 选中文件 → 右键 → 下载 | 文件出现在 ~/Desktop/FXDownload | SftpBrowserWidget.downloadSelectedToDesktop |
| 4.10 | 在线编辑 | 双击文本文件 | 编辑器 Tab 打开，修改后保存回远端 | SftpBrowserWidget.requestEdit |
| 4.11 | 关闭终端后 SFTP 清理 | 关闭终端 Tab | SFTP 线程池关闭，关联编辑器 Tab 也关闭 | SftpBrowserWidget.shutdown |

---

## 五、左侧资源管理器（优先级 P1）

| # | 测试项 | 操作步骤 | 预期结果 | 涉及改动 |
|---|--------|----------|----------|----------|
| 5.1 | 会话列表显示 | 切换到 Sessions 视图 | 当前文件夹的会话以树形展示 | ExplorerPanelController |
| 5.2 | 双击连接 | 双击会话条目 | 打开终端 Tab 并连接 | SessionTreeCell |
| 5.3 | 右键菜单 | 右键会话条目 | 显示连接/编辑/重命名/移动/删除菜单 | SessionTreeCell + SessionActionsHelper |
| 5.4 | 重命名会话 | 右键 → 重命名 → 输入新名称 | 名称更新，持久化到 sessions.json | SessionActionsHelper.showRenameDialog |
| 5.5 | 移动会话 | 右键 → 移动 → 选择目标文件夹 | 会话移到新文件夹，原文件夹刷新 | SessionActionsHelper.showMoveDialog |
| 5.6 | 删除会话 | 右键 → 删除 → 确认 | 会话移除，关联终端关闭 | SessionActionsHelper.showDeleteDialog |
| 5.7 | 悬浮编辑按钮 | 鼠标悬停在会话条目上 | 右侧出现编辑图标按钮 | SessionTreeCell |
| 5.8 | 文件夹收放 | 单击文件夹节点 | 展开/折叠子会话 | SessionTreeCell |
| 5.9 | 连接全部 | 右键文件夹节点 → 连接全部 | 该文件夹下所有会话同时连接 | SessionTreeCell |
| 5.10 | 断开后自动切回 | SFTP 视图下断开 SSH | 自动切回 Sessions 视图 | ExplorerPanelController.onSshSessionStatusChanged |

---

## 六、顶部栏 & 文件夹管理（优先级 P1）

| # | 测试项 | 操作步骤 | 预期结果 | 涉及改动 |
|---|--------|----------|----------|----------|
| 6.1 | 文件夹下拉 | 点击左上角项目下拉框 | 显示已打开的文件夹列表 | TopBarController |
| 6.2 | 右键文件夹菜单 | 右键下拉框中的文件夹 | 显示连接/重命名/删除菜单（I18n） | TopBarController I18n |
| 6.3 | 重命名文件夹 | 右键 → 重命名 → 输入新名称 | 文件夹重命名，会话归属更新 | TopBarController I18n |
| 6.4 | 重名检测 | 重命名为已存在的文件夹名 | 提示"文件夹名称已存在" | TopBarController I18n |
| 6.5 | 删除文件夹 | 右键 → 删除 → 确认 | 文件夹移除，会话移至默认文件夹 | TopBarController I18n |
| 6.6 | Tab 右键菜单 | 右键终端 Tab | 显示复制/重连/关闭/关闭其他等菜单 | TerminalSessionManager.setupTabContextMenu |
| 6.7 | 关闭其他 Tab | 右键 → 关闭其他 | 仅保留当前 Tab | TerminalSessionManager |
| 6.8 | 关闭左侧/右侧 | 右键 → 关闭左侧 | 正确关闭对应方向的 Tab | TerminalSessionManager |

---

## 七、命令编辑器（优先级 P2）

| # | 测试项 | 操作步骤 | 预期结果 | 涉及改动 |
|---|--------|----------|----------|----------|
| 7.1 | 打开/关闭 | 点击底部栏箭头按钮 | 命令编辑器面板展开/收起 | TerminalBottomBar toggle |
| 7.2 | 分类滚轮 | 鼠标滚轮在分类 Tab 栏滚动 | 水平滚动流畅 | ScrollUtils.attachHorizontalScroll |
| 7.3 | 发送命令 | 选中命令 → 点击发送 | 命令发送到当前会话终端 | CommandEditorController |
| 7.4 | 发送目标切换 | 切换到"全部会话" → 发送 | 所有终端同时收到命令 | CommandEditorController |

---

## 八、系统信息面板（优先级 P2）

| # | 测试项 | 操作步骤 | 预期结果 | 涉及改动 |
|---|--------|----------|----------|----------|
| 8.1 | 打开详细系统信息 | 系统信息面板 → 点击某台服务器 | 弹窗显示实时 CPU/内存/网络/磁盘 | DetailedSystemInfoController + SystemInfoParser |
| 8.2 | 数据刷新 | 等待 3 秒 | 数据自动刷新，CPU 使用率有变化 | SystemInfoParser 差值计算 |
| 8.3 | 磁盘预警颜色 | 查看使用率 >80% 的磁盘 | 百分比显示为红色加粗 | CSS class disk-usage-critical |
| 8.4 | 关闭弹窗 | 关闭系统信息弹窗 | 定时任务停止，无后台线程泄漏 | DetailedSystemInfoController.stop |
| 8.5 | 重复打开 | 关闭后再次打开同一 IP | 新弹窗正常打开（旧引用已清理） | TerminalSessionManager.systemInfoDialogMap |

---

## 九、国际化 & 主题样式（优先级 P2）

| # | 测试项 | 操作步骤 | 预期结果 | 涉及改动 |
|---|--------|----------|----------|----------|
| 9.1 | 中文界面 | 语言设为中文 | 所有菜单/对话框/通知显示中文 | I18n 补全 |
| 9.2 | 英文界面 | 语言设为 English | 所有菜单/对话框/通知显示英文 | messages.properties |
| 9.3 | 无 !key! 泄漏 | 遍历所有菜单和对话框 | 无 `!xxx.yyy!` 格式的未翻译 key 显示 | I18nKeys 完整性 |
| 9.4 | 圆角裁剪 | 查看终端区域和左侧面板 | 四角圆角正常，无内容溢出 | UiUtils.applyRoundedClip |
| 9.5 | Tab 栏滚轮 | 打开 10+ 个 Tab，滚轮滚动 Tab 栏 | 水平滚动流畅 | ScrollUtils |

---

## 十、安全 & 持久化（优先级 P1）

| # | 测试项 | 操作步骤 | 预期结果 | 涉及改动 |
|---|--------|----------|----------|----------|
| 10.1 | 密码加密存储 | 新建会话（含密码）→ 保存 → 检查 sessions.json | password 字段为 `ENC:xxx` 格式，非明文 | CredentialEncryptor |
| 10.2 | 加密后重连 | 退出应用 → 重新启动 → 连接已有会话 | 密码自动解密，连接成功 | SessionManager.loadSessions decrypt |
| 10.3 | 旧数据兼容 | 使用旧版明文 sessions.json → 启动应用 | 明文密码正常读取，连接成功 | CredentialEncryptor.decrypt 向后兼容 |
| 10.4 | 错误日志发送 | 触发异常 → 点击"发送日志" | 弹出邮箱对话框，发送成功通知 | ExceptionAlertUtils I18n + HTTPS |
| 10.5 | 异常弹窗分类 | 触发网络异常 vs 程序异常 | 弹窗显示对应分类建议和 I18n 文本 | ExceptionCategory + ExceptionDialogController |

---

## 十一、事件总线稳定性（优先级 P2）

| # | 测试项 | 操作步骤 | 预期结果 | 涉及改动 |
|---|--------|----------|----------|----------|
| 11.1 | 长时间运行 | 应用运行 30 分钟，反复开关 Tab | 无内存持续增长（弱引用生效） | EventBusManager WeakReference |
| 11.2 | 快速操作 | 快速连续打开/关闭 5 个终端 | 无事件错乱、无 ConcurrentModificationException | EventBusManager CopyOnWriteArrayList |
| 11.3 | 后台线程事件 | SSH 断开（后台线程触发） | UI 正确更新（Platform.runLater 调度） | EventBusManager ThreadMode.MAIN |

---

## 测试环境建议

- macOS（主要开发平台）+ Windows（IOCP 兼容性）
- 暗色/亮色主题各跑一轮
- 中文/英文语言各跑一轮
- 至少 2 台可 SSH 的 Linux 服务器（测试多 Tab + 文件夹隔离）
- 一台服务器用于测试 TOFU 密钥变更（重装 sshd 或更换 host key）
