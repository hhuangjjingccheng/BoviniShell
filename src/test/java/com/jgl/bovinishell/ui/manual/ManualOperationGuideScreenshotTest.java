package com.jgl.bovinishell.ui.manual;

import com.jgl.bovinishell.ai.AiDiagnosticService;
import com.jgl.bovinishell.ai.TerminalErrorMatch;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.config.PortForwardRule;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.monitor.DiskMountInfo;
import com.jgl.bovinishell.core.monitor.ServerInspectionCollector;
import com.jgl.bovinishell.core.monitor.ServerInspectionSnapshot;
import com.jgl.bovinishell.core.monitor.SystemMetrics;
import com.jgl.bovinishell.core.transfer.TransferManager;
import com.jgl.bovinishell.core.transfer.TransferTask;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.mcp.security.McpAuditRecord;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.model.NotificationItem;
import com.jgl.bovinishell.model.TerminalTab;
import com.jgl.bovinishell.netscan.LanScanCoordinator;
import com.jgl.bovinishell.netscan.SubnetDiscoveryService;
import com.jgl.bovinishell.netscan.model.HostScanState;
import com.jgl.bovinishell.playbook.JsonPlaybookRepository;
import com.jgl.bovinishell.playbook.Playbook;
import com.jgl.bovinishell.playbook.PlaybookExecutionEngine;
import com.jgl.bovinishell.playbook.PlaybookStep;
import com.jgl.bovinishell.rag.index.HybridRagQueryEngine;
import com.jgl.bovinishell.rag.model.RagSearchHit;
import com.jgl.bovinishell.recording.SessionCastPlayer;
import com.jgl.bovinishell.repository.CommandRepository;
import com.jgl.bovinishell.repository.KeyRepository;
import com.jgl.bovinishell.repository.ProjectRepository;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.service.SessionHierarchyService;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitBranchInfo;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitChangeStatus;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitCommitRecord;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitFileChange;
import com.jgl.bovinishell.ui.AvatarIcon;
import com.jgl.bovinishell.ui.CommandEditorPanel;
import com.jgl.bovinishell.ui.ExplorerPanel;
import com.jgl.bovinishell.ui.KeyManagerPanel;
import com.jgl.bovinishell.ui.MainWindow;
import com.jgl.bovinishell.ui.McpMonitorPanel;
import com.jgl.bovinishell.ui.NotificationPanel;
import com.jgl.bovinishell.ui.PlaybookPanel;
import com.jgl.bovinishell.ui.SftpPanelWrapper;
import com.jgl.bovinishell.ui.SystemInfoPanel;
import com.jgl.bovinishell.ui.TerminalAreaController;
import com.jgl.bovinishell.ui.TopBarSearchPopup;
import com.jgl.bovinishell.ui.components.DropdownSelectButton;
import com.jgl.bovinishell.ui.components.IpMatrixCanvas;
import com.jgl.bovinishell.ui.components.TiledTerminalPanel;
import com.jgl.bovinishell.ui.dialog.AiDiagnosticDialog;
import com.jgl.bovinishell.ui.dialog.ExceptionDialog;
import com.jgl.bovinishell.ui.dialog.FilePermissionDialog;
import com.jgl.bovinishell.ui.dialog.GitDiffDialog;
import com.jgl.bovinishell.ui.dialog.HostKeyMismatchDialog;
import com.jgl.bovinishell.ui.dialog.LanScannerDialog;
import com.jgl.bovinishell.ui.dialog.McpApprovalDialog;
import com.jgl.bovinishell.ui.dialog.McpUsageGuideDialog;
import com.jgl.bovinishell.ui.dialog.NewSessionDialog;
import com.jgl.bovinishell.ui.dialog.PlaybookStartStepDialog;
import com.jgl.bovinishell.ui.dialog.PortForwardDialog;
import com.jgl.bovinishell.ui.dialog.ServerDetailDialog;
import com.jgl.bovinishell.ui.dialog.SessionReplayDialog;
import com.jgl.bovinishell.ui.dialog.SettingsDialog;
import com.jgl.bovinishell.ui.editor.GutterDiffComputer;
import com.jgl.bovinishell.ui.editor.LineNumberGutter;
import com.jgl.bovinishell.ui.editor.SftpFileEditorPanel;
import com.jgl.bovinishell.ui.rag.KnowledgeBaseSidePanel;
import com.jgl.bovinishell.ui.rag.NewRunbookDialog;
import com.jgl.bovinishell.ui.remotedesktop.RemoteDesktopPanel;
import com.jgl.bovinishell.ui.serial.SerialControlStripPanel;
import com.jgl.bovinishell.ui.sync.CloudSyncSidePanel;
import com.jgl.bovinishell.ui.sync.GitLogPanel;
import com.jgl.bovinishell.ui.transfer.TransferProgressPopup;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * BoviniShell 操作手册全功能验收与自动化截图回归测试套件。
 * <p>
 * 严格对齐 {@code md/功能操作与截图指南.md} 第 1~10 章全部功能点：
 * <ul>
 *   <li>对每个核心窗口/侧边栏/弹窗执行真实组件实例化、业务状态驱动与断言校验；</li>
 *   <li>默认（无论本地非 Headless 还是 Headless CI）均将渲染结果输出至 {@code @TempDir} 沙箱，避免常规 {@code mvn test} 污染 Git 追踪的 {@code md/screenshots/}；</li>
 *   <li>仅在本地非 Headless 环境显式传入 {@code -Dbovinishell.update.screenshots=true} 时，才将 2x Retina 高清真实 Swing 截图写回 {@code md/screenshots/}。</li>
 * </ul>
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DisplayName("操作手册全功能验收与自动化真实 UI 截图测试")
public class ManualOperationGuideScreenshotTest {

    private static final Path MANUAL_MD_PATH = Path.of("md/功能操作与截图指南.md");
    private static final Path MANUAL_SCREENSHOTS_DIR = Path.of("md/screenshots");
    private static final String UPDATE_SCREENSHOTS_PROP = "bovinishell.update.screenshots";
    private static final Pattern MD_IMAGE_LINK_PATTERN = Pattern.compile("!\\[[^\\]]*]\\((screenshots/[^)]+\\.png)\\)");
    private static final int RETINA_SCALE = 2;

    @TempDir
    Path tempDir;

    private static boolean shouldWriteTrackedScreenshots() {
        return !GraphicsEnvironment.isHeadless() && Boolean.getBoolean(UPDATE_SCREENSHOTS_PROP);
    }

    @BeforeAll
    static void initTestEnvironment() throws Exception {
        AppContext.init();
        I18nUtils.setLocale(Locale.of("zh", "CN"));
        if (!GraphicsEnvironment.isHeadless()) {
            SwingUtilities.invokeAndWait(() -> {
                ThemeUtils.initLookAndFeel();
                AppConfig darkCfg = new AppConfig();
                darkCfg.setTheme(AppConstants.THEME_DARK);
                ThemeUtils.switchThemeLive(AppConstants.THEME_DARK, darkCfg);
            });
            if (shouldWriteTrackedScreenshots()) {
                Files.createDirectories(MANUAL_SCREENSHOTS_DIR);
            }
        }
    }

    @AfterEach
    void restoreState() {
        I18nUtils.setLocale(Locale.of("zh", "CN"));
        ThemeUtils.resetThemeOverride();
    }

    private Path resolveOutputDir() throws Exception {
        if (shouldWriteTrackedScreenshots()) {
            Files.createDirectories(MANUAL_SCREENSHOTS_DIR);
            return MANUAL_SCREENSHOTS_DIR;
        }
        Path sandboxOut = tempDir.resolve("screenshots");
        Files.createDirectories(sandboxOut);
        return sandboxOut;
    }

    // ==================== 第 1 章：主界面全景、全局搜索与项目分类 ====================

    @Test
    @Order(1)
    @DisplayName("第 1 章：主工作区全景、顶栏全局搜索与项目分类")
    void testChapter1MainWindowAndGlobalSearch() throws Exception {
        Path outDir = resolveOutputDir();
        if (GraphicsEnvironment.isHeadless()) {
            assertTrue(Files.exists(MANUAL_MD_PATH), "操作手册文件应存在");
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            MainWindow mainWindow = null;
            TopBarSearchPopup searchPopup = null;
            try {
                mainWindow = new MainWindow();
                mainWindow.setSize(1280, 820);
                mainWindow.validate();
                layoutRecursively(mainWindow.getContentPane());

                assertNotNull(mainWindow.getTopBarPanel());
                assertNotNull(mainWindow.getTopBarPanel().getSearchBtn(), "顶栏必须包含全局搜索按钮");
                assertNotNull(mainWindow.getTopBarPanel().getQuickPingBtn(), "顶栏必须包含 Ping Test 雷达按钮");

                // 01: 主界面全景
                renderComponentScreenshot(mainWindow.getContentPane(), 1280, 820,
                        outDir.resolve("01-主界面全景.png"), ThemeUtils.getMainBackgroundColor());

                // 02: 顶栏全局搜索浮窗
                searchPopup = new TopBarSearchPopup(
                        mainWindow,
                        mainWindow.getTopBarPanel().getSearchBtn(),
                        name -> new AvatarIcon(name.substring(0, Math.min(2, name.length())).toUpperCase(Locale.ROOT),
                                new Color(0x35, 0x74, 0xF0))
                );
                searchPopup.pack();
                searchPopup.setSize(480, 420);
                populateDemoSearchPopup(searchPopup);
                searchPopup.validate();
                layoutRecursively(searchPopup.getContentPane());
                renderComponentScreenshot(searchPopup.getContentPane(), 480, 420,
                        outDir.resolve("02-顶栏全局搜索与项目分类.png"), ThemeUtils.getCardBackgroundColor());
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                if (searchPopup != null) {
                    searchPopup.dispose();
                }
                if (mainWindow != null) {
                    mainWindow.dispose();
                }
            }
        });
    }

    // ==================== 第 2 章：全协议会话创建与管理（7 大协议） ====================

    @Test
    @Order(2)
    @DisplayName("第 2 章：SSH / 端口转发 / TOFU / Docker&K8s / 串口 / VNC&RDP / 资源管理器")
    void testChapter2AllProtocolSessionsAndExplorer() throws Exception {
        Path outDir = resolveOutputDir();
        List<SessionConfig> demoSessions = buildDemoSessions();
        assertEquals(7, demoSessions.size(), "演示会话应覆盖全部 7 种连接协议");

        if (GraphicsEnvironment.isHeadless()) {
            // Headless 模式下验证纯面板渲染
            ExplorerPanel explorer = createDemoExplorerPanel(demoSessions);
            renderComponentScreenshot(explorer, 320, 620,
                    outDir.resolve("11-左侧资源管理器.png"), ThemeUtils.getCardBackgroundColor());
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                // 03: 新建会话 - SSH 配置（含密码显隐眼睛按钮、跳板机、端口转发入口）
                SessionConfig sshCfg = demoSessions.get(0);
                NewSessionDialog sshDlg = new NewSessionDialog(null, sshCfg, "生产环境");
                try {
                    sshDlg.setSize(520, 560);
                    renderComponentScreenshot(sshDlg.getContentPane(), 520, 560,
                            outDir.resolve("03-新建会话-SSH配置.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    sshDlg.dispose();
                }

                // 04: SSH 端口转发隧道弹窗 (-L / -R / -D)
                List<PortForwardRule> rules = List.of(
                        new PortForwardRule("MySQL 内网转发", PortForwardRule.ForwardType.LOCAL, "127.0.0.1", 13306, "10.20.1.8", 3306, true),
                        new PortForwardRule("本地 Webhook 暴露", PortForwardRule.ForwardType.REMOTE, "0.0.0.0", 9090, "127.0.0.1", 8080, false),
                        new PortForwardRule("动态 SOCKS5 代理", PortForwardRule.ForwardType.DYNAMIC, "127.0.0.1", 10808, "", 0, true)
                );
                PortForwardDialog pfDlg = new PortForwardDialog(null, rules, null, null);
                try {
                    pfDlg.setSize(720, 480);
                    renderComponentScreenshot(pfDlg.getContentPane(), 720, 480,
                            outDir.resolve("04-SSH端口转发隧道.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    pfDlg.dispose();
                }

                // 05: 主机公钥变更 TOFU 安全警告弹窗
                HostKeyMismatchDialog tofuDlg = new HostKeyMismatchDialog(
                        null,
                        "192.0.2.10:22",
                        "ssh-ed25519",
                        "SHA256:4hM2v9Kb0s9Fw3jP9Qt8Tv6oQ1jD4jU7xF28Bq32pYk",
                        "ssh-ed25519",
                        "SHA256:8xQ3t5Lp1r7Nw6Kc2sD9uHmQ7bF3kV1zT5jR8nW2eU"
                );
                try {
                    tofuDlg.setSize(560, 380);
                    renderComponentScreenshot(tofuDlg.getContentPane(), 560, 380,
                            outDir.resolve("05-主机公钥变更TOFU安全警告.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    tofuDlg.dispose();
                }

                // 06: 新建会话 - Docker / Kubernetes Pod 配置
                SessionConfig k8sCfg = demoSessions.get(3);
                NewSessionDialog k8sDlg = new NewSessionDialog(null, k8sCfg, "云原生集群");
                try {
                    k8sDlg.setSize(520, 460);
                    renderComponentScreenshot(k8sDlg.getContentPane(), 520, 460,
                            outDir.resolve("06-新建会话-DockerK8s自动探测.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    k8sDlg.dispose();
                }

                // 07: 新建会话 - 串口调试 (Serial / COM)
                SessionConfig serialCfg = demoSessions.get(4);
                NewSessionDialog serialDlg = new NewSessionDialog(null, serialCfg, "网络设备");
                try {
                    serialDlg.setSize(520, 560);
                    renderComponentScreenshot(serialDlg.getContentPane(), 520, 560,
                            outDir.resolve("07-新建会话-串口调试.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    serialDlg.dispose();
                }

                // 08: 串口硬件控制条 + 模拟串口控制台输出
                JPanel serialPreview = buildSerialConsoleCompositePanel();
                renderComponentScreenshot(serialPreview, 920, 420,
                        outDir.resolve("08-串口硬件控制条与HEX监视器.png"), ThemeUtils.getCardBackgroundColor());

                // 09: 新建会话 - VNC / RDP 远程图形桌面配置（含伴生 SFTP 与 RDP 共享盘）
                SessionConfig rdpCfg = demoSessions.get(6);
                NewSessionDialog rdpDlg = new NewSessionDialog(null, rdpCfg, "远程桌面");
                try {
                    rdpDlg.setSize(520, 660);
                    renderComponentScreenshot(rdpDlg.getContentPane(), 520, 660,
                            outDir.resolve("09-新建会话-VNCRDP配置.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    rdpDlg.dispose();
                }

                // 10: VNC / RDP 远程图形桌面工作台（受管 RDP 状态卡片 + 伴生 SFTP 与共享盘提示）
                RemoteDesktopPanel desktopPanel = new RemoteDesktopPanel(rdpCfg);
                try {
                    renderComponentScreenshot(desktopPanel, 960, 560,
                            outDir.resolve("10-VNC与RDP远程图形桌面工作台.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    desktopPanel.close();
                }

                // 11: 左侧资源管理器（7 种协议会话树）
                ExplorerPanel explorer = createDemoExplorerPanel(demoSessions);
                renderComponentScreenshot(explorer, 320, 620,
                        outDir.resolve("11-左侧资源管理器.png"), ThemeUtils.getCardBackgroundColor());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    // ==================== 第 3 章：现代终端交互、平铺广播、AI 三擎诊断与录像回放 ====================

    @Test
    @Order(3)
    @DisplayName("第 3 章：终端工作区、平铺分屏、搜索、历史、AI 诊断与会话录像回放")
    void testChapter3TerminalInteractionsAiAndReplay() throws Exception {
        Path outDir = resolveOutputDir();
        // 生成真实 Asciinema v2 .cast 录像文件用于回放器验证
        Path demoCast = tempDir.resolve("prod-inspection-demo.cast");
        String castNdjson = """
                {"version":2,"width":100,"height":28,"timestamp":1765000000,"title":"prod-api-01 巡检录像"}
                [0.15,"o","root@prod-api-01:~# uname -a\\r\\n"]
                [0.35,"o","Linux prod-api-01 5.15.0-119-generic #129-Ubuntu SMP x86_64 GNU/Linux\\r\\n"]
                [0.70,"o","root@prod-api-01:~# uptime\\r\\n"]
                [0.90,"o"," 10:25:12 up 135 days, 7:37, 2 users, load average: 0.42, 0.38, 0.31\\r\\n"]
                [1.30,"o","root@prod-api-01:~# df -h / /data\\r\\n"]
                [1.55,"o","Filesystem      Size  Used Avail Use% Mounted on\\r\\n/dev/vda1        40G   21G   19G  53% /\\r\\n/dev/vdb1       200G  112G   88G  56% /data\\r\\n"]
                """;
        Files.writeString(demoCast, castNdjson, StandardCharsets.UTF_8);

        if (GraphicsEnvironment.isHeadless()) {
            assertTrue(Files.exists(demoCast));
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            MainWindow mainWindow = null;
            try {
                mainWindow = new MainWindow();
                mainWindow.setSize(1280, 800);
                TerminalAreaController tac = mainWindow.getTerminalAreaController();
                assertNotNull(tac);

                // 12: SSH 终端工作区全景（构造含关键字着色的终端演示面板）
                JPanel terminalWorkspace = buildTerminalWorkspaceMock(false, false, false);
                renderComponentScreenshot(terminalWorkspace, 1180, 700,
                        outDir.resolve("12-SSH终端工作区全景.png"), ThemeUtils.getMainBackgroundColor());

                // 13: 多终端平铺分屏与三模式实时广播
                TiledTerminalPanel tiledPanel = new TiledTerminalPanel();
                SessionConfig tileCfg1 = buildDemoSessions().get(0);
                SessionConfig tileCfg2 = buildDemoSessions().get(0);
                tileCfg2.setName("prod-api-02");
                tileCfg2.setHost("192.0.2.11");
                TerminalTab tab1 = new TerminalTab("prod-api-01 (192.0.2.10)", tileCfg1,
                        buildMockTerminalSurface(
                                "root@prod-api-01:~# uptime\n 10:28:01 up 135 days,  7:40,  2 users,  load average: 0.41, 0.39, 0.35\n"
                                        + "root@prod-api-01:~# systemctl is-active nginx\nactive\n"), false);
                TerminalTab tab2 = new TerminalTab("prod-api-02 (192.0.2.11)", tileCfg2,
                        buildMockTerminalSurface(
                                "root@prod-api-02:~# uptime\n 10:28:01 up 135 days,  7:40,  1 user,   load average: 0.28, 0.31, 0.29\n"
                                        + "root@prod-api-02:~# systemctl is-active nginx\nactive\n"), false);
                tiledPanel.arrangeTabs(List.of(tab1, tab2), tab1);
                JPanel tiledContainer = new JPanel(new BorderLayout(0, 6));
                tiledContainer.setBackground(ThemeUtils.getMainBackgroundColor());
                tiledContainer.setBorder(new EmptyBorder(8, 8, 8, 8));
                tiledContainer.add(tiledPanel, BorderLayout.CENTER);
                JLabel broadcastStatus = new JLabel("  ⚡ 广播: 指定项目 (2) · 已同步下发至 [生产环境 / 灰度集群]");
                broadcastStatus.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
                broadcastStatus.setForeground(new Color(0x58, 0x9D, 0xF6));
                broadcastStatus.setBorder(new EmptyBorder(4, 8, 4, 8));
                tiledContainer.add(broadcastStatus, BorderLayout.SOUTH);
                renderComponentScreenshot(tiledContainer, 1180, 640,
                        outDir.resolve("13-多终端平铺分屏与三模式广播.png"), ThemeUtils.getMainBackgroundColor());

                // 14: 终端全文搜索浮层与自动补全
                JPanel searchPreview = buildTerminalWorkspaceMock(true, false, false);
                renderComponentScreenshot(searchPreview, 1120, 620,
                        outDir.resolve("14-终端自动补全与全文搜索.png"), ThemeUtils.getMainBackgroundColor());

                // 15: 历史命令与断线原地一键重连胶囊
                JPanel reconnectPreview = buildTerminalWorkspaceMock(false, true, true);
                renderComponentScreenshot(reconnectPreview, 1120, 620,
                        outDir.resolve("15-历史命令与断线重连.png"), ThemeUtils.getMainBackgroundColor());

                // 16: 终端错误流 AI 三擎根因诊断弹窗
                TerminalErrorMatch match = new TerminalErrorMatch(
                        "JVM_OOM",
                        "JVM 堆内存溢出 (OutOfMemoryError: Java heap space)",
                        "java.lang.OutOfMemoryError: Java heap space\n  at com.example.OrderCache.loadBatch(OrderCache.java:142)",
                        "JVM 老年代持续增长且 Full GC 无法回收，常见于大对象缓存未设上限、批量查询未分页或连接/流资源泄漏。",
                        "JVM heap exhausted due to unbounded cache or memory leak.",
                        "jstat -gcutil <PID> 1000 5 && jmap -histo:live <PID> | head -n 25"
                );
                AiDiagnosticService aiService = AppContext.getService(AiDiagnosticService.class);
                AiDiagnosticDialog aiDlg = new AiDiagnosticDialog(null, match, aiService, cmd -> {
                });
                try {
                    aiDlg.setSize(680, 520);
                    renderComponentScreenshot(aiDlg.getContentPane(), 680, 520,
                            outDir.resolve("16-AI三擎根因诊断.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    aiDlg.dispose();
                }

                // 17: 会话全景录像回放器 (.cast)
                SessionReplayDialog replayDlg = new SessionReplayDialog(null, demoCast);
                try {
                    Field displayField = SessionReplayDialog.class.getDeclaredField("terminalDisplayArea");
                    displayField.setAccessible(true);
                    ((JTextArea) displayField.get(replayDlg)).setText(
                            """
                            root@prod-api-01:~# uname -a
                            Linux prod-api-01 5.15.0-119-generic #129-Ubuntu SMP x86_64 GNU/Linux
                            root@prod-api-01:~# uptime
                             10:25:12 up 135 days, 7:37, 2 users, load average: 0.42, 0.38, 0.31
                            root@prod-api-01:~# df -h / /data
                            Filesystem      Size  Used Avail Use% Mounted on
                            /dev/vda1        40G   21G   19G  53% /
                            /dev/vdb1       200G  112G   88G  56% /data
                            """
                    );
                    Field timeField = SessionReplayDialog.class.getDeclaredField("timeProgressLabel");
                    timeField.setAccessible(true);
                    ((JLabel) timeField.get(replayDlg)).setText("00:02 / 00:02");
                    Field sliderField = SessionReplayDialog.class.getDeclaredField("progressSlider");
                    sliderField.setAccessible(true);
                    ((JSlider) sliderField.get(replayDlg)).setValue(1000);
                    replayDlg.setSize(860, 540);
                    renderComponentScreenshot(replayDlg.getContentPane(), 860, 540,
                            outDir.resolve("17-会话全景录像回放器.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    replayDlg.dispose();
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                if (mainWindow != null) {
                    mainWindow.dispose();
                }
            }
        });
    }

    // ==================== 第 4 章：双栏 SFTP、批量改权限、传输队列与 Gutter Diff 编辑器 ====================

    @Test
    @Order(4)
    @DisplayName("第 4 章：双栏 SFTP、多选批量修改权限、传输队列与在线代码编辑器 Gutter Diff")
    void testChapter4SftpBatchPermissionTransferAndEditor() throws Exception {
        Path outDir = resolveOutputDir();
        Path demoScript = tempDir.resolve("deploy-prod.sh");
        String originalScript = """
                #!/usr/bin/env bash
                set -euo pipefail

                APP_NAME="order-service"
                PORT=8080
                HEAP_OPTS="-Xms2g -Xmx2g"

                echo "Starting ${APP_NAME} on port ${PORT}..."
                java ${HEAP_OPTS} -jar "/opt/app/${APP_NAME}.jar"
                """;
        Files.writeString(demoScript, originalScript, StandardCharsets.UTF_8);

        if (GraphicsEnvironment.isHeadless()) {
            SftpFileEditorPanel editor = new SftpFileEditorPanel(demoScript.toFile(), null);
            assertNotNull(editor);
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                // 18: 底部双栏 SFTP 文件管理面板
                SftpPanelWrapper sftpPanel = new SftpPanelWrapper(null);
                renderComponentScreenshot(sftpPanel, 1120, 420,
                        outDir.resolve("18-SFTP双栏文件管理.png"), ThemeUtils.getCardBackgroundColor());

                // 19: SFTP 多选批量修改权限弹窗 (v1.0.1 多文件清单展示)
                List<FilePermissionDialog.PermissionTarget> batchTargets = List.of(
                        new FilePermissionDialog.PermissionTarget("deploy-prod.sh", 0644, false),
                        new FilePermissionDialog.PermissionTarget("healthcheck.sh", 0644, false),
                        new FilePermissionDialog.PermissionTarget("scripts/", 0755, true)
                );
                FilePermissionDialog permDlg = new FilePermissionDialog(null, batchTargets);
                try {
                    permDlg.setSize(480, 460);
                    renderComponentScreenshot(permDlg.getContentPane(), 480, 460,
                            outDir.resolve("19-SFTP批量修改权限弹窗.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    permDlg.dispose();
                }

                // 20: 底部状态栏文件传输队列浮窗
                TransferManager tm = TransferManager.getInstance();
                TransferTask uploadTask = new TransferTask(
                        "order-service-1.0.1.jar",
                        TransferTask.Type.UPLOAD,
                        "/Users/ops/builds/order-service-1.0.1.jar",
                        "/opt/app/order-service-1.0.1.jar",
                        48L * 1024 * 1024,
                        false
                );
                uploadTask.updateProgress(32L * 1024 * 1024, 48L * 1024 * 1024);
                uploadTask.setStatus(TransferTask.Status.RUNNING);
                TransferTask doneTask = new TransferTask(
                        "nginx-prod.conf",
                        TransferTask.Type.UPLOAD,
                        "/Users/ops/conf/nginx-prod.conf",
                        "/etc/nginx/conf.d/prod.conf",
                        16L * 1024,
                        false
                );
                doneTask.updateProgress(16L * 1024, 16L * 1024);
                doneTask.setStatus(TransferTask.Status.COMPLETED);
                Field taskListField = TransferManager.class.getDeclaredField("taskList");
                taskListField.setAccessible(true);
                @SuppressWarnings("unchecked")
                List<TransferTask> tmTasks = (List<TransferTask>) taskListField.get(tm);
                tmTasks.add(0, doneTask);
                tmTasks.add(0, uploadTask);

                JButton anchor = new JButton();
                TransferProgressPopup popup = new TransferProgressPopup(null, anchor);
                try {
                    popup.rebuildTaskList();
                    renderComponentScreenshot(popup.getContentPane(), 400, 260,
                            outDir.resolve("20-SFTP传输队列浮窗.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    popup.dispose();
                    tmTasks.remove(uploadTask);
                    tmTasks.remove(doneTask);
                }

                // 21: 在线代码编辑器与实时 Gutter Diff
                SftpFileEditorPanel editor = new SftpFileEditorPanel(demoScript.toFile(), null);
                Field baseField = SftpFileEditorPanel.class.getDeclaredField("baseContent");
                baseField.setAccessible(true);
                baseField.set(editor, originalScript);
                Field taField = SftpFileEditorPanel.class.getDeclaredField("textArea");
                taField.setAccessible(true);
                JTextArea ta = (JTextArea) taField.get(editor);
                String editedScript = originalScript
                        .replace("HEAP_OPTS=\"-Xms2g -Xmx2g\"", "HEAP_OPTS=\"-Xms4g -Xmx4g -XX:+UseG1GC\"")
                        .replace("PORT=8080", "PORT=8443\nENABLE_METRICS=true");
                ta.setText(editedScript);
                Field gutterField = SftpFileEditorPanel.class.getDeclaredField("gutter");
                gutterField.setAccessible(true);
                LineNumberGutter gutter = (LineNumberGutter) gutterField.get(editor);
                gutter.setChangeChunks(GutterDiffComputer.computeChunks(originalScript, editedScript));
                renderComponentScreenshot(editor, 960, 480,
                        outDir.resolve("21-在线代码编辑器与GutterDiff.png"), ThemeUtils.getCardBackgroundColor());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    // ==================== 第 5 章：底部命令编辑器（指定项目广播）与 Playbook 断点续跑 ====================

    @Test
    @Order(5)
    @DisplayName("第 5 章：底部命令编辑器与自动化运维剧本（含选择起始步骤弹窗）")
    void testChapter5CommandEditorAndPlaybook() throws Exception {
        Path outDir = resolveOutputDir();
        Playbook demoPlaybook = new Playbook("生产发版前黄金体检剧本", "核验磁盘、服务健康与关键端口");
        demoPlaybook.getSteps().add(new PlaybookStep("检查根分区与数据盘水位", "df -h / /data", "", "Mounted on"));
        demoPlaybook.getSteps().add(new PlaybookStep("核验 Nginx 与后端服务状态", "systemctl is-active nginx && ss -tulnp | grep :8080", "", "active"));
        demoPlaybook.getSteps().add(new PlaybookStep("拉取最近 50 行错误日志", "journalctl -u order-service -n 50 --no-pager", "", ""));
        demoPlaybook.getSteps().add(new PlaybookStep("验证健康检查接口返回 200", "curl -fsS http://127.0.0.1:8080/actuator/health", "", "UP"));

        Path pbFile = tempDir.resolve("manual-playbooks.json");
        JsonPlaybookRepository pbRepo = new JsonPlaybookRepository(pbFile.toFile());
        pbRepo.save(demoPlaybook);

        if (GraphicsEnvironment.isHeadless()) {
            assertEquals(4, demoPlaybook.getSteps().size());
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                // 22: 底部命令编辑器（分类徽标 + 格式化脚本 + 指定项目广播）
                CommandEditorPanel cmdPanel = new CommandEditorPanel(null);
                cmdPanel.getCommandTextArea().setText("""
                        #!/usr/bin/env bash
                        # 批量核验集群节点健康与磁盘水位
                        for svc in nginx docker order-service; do
                            printf "%-15s : %s\\n" "$svc" "$(systemctl is-active "$svc")"
                        done
                        df -h / /data | awk 'NR==1 || $5+0 >= 70'
                        """);
                renderComponentScreenshot(cmdPanel, 1080, 360,
                        outDir.resolve("22-底部命令编辑器与指定项目广播.png"), ThemeUtils.getCardBackgroundColor());

                // 23: 右侧自动化运维剧本面板
                PlaybookPanel playbookPanel = new PlaybookPanel(null, pbRepo, new PlaybookExecutionEngine());
                Field consoleField = PlaybookPanel.class.getDeclaredField("executionConsole");
                consoleField.setAccessible(true);
                JTextArea console = (JTextArea) consoleField.get(playbookPanel);
                console.setText("""
                        [10:30:01] ▶ 正在启动剧本: 生产发版前黄金体检剧本 (从第 1 步开始，共 4 个步骤)
                        [10:30:01] ✓ [1/4] 检查根分区与数据盘水位 (142ms)
                        [10:30:02] ✓ [2/4] 核验 Nginx 与后端服务状态 (98ms)
                        [10:30:02] ✓ [3/4] 拉取最近 50 行错误日志 (186ms)
                        [10:30:03] ✓ [4/4] 验证健康检查接口返回 200 (64ms)
                        [10:30:03] ✅ 全部 4 个步骤执行通过，总耗时 490ms
                        """);
                renderComponentScreenshot(playbookPanel, 380, 680,
                        outDir.resolve("23-自动化运维剧本工作台.png"), ThemeUtils.getCardBackgroundColor());

                // 24: 自动化运维剧本「选择起始执行步骤」断点续跑弹窗 (v1.0.1 新增)
                PlaybookStartStepDialog startDlg = new PlaybookStartStepDialog(null, demoPlaybook, 1);
                try {
                    startDlg.getStepComboBox().setSelectedIndex(1);
                    assertTrue(startDlg.getSummaryLabel().getText().contains("跳过前 1 步"));
                    startDlg.setSize(520, 360);
                    renderComponentScreenshot(startDlg.getContentPane(), 520, 360,
                            outDir.resolve("24-剧本选择起始步骤弹窗.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    startDlg.dispose();
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    // ==================== 第 6 章：系统信息、服务器深度诊断（6 维）与 Ping Test ====================

    @Test
    @Order(6)
    @DisplayName("第 6 章：系统信息面板、独立窗口服务器深度诊断（6 维）与 Ping Test 局域网扫描")
    void testChapter6SystemInfoServerDetailAndPingTest() throws Exception {
        Path outDir = resolveOutputDir();
        ServerInspectionSnapshot snapshot = ServerInspectionCollector.parse("192.0.2.10", buildSampleInspectionProbe());
        snapshot.evaluateHealthAlerts();
        assertFalse(snapshot.getHealthAlerts().isEmpty(), "示例探针应触发生产基线健康告警");

        if (GraphicsEnvironment.isHeadless()) {
            assertEquals("prod-api-01", snapshot.getHostname());
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                // 25: 右侧系统信息实时监控面板
                SystemInfoPanel sysPanel = new SystemInfoPanel();
                Field ipField = SystemInfoPanel.class.getDeclaredField("ipLabel");
                ipField.setAccessible(true);
                ((JLabel) ipField.get(sysPanel)).setText("192.0.2.10");

                SystemMetrics metrics = new SystemMetrics(
                        "Ubuntu 22.04.5 LTS",
                        "135d 7h",
                        "1.42 1.18 0.95",
                        38,
                        64, "5.1 GB / 8.0 GB",
                        12, "128 MB / 1.0 GB",
                        56, "112 GB / 200 GB",
                        12_450_000L,
                        4_820_000L
                );
                metrics.setDiskMounts(List.of(
                        new DiskMountInfo("/dev/vda1", "/", "40G", "21G", "19G", 53),
                        new DiskMountInfo("/dev/vdb1", "/data", "200G", "112G", "88G", 56),
                        new DiskMountInfo("/dev/vdc1", "/var/log", "100G", "34G", "66G", 34)
                ));
                Method updateMetricsMethod = SystemInfoPanel.class.getDeclaredMethod("updateUIWithMetrics", SystemMetrics.class);
                updateMetricsMethod.setAccessible(true);
                updateMetricsMethod.invoke(sysPanel, metrics);
                renderComponentScreenshot(sysPanel, 330, 680,
                        outDir.resolve("25-系统信息实时监控面板.png"), ThemeUtils.getCardBackgroundColor());

                // 26~28: 独立窗口「服务器深度诊断」（总览 / 进程与存储 / 网络与内核）
                ServerDetailDialog diagDlg = new ServerDetailDialog(null, "192.0.2.10", null, cmd -> {
                });
                try {
                    diagDlg.setSize(1080, 720);
                    diagDlg.applySnapshot(snapshot);
                    diagDlg.selectCategory(0);
                    renderComponentScreenshot(diagDlg.getContentPane(), 1080, 720,
                            outDir.resolve("26-深度诊断-总览健康诊断.png"), ThemeUtils.getCardBackgroundColor());

                    diagDlg.selectCategory(1);
                    renderComponentScreenshot(diagDlg.getContentPane(), 1080, 720,
                            outDir.resolve("27-深度诊断-进程与存储.png"), ThemeUtils.getCardBackgroundColor());

                    diagDlg.selectCategory(3);
                    renderComponentScreenshot(diagDlg.getContentPane(), 1080, 720,
                            outDir.resolve("28-深度诊断-网络服务与内核.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    diagDlg.dispose();
                }

                // 29: 独立窗口「Ping Test」（255 格延迟矩阵 + 6 项统计指标 + 纳管蓝点与开放端口青点）
                LanScannerDialog pingDlg = new LanScannerDialog(
                        null,
                        AppContext.getService(LanScanCoordinator.class),
                        AppContext.getService(SubnetDiscoveryService.class),
                        AppContext.getService(SessionRepository.class)
                );
                try {
                    pingDlg.stopCurrentScan();
                    populateDemoLanScanner(pingDlg);
                    pingDlg.setSize(1020, 700);
                    renderComponentScreenshot(pingDlg.getContentPane(), 1020, 700,
                            outDir.resolve("29-独立窗口PingTest局域网扫描.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    pingDlg.dispose();
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    // ==================== 第 7 章：SSH 密钥管理、国密 SM2 与硬件密钥 ====================

    @Test
    @Order(7)
    @DisplayName("第 7 章：右侧 SSH 密钥管理面板（含国密 SM2 与 PKCS#11 硬件密钥入口）")
    void testChapter7KeyManager() throws Exception {
        Path outDir = resolveOutputDir();
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                KeyManagerPanel keyPanel = new KeyManagerPanel(AppContext.getService(KeyRepository.class));
                List<KeyConfig> demoKeys = List.of(
                        new KeyConfig("prod-ed25519", "~/.ssh/id_ed25519_prod",
                                "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIMockProdDemoKeyBoviniShell2026 ops@prod-bastion"),
                        new KeyConfig("gm-sm2-sign", "~/.bovinishell/keys/gm_sm2_key.pem",
                                "sm2-sha2-nistp256 AAAAMockNationalSm2PublicKeyBoviniShell2026 gm@finance-core"),
                        new KeyConfig("yubikey-piv-9a", "pkcs11://yubikey-slot-9a",
                                "ecdsa-sha2-nistp256 AAAAE2VjZHNhLXNoYTItbmlzdHAyNTYAAAAHardwareTokenKey ops@yubikey")
                );
                Field keyListField = KeyManagerPanel.class.getDeclaredField("keyList");
                keyListField.setAccessible(true);
                keyListField.set(keyPanel, new ArrayList<>(demoKeys));

                Method refreshTable = KeyManagerPanel.class.getDeclaredMethod("refreshTable", List.class);
                refreshTable.setAccessible(true);
                refreshTable.invoke(keyPanel, demoKeys);

                Field tableField = KeyManagerPanel.class.getDeclaredField("keyTable");
                tableField.setAccessible(true);
                JTable table = (JTable) tableField.get(keyPanel);
                if (table.getRowCount() > 0) {
                    table.setRowSelectionInterval(0, 0);
                }

                renderComponentScreenshot(keyPanel, 360, 680,
                        outDir.resolve("30-SSH密钥管理.png"), ThemeUtils.getCardBackgroundColor());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    // ==================== 第 8 章：MCP 2025-06-18 服务、治理面板、审批弹窗与 Local RAG ====================

    @Test
    @Order(8)
    @DisplayName("第 8 章：MCP 2025-06-18 设置治理面板、监控面板、使用说明、审批弹窗与运维知识库 RAG")
    void testChapter8Mcp2025AndKnowledgeBaseRag() throws Exception {
        Path outDir = resolveOutputDir();
        if (GraphicsEnvironment.isHeadless()) {
            assertEquals(List.of("linux", "nginx", "prod"), NewRunbookDialog.parseTags("linux, nginx，prod, linux"));
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                // 31: 设置 -> MCP 服务 (2025-06-18 治理面板)
                SettingsDialog mcpSettingsDlg = new SettingsDialog(null);
                try {
                    mcpSettingsDlg.setSize(920, 680);
                    mcpSettingsDlg.selectCard("card_mcp_server");
                    renderComponentScreenshot(mcpSettingsDlg.getContentPane(), 920, 680,
                            outDir.resolve("31-设置MCP服务2025治理面板.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    mcpSettingsDlg.dispose();
                }

                // 32: 右侧「MCP 服务」监控面板
                McpMonitorPanel mcpPanel = new McpMonitorPanel();
                Field recField = McpMonitorPanel.class.getDeclaredField("records");
                recField.setAccessible(true);
                @SuppressWarnings("unchecked")
                List<McpAuditRecord> records = (List<McpAuditRecord>) recField.get(mcpPanel);
                records.clear();
                records.add(new McpAuditRecord("10:32:18", "bovini_sftp_operation", "prod-api-01",
                        "patch /etc/nginx/conf.d/api.conf (+2/-1, backup .bovini.bak)", "APPROVED", 184L));
                records.add(new McpAuditRecord("10:31:45", "bovini_ssh_exec_many", "prod-api-01, prod-api-02",
                        "systemctl is-active nginx && df -h /", "ALLOWED", 312L));
                records.add(new McpAuditRecord("10:30:12", "bovini_lan_ping_scan", "192.168.1.1-254",
                        "局域网快扫完成：在线 18 台，平均延迟 2.4ms", "ALLOWED", 860L));
                Method rebuildMethod = McpMonitorPanel.class.getDeclaredMethod("rebuildList");
                rebuildMethod.setAccessible(true);
                rebuildMethod.invoke(mcpPanel);
                Field badgeField = McpMonitorPanel.class.getDeclaredField("statusBadgeLabel");
                badgeField.setAccessible(true);
                JLabel badge = (JLabel) badgeField.get(mcpPanel);
                badge.setText("● " + I18nUtils.getString(I18nKeys.MCP_STATUS_RUNNING, "1997"));
                badge.setForeground(ThemeUtils.getSuccessColor());
                renderComponentScreenshot(mcpPanel, 380, 680,
                        outDir.resolve("32-MCP服务监控面板.png"), ThemeUtils.getCardBackgroundColor());

                // 33: MCP 使用说明与提问模板弹窗 (2025-06-18 · 8 大场景与 24 项能力)
                McpUsageGuideDialog guideDlg = new McpUsageGuideDialog(null);
                try {
                    guideDlg.setSize(860, 640);
                    renderComponentScreenshot(guideDlg.getContentPane(), 860, 640,
                            outDir.resolve("33-MCP使用说明2025.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    guideDlg.dispose();
                }

                // 34: MCP 安全护栏 — AI 操作审批确认弹窗（含 Unified Diff 与 60s 倒计时）
                McpApprovalDialog.ApprovalRequest approvalReq = new McpApprovalDialog.ApprovalRequest(
                        "prod-api-01 (192.0.2.10)",
                        "bovini_sftp_operation (patch)",
                        "覆写远端配置文件：/etc/nginx/conf.d/api.conf（自动保留 .bovini.bak 备份）",
                        """
                        --- /etc/nginx/conf.d/api.conf (remote)
                        +++ /etc/nginx/conf.d/api.conf (patched)
                        @@ -12,4 +12,5 @@
                             proxy_connect_timeout 5s;
                        -    proxy_read_timeout 30s;
                        +    proxy_read_timeout 60s;
                        +    proxy_next_upstream error timeout http_502;
                         }
                        """,
                        "sftp:write:/etc/nginx/conf.d/",
                        true,
                        "命中生产环境识别词 prod- 及关键服务配置路径",
                        true,
                        true,
                        15,
                        60
                );
                McpApprovalDialog approvalDlg = new McpApprovalDialog(null, approvalReq);
                try {
                    approvalDlg.setSize(720, 540);
                    renderComponentScreenshot(approvalDlg.getContentPane(), 720, 540,
                            outDir.resolve("34-MCP安全审批弹窗.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    approvalDlg.dispose();
                }

                // 35: 右侧「运维知识库 (RAG)」面板（8 套 SRE 手册检索）
                HybridRagQueryEngine ragEngine = AppContext.getService(HybridRagQueryEngine.class);
                List<RagSearchHit> ragHits = List.of();
                int ragChunks = 0;
                int ragDocs = 0;
                if (ragEngine != null) {
                    ragEngine.ensureInitialized();
                    ragHits = ragEngine.search("JVM OOM", 5);
                    ragChunks = ragEngine.getIndexedChunkCount();
                    ragDocs = ragEngine.getIndexedDocCount();
                }
                KnowledgeBaseSidePanel ragPanel = new KnowledgeBaseSidePanel();
                Field sfField = KnowledgeBaseSidePanel.class.getDeclaredField("searchField");
                sfField.setAccessible(true);
                ((JTextField) sfField.get(ragPanel)).setText("JVM OOM 排查");
                ragPanel.renderHits(ragHits);
                Method footerMethod = KnowledgeBaseSidePanel.class.getDeclaredMethod("updateFooterStatusText", String.class);
                footerMethod.setAccessible(true);
                footerMethod.invoke(ragPanel, I18nUtils.getMessage(I18nKeys.RAG_STATUS_READY, ragChunks, ragDocs));
                renderComponentScreenshot(ragPanel, 380, 680,
                        outDir.resolve("35-运维知识库RAG.png"), ThemeUtils.getCardBackgroundColor());

                // 36: 新增运维知识手册弹窗 (NewRunbookDialog)
                Constructor<NewRunbookDialog> ctor = NewRunbookDialog.class.getDeclaredConstructor(Window.class);
                ctor.setAccessible(true);
                NewRunbookDialog newRbDlg = ctor.newInstance((Window) null);
                try {
                    Field titleField = NewRunbookDialog.class.getDeclaredField("titleField");
                    titleField.setAccessible(true);
                    ((JTextField) titleField.get(newRbDlg)).setText("Nginx 502 / 504 网关超时排查手册");
                    Field tagsField = NewRunbookDialog.class.getDeclaredField("tagsField");
                    tagsField.setAccessible(true);
                    ((JTextField) tagsField.get(newRbDlg)).setText("linux, nginx, gateway, prod");
                    newRbDlg.setSize(560, 470);
                    renderComponentScreenshot(newRbDlg.getContentPane(), 560, 470,
                            outDir.resolve("36-新增运维知识手册弹窗.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    newRbDlg.dispose();
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    // ==================== 第 9 章：零知识云端同步、Commit 面板、Diff 弹窗与 Git Log ====================

    @Test
    @Order(9)
    @DisplayName("第 9 章：云端同步配置、Commit 面板、双栏文件 Diff 与 Git 版本历史工作台")
    void testChapter9CloudSyncCommitDiffAndGitLog() throws Exception {
        Path outDir = resolveOutputDir();
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                // 37: 设置 -> 云端同步配置页
                SettingsDialog syncSettingsDlg = new SettingsDialog(null);
                try {
                    syncSettingsDlg.setSize(920, 680);
                    syncSettingsDlg.selectCard(SettingsDialog.CARD_CLOUD_SYNC);
                    renderComponentScreenshot(syncSettingsDlg.getContentPane(), 920, 680,
                            outDir.resolve("37-设置云端同步配置页.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    syncSettingsDlg.dispose();
                }

                // 38: 左侧「Commit」面板
                CloudSyncSidePanel commitPanel = new CloudSyncSidePanel();
                Field changesField = CloudSyncSidePanel.class.getDeclaredField("currentChanges");
                changesField.setAccessible(true);
                @SuppressWarnings("unchecked")
                List<GitFileChange> changes = (List<GitFileChange>) changesField.get(commitPanel);
                changes.clear();
                changes.add(new GitFileChange("sessions.json", GitChangeStatus.MODIFIED, 12, 3));
                changes.add(new GitFileChange("command_management.json", GitChangeStatus.MODIFIED, 8, 1));
                changes.add(new GitFileChange("runbooks/nginx-502-runbook.md", GitChangeStatus.ADDED, 45, 0));

                Field checkedField = CloudSyncSidePanel.class.getDeclaredField("checkedPaths");
                checkedField.setAccessible(true);
                @SuppressWarnings("unchecked")
                Set<String> checked = (Set<String>) checkedField.get(commitPanel);
                checked.clear();
                checked.add("sessions.json");
                checked.add("command_management.json");
                checked.add("runbooks/nginx-502-runbook.md");

                Method rebuildChanges = CloudSyncSidePanel.class.getDeclaredMethod("renderChangesRows");
                rebuildChanges.setAccessible(true);
                rebuildChanges.invoke(commitPanel);

                Field msgField = CloudSyncSidePanel.class.getDeclaredField("commitMessageArea");
                msgField.setAccessible(true);
                ((JTextArea) msgField.get(commitPanel)).setText("feat(ops): 新增生产集群节点与 Nginx 502 排查手册");
                renderComponentScreenshot(commitPanel, 340, 680,
                        outDir.resolve("38-Commit面板.png"), ThemeUtils.getCardBackgroundColor());

                // 39: 双栏行级文件 Diff 对比弹窗
                GitDiffDialog.DiffFileItem diffItem = new GitDiffDialog.DiffFileItem(
                        "sessions.json",
                        "HEAD (sessions.json)",
                        """
                        [
                          {
                            "name": "prod-api-01",
                            "host": "192.0.2.10",
                            "port": 22,
                            "username": "ops"
                          }
                        ]
                        """,
                        "Working Tree (sessions.json)",
                        """
                        [
                          {
                            "name": "prod-api-01",
                            "host": "192.0.2.10",
                            "port": 22,
                            "username": "ops",
                            "jumpHostId": "bastion-hz-01"
                          },
                          {
                            "name": "prod-api-02",
                            "host": "192.0.2.11",
                            "port": 22,
                            "username": "ops"
                          }
                        ]
                        """
                );
                GitDiffDialog diffDlg = new GitDiffDialog(null, List.of(diffItem), 0);
                try {
                    diffDlg.setSize(960, 560);
                    renderComponentScreenshot(diffDlg.getContentPane(), 960, 560,
                            outDir.resolve("39-双栏文件Diff弹窗.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    diffDlg.dispose();
                }

                // 40: 底部「Git」版本历史工作台
                GitLogPanel gitLogPanel = new GitLogPanel();
                GitBranchInfo branchInfo = new GitBranchInfo(
                        "main",
                        List.of("main", "ops/prod-migration"),
                        List.of("origin/main"),
                        List.of("v1.0.1")
                );
                Method rebuildTree = GitLogPanel.class.getDeclaredMethod("rebuildBranchTree", GitBranchInfo.class, String.class);
                rebuildTree.setAccessible(true);
                rebuildTree.invoke(gitLogPanel, branchInfo, "");

                Field tableModelField = GitLogPanel.class.getDeclaredField("commitTableModel");
                tableModelField.setAccessible(true);
                Object tableModel = tableModelField.get(gitLogPanel);
                Method setCommits = tableModel.getClass().getDeclaredMethod("setCommits", List.class);
                setCommits.setAccessible(true);
                List<GitCommitRecord> demoCommits = List.of(
                        new GitCommitRecord("a1b2c3d4e5f60001", "a1b2c3d", List.of("b2c3d4e5f6000002"),
                                "SRE-Admin", "ops@example.com", "今天 10:20", "2026-12-23 10:20:00 +0800",
                                "feat(ops): 新增生产集群节点与 Nginx 502 排查手册", "", List.of("HEAD -> main", "origin/main")),
                        new GitCommitRecord("b2c3d4e5f6000002", "b2c3d4e", List.of("c3d4e5f600000003"),
                                "SRE-Admin", "ops@example.com", "昨天 18:05", "2026-12-22 18:05:00 +0800",
                                "chore(sync): 同步 SSH 密钥与快捷巡检脚本", "", List.of("tag: v1.0.1")),
                        new GitCommitRecord("c3d4e5f600000003", "c3d4e5f", List.of(),
                                "SRE-Admin", "ops@example.com", "2026-12-20 09:40", "2026-12-20 09:40:00 +0800",
                                "init: 初始化 BoviniShell 零知识加密配置库", "", List.of())
                );
                setCommits.invoke(tableModel, demoCommits);
                renderComponentScreenshot(gitLogPanel, 1120, 400,
                        outDir.resolve("40-Git版本历史工作台.png"), ThemeUtils.getCardBackgroundColor());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    // ==================== 第 10 章：通知中心、全局异常提示与系统设置中心全景 ====================

    @Test
    @Order(10)
    @DisplayName("第 10 章：通知中心、全局异常提示弹窗与系统设置中心全量页面")
    void testChapter10NotificationExceptionAndSettingsCenter() throws Exception {
        Path outDir = resolveOutputDir();
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        SwingUtilities.invokeAndWait(() -> {
            try {
                // 41: 右侧「通知」面板
                NotificationPanel notifPanel = new NotificationPanel();
                notifPanel.addNotification(new NotificationItem(
                        "SSH 连接成功",
                        "已成功建立与 prod-api-01 (192.0.2.10) 的安全终端连接",
                        "10:25",
                        null, null,
                        NotificationItem.NotificationType.SUCCESS
                ));
                notifPanel.addNotification(new NotificationItem(
                        "发现云端同步新版本 #18",
                        "来自设备 MacBook-Pro 的配置更新，可点击立即同步",
                        "10:18",
                        "立即同步", () -> {
                },
                        NotificationItem.NotificationType.INFO
                ));
                notifPanel.addNotification(new NotificationItem(
                        "SSH 认证警告",
                        "主机 198.51.100.22 公钥指纹校验未通过，已阻断连接",
                        "09:52",
                        null, null,
                        NotificationItem.NotificationType.ERROR
                ));
                renderComponentScreenshot(notifPanel, 360, 640,
                        outDir.resolve("41-通知面板.png"), ThemeUtils.getCardBackgroundColor());

                // 42: 新版全局异常提示弹窗 (v1.0.1 34px 融合标题栏 + 通栏分割线)
                ServerException demoEx = new ServerException(
                        ErrorCode.SERVER_SSH_AUTH_FAILED,
                        "SSH 连接建立失败: 目标主机 192.0.2.10:22 拒绝当前私钥认证，请检查用户名与 authorized_keys。"
                );
                ExceptionDialog exDlg = new ExceptionDialog(null, demoEx);
                try {
                    exDlg.setSize(540, 320);
                    renderComponentScreenshot(exDlg.getContentPane(), 540, 320,
                            outDir.resolve("42-全局异常提示弹窗.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    exDlg.dispose();
                }

                // 43~48: 系统设置中心核心页面
                SettingsDialog settingsDlg = new SettingsDialog(null);
                try {
                    settingsDlg.setSize(920, 640);

                    settingsDlg.selectCard("card_appearance");
                    renderComponentScreenshot(settingsDlg.getContentPane(), 920, 640,
                            outDir.resolve("43-设置外观与SVG图标配色.png"), ThemeUtils.getCardBackgroundColor());

                    settingsDlg.selectCard("card_area_wallpapers");
                    renderComponentScreenshot(settingsDlg.getContentPane(), 920, 640,
                            outDir.resolve("44-设置区域背景壁纸.png"), ThemeUtils.getCardBackgroundColor());

                    settingsDlg.selectCard("card_system");
                    renderComponentScreenshot(settingsDlg.getContentPane(), 920, 640,
                            outDir.resolve("45-设置系统与常规-文件选择器滚动速度.png"), ThemeUtils.getCardBackgroundColor());

                    settingsDlg.selectCard("card_terminal_display");
                    renderComponentScreenshot(settingsDlg.getContentPane(), 920, 640,
                            outDir.resolve("46-设置终端显示与快捷键关于.png"), ThemeUtils.getCardBackgroundColor());

                    settingsDlg.selectCard("card_keymap");
                    renderComponentScreenshot(settingsDlg.getContentPane(), 920, 640,
                            outDir.resolve("47-设置快捷键中心.png"), ThemeUtils.getCardBackgroundColor());

                    settingsDlg.selectCard("card_about");
                    renderComponentScreenshot(settingsDlg.getContentPane(), 920, 640,
                            outDir.resolve("48-设置导入导出与关于更新.png"), ThemeUtils.getCardBackgroundColor());
                } finally {
                    settingsDlg.dispose();
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    // ==================== 终审校验：操作手册与截图 1:1 完整性契约 ====================

    @Test
    @Order(11)
    @DisplayName("终审校验：操作手册全部 48 处截图嵌入路径 1:1 存在且均为有效 PNG 图片")
    void testManualMarkdownScreenshotLinksIntegrity() throws Exception {
        assertTrue(Files.exists(MANUAL_MD_PATH), "操作手册文件 md/功能操作与截图指南.md 必须存在");
        String markdown = Files.readString(MANUAL_MD_PATH, StandardCharsets.UTF_8);

        List<String> referencedImages = new ArrayList<>();
        Matcher matcher = MD_IMAGE_LINK_PATTERN.matcher(markdown);
        while (matcher.find()) {
            referencedImages.add(matcher.group(1));
        }

        assertEquals(48, referencedImages.size(), "操作手册必须嵌入全部 48 张标准截图引用");
        Set<String> uniqueImages = new LinkedHashSet<>(referencedImages);
        assertEquals(48, uniqueImages.size(), "操作手册中的 48 处截图路径不应重复");

        if (!GraphicsEnvironment.isHeadless()) {
            for (String relPath : referencedImages) {
                Path imgPath = Path.of("md").resolve(relPath);
                assertTrue(Files.exists(imgPath), "操作手册引用的截图文件缺失: " + imgPath);
                assertTrue(Files.size(imgPath) > 1024, "截图文件体积异常过小: " + imgPath);
                BufferedImage decoded = ImageIO.read(imgPath.toFile());
                assertNotNull(decoded, "截图必须为合法可解码 PNG: " + imgPath);
                assertTrue(decoded.getWidth() >= 300 && decoded.getHeight() >= 200,
                        "截图分辨率异常: " + imgPath + " (" + decoded.getWidth() + "x" + decoded.getHeight() + ")");
            }
        }
    }

    // ==================== 演示数据构建与 2x Retina 离屏渲染辅助方法 ====================

    private static void renderComponentScreenshot(Component comp, int width, int height, Path outFile, Color bgColor)
            throws Exception {
        comp.setSize(width, height);
        if (comp instanceof Container container) {
            layoutRecursively(container);
        }
        BufferedImage img = new BufferedImage(width * RETINA_SCALE, height * RETINA_SCALE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            g2.scale(RETINA_SCALE, RETINA_SCALE);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2.setColor(bgColor != null ? bgColor : new Color(0x1E, 0x1F, 0x22));
            g2.fillRect(0, 0, width, height);
            comp.printAll(g2);
        } finally {
            g2.dispose();
        }
        Files.createDirectories(outFile.getParent());
        assertTrue(ImageIO.write(img, "png", outFile.toFile()), "写入截图失败: " + outFile);
    }

    private static void layoutRecursively(Container c) {
        c.validate();
        c.doLayout();
        for (Component child : c.getComponents()) {
            if (child instanceof Container sub) {
                layoutRecursively(sub);
            }
        }
    }

    private static List<SessionConfig> buildDemoSessions() {
        List<SessionConfig> list = new ArrayList<>();

        SessionConfig ssh = new SessionConfig();
        ssh.setName("prod-api-01");
        ssh.setProtocol("SSH");
        ssh.setFolderName("生产环境");
        ssh.setHost("192.0.2.10");
        ssh.setPort(22);
        ssh.setUsername("ops");
        ssh.setPassword("DemoPass#2026");
        list.add(ssh);

        SessionConfig local = SessionConfig.createLocalSession();
        local.setName("本机 Zsh 终端");
        local.setFolderName("生产环境");
        list.add(local);

        SessionConfig docker = new SessionConfig();
        docker.setName("api-gateway (Docker)");
        docker.setProtocol("DOCKER");
        docker.setFolderName("云原生集群");
        docker.setHost("api-gateway");
        docker.setContainerShell("/bin/bash");
        list.add(docker);

        SessionConfig k8s = new SessionConfig();
        k8s.setName("order-svc-pod (K8s)");
        k8s.setProtocol("KUBERNETES");
        k8s.setFolderName("云原生集群");
        k8s.setHost("order-service-7d9f8b6c4c-xz2lk");
        k8s.setK8sNamespace("prod-core");
        k8s.setContainerShell("/bin/sh");
        list.add(k8s);

        SessionConfig serial = new SessionConfig();
        serial.setName("核心交换机-Console");
        serial.setProtocol("SERIAL");
        serial.setFolderName("网络设备");
        serial.setSerialPortName("/dev/cu.usbserial-FT232R");
        serial.setSerialBaudRate(9600);
        serial.setSerialInterLineDelayMs(35);
        list.add(serial);

        SessionConfig vnc = new SessionConfig();
        vnc.setName("Ubuntu-Desktop-VNC");
        vnc.setProtocol("VNC");
        vnc.setFolderName("远程桌面");
        vnc.setHost("198.51.100.30");
        vnc.setPort(5900);
        vnc.setUsername("ops");
        vnc.setRdpResolution("1920x1080");
        list.add(vnc);

        SessionConfig rdp = new SessionConfig();
        rdp.setName("Windows-跳板堡垒机-RDP");
        rdp.setProtocol("RDP");
        rdp.setFolderName("远程桌面");
        rdp.setHost("198.51.100.35");
        rdp.setPort(3389);
        rdp.setUsername("Administrator");
        rdp.setRdpDomain("CORP");
        rdp.setRdpResolution("1920x1080");
        rdp.setRdpSharedDriveEnabled(true);
        list.add(rdp);

        return list;
    }

    private static ExplorerPanel createDemoExplorerPanel(List<SessionConfig> demoSessions) throws Exception {
        ExplorerPanel panel = new ExplorerPanel(null);
        Field rootField = ExplorerPanel.class.getDeclaredField("rootNode");
        rootField.setAccessible(true);
        DefaultMutableTreeNode rootNode = (DefaultMutableTreeNode) rootField.get(panel);
        rootNode.removeAllChildren();
        for (SessionConfig cfg : demoSessions) {
            rootNode.add(new DefaultMutableTreeNode(cfg));
        }
        Field modelField = ExplorerPanel.class.getDeclaredField("treeModel");
        modelField.setAccessible(true);
        ((DefaultTreeModel) modelField.get(panel)).reload();
        Field titleField = ExplorerPanel.class.getDeclaredField("titleLabel");
        titleField.setAccessible(true);
        ((JLabel) titleField.get(panel)).setText("生产环境 · 全协议会话");
        return panel;
    }

    private static void populateDemoSearchPopup(TopBarSearchPopup popup) throws Exception {
        Field searchFieldF = TopBarSearchPopup.class.getDeclaredField("searchField");
        searchFieldF.setAccessible(true);
        JTextField sf = (JTextField) searchFieldF.get(popup);
        sf.setText("prod");

        Field listModelF = TopBarSearchPopup.class.getDeclaredField("listModel");
        listModelF.setAccessible(true);
        @SuppressWarnings("unchecked")
        DefaultListModel<TopBarSearchPopup.SearchEntry> model =
                (DefaultListModel<TopBarSearchPopup.SearchEntry>) listModelF.get(popup);
        model.clear();
        model.addElement(new TopBarSearchPopup.SearchEntry(
                TopBarSearchPopup.EntryType.HEADER, "项目", "", null, null, 0, 0, new int[0]));
        model.addElement(new TopBarSearchPopup.SearchEntry(
                TopBarSearchPopup.EntryType.PROJECT, "生产环境", "4 个会话", "生产环境", null, 4, 100, new int[0]));
        model.addElement(new TopBarSearchPopup.SearchEntry(
                TopBarSearchPopup.EntryType.PROJECT, "云原生集群", "2 个会话", "云原生集群", null, 2, 90, new int[0]));
        model.addElement(new TopBarSearchPopup.SearchEntry(
                TopBarSearchPopup.EntryType.HEADER, "会话", "", null, null, 0, 0, new int[0]));
        List<SessionConfig> sessions = buildDemoSessions();
        model.addElement(new TopBarSearchPopup.SearchEntry(
                TopBarSearchPopup.EntryType.SESSION, "prod-api-01", "192.0.2.10:22 · 生产环境", "生产环境",
                sessions.get(0), 0, 100, new int[]{0, 1, 2, 3}));
        model.addElement(new TopBarSearchPopup.SearchEntry(
                TopBarSearchPopup.EntryType.SESSION, "order-svc-pod (K8s)", "prod-core · 云原生集群", "云原生集群",
                sessions.get(3), 0, 85, new int[0]));

        Field cardLayoutF = TopBarSearchPopup.class.getDeclaredField("centerCardLayout");
        cardLayoutF.setAccessible(true);
        Field cardPanelF = TopBarSearchPopup.class.getDeclaredField("centerCardPanel");
        cardPanelF.setAccessible(true);
        ((CardLayout) cardLayoutF.get(popup)).show((JPanel) cardPanelF.get(popup), "list");

        Field listField = TopBarSearchPopup.class.getDeclaredField("resultList");
        listField.setAccessible(true);
        JList<?> resultList = (JList<?>) listField.get(popup);
        resultList.setSelectedIndex(4);
    }

    private static JPanel buildSerialConsoleCompositePanel() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(ThemeUtils.getCardBackgroundColor());
        SerialControlStripPanel strip = new SerialControlStripPanel(null);
        root.add(strip, BorderLayout.NORTH);

        JTextArea console = new JTextArea("""
                Switch> enable
                Switch# show interfaces status
                Port      Name               Status       Vlan       Duplex  Speed Type
                Gi1/0/1   Uplink-Core-01     connected    trunk      a-full a-1000 1000BaseSX
                Gi1/0/2   Prod-API-01        connected    100        a-full a-1000 10/100/1000BaseTX
                Gi1/0/3   Prod-API-02        connected    100        a-full a-1000 10/100/1000BaseTX

                [HEX Monitor TX/RX] 10:26:08.114 TX: 73 68 6F 77 20 69 6E 74 0D
                [HEX Monitor TX/RX] 10:26:08.152 RX: 53 77 69 74 63 68 23 20 47 69 31 2F 30 2F 31
                """);
        console.setEditable(false);
        console.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        console.setBackground(new Color(0x1E, 0x1F, 0x22));
        console.setForeground(new Color(0xBC, 0xC2, 0xCC));
        console.setBorder(new EmptyBorder(12, 14, 12, 14));
        root.add(new JScrollPane(console), BorderLayout.CENTER);
        return root;
    }

    private static JPanel buildMockTerminalSurface(String text) {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(new Color(0x1E, 0x1F, 0x22));
        JTextArea area = new JTextArea(text);
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        area.setBackground(new Color(0x1E, 0x1F, 0x22));
        area.setForeground(new Color(0xD0, 0xD5, 0xDD));
        area.setBorder(new EmptyBorder(10, 12, 10, 12));
        p.add(area, BorderLayout.CENTER);
        return p;
    }

    private static JPanel buildTerminalWorkspaceMock(boolean showSearchOverlay, boolean showHistoryCard, boolean showReconnectBanner) {
        JPanel root = new JPanel(new BorderLayout(0, 6));
        root.setBackground(ThemeUtils.getMainBackgroundColor());
        root.setBorder(new EmptyBorder(8, 8, 8, 8));

        // 顶部标签栏
        JPanel tabBar = new JPanel(new BorderLayout());
        tabBar.setBackground(ThemeUtils.getCardBackgroundColor());
        tabBar.setBorder(new EmptyBorder(6, 12, 6, 12));
        JLabel tabs = new JLabel("● prod-api-01 (192.0.2.10)  ×     ○ prod-api-02 (192.0.2.11)  ×     ○ 本机 Zsh 终端  ×");
        tabs.setForeground(new Color(0xE2, 0xE6, 0xEE));
        tabs.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        tabBar.add(tabs, BorderLayout.WEST);
        if (showSearchOverlay) {
            JLabel searchBox = new JLabel("  🔍 ERROR   [Aa]  2/5  ↑  ↓  ×  ");
            searchBox.setOpaque(true);
            searchBox.setBackground(new Color(0x2B, 0x2D, 0x30));
            searchBox.setForeground(new Color(0xF5, 0x9E, 0x0B));
            searchBox.setBorder(new EmptyBorder(3, 8, 3, 8));
            tabBar.add(searchBox, BorderLayout.EAST);
        }
        root.add(tabBar, BorderLayout.NORTH);

        // 中央终端内容
        StringBuilder body = new StringBuilder();
        body.append("Last login: Wed Dec 23 10:15:02 2026 from 198.51.100.5\n");
        body.append("ops@prod-api-01:~$ tail -n 8 /var/log/order-service/app.log\n");
        body.append("2026-12-23 10:21:04.112 INFO  [http-nio-8080] HealthCheck OK https://api.example.com/health\n");
        body.append("2026-12-23 10:21:18.405 WARN  [pool-2] Upstream latency high 192.0.2.15:3306 (420ms)\n");
        body.append("2026-12-23 10:21:22.901 ERROR [worker-8] Connection pool exhausted at 192.0.2.15:3306\n");
        body.append("2026-12-23 10:21:25.014 INFO  [recovery] Pool recovered, active=12/50\n");
        if (showSearchOverlay) {
            body.append("\nops@prod-api-01:~$ docker p_\n");
            body.append("  ┌────────────────────────────────────────────────────────┐\n");
            body.append("  │ [历史] docker ps --format 'table {{.Names}}\\t{{.Status}}'│\n");
            body.append("  │ [指令] docker logs -f --tail 200 api-gateway            │\n");
            body.append("  │ [内置] docker stats --no-stream                         │\n");
            body.append("  │ Tab 补全 · ↑↓ 选择 · Esc 关闭                           │\n");
            body.append("  └────────────────────────────────────────────────────────┘\n");
        }
        if (showHistoryCard) {
            body.append("\n  ┌─ 历史命令 (双击 Ctrl 聚焦 · ↑/↓ 导航 · Enter 执行) ──────┐\n");
            body.append("  │  > systemctl status nginx                                │\n");
            body.append("  │    ss -tulnp | grep :8080                                │\n");
            body.append("  │    journalctl -u order-service -n 100 --no-pager         │\n");
            body.append("  └──────────────────────────────────────────────────────────┘\n");
        }
        JPanel termPanel = buildMockTerminalSurface(body.toString());
        root.add(termPanel, BorderLayout.CENTER);

        // 底部栏
        JPanel bottom = new JPanel(new BorderLayout(8, 4));
        bottom.setOpaque(false);
        if (showReconnectBanner) {
            JLabel banner = new JLabel("  ⚠ 连接已断开 — 按 Enter / 空格键 或点击此处立即原地重连");
            banner.setOpaque(true);
            banner.setBackground(new Color(0x52, 0x36, 0x16));
            banner.setForeground(new Color(0xFB, 0xBF, 0x24));
            banner.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
            banner.setBorder(new EmptyBorder(6, 12, 6, 12));
            bottom.add(banner, BorderLayout.NORTH);
        }
        JPanel cmdBar = new JPanel(new BorderLayout(8, 0));
        cmdBar.setBackground(ThemeUtils.getCardBackgroundColor());
        cmdBar.setBorder(new EmptyBorder(6, 10, 6, 10));
        JLabel inputHint = new JLabel("命令输入（双击 Ctrl 聚焦）...");
        inputHint.setForeground(new Color(0x8C, 0x95, 0xA6));
        JLabel rightBtns = new JLabel("广播: 当前会话 ▾   历史命令   选项   🔍");
        rightBtns.setForeground(new Color(0xBC, 0xC2, 0xCC));
        cmdBar.add(inputHint, BorderLayout.WEST);
        cmdBar.add(rightBtns, BorderLayout.EAST);
        bottom.add(cmdBar, BorderLayout.SOUTH);
        root.add(bottom, BorderLayout.SOUTH);
        return root;
    }

    private static void populateDemoLanScanner(LanScannerDialog dialog) throws Exception {
        Field canvasField = LanScannerDialog.class.getDeclaredField("matrixCanvas");
        canvasField.setAccessible(true);
        IpMatrixCanvas canvas = (IpMatrixCanvas) canvasField.get(dialog);

        Map<String, SessionConfig> managed = new LinkedHashMap<>();
        SessionConfig s1 = new SessionConfig();
        s1.setName("prod-api-01");
        s1.setHost("192.168.1.10");
        managed.put("192.168.1.10", s1);

        SessionConfig s2 = new SessionConfig();
        s2.setName("prod-db-01");
        s2.setHost("192.168.1.20");
        managed.put("192.168.1.20", s2);

        canvas.resetRange("192.168.1", 1, 254, managed);
        int[] onlineHosts = {1, 2, 10, 11, 12, 20, 25, 31, 44, 52, 66, 88, 100, 108, 120, 155, 201, 250};
        Set<Integer> onlineSet = new LinkedHashSet<>();
        for (int h : onlineHosts) {
            onlineSet.add(h);
        }
        for (int h = 1; h <= 254; h++) {
            int idx = h - 1;
            if (onlineSet.contains(h)) {
                int rtt = (h % 7) + 1;
                String mac = String.format(Locale.ROOT, "00:16:3E:2A:%02X:%02X", (h * 3) & 0xFF, h & 0xFF);
                List<Integer> ports = (h == 10 || h == 20 || h == 100) ? List.of(22, 80, 443) : List.of(22);
                canvas.updateSlot(idx, HostScanState.ONLINE, rtt, mac, ports);
            } else {
                canvas.updateSlot(idx, HostScanState.OFFLINE, -1, "", List.of());
            }
        }
        canvas.commitBatchRepaint();

        Method refreshStats = LanScannerDialog.class.getDeclaredMethod("refreshStatsLabels");
        refreshStats.setAccessible(true);
        refreshStats.invoke(dialog);
    }

    private static String buildSampleInspectionProbe() {
        return """
                ===SEC_HOST===
                HOSTNAME=prod-api-01
                OS=Ubuntu 22.04.5 LTS
                KERNEL=5.15.0-119-generic
                ARCH=x86_64
                VIRT=kvm
                UPTIME=up 19 weeks, 2 days, 7 hours, 37 minutes
                BOOT=2026-07-12 10:15:00
                TZ=Asia/Shanghai (CST, +0800)
                NTP=yes active
                USER=ops
                WHO=ops@pts/0, sre@pts/1
                ===SEC_CPU===
                MODEL=Intel(R) Xeon(R) Platinum 8369B CPU @ 2.70GHz
                SOCKETS=1
                CORES=4
                LOGICAL=8
                MHZ=2700.000
                LOAD=6.80 5.40 4.20 3/312 19284
                TOPCPU=%Cpu(s): 42.5 us, 11.2 sy,  0.0 ni, 18.0 id, 19.3 wa,  0.0 hi,  0.5 si, 8.5 st
                ===SEC_MEM===
                MemTotal:        8192000 kB
                MemFree:          304800 kB
                MemAvailable:     919200 kB
                Buffers:          262144 kB
                Cached:          1048576 kB
                Slab:             524288 kB
                SwapTotal:       1048576 kB
                SwapFree:         102400 kB
                ===SEC_PROC_STAT===
                245 4 2 3
                ===SEC_TOP_CPU===
                 1042     1 java             Sl   185.4 38.2 3120000 6200000 12-03:10:00 /usr/bin/java -Xmx4g -jar /opt/app/order-service.jar
                  812     1 nginx            S     12.3  1.5  122880  409600 19-01:00:00 nginx: worker process
                  900     1 mysqld           Ssl   22.1 29.5 2416640 4800000 19-01:00:00 /usr/sbin/mysqld
                ===SEC_TOP_MEM===
                 1042     1 java             Sl   185.4 38.2 3120000 6200000 12-03:10:00 /usr/bin/java -Xmx4g -jar /opt/app/order-service.jar
                  900     1 mysqld           Ssl   22.1 29.5 2416640 4800000 19-01:00:00 /usr/sbin/mysqld
                ===SEC_ABNORMAL_PROC===
                 4410  1042 worker           Z      0.0  0.0       0       0    02:15:00 [worker] <defunct>
                ===SEC_DF_SPACE===
                /dev/vda1      ext4      40G   36G  4.0G  90% /
                /dev/vdb1      xfs      200G  120G   80G  60% /data
                ===SEC_DF_INODE===
                /dev/vda1     2621440 2359296  262144   90% /
                /dev/vdb1    10485760  524288 9961472    5% /data
                ===SEC_LSBLK===
                NAME="vda" TYPE="disk" SIZE="40G" FSTYPE="" MOUNTPOINT="" ROTA="0" MODEL="Virtio NVMe"
                NAME="vdb" TYPE="disk" SIZE="200G" FSTYPE="" MOUNTPOINT="" ROTA="1" MODEL="Data Disk"
                ===SEC_DISKSTATS===
                vda 120000 450000 2048000 8192000 3
                vdb 5000 12000 102400 204800 0
                ===SEC_NET_IF===
                1: lo    inet 127.0.0.1/8 scope host lo
                2: eth0    inet 192.0.2.10/24 brd 192.0.2.255 scope global eth0
                ===SEC_NET_LINK===
                2: eth0: <BROADCAST,MULTICAST,UP,LOWER_UP> mtu 1500 state UP link/ether 00:16:3e:01:02:03 brd ff:ff:ff:ff:ff:ff
                ===SEC_NET_DEV===
                 eth0: 5368709120 9000000 3 12 0 0 0 0 2147483648 6000000 1 4 0 0 0 0
                ===SEC_ROUTE_DNS===
                ROUTE=default via 192.0.2.1 dev eth0 proto static
                DNS=223.5.5.5
                ===SEC_TCP_STATE===
                ESTAB 420
                TIME-WAIT 6200
                CLOSE-WAIT 135
                LISTEN 12
                SYN-RECV 8
                ===SEC_LISTEN_PORTS===
                tcp LISTEN 0 4096 0.0.0.0:80 0.0.0.0:* users:(("nginx",pid=812,fd=6))
                tcp LISTEN 0 4096 0.0.0.0:8080 0.0.0.0:* users:(("java",pid=1042,fd=48))
                tcp LISTEN 0 128 127.0.0.1:3306 0.0.0.0:* users:(("mysqld",pid=900,fd=21))
                ===SEC_SVC_FAILED===
                redis-server.service loaded failed failed Advanced key-value store
                ===SEC_SVC_ACTIVE===
                nginx.service loaded active running A high performance web server
                mysql.service loaded active running MySQL Community Server
                ===SEC_CONTAINERS===
                docker|a1b2c3d4e5f6|api-gateway|nginx:1.25|Up 12 days (healthy)|0.0.0.0:443->443/tcp
                ===SEC_JVM===
                1042 /opt/app/order-service.jar -Xmx4g -XX:+UseG1GC
                ===SEC_KERNEL===
                FILE_NR=85000 0 100000
                ULIMIT_N=65535
                ULIMIT_U=31820
                """;
    }
}
