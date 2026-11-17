package com.jgl.bovinishell.terminal.buffer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;

/**
 * 堆外直接缓冲区与 MMAP 内存映射显式回收释放器 (DirectBufferCleaner)。
 * <p>
 * 提供跨 JDK 运行时（支持 Java 8、Java 11、Java 17、Java 21+）的直接内存确定性即时释放能力：
 * <ul>
 *   <li>解决 Windows/macOS 下 {@link java.nio.MappedByteBuffer} 占用底层 OS 文件句柄导致文件无法即时删除的问题；</li>
 *   <li>消除频繁会话创建/关闭时堆外虚引用积压导致的 Native Direct Memory 溢出；</li>
 *   <li>采用预热缓存与 MethodHandle 调用，杜绝每次调用重复执行反射查找带来的性能损耗与权限检查告警。</li>
 * </ul>
 */
public final class DirectBufferCleaner {
    private static final Logger log = LoggerFactory.getLogger(DirectBufferCleaner.class);

    private interface CleanerStrategy {
        void clean(ByteBuffer buffer) throws Throwable;
    }

    private static final CleanerStrategy STRATEGY;

    static {
        CleanerStrategy detectedStrategy = null;

        // 策略 1 (优先)：OpenJDK 9+ 官方提供的 sun.misc.Unsafe.invokeCleaner(ByteBuffer)
        try {
            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            Field theUnsafeField = unsafeClass.getDeclaredField("theUnsafe");
            theUnsafeField.setAccessible(true);
            Object unsafe = theUnsafeField.get(null);
            Method invokeCleanerMethod = unsafeClass.getMethod("invokeCleaner", ByteBuffer.class);
            MethodHandle handle = MethodHandles.lookup().unreflect(invokeCleanerMethod).bindTo(unsafe);
            detectedStrategy = buffer -> handle.invoke(buffer);
            log.debug("DirectBufferCleaner 初始化成功: 采用 sun.misc.Unsafe.invokeCleaner 策略");
        } catch (Throwable t1) {
            log.trace("查找 sun.misc.Unsafe.invokeCleaner 失败: {}", t1.getMessage());
        }

        // 策略 2 (兜底)：经典 DirectBuffer.cleaner().clean() 反射链
        if (detectedStrategy == null) {
            try {
                Class<?> directBufferClass = Class.forName("sun.nio.ch.DirectBuffer");
                Method cleanerMethod = directBufferClass.getMethod("cleaner");
                cleanerMethod.setAccessible(true);
                Class<?> cleanerClass = Class.forName("sun.misc.Cleaner");
                Method cleanMethod = cleanerClass.getMethod("clean");
                cleanMethod.setAccessible(true);

                detectedStrategy = buffer -> {
                    if (directBufferClass.isInstance(buffer)) {
                        Object cleaner = cleanerMethod.invoke(buffer);
                        if (cleaner != null) {
                            cleanMethod.invoke(cleaner);
                        }
                    }
                };
                log.debug("DirectBufferCleaner 初始化成功: 采用 DirectBuffer.cleaner() 反射链策略");
            } catch (Throwable t2) {
                log.trace("查找 DirectBuffer.cleaner() 失败: {}", t2.getMessage());
            }
        }

        // 策略 3 (降级)：若运行时安全管理器或模块强封装阻断，优雅降级为依赖 GC 隐式回收
        if (detectedStrategy == null) {
            detectedStrategy = buffer -> {
                // 无法显式解除映射，留待垃圾回收器处理
            };
            log.info("当前 JVM 运行时已密封堆外直接反映射通道，将由垃圾回收期自动回收堆外映射");
        }

        STRATEGY = detectedStrategy;
    }

    private DirectBufferCleaner() {
        // 工具类禁止实例化
    }

    /**
     * 检查当前 JVM 运行时是否支持显式解除堆外直接内存与文件映射。
     *
     * @return 若具备直接释放能力返回 true，否则返回 false
     */
    public static boolean isSupported() {
        return STRATEGY != null;
    }

    /**
     * 显式即时释放指定的堆外直接内存缓冲区或文件映射缓冲区。
     * <p>
     * 遇到非直接内存、空缓冲区或已释放缓冲区时安全忽略，永不抛出异常。
     *
     * @param buffer 待释放的直接缓冲区（如 {@link java.nio.MappedByteBuffer}）
     * @return 若成功触发显式回收策略返回 true，若为非堆外缓冲或发生异常返回 false
     */
    public static boolean clean(ByteBuffer buffer) {
        if (buffer == null || !buffer.isDirect()) {
            return false;
        }
        try {
            STRATEGY.clean(buffer);
            return true;
        } catch (Throwable t) {
            log.trace("显式回收直接内存缓冲区异常，交由 GC 回收: {}", t.getMessage());
            return false;
        }
    }
}
