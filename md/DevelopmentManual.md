# BoviniShell 开发规范与核心机制说明文档

本文档用于记录和沉淀 BoviniShell 在开发过程中的核心设计机制、交互优化方案以及公共提取的规范，方便后续开发和扩展。

## 1. 弹出菜单（Popup）交互防闪烁优化

### 1.1 背景问题
在实现“点击按钮弹出下拉菜单（如项目选择、历史记录、选项）”时，经常遇到**连击闪烁**的问题：
因为弹窗（JPopupMenu）在点击外部区域或自身按钮时会自动因为失去焦点而关闭，而按钮绑定的 `ActionListener` 依然会被触发，从而导致弹框刚关闭又被立刻创建弹出，视觉上表现为闪烁无法关闭。

### 1.2 解决方案
提取了公用的弹出菜单工具类 `PopupMenuUtils`，基于**时间戳拦截**的机制来解决。

### 1.3 使用规范
当需要为一个按钮（或其他触发器）绑定弹框功能时，请遵循以下模板调用：

```java
import com.jgl.bovinishell.utils.PopupMenuUtils;

private void toggleMyPopup() {
    // 1. 拦截重复开启：如果弹窗刚刚关闭（200ms内），则拦截此次点击事件
    if (PopupMenuUtils.shouldBlockPopupReopen(myButton)) {
        return;
    }

    // 2. 创建弹窗
    JPopupMenu popup = new JPopupMenu();
    
    // 3. 安装生命周期监听器：弹窗关闭时会在 myButton 上打上时间戳
    PopupMenuUtils.installToggleListener(popup, myButton);
    
    // ... 添加菜单项或定制布局 ...
    
    // 4. 显示弹窗
    popup.show(myButton, 0, myButton.getHeight());
}
```

---

## 2. 统一异常处理与展示

### 2.1 背景问题
系统不同地方抛出的异常往往被分散处理或只在控制台输出，缺乏统一的用户端界面提示；原生 JOptionPane 对异常的展示过于简陋，体验不佳。

### 2.2 解决方案
构建了“异常基类 + 全局异常捕获器 + 高级异常对话框”的闭环。
1. **`ErrorCode` 枚举**：定义了不同类型的错误码、分类徽章（如网络、安全、IO）、可读的错误消息和排查建议（suggestion）。
2. **`BaseException` 基类**：支持携带 `ErrorCode` 及底层异常堆栈。
3. **`ExceptionDialog` UI**：自绘了高级异常弹框，支持错误分类高亮、人性化的操作建议、发生时间，以及可折叠的详细堆栈信息追踪（Stack Trace）。
4. **`GlobalExceptionHandler`**：在 `Thread.setDefaultUncaughtExceptionHandler` 中进行全局兜底拦截。

### 2.3 使用规范
在业务开发中，抛出或转换异常时，**不需要手动编写弹框代码**，只需抛出携带 `ErrorCode` 的 `BaseException`：

```java
import com.jgl.bovinishell.exception.BaseException;
import com.jgl.bovinishell.exception.ErrorCode;

public void connectToServer() {
    try {
        // ... 连接逻辑 ...
    } catch (JSchException e) {
        // 遇到已知异常，直接包装为业务级 BaseException 抛出即可
        throw new BaseException(ErrorCode.SSH_CONNECTION_FAILED, "用户名或密码错误", e);
    }
}
```

任何未被捕获的 `BaseException`（或普通 `Exception`）最终都会流转至全局异常处理器，并自动通过 `ExceptionDialog` 为用户呈现美观、易懂的高级错误排查面板。
