# SwingReplaceJavaFX.md
**项目重构方案** – 将现有基于 **JavaFX + JediTerm（通过 `javafx-swing` 桥接）** 的实现，迁移为 **纯 Swing + JediTerm**，并保持全部功能不变。

---

## 1. 目标概述
- 完全去除 JavaFX 相关依赖和代码，改用 Swing 作为 UI 框架。
- 仍使用 **JediTerm** 的 Swing 终端实现 (`jediterm-ui`、`jediterm-core`) 进行本地/远程终端交互。
- 项目仍在 **JDK 21** 环境下运行，保留 `module-info.java`，并在其中声明必要的模块依赖。
- 保持原有业务逻辑（SSH、SFTP、插件、日志、DI 等）不变。

---

## 2. 依赖调整（pom.xml）

| 依赖坐标 | 当前状态 | 操作 | 说明 |
|----------|----------|------|------|
| `org.openjfx:javafx-controls` | 已声明 | **删除** | JavaFX UI 控件，Swing 不需要。 |
| `org.openjfx:javafx-fxml` | 已声明 | **删除** | FXML 只在 JavaFX 中使用。 |
| `org.openjfx:javafx-swing` | 已声明 | **删除** | JavaFX ↔ Swing 桥接（`SwingNode`），已被原生 Swing 替代。 |
| `org.jetbrains.jediterm:jediterm-core` | 已声明 | **保留** | JediTerm 核心终端实现。 |
| `org.jetbrains.jediterm:jediterm-ui` | 已声明 | **保留** | 包含 Swing `TerminalPanel`。 |
| `org.jetbrains.jediterm:jediterm-terminal` (可选) | 未声明 | **可选添加** | 若需要更完整的终端 API（`TerminalStarter` 等）。 |
| `com.formdev:flatlaf` | 未声明 | **添加** | 轻量级跨平台 Swing Look‑And‑Feel，保持 UI 风格统一。 |
| 其余业务依赖（sshd、bouncycastle、gson、jna、logback、pf4j、guice、junit） | 已声明 | **保留** | 与 UI 框架无关，保持不变。 |

> **操作步骤**
> 1. 在 `pom.xml` 中删除上述三条 `javafx-*` 依赖。
> 2. 添加 `com.formdev:flatlaf`（版本 3.7.1）。
> 3. 如需 `jediterm-terminal`，在 `dependencies` 中加入对应坐标（同 `jediterm.version`）。
> 4. 移除 `javafx-maven-plugin`（已不再需要）。

---

## 3. 模块声明（module-info.java）

```java
module com.jgl.fxshell {
    // 基础 Java 模块
    requires java.base;
    // Swing/AWT（用于所有 UI）
    requires java.desktop;
    // JediTerm（终端仿真）
    requires com.jediterm.terminal;   // 包含 jediterm-core + jediterm-ui
    // 业务功能模块
    requires org.apache.sshd.core;
    requires org.apache.sshd.sftp;
    requires org.bouncycastle.provider;
    requires org.bouncycastle.pkix;
    requires com.google.gson;
    requires net.java.dev.jna;
    requires ch.qos.logback.classic;
    requires org.pf4j;
    requires com.google.inject;
    // 如有反射需求，可在此打开相应包，例如：
    // opens com.jgl.fxshell to com.google.inject;
    
    // 导出业务 API（供插件或外部调用）
    exports com.jgl.fxshell;
    // 如有其他子包需要导出，请在此添加
}
```

**优点**
- 编译时强检查依赖，避免运行时 `ClassNotFoundException`。
- `jlink` 可生成仅包含 `java.desktop`、`com.jediterm.terminal` 等必要模块的自定义运行时镜像，体积更小、启动更快。
- 模块系统的强封装提升安全性，防止意外访问内部实现类。

**注意事项**
- 构建时必须使用 **module‑path** 而非 classpath。Maven `maven-compiler-plugin` 需要配置 `--module-path`（默认已自动处理，只要依赖是模块化的）。
- 对于仍是 **自动模块**（未显式 `module-info` 的 JAR），会被视为自动模块，若出现冲突需统一版本或使用 `requires static`。
- 运行时使用 `java --module-path target/classes:$(dependency‑jars) -m com.jgl.fxshell/com.jgl.fxshell.Launcher`（或相应的主类），否则默认的 `java -jar` 会忽略模块声明。

---

## 4. UI 重构步骤

| 步骤 | 关键操作 | 代码示例 |
|------|----------|----------|
| **4.1 创建 Swing 主窗口** | 新建 `MainWindow.java`（继承 `JFrame`），使用 `BorderLayout`、`JToolBar`、`JTabbedPane` 等布局。 | ```java
public class MainWindow extends JFrame {
    public MainWindow() throws Exception {
        setTitle("FXShell – Swing 重构版");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1024, 768);
        setLocationRelativeTo(null);
        // 统一 Look‑And‑Feel
        UIManager.setLookAndFeel(new com.formdev.flatlaf.FlatLightLaf());
        // 示例工具栏
        JToolBar toolbar = new JToolBar();
        toolbar.add(new JButton("打开"));
        toolbar.add(new JButton("保存"));
        add(toolbar, BorderLayout.NORTH);
        // 终端面板放在中心
        add(new TerminalPanel(), BorderLayout.CENTER);
    }
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeLater(() -> {
            try { new MainWindow().setVisible(true); } catch (Exception e) { e.printStackTrace(); }
        });
    }
}
``` |
| **4.2 实现原生 Swing 终端面板** | 新建 `TerminalPanel.java`，内部实例化 `com.jediterm.terminal.ui.TerminalPanel` 并使用 `ProcessBuilder` 启动本地 shell（或通过 `ProcessTtyConnector` 连接远程 SSH）。 | ```java
public class TerminalPanel extends JPanel {
    private final com.jediterm.terminal.ui.TerminalPanel terminal;
    public TerminalPanel() throws IOException {
        setLayout(new BorderLayout());
        Process process = new ProcessBuilder(getShellCommand())
                .directory(new File(System.getProperty("user.home")))
                .start();
        TtyConnector connector = new com.jediterm.terminal.process.ProcessTtyConnector(process, "UTF-8");
        connector.start();
        terminal = new com.jediterm.terminal.ui.TerminalPanel(connector,
                new com.jediterm.terminal.ui.settings.DefaultSettingsProvider());
        add(terminal, BorderLayout.CENTER);
    }
    private List<String> getShellCommand() {
        return System.getProperty("os.name").toLowerCase().contains("win")
                ? List.of("cmd.exe")
                : List.of("/bin/bash");
    }
}
``` |
| **4.3 替换原有 JavaFX‑Swing 桥接** | 删除所有 `javafx-swing` 相关代码（`SwingNode`、`JFXPanel`），在原占位位置直接加入 `new TerminalPanel()`（或在控制器的 `initialize` 方法中 `placeholder.add(new TerminalPanel())`）。 | - 删除 `src/main/resources/fxml/*` 中的 `<SwingNode>` 标签。<br>- 在对应的 Controller 中：```java
@FXML private Pane terminalPlaceholder;
@Override public void initialize() {
    try { terminalPlaceholder.add(new TerminalPanel()); }
    catch (IOException e) { e.printStackTrace(); }
}
``` |
| **4.4 迁移快捷键与事件** | 将原 JavaFX 的 `KeyCombination`、`EventHandler` 替换为 Swing 的 `InputMap/ActionMap` 或 `KeyListener`。JediTerm 已自带常用快捷键（复制/粘贴、全选），如需自定义可在 `TerminalPanel` 中添加： | ```java
terminal.getComponent().getInputMap(JComponent.WHEN_FOCUSED)
        .put(KeyStroke.getKeyStroke(KeyEvent.VK_C, InputEvent.CTRL_DOWN_MASK), "copy");
terminal.getComponent().getActionMap().put("copy", new AbstractAction(){
    public void actionPerformed(ActionEvent e){ terminal.copySelection(); }
});
``` |
| **4.5 样式统一** | 引入 **FlatLaf**（或系统默认 Look‑And‑Feel），在 `MainWindow` 启动时调用 `UIManager.setLookAndFeel(new FlatLightLaf());`，保持 UI 与原 JavaFX 视觉相近。 | 同上 `MainWindow` 示例。 |
| **4.6 移除 JavaFX 插件** | 删除 `pom.xml` 中的 `javafx-maven-plugin` 配置块。 | - |

---

## 5. 构建与运行
1. **编译**
   ```bash
   mvn clean compile   # Maven 会自动把模块化依赖放到 --module-path
   ```
2. **打包（可选）** – 使用 `maven-shade-plugin` 生成 Fat JAR（已在 pom 中配置），保持 `Main-Class` 为 `com.jgl.fxshell.Launcher`（或 `MainWindow`）。
   ```bash
   mvn package -Pshade   # 生成 target/FXShell‑fat.jar
   ```
3. **运行**（模块化方式）
   ```bash
   java --module-path target/classes:$(mvn dependency:build-classpath -Dmdep.outputFile=cp.txt && cat cp.txt) \
        -m com.jgl.fxshell/com.jgl.fxshell.Launcher
   ```
   或直接运行 Fat JAR：
   ```bash
   java -jar target/FXShell‑fat.jar
   ```
4. **自定义运行时（jlink）**（可选）
   ```bash
   jlink --module-path $JAVA_HOME/jmods:target/classes:$(cat cp.txt) \
         --add-modules com.jgl.fxshell,java.desktop,com.jediterm.terminal \
         --output custom-runtime
   ```
   生成的 `custom-runtime/bin/java` 即为仅包含必要模块的启动器，体积更小。

---

## 6. 验证要点
- **终端功能**：输入/输出、ANSI 颜色、滚动、复制‑粘贴、Ctrl+L 清屏等均正常。
- **业务功能**：SSH/SFTP、插件加载、日志、配置文件读取等保持原有行为。
- **UI 外观**：使用 FlatLaf 后，Swing 界面与原 JavaFX 视觉基本一致（颜色、字体、图标可自行微调）。
- **模块化检查**：`jdeps --module-path target/classes -summary target/classes` 确认仅依赖声明的模块。

---

## 7. 风险与对策
| 风险 | 可能影响 | 对策 |
|------|----------|------|
| **模块路径配置错误** | 编译或运行时报 `module not found`。 | 确保 `pom.xml` 中 `maven-compiler-plugin` 使用 `--module-path`（Maven 3.8+ 默认），或在 IDE 中手动设置模块路径。 |
| **自动模块冲突** | 两个不同版本的库被当作同名自动模块，导致 `java.lang.module.FindException`。 | 统一依赖版本，或在 `pom.xml` 中使用 `<dependencyManagement>` 强制版本。 |
| **JediTerm 与 Swing 线程** | 终端 UI 必须在 EDT，启动子进程不能阻塞 EDT。 | 在 `TerminalPanel` 构造函数中使用 `SwingUtilities.invokeLater` 包装 UI 添加，子进程在后台线程启动。 |
| **Look‑And‑Feel 与第三方组件冲突** | 某些自定义组件（如插件 UI）可能不兼容 FlatLaf。 | 仅在主窗口使用 FlatLaf，子窗口或插件可保留系统默认 LAF，或在插件中自行设置。 |
| **旧代码残留** | 未清理的 `javafx` 包引用导致编译错误。 | 全局搜索 `javafx`、`SwingNode`、`JFXPanel`，确保全部删除或替换。 |

---

## 8. 迁移清单（Checklist）
- [ ] 删除 `javafx-controls`、`javafx-fxml`、`javafx-swing` 依赖。
- [ ] 删除 `javafx-maven-plugin` 配置块。
- [ ] 添加 `com.formdev:flatlaf`（以及可选 `jediterm-terminal`）。
- [ ] 在 `module-info.java` 添加 `requires java.desktop;` 与 `requires com.jediterm.terminal;`。
- [ ] 创建 `MainWindow.java`（Swing 主框架）。
- [ ] 创建 `TerminalPanel.java`（JediTerm Swing 终端）。
- [ ] 替换所有 FXML 中的 `<SwingNode>` 为占位 `Pane` 并在对应 Controller 中注入 `TerminalPanel`。
- [ ] 迁移快捷键、事件处理至 Swing（`InputMap/ActionMap`）。
- [ ] 在入口类（`Launcher` 或 `MainWindow`）中设置 FlatLaf Look‑And‑Feel。
- [ ] 运行 `mvn clean compile` 确认无 `javafx` 包引用。
- [ ] 打包并运行，验证终端与业务功能完整。
- [ ]（可选）使用 `jlink` 生成自定义运行时镜像。

---

## 9. 参考文档
- **JediTerm 官方文档** – https://github.com/JetBrains/jediterm
- **Java Platform Module System (JPMS)** – https://openjdk.org/projects/jigsaw/
- **FlatLaf** – https://www.formdev.com/flatlaf/
- **Maven 与模块化** – https://maven.apache.org/plugins/maven-compiler-plugin/examples/module-info.html

---

*本方案已结合前文对依赖、模块声明、代码迁移的讨论，提供了完整的步骤、示例代码以及风险对策，直接写入 `SwingReplaceJavaFX.md` 供项目成员参考与执行。*