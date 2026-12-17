package com.jgl.bovinishell.mcp.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.mcp.protocol.JsonRpcMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * MCP 长耗时工具进度上报接口 ({@code notifications/progress})。
 * <p>
 * 提供基于单槽最新值合并器与独立虚拟写线程的 {@link CoalescingSseProgressSink}，
 * 保证慢消费客户端绝不堆积内存，更不会阻塞上游工具执行线程。
 */
@FunctionalInterface
public interface McpProgressSink {

    /**
     * 空实现进度接收器（普通 JSON 请求或客户端未携带 {@code _meta.progressToken} 时使用）。
     */
    McpProgressSink NOOP = (progress, total, message) -> {
    };

    /**
     * 上报一条进度更新。
     *
     * @param progress 当前已完成进度值（单调递增）
     * @param total    可选的总量（可为 null）
     * @param message  可选的简明阶段说明
     */
    void report(double progress, Double total, String message);

    /**
     * 单槽最新值合并 SSE 进度流写入器（对标高可靠异步背压合并模型）。
     */
    final class CoalescingSseProgressSink implements McpProgressSink, AutoCloseable {
        private static final Logger log = LoggerFactory.getLogger(CoalescingSseProgressSink.class);

        private record ProgressSnapshot(double progress, Double total, String message) {
        }

        private final OutputStream outputStream;
        private final JsonElement progressToken;
        private final ReentrantLock streamWriteLock;
        private final ReentrantLock slotLock = new ReentrantLock();
        private final Condition slotChanged = slotLock.newCondition();
        private final CountDownLatch writerDone = new CountDownLatch(1);

        private ProgressSnapshot pendingSlot;
        private double lastSubmittedProgress = Double.NEGATIVE_INFINITY;
        private String lastSubmittedMessage = null;
        private boolean closed = false;
        private volatile boolean broken = false;

        public CoalescingSseProgressSink(OutputStream outputStream,
                                         JsonElement progressToken,
                                         ReentrantLock streamWriteLock) {
            this.outputStream = outputStream;
            this.progressToken = progressToken;
            this.streamWriteLock = streamWriteLock != null ? streamWriteLock : new ReentrantLock();
            AppExecutors.virtualExecutor().execute(this::writerLoop);
        }

        @Override
        public void report(double progress, Double total, String message) {
            if (broken || progressToken == null || progressToken.isJsonNull()) {
                return;
            }
            slotLock.lock();
            try {
                if (closed) {
                    return;
                }
                if (progress < lastSubmittedProgress
                        || (progress == lastSubmittedProgress && Objects.equals(message, lastSubmittedMessage))) {
                    return;
                }
                lastSubmittedProgress = progress;
                lastSubmittedMessage = message;
                pendingSlot = new ProgressSnapshot(progress, total, message);
                slotChanged.signal();
            } finally {
                slotLock.unlock();
            }
        }

        private void writerLoop() {
            try {
                while (true) {
                    ProgressSnapshot toSend;
                    slotLock.lock();
                    try {
                        while (pendingSlot == null && !closed) {
                            try {
                                slotChanged.await();
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                return;
                            }
                        }
                        if (pendingSlot == null) {
                            return;
                        }
                        toSend = pendingSlot;
                        pendingSlot = null;
                    } finally {
                        slotLock.unlock();
                    }
                    if (!writeProgressFrame(toSend)) {
                        broken = true;
                        return;
                    }
                }
            } finally {
                writerDone.countDown();
            }
        }

        private boolean writeProgressFrame(ProgressSnapshot snapshot) {
            JsonObject notif = new JsonObject();
            notif.addProperty("jsonrpc", JsonRpcMessage.JSONRPC_VERSION);
            notif.addProperty("method", "notifications/progress");
            JsonObject params = new JsonObject();
            params.add("progressToken", progressToken);
            params.addProperty("progress", snapshot.progress());
            if (snapshot.total() != null) {
                params.addProperty("total", snapshot.total());
            }
            if (snapshot.message() != null && !snapshot.message().isBlank()) {
                params.addProperty("message", snapshot.message());
            }
            notif.add("params", params);

            String frame = "event: message\ndata: " + JsonRpcMessage.gson().toJson(notif) + "\n\n";
            streamWriteLock.lock();
            try {
                outputStream.write(frame.getBytes(StandardCharsets.UTF_8));
                outputStream.flush();
                return true;
            } catch (IOException e) {
                log.debug("写入 MCP SSE 进度帧失败（客户端可能已断开）: {}", e.getMessage());
                return false;
            } finally {
                streamWriteLock.unlock();
            }
        }

        @Override
        public void close() {
            slotLock.lock();
            try {
                closed = true;
                slotChanged.signalAll();
            } finally {
                slotLock.unlock();
            }
            try {
                writerDone.await(1, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
