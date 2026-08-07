
下面给你一份可直接落地的路线 3 完整编码方案（纯 JavaFX Stage + JNA 操作 macOS NSWindow，不引入 Swing）。整条链路分 4 个文件，外加依赖与 JVM 参数配置。

一、核心原理
JavaFX 在 macOS 上每个 Stage 底层都包了一个 NSWindow*（Glass 层）。我们要做三件事：

拿到这个 NSWindow* —— 通过内部 API com.sun.glass.ui.Window.getNativeWindow()（返回 long，即 NSWindow*）。
用 JNA 调 objc_msgSend 给这个 window 发 Objective-C 消息，设置：
setCollectionBehavior: = NSWindowCollectionBehaviorFullScreenPrimary（绿泡泡可进原生全屏，且保留 toolbar）
setTitleVisibility: = NSWindowTitleHidden + setTitlebarAppearsTransparent: YES（系统标题栏透明，露出你的自定义标题栏）
setStyleMask: 追加 NSFullSizeContentViewWindowMask（内容区铺满到顶，自定义标题栏落在 y=0）
toggleFullScreen: 程序化进/出全屏。
关于你截图里"顶部被菜单栏遮挡"：原生 FullScreen Space 下，macOS 菜单栏是滑出式覆盖（Safari 也是这行为）。要彻底消除，见文末"彻底无遮挡"方案（隐藏 app 菜单栏）。

二、依赖与 JVM 参数
Maven（pom.xml）

xml
<dependency>
<groupId>net.java.dev.jna</groupId>
<artifactId>jna</artifactId>
<version>5.14.0</version> <!-- 5.13+ 自带 Apple Silicon arm64 native -->
</dependency>
必须加的 JVM 参数（JavaFX 17+ 模块隔离，否则访问 com.sun.glass.ui 会 IllegalAccessError）：

--add-exports javafx.graphics/com.sun.glass.ui=ALL-UNNAMED
放在 javafx-maven-plugin 的 <options> 里，或 jpackage/IDEA Run Configuration → VM options。

三、文件 1：Objc.java（JNA 绑定 objc_msgSend）
java
package com.yourapp.mac;

import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;

/**
* 轻量 Objective-C 桥：只封装 objc_msgSend / sel_registerName。
* 所有 NSWindow 调用都走这里。
  */
  public final class Objc {

  private static final NativeLibrary OBJC = NativeLibrary.getInstance("objc");
  private static final com.sun.jna.Function OBJC_MSG_SEND = OBJC.getFunction("objc_msgSend");
  private static final com.sun.jna.Function SEL_REGISTER_NAME = OBJC.getFunction("sel_registerName");

  private Objc() {}

  /** SEL sel_registerName(const char*) */
  public static Pointer sel(String name) {
  return (Pointer) SEL_REGISTER_NAME.invoke(Pointer.class, new Object[]{name});
  }

  /** 调返回 id / void 的方法（void 时忽略返回值） */
  public static Pointer msgSend(Pointer target, Pointer selector, Object... args) {
  Object[] call = new Object[args.length + 2];
  call[0] = target;
  call[1] = selector;
  System.arraycopy(args, 0, call, 2, args.length);
  return (Pointer) OBJC_MSG_SEND.invoke(Pointer.class, call);
  }

  /** 调返回 NSInteger(NSUInteger) 的方法，例如 styleMask */
  public static Long msgSendLong(Pointer target, Pointer selector, Object... args) {
  Object[] call = new Object[args.length + 2];
  call[0] = target;
  call[1] = selector;
  System.arraycopy(args, 0, call, 2, args.length);
  return (Long) OBJC_MSG_SEND.invoke(Long.class, call);
  }
  }
  ⚠️ 整数参数必须传 long（不能用 int）。objc_msgSend 在 arm64/x86_64 上把整数放 64 位寄存器，传 int 会让方法读到高位脏数据。所以我下面的常量与方法都统一用 long。

四、文件 2：MacWindowHacker.java（封装 NSWindow 操作）
java
package com.yourapp.mac;

import com.sun.glass.ui.Window;
import com.sun.jna.Pointer;
import javafx.stage.Stage;

/**
* 把一个 JavaFX Stage 的底层 NSWindow 改造为「可原生全屏 + 透明标题栏 + 内容铺满」。
* 必须在 JavaFX Application Thread 上、且 stage.show() 之后调用。
  */
  public final class MacWindowHacker {

  // ---- NSWindowCollectionBehavior ----
  public static final long FULL_SCREEN_PRIMARY = 1L << 7;   // 128：允许原生全屏并保留 toolbar

  // ---- NSWindowStyleMask ----
  public static final long FULL_SIZE_CONTENT_VIEW = 1L << 15; // 32768：内容区延伸到标题栏之下

  // ---- NSWindowTitleVisibility ----
  public static final long TITLE_HIDDEN = 1L;

  private final Pointer nsWindow;

  public MacWindowHacker(Stage stage) {
  this.nsWindow = new Pointer(findNativeWindow(stage));
  }

  /** 绿泡泡可进原生全屏（保留 toolbar，全屏时你的自定义标题栏也跟着显示） */
  public void enableFullScreen() {
  Objc.msgSend(nsWindow, Objc.sel("setCollectionBehavior:"), FULL_SCREEN_PRIMARY);
  }

  /** 系统标题栏透明 + 内容铺满到顶（你的自定义标题栏就排在 y=0） */
  public void setTransparentTitleBar() {
  Objc.msgSend(nsWindow, Objc.sel("setTitleVisibility:"), TITLE_HIDDEN);
  Objc.msgSend(nsWindow, Objc.sel("setTitlebarAppearsTransparent:"), 1L);
  long mask = Objc.msgSendLong(nsWindow, Objc.sel("styleMask"));
  Objc.msgSend(nsWindow, Objc.sel("setStyleMask:"), mask | FULL_SIZE_CONTENT_VIEW);
  }

  /** 程序化进/出全屏（sender 传 NULL 即可） */
  public void toggleFullScreen() {
  Objc.msgSend(nsWindow, Objc.sel("toggleFullScreen:"), Pointer.NULL);
  }

  /** 彻底隐藏 macOS 菜单栏（仅本 app 激活时），消除顶部滑出遮挡，最贴近 IDEA */
  public void hideMenuBar() {
  com.sun.glass.ui.Application.GetApplication().getMenuBar().setVisible(false);
  }

  /** 从 Stage 反查其 Glass NSWindow 指针（匹配坐标，多窗口时取第一个可见的兜底） */
  private static long findNativeWindow(Stage stage) {
  int sx = (int) stage.getX();
  int sy = (int) stage.getY();
  int sw = (int) stage.getWidth();
  int sh = (int) stage.getHeight();
  for (Window w : Window.getWindows()) {
  if (w.isVisible() && w.getX() == sx && w.getY() == sy
  && w.getWidth() == sw && w.getHeight() == sh) {
  return w.getNativeWindow();
  }
  }
  // 兜底：第一个可见窗口
  return Window.getWindows().stream()
  .filter(Window::isVisible)
  .findFirst()
  .map(Window::getNativeWindow)
  .orElse(0L);
  }
  }
  五、文件 3：在 start() 里接线（含全屏按钮）
  java
  package com.yourapp;

import com.yourapp.mac.MacWindowHacker;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;

public class MainApp extends Application {

    @Override
    public void start(Stage stage) {
        // 自定义标题栏（放最顶部，全屏时它就在 y=0）
        BorderPane root = new BorderPane();
        Button fullBtn = new Button("进入全屏");
        root.setTop(fullBtn);

        Scene scene = new Scene(root, 1200, 800);
        stage.setScene(scene);
        stage.show();   // 必须先 show，NSWindow 才创建

        // 必须在 FX Application Thread（macOS 即 AppKit 线程）上操作 NSWindow
        if (System.getProperty("os.name").toLowerCase().contains("mac")) {
            MacWindowHacker hacker = new MacWindowHacker(stage);
            hacker.enableFullScreen();
            hacker.setTransparentTitleBar();
            // 想要「彻底无遮挡、菜单栏也不弹」就加这一行：
            // hacker.hideMenuBar();

            fullBtn.setOnAction(e -> hacker.toggleFullScreen());
        }
    }

    public static void main(String[] args) {
        Platform.startup(() -> new MainApp().start(new Stage()));
        // 或直接用 launch(); 二选一
    }
}
六、关键常量对照表
常量	值	作用
FULL_SCREEN_PRIMARY (1<<7)	128	绿泡泡进原生全屏，保留 toolbar
FULL_SIZE_CONTENT_VIEW (1<<15)	32768	内容铺满到标题栏下，自定义标题栏到顶
TITLE_HIDDEN	1	系统标题文字隐藏（标题栏变透明背景）
七、注意事项（踩坑点）
线程：所有 NSWindow 调用必须在 JavaFX Application Thread（macOS 上即 AppKit 主线程）。按钮事件天然在；其他时机用 Platform.runLater(...) 包一层。
时机：getNativeWindow() 在 stage.show() 之后才有值，务必先 show() 再 new MacWindowHacker(stage)。
Apple Silicon：objc_msgSend 在 arm64 上整数参数走 64 位寄存器，所以 所有整数参数用 long，勿用 int（setTitlebarAppearsTransparent: 的 BOOL YES 传 1L 即可，低字节为 1 不影响）。
内部 API：com.sun.glass.ui.* 是 JDK 内部包，生产环境建议打 jpackage 时固化 --add-exports，避免升级 JDK 版本失效。
菜单栏遮挡的真相：原生 FullScreen Space 下，菜单栏滑出式覆盖是 macOS 标准行为（Safari/Xcode 亦然）。要 100% 复刻 IDEA（菜单栏常驻且不遮挡），用 hideMenuBar() 把本 app 的菜单栏隐藏即可；如果你还想保留菜单栏但又不被遮挡，只能退回路线 1（JBR）或路线 2（JFXPanel+最大化）。
八、验证步骤
bash
# 1. 加 JVM 参数运行
mvn javafx:run   # 已在 pom 的 javafx-maven-plugin 里配好 --add-exports

# 2. 点「进入全屏」按钮（或点窗口绿泡泡）
# 期望：进入原生全屏，自定义标题栏浮在顶部、内容铺满；
#       若加了 hideMenuBar()，则菜单栏不再弹出、顶部零遮挡。
需要我把这三份文件直接落成一个独立的 Maven 示例工程（含 pom.xml + 目录结构）放到你指定目录吗？或者你想先接进现有 JavaFX app，我可以把 MacWindowHacker 适配成你当前的 start() 代码。

