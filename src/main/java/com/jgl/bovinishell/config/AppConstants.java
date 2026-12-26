package com.jgl.bovinishell.config;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.util.List;

/**
 * 全局应用常量类
 * 集中管理项目中使用的所有硬编码字符串和魔法值，提升代码的可维护性。
 */
public class AppConstants {
    /**
     * 默认的中文 (简体) 语言标识
     */
    public static final String LANG_ZH_CN = "zh_CN";
    /**
     * 默认的英文 (美国) 语言标识
     */
    public static final String LANG_EN_US = "en_US";
    /**
     * resources 目录下的 properties 文件
     */
    public static final String RESOURCE_BUNDLE_NAME = "messages";
    /**
     * 默认的文件夹名称，作为应用的根目录分类
     */
    public static final String DEFAULT_FOLDER = "default";
    /**
     * 默认的项目分类名称。
     *
     * @deprecated 界面已全面统一采用所见即所得的实际项目名称（如 {@link #DEFAULT_FOLDER}）
     */
    @Deprecated
    public static final String DEFAULT_PROJECT_CATEGORY = "默认";
    /**
     * 默认的 Shell 脚本分类名称
     */
    public static final String DEFAULT_SCRIPT_CATEGORY = "默认分类";
    /**
     * SSH 协议默认的连接端口
     */
    public static final int DEFAULT_SSH_PORT = 22;
    /**
     * VNC 远程图形桌面默认端口
     */
    public static final int DEFAULT_VNC_PORT = 5900;
    /**
     * RDP 远程图形桌面默认端口
     */
    public static final int DEFAULT_RDP_PORT = 3389;
    /**
     * 串口调试默认波特率（嵌入式 Linux / MCU UART 常用）
     */
    public static final int DEFAULT_SERIAL_BAUD_RATE = 115200;
    /**
     * 网络交换机 Console 串口标准默认波特率
     */
    public static final int SWITCH_SERIAL_BAUD_RATE = 9600;
    /**
     * 串口标准数据位（8 bits）
     */
    public static final int DEFAULT_SERIAL_DATA_BITS = 8;
    /**
     * 串口硬件 Break 中断信号默认持续时间（毫秒）
     */
    public static final int DEFAULT_SERIAL_BREAK_DURATION_MS = 250;
    /**
     * 网络交换机粘贴防 FIFO 溢出默认行间延时（毫秒）
     */
    public static final int DEFAULT_SWITCH_LINE_DELAY_MS = 35;
    /**
     * SSH 协议默认连接超时时间（秒）
     */
    public static final int DEFAULT_SSH_TIMEOUT_SECONDS = 15;
    /**
     * SSH 协议默认心跳保活周期（秒）
     */
    public static final int DEFAULT_SSH_KEEPALIVE_INTERVAL = 30;
    /**
     * 默认界面字体大小
     */
    public static final int DEFAULT_UI_FONT_SIZE = 13;
    /**
     * 默认终端字体大小
     */
    public static final int DEFAULT_TERMINAL_FONT_SIZE = 13;
    /**
     * 默认终端光标样式
     */
    public static final String DEFAULT_TERMINAL_CURSOR_SHAPE = "BLOCK";
    /**
     * 浅色主题标识
     */
    public static final String THEME_LIGHT = "light";
    /**
     * 深色主题标识
     */
    public static final String THEME_DARK = "dark";
    /**
     * 主窗口默认初始宽度
     */
    public static final int DEFAULT_WINDOW_WIDTH = 1280;
    /**
     * 主窗口默认初始高度
     */
    public static final int DEFAULT_WINDOW_HEIGHT = 1020;
    /**
     * 右侧工具面板（通知 / 同步状态 / 运维剧本编排引擎）默认宽度
     */
    public static final int DEFAULT_RIGHT_PANEL_WIDTH = 260;
    /**
     * 左侧资源管理器默认宽度，严格对标可视化运维剧本编排引擎抽屉卡片同等基准宽度 (260px)
     */
    public static final int DEFAULT_LEFT_PANEL_WIDTH = DEFAULT_RIGHT_PANEL_WIDTH;
    /**
     * 左侧无服务器云端同步抽屉面板默认宽度，严格对标可视化运维剧本编排引擎抽屉卡片同等基准宽度 (260px)
     */
    public static final int DEFAULT_CLOUD_SYNC_PANEL_WIDTH = DEFAULT_RIGHT_PANEL_WIDTH;
    /**
     * 底部工具窗口（命令编辑器）默认高度
     */
    public static final int DEFAULT_BOTTOM_PANEL_HEIGHT = 350;
    /**
     * 主工作区与悬浮卡片标准圆角弧度
     */
    public static final int DEFAULT_CARD_ARC = 12;
    /**
     * 通用控件、按钮、输入框、标签页标准圆角弧度
     */
    public static final int DEFAULT_COMPONENT_ARC = 8;
    /**
     * 微型控件、头像徽标标准圆角弧度
     */
    public static final int DEFAULT_SMALL_ARC = 6;
    /**
     * 顶部工具窗口标题栏与主终端标签页统一基准高度，确保水平分割线对齐
     */
    public static final int DEFAULT_HEADER_HEIGHT = 30;
    /**
     * 顶栏默认高度
     */
    public static final int DEFAULT_TOP_BAR_HEIGHT = 42;
    /**
     * 卡片区域外及卡片间隙的主体背景统一透明度比例 (纯净毛玻璃：100% 纯净透通，0% 额外暗色遮罩)
     */
    public static final float DEFAULT_MAIN_BG_TRANSPARENCY = 1.0f;
    /**
     * 卡片区域外及卡片间隙的主体背景调和蒙层不透明度比例 (0.0f，彻底释放底层 NSVisualEffectView 原始透光感)
     */
    public static final float DEFAULT_MAIN_BG_OPACITY = 1.0f - DEFAULT_MAIN_BG_TRANSPARENCY;
    /**
     * 卡片区域外及卡片间隙的主体背景统一 Alpha 通道值 (0)
     */
    public static final int DEFAULT_MAIN_BG_ALPHA = Math.round(255 * DEFAULT_MAIN_BG_OPACITY);
    /**
     * macOS 底层 NSVisualEffectView 毛玻璃视图的不透明度比例 (AlphaValue)。
     * 设为 0.65d 时，既能保留高品质的物理高斯模糊磨砂质感，
     * 又能让底层桌面壁纸的鲜亮光泽、图案与高光大幅穿透出来，显著增大整体通透感。
     * 设为 1.0d 则为 macOS 默认的全密度深色磨砂遮罩。
     */
    public static final double DEFAULT_MAC_EFFECT_VIEW_ALPHA = 0.65;
    /**
     * macOS 底层毛玻璃材质代码：
     * 7 = NSVisualEffectMaterialSidebar (微信/访达侧边栏材质)
     * 2 = NSVisualEffectMaterialUnderWindowBackground (高透光窗口底层背景材质)
     */
    public static final long DEFAULT_MAC_EFFECT_VIEW_MATERIAL = 7L;
    /**
     * 参考 IDEA 规范的纤细滚动条宽度
     */
    public static final int DEFAULT_SCROLLBAR_WIDTH = 8;
    /**
     * 滚动条滑块最小高度/宽度
     */
    public static final int DEFAULT_SCROLLBAR_MIN_THUMB_SIZE = 24;
    /**
     * 应用数据存放的根目录
     */
    public static final String APP_DATA_DIR = determineAppDataDir();
    /**
     * 应用运行日志存放目录 (真机上的 APP_DATA_DIR/logs)
     */
    public static final String LOG_DIR = APP_DATA_DIR + File.separator + "logs";
    /**
     * MCP 全量操作审计日志存放目录 (真机上的 APP_DATA_DIR/logs/mcp，macOS 下为 ~/Library/Application Support/BoviniShell/logs/mcp)
     */
    public static final String MCP_LOG_DIR = LOG_DIR + File.separator + "mcp";
    /**
     * 默认桌面下载目录名称 (~/Desktop/BoviniShellDownload)
     */
    public static final String DEFAULT_DOWNLOAD_DIR_NAME = "BoviniShellDownload";
    /**
     * 自动更新下载缓存与替换脚本目录 (APP_DATA_DIR/updates)
     */
    public static final String UPDATES_DIR = APP_DATA_DIR + File.separator + "updates";
    /**
     * JDK 25 Project Leyden AOT 缓存目录 (APP_DATA_DIR/cache，外置可写，不破坏 macOS 公证签名)
     */
    public static final String AOT_CACHE_DIR = APP_DATA_DIR + File.separator + "cache";
    /**
     * Project Leyden AOT 缓存主文件名
     */
    public static final String AOT_CACHE_FILENAME = "bovinishell.aot";
    /**
     * Project Leyden AOT 缓存指纹元数据文件名（记录关联版本、JDK 与 JAR SHA-256）
     */
    public static final String AOT_META_FILENAME = "bovinishell.aot.meta";
    /**
     * 启动 AOT 训练模式的 JVM 系统属性名
     */
    public static final String AOT_TRAIN_PROPERTY = "bovinishell.aot.train";
    /**
     * 显式禁用后台 AOT 缓存重建的 JVM 系统属性名
     */
    public static final String AOT_DISABLE_PROPERTY = "bovinishell.aot.disable";
    /**
     * 启动完成后延迟执行后台 AOT 缓存检查/重建的等待秒数（避开首屏与云同步/更新检测高峰）
     */
    public static final int AOT_REBUILD_DELAY_SECONDS = 15;
    /**
     * 本地轻量混合检索 (Local RAG) 堆外向量与倒排索引目录（本机派生缓存，不纳入云同步）
     */
    public static final String RAG_INDEX_DIR = APP_DATA_DIR + File.separator + "rag";
    /**
     * 用户私有运维 Runbook 知识库源文档目录（支持纳入 Git / E2EE 云同步跨设备共享）
     */
    public static final String RUNBOOKS_DIR = APP_DATA_DIR + File.separator + "runbooks";
    /**
     * Local RAG 标量量化稠密向量标准维度
     */
    public static final int DEFAULT_RAG_VECTOR_DIM = 512;
    /**
     * Local RAG 默认检索召回条数
     */
    public static final int DEFAULT_RAG_TOP_K = 5;
    /**
     * 当前应用程序版本号（优先读取 JAR Manifest Implementation-Version，兜底为 1.0.0）
     */
    public static final String APP_VERSION = determineAppVersion();
    /**
     * 官方 GitHub 仓库标识 (owner/repo)
     */
    public static final String GITHUB_REPO = "hhuangjjingccheng/BoviniShell";
    /**
     * GitHub Releases 最新版本查询 REST API 地址
     */
    public static final String GITHUB_LATEST_RELEASE_API = "https://api.github.com/repos/" + GITHUB_REPO + "/releases/latest";
    /**
     * GitHub Releases 网页发布页地址
     */
    public static final String GITHUB_RELEASES_HTML_URL = "https://github.com/" + GITHUB_REPO + "/releases";
    /**
     * SSH 配置相关
     */
    public static final String SSH_CONFIG_DIR = Paths.get(System.getProperty("user.home"), ".ssh").toString();
    /**
     * MCP 服务默认绑定主机地址（严格限制为本地回环地址，杜绝局域网暴露）
     */
    public static final String DEFAULT_MCP_HOST = "127.0.0.1";
    /**
     * MCP 服务默认监听端口
     */
    public static final int DEFAULT_MCP_PORT = 1997;
    /**
     * MCP 命令执行默认超时时间（秒）
     */
    public static final int DEFAULT_MCP_TIMEOUT_SECONDS = 30;
    /**
     * MCP 命令输出最大截断字符数（防止海量日志撑爆大模型上下文）
     */
    public static final int DEFAULT_MCP_MAX_OUTPUT_CHARS = 16384;
    /**
     * MCP 默认安全审批策略（GUARDED：只读自动放行，修改操作人工确认，高危阻断）
     */
    public static final String DEFAULT_MCP_SECURITY_POLICY = "GUARDED";
    /**
     * MCP 最新标准协议版本号（默认协商版本）
     */
    public static final String MCP_PROTOCOL_VERSION = "2025-06-18";
    /**
     * MCP 服务端兼容的全部协议版本列表（按新到旧降序排列）
     */
    public static final List<String> MCP_SUPPORTED_PROTOCOL_VERSIONS = List.of(
            "2025-06-18",
            "2025-03-26",
            "2024-11-05"
    );
    /**
     * MCP 内存与持久化审计日志最大保留条数
     */
    public static final int MCP_AUDIT_LOG_MAX_SIZE = 200;
    /**
     * MCP 调用审计记录持久化文件名 (APP_DATA_DIR/mcp.json)
     */
    public static final String MCP_AUDIT_FILENAME = "mcp.json";
    /**
     * MCP 单次提问（多步工具调用）聚合时间窗口上限（毫秒）：默认 120 秒（2 分钟）。
     * 在窗口内由同一客户端连续发起的多步工具调用自动聚合为一条问答级审计记录，避免刷屏。
     */
    public static final long MCP_AUDIT_TURN_WINDOW_MS = 120_000L;
    /**
     * 云同步默认存储后端标识
     */
    public static final String DEFAULT_CLOUD_SYNC_PROVIDER = "GITHUB_REPO";
    /**
     * 云同步远端加密保险箱默认文件名
     */
    public static final String CLOUD_SYNC_VAULT_FILENAME = "bovinishell-vault.json";
    /**
     * 云同步默认私有 Git 仓库分支名
     */
    public static final String DEFAULT_CLOUD_SYNC_BRANCH = "main";
    /**
     * 云同步默认 WebDAV 远端目录路径
     */
    public static final String DEFAULT_CLOUD_SYNC_WEBDAV_DIR = "/BoviniShell";
    /**
     * 云同步 PBKDF2-HMAC-SHA256 密钥派生迭代次数
     */
    public static final int CLOUD_SYNC_KDF_ITERATIONS = 210_000;
    /**
     * 云同步本地数据变更自动推送防抖延迟（秒）
     */
    public static final int CLOUD_SYNC_DEBOUNCE_SECONDS = 5;
    /**
     * 云同步网络请求超时时间（秒）
     */
    public static final int CLOUD_SYNC_HTTP_TIMEOUT_SECONDS = 15;
    /**
     * 云同步本地安全还原点 ZIP 最大保留份数
     */
    public static final int CLOUD_SYNC_MAX_LOCAL_BACKUPS = 5;
    /**
     * 应用启动后延迟检查云端更新的等待秒数
     */
    public static final int CLOUD_SYNC_STARTUP_DELAY_SECONDS = 4;
    /**
     * 云同步单个私钥文件打包最大字节数上限（128 KB）
     */
    public static final int CLOUD_SYNC_MAX_KEY_FILE_BYTES = 131_072;
    /**
     * 云同步解压载荷最大允许字节数上限（64 MB，防御压缩炸弹）
     */
    public static final int CLOUD_SYNC_MAX_UNCOMPRESSED_BYTES = 67_108_864;
    /**
     * 云同步原生 Git 默认本地检出工作区目录（直接对齐应用配置与数据根目录 APP_DATA_DIR，不再嵌套 git-vault 子目录）
     */
    public static final String DEFAULT_GIT_LOCAL_REPO_DIR = APP_DATA_DIR;
    /**
     * 云同步原生 Git 默认提交信息模板（支持 {rev}, {deviceName}, {date} 变量）
     */
    public static final String DEFAULT_GIT_COMMIT_MESSAGE_TEMPLATE = "chore(sync): update BoviniShell vault rev #{rev} ({deviceName})";
    /**
     * 云同步原生 Git 进程执行命令超时时间（秒）
     */
    public static final int CLOUD_SYNC_GIT_TIMEOUT_SECONDS = 15;
    /**
     * 会话全景录像 (.cast) 默认存放目录 (APP_DATA_DIR/recordings)
     */
    public static final String RECORDINGS_DIR = APP_DATA_DIR + File.separator + "recordings";
    /**
     * 终端堆外内存映射回滚缓冲缓存目录 (APP_DATA_DIR/scrollback-cache)
     */
    public static final String SCROLLBACK_CACHE_DIR = APP_DATA_DIR + File.separator + "scrollback-cache";
    /**
     * 自动化运维剧本持久化文件名
     */
    public static final String PLAYBOOKS_FILENAME = "playbooks.json";
    /**
     * 终端 MMAP 回滚缓冲区默认容量上限（MB）
     */
    public static final int DEFAULT_MMAP_SCROLLBACK_MB = 8;
    /**
     * 终端 MMAP 回滚缓冲区最小容量上限（MB）
     */
    public static final int MIN_MMAP_SCROLLBACK_MB = 4;
    /**
     * 终端 MMAP 回滚缓冲区最大容量上限（MB）
     */
    public static final int MAX_MMAP_SCROLLBACK_MB = 128;
    /**
     * 加密套件标识：国际标准 AES-256-GCM + PBKDF2-HMAC-SHA256
     */
    public static final String CIPHER_SUITE_AES_256_GCM = "AES_256_GCM";
    /**
     * 加密套件标识：国家商用密码标准 SM4-128-GCM + PBKDF2-HMAC-SM3
     */
    public static final String CIPHER_SUITE_GM_SM4_GCM = "GM_SM4_GCM";
    /**
     * PKCS#11 硬件安全密钥 URI 协议前缀
     */
    public static final String PKCS11_URI_PREFIX = "pkcs11://";
    /**
     * 终端实时错误流主动诊断防抖冷却毫秒数
     */
    public static final long DEFAULT_AI_DIAGNOSTIC_COOLDOWN_MS = 8_000L;
    /**
     * 运维剧本多主机虚拟线程并发度上限默认值
     */
    public static final int DEFAULT_PLAYBOOK_MAX_CONCURRENCY = 8;
    /**
     * 运维剧本单步默认超时时间（秒）
     */
    public static final int DEFAULT_PLAYBOOK_STEP_TIMEOUT_SECONDS = 30;
    /**
     * 容器直连默认交互式 Shell 路径
     */
    public static final String DEFAULT_CONTAINER_SHELL = "/bin/sh";
    /**
     * 第三方开源许可证声明完整文本 (从 resources/THIRD_PARTY_LICENSES.txt 加载)
     */
    public static final String THIRD_PARTY_LICENSES = loadThirdPartyLicenses();

    /**
     * 构造一个新的 AppConstants 实例。
     */
    private AppConstants() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }

    /**
     * 从类路径资源中加载第三方开源许可证声明文本
     */
    private static String loadThirdPartyLicenses() {
        try (InputStream is = AppConstants.class.getResourceAsStream("/THIRD_PARTY_LICENSES.txt")) {
            if (is != null) {
                return new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            // 降级兜底提示，引导阶段避免触发 Logback 循环初始化
        }
        return "BoviniShell NOTICES and Third-Party Licenses\n\n(未能加载许可证声明文件)";
    }

    /**
     * 根据不同的操作系统，决定合适的数据存储目录。
     * <p>
     * Mac 路径: ~/Library/Application Support/BoviniShell
     * <p>
     * Windows/Linux 路径: ~/.bovinishell
     */
    private static String determineAppDataDir() {
        String os = System.getProperty("os.name", "").toLowerCase();
        String userHome = System.getProperty("user.home");
        if (os.contains("mac")) {
            return Paths.get(userHome, "Library", "Application Support", "BoviniShell").toString();
        } else {
            return Paths.get(userHome, ".bovinishell").toString();
        }
    }

    /**
     * 解析当前应用程序版本号：
     * 1. 支持通过系统属性 -Dbovinishell.app.version 显式指定（便于测试或定制）；
     * 2. 读取打包后 META-INF/MANIFEST.MF 中的 Implementation-Version；
     * 3. 兜底返回 1.0.0。
     */
    private static String determineAppVersion() {
        String propVer = System.getProperty("bovinishell.app.version");
        if (propVer != null && !propVer.isBlank()) {
            return propVer.trim();
        }
        try {
            Package pkg = AppConstants.class.getPackage();
            if (pkg != null && pkg.getImplementationVersion() != null && !pkg.getImplementationVersion().isBlank()) {
                return pkg.getImplementationVersion().trim();
            }
        } catch (Exception e) {
            // 降级兜底默认版本号 1.0.0
        }
        return "1.0.0";
    }

    /**
     * 类加载阶段一次性探测主线程调用栈是否处于 JUnit / Surefire 测试运行器中，
     * 避免运行时在 EDT 线程频繁调用高开销的 {@link Thread#getAllStackTraces()} 引发全局线程栈快照卡顿。
     */
    private static final boolean STACK_IS_UNIT_TEST = detectUnitTestFromMainThreadStack();

    private static boolean detectUnitTestFromMainThreadStack() {
        if (System.getProperty("surefire.test.class.path") != null || System.getProperty("surefire.real.class.path") != null) {
            return true;
        }
        try {
            for (Thread t : Thread.getAllStackTraces().keySet()) {
                if ("main".equalsIgnoreCase(t.getName())) {
                    for (StackTraceElement ste : t.getStackTrace()) {
                        String cls = ste.getClassName();
                        if (cls.startsWith("org.junit.") ||
                                cls.startsWith("com.intellij.rt.junit.") ||
                                cls.startsWith("org.apache.maven.surefire.") ||
                                cls.startsWith("org.eclipse.jdt.internal.junit.")) {
                            return true;
                        }
                    }
                }
            }
        } catch (Throwable t) {
            // 安全忽略并降级为 false
        }
        return false;
    }

    /**
     * 判断当前 JVM 进程是否处于自动化测试环境（如 Maven Surefire 或 IDE JUnit 测试运行器）。
     * <p>
     * 判定策略：
     * 1. 检查测试标志系统属性（如 bovinishell.test.mode）；
     * 2. 检查 Maven Surefire 专属类路径属性（surefire.test.class.path / surefire.real.class.path）；
     * 3. 检查类初始化阶段缓存的主线程调用栈测试运行器特征（{@link #STACK_IS_UNIT_TEST}）。
     * <p>
     * 该机制用于支撑选项 B 的“单测沙箱绝对隔离”保障：在单测执行阶段杜绝向工程源码资源目录意外落盘。
     */
    public static boolean isUnitTestEnvironment() {
        if ("true".equalsIgnoreCase(System.getProperty("bovinishell.test.mode"))) {
            return true;
        }
        if (System.getProperty("surefire.test.class.path") != null || System.getProperty("surefire.real.class.path") != null) {
            return true;
        }
        return STACK_IS_UNIT_TEST;
    }
}
