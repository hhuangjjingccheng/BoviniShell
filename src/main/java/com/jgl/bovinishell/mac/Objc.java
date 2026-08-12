package com.jgl.bovinishell.mac;

import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.Function;

import java.util.Arrays;
import java.util.List;

/**
 * 轻量 Objective-C 桥：只封装 objc_msgSend / sel_registerName。
 * 所有 NSWindow 调用都走这里。
 */
public final class Objc {

    private static final NativeLibrary OBJC = NativeLibrary.getInstance("objc");
    private static final Function OBJC_MSG_SEND = OBJC.getFunction("objc_msgSend");
    private static final Function SEL_REGISTER_NAME = OBJC.getFunction("sel_registerName");
    private static final Function CLASS_GET_NAME = OBJC.getFunction("class_getName");
    private static final Function OBJC_GET_CLASS = OBJC.getFunction("objc_getClass");

    private Objc() {}

    /**
     * 获取 Objective-C 类对象（Class），用于调用类方法。
     *
     * @param name 类名
     * @return 代表 Objective-C 类的指针
     */
    public static Pointer getClass(String name) {
        return (Pointer) OBJC_GET_CLASS.invoke(Pointer.class, new Object[]{name});
    }

    /**
     * 获取对象的 Objective-C 类名（主要用于诊断）。
     *
     * @param obj 对象指针
     * @return 对象的类名，若为空则返回 "&lt;nil&gt;"，未知返回 "&lt;unknown&gt;"
     */
    public static String className(Pointer obj) {
        if (obj == null || Pointer.nativeValue(obj) == 0L) {
            return "<nil>";
        }
        Pointer cls = (Pointer) OBJC_MSG_SEND.invoke(Pointer.class, new Object[]{obj, sel("class")});
        Pointer namePtr = (Pointer) CLASS_GET_NAME.invoke(Pointer.class, new Object[]{cls});
        return namePtr == null ? "<unknown>" : namePtr.getString(0);
    }

    /**
     * NSPoint / CGPoint 结构体（ByValue），用于向 Objective-C 方法传递点坐标。
     * 在 arm64 ABI 下，作为 HFA（Homogeneous Floating-point Aggregate）
     * 通过 d0/d1 浮点寄存器传递。
     * JNA 的 Structure.ByValue 保证正确的 by-value 传递语义。
     */
    public static class NSPoint extends Structure implements Structure.ByValue {
        public double x;
        public double y;

        public NSPoint() { super(); }

        public NSPoint(double x, double y) {
            super();
            this.x = x;
            this.y = y;
        }

        @Override
        protected List<String> getFieldOrder() {
            return Arrays.asList("x", "y");
        }
    }

    /**
     * NSRect / CGRect 结构体（ByValue）。
     * 内存布局等价于 { CGPoint origin; CGSize size; }，此处平铺为 4 个 double。
     * 用于读取 -bounds / -frame 等返回结构体的方法。
     */
    public static class NSRect extends Structure implements Structure.ByValue {
        public double x;
        public double y;
        public double width;
        public double height;

        public NSRect() { super(); }

        public NSRect(double x, double y, double width, double height) {
            super();
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        @Override
        protected List<String> getFieldOrder() {
            return Arrays.asList("x", "y", "width", "height");
        }
    }

    /**
     * 调用返回 NSString 的方法并转为 Java String（经 UTF8String）。
     * 诊断用途：转储 NSColor 描述等。
     *
     * @param target 目标对象指针
     * @param selector 方法选择器指针
     * @param args 传递给方法的参数
     * @return 转换后的 Java 字符串
     */
    public static String msgSendString(Pointer target, Pointer selector, Object... args) {
        Pointer nsString = msgSend(target, selector, args);
        if (nsString == null || Pointer.nativeValue(nsString) == 0L) {
            return "<nil>";
        }
        Pointer utf8 = msgSend(nsString, sel("UTF8String"));
        return utf8 == null || Pointer.nativeValue(utf8) == 0L ? "<nil>" : utf8.getString(0);
    }

    /**
     * 注册或获取 Objective-C 的 SEL（对应 sel_registerName(const char*)）。
     *
     * @param name 方法名称
     * @return 对应的方法选择器指针
     */
    public static Pointer sel(String name) {
        return (Pointer) SEL_REGISTER_NAME.invoke(Pointer.class, new Object[]{name});
    }

    /**
     * 调用返回 id / void 的方法（void 时忽略返回值）。
     *
     * @param target 目标对象指针
     * @param selector 方法选择器指针
     * @param args 传递给方法的参数
     * @return 返回的对象指针
     */
    public static Pointer msgSend(Pointer target, Pointer selector, Object... args) {
        Object[] call = new Object[args.length + 2];
        call[0] = target;
        call[1] = selector;
        System.arraycopy(args, 0, call, 2, args.length);
        return (Pointer) OBJC_MSG_SEND.invoke(Pointer.class, call);
    }

    /**
     * 调用返回 void 的 Objective-C 方法。
     * 与 msgSend 区别：使用 void.class 作为返回类型，避免 JNA 错误解读返回寄存器。
     * 主要用于 setBoundsOrigin: / setFrameOrigin: 等不返回值的方法。
     *
     * @param target 目标对象指针
     * @param selector 方法选择器指针
     * @param args 传递给方法的参数
     */
    public static void msgSendVoid(Pointer target, Pointer selector, Object... args) {
        Object[] call = new Object[args.length + 2];
        call[0] = target;
        call[1] = selector;
        System.arraycopy(args, 0, call, 2, args.length);
        OBJC_MSG_SEND.invoke(void.class, call);
    }

    /**
     * 调用返回 NSInteger(NSUInteger) 的方法，例如 styleMask。
     *
     * @param target 目标对象指针
     * @param selector 方法选择器指针
     * @param args 传递给方法的参数
     * @return 返回的长整型值
     */
    public static Long msgSendLong(Pointer target, Pointer selector, Object... args) {
        Object[] call = new Object[args.length + 2];
        call[0] = target;
        call[1] = selector;
        System.arraycopy(args, 0, call, 2, args.length);
        return (Long) OBJC_MSG_SEND.invoke(Long.class, call);
    }

    /**
     * 调用返回 NSRect（结构体按值返回）的方法，例如 -bounds / -frame。
     * arm64 下 NSRect 为 4 个 double 的 HFA，经 d0-d3 浮点寄存器返回，
     * JNA + libffi 依据 ByValue 结构体类型自动适配正确的 ABI。
     *
     * @param target 目标对象指针
     * @param selector 方法选择器指针
     * @param args 传递给方法的参数
     * @return 返回的 NSRect 结构体对象
     */
    public static NSRect msgSendRect(Pointer target, Pointer selector, Object... args) {
        Object[] call = new Object[args.length + 2];
        call[0] = target;
        call[1] = selector;
        System.arraycopy(args, 0, call, 2, args.length);
        return (NSRect) OBJC_MSG_SEND.invoke(NSRect.class, call);
    }
}
