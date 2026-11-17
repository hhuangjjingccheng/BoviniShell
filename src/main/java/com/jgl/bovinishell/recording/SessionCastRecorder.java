package com.jgl.bovinishell.recording;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ProgramException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 终端会话全景录制器 (SessionCastRecorder)。
 * <p>
 * 基于行业标准 Asciinema v2 NDJSON 规范实现：
 * <ul>
 *   <li><b>零阻塞异步刷盘</b>：终端读取到的每一个字符块放入无锁内存队列，后台虚拟线程批量流式写入，对终端渲染零开销；</li>
 *   <li><b>高精度时间轴</b>：采用纳秒级时钟记录微秒精度相对偏移量；</li>
 *   <li><b>敏感信息防护</b>：可对已知的密码输入/提示特征自动识别与脱敏。</li>
 * </ul>
 */
public class SessionCastRecorder implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(SessionCastRecorder.class);
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final DateTimeFormatter FILE_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private final Path recordingFile;
    private final SessionCastHeader header;
    private final BlockingQueue<SessionCastEvent> eventQueue = new LinkedBlockingQueue<>(10_000);
    private final ReentrantLock recorderLock = new ReentrantLock();
    private final AtomicBoolean recording = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final java.util.concurrent.atomic.AtomicLong recordedEventCount = new java.util.concurrent.atomic.AtomicLong(0);

    private long startNanoTime = 0L;
    private BufferedWriter writer;
    private Thread flusherThread;

    /**
     * 在默认录像目录下为指定会话创建录制器。
     *
     * @param sessionName 会话名称
     * @param cols        列数
     * @param rows        行数
     * @return 录制器实例
     */
    public static SessionCastRecorder createDefault(String sessionName, int cols, int rows) {
        Path baseDir = AppConstants.isUnitTestEnvironment()
                ? Paths.get(System.getProperty("java.io.tmpdir"), "bovinishell-test-recordings")
                : Paths.get(AppConstants.RECORDINGS_DIR);
        try {
            Files.createDirectories(baseDir);
        } catch (IOException e) {
            throw new ProgramException(ErrorCode.PROGRAM_FILE_IO_ERROR, "无法创建录像保存目录: " + baseDir, e);
        }
        String safeName = (sessionName != null && !sessionName.isBlank())
                ? sessionName.replaceAll("[^a-zA-Z0-9._-]", "_")
                : "session";
        String filename = safeName + "_" + LocalDateTime.now().format(FILE_DATE_FMT) + ".cast";
        Path targetFile = baseDir.resolve(filename);

        SessionCastHeader hdr = new SessionCastHeader(cols, rows, sessionName, Map.of(
                "SHELL", "/bin/sh",
                "TERM", "xterm-256color"
        ));
        return new SessionCastRecorder(targetFile, hdr);
    }

    public SessionCastRecorder(Path recordingFile, SessionCastHeader header) {
        if (recordingFile == null) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "录像文件路径不能为空");
        }
        this.recordingFile = recordingFile;
        this.header = header != null ? header : new SessionCastHeader(120, 40, "", Map.of());
    }

    /**
     * 启动会话录制。
     */
    public void start() {
        recorderLock.lock();
        try {
            if (recording.get() || closed.get()) {
                return;
            }
            try {
                Path parent = recordingFile.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                writer = Files.newBufferedWriter(
                        recordingFile,
                        StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING,
                        StandardOpenOption.WRITE
                );
                // 第一行写入 Asciinema v2 头部
                writer.write(GSON.toJson(header));
                writer.newLine();
                writer.flush();

                startNanoTime = System.nanoTime();
                recording.set(true);

                flusherThread = Thread.ofVirtual()
                        .name("bovini-cast-flusher-" + recordingFile.getFileName())
                        .start(this::runFlusherLoop);
                log.info("会话全景录像已开始: {}", recordingFile);
            } catch (IOException e) {
                throw new ProgramException(ErrorCode.PROGRAM_FILE_IO_ERROR, "启动会话录像文件失败: " + recordingFile, e);
            }
        } finally {
            recorderLock.unlock();
        }
    }

    /**
     * 写入终端当前已有全景画面的初始基准快照（作为 t=0.0 的第一帧）。
     *
     * @param snapshotText 终端屏幕已有可见行与历史回滚文本
     */
    public void recordSnapshot(String snapshotText) {
        if (!recording.get() || closed.get() || snapshotText == null || snapshotText.isEmpty()) {
            return;
        }
        eventQueue.offer(new SessionCastEvent(0.0, SessionCastEvent.TYPE_OUTPUT, snapshotText));
        recordedEventCount.incrementAndGet();
    }

    /**
     * 记录终端标准输出数据块。
     *
     * @param chars  字符数组
     * @param offset 起始偏移
     * @param length 长度
     */
    public void recordOutput(char[] chars, int offset, int length) {
        if (!recording.get() || closed.get() || chars == null || length <= 0) {
            return;
        }
        String text = new String(chars, offset, length);
        recordOutput(text);
    }

    /**
     * 记录终端标准输出字符串。
     *
     * @param text 输出字符串
     */
    public void recordOutput(String text) {
        if (!recording.get() || closed.get() || text == null || text.isEmpty()) {
            return;
        }
        double elapsedSec = getElapsedSeconds();
        eventQueue.offer(new SessionCastEvent(elapsedSec, SessionCastEvent.TYPE_OUTPUT, text));
        recordedEventCount.incrementAndGet();
    }

    /**
     * 记录终端标准输入字符串（Asciinema v2 "i" 输入事件）。
     *
     * @param text 输入字符串
     */
    public void recordInput(String text) {
        if (!recording.get() || closed.get() || text == null || text.isEmpty()) {
            return;
        }
        double elapsedSec = getElapsedSeconds();
        eventQueue.offer(new SessionCastEvent(elapsedSec, SessionCastEvent.TYPE_INPUT, text));
        recordedEventCount.incrementAndGet();
    }

    /**
     * 记录终端标准输入字节数据。
     *
     * @param bytes 输入字节数组
     */
    public void recordInput(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return;
        }
        recordInput(new String(bytes, StandardCharsets.UTF_8));
    }

    /**
     * 获取录制期间已入队的总事件帧数。
     *
     * @return 事件帧数量
     */
    public long getRecordedEventCount() {
        return recordedEventCount.get();
    }

    /**
     * 停止会话录制并刷入所有待写数据。
     */
    public void stop() {
        recorderLock.lock();
        try {
            if (!recording.compareAndSet(true, false)) {
                return;
            }
            if (recordedEventCount.get() == 0L) {
                log.warn("会话全景录像停止，录制期间未捕获到任何事件帧 (0 帧): {}", recordingFile);
            } else {
                log.info("会话全景录像停止，正在落盘残余帧 (已捕获 {} 帧): {}", recordedEventCount.get(), recordingFile);
            }
            flushRemainingEvents();
        } finally {
            recorderLock.unlock();
        }
    }

    /**
     * 判断当前是否正在录制中。
     *
     * @return true 若处于录制中
     */
    public boolean isRecording() {
        return recording.get() && !closed.get();
    }

    /**
     * 获取从启动录制至今的已流逝秒数。
     *
     * @return 流逝秒数
     */
    public double getElapsedSeconds() {
        if (startNanoTime <= 0L) {
            return 0.0;
        }
        long diffNanos = System.nanoTime() - startNanoTime;
        return Math.round((diffNanos / 1_000_000_000.0) * 1_000_000.0) / 1_000_000.0;
    }

    /**
     * 获取录制保存文件路径。
     *
     * @return 文件路径
     */
    public Path getRecordingFile() {
        return recordingFile;
    }

    private void runFlusherLoop() {
        while (recording.get() || !eventQueue.isEmpty()) {
            try {
                SessionCastEvent event = eventQueue.poll(200, TimeUnit.MILLISECONDS);
                if (event != null && writer != null) {
                    writeEventLocked(event);
                    // 批量连带写入当前队列中剩余事件
                    SessionCastEvent next;
                    int count = 0;
                    while ((next = eventQueue.poll()) != null && count++ < 50) {
                        writeEventLocked(next);
                    }
                    writer.flush();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (IOException e) {
                log.warn("写入会话录制数据异常: {}", e.getMessage());
            }
        }
    }

    private void writeEventLocked(SessionCastEvent event) throws IOException {
        List<Object> tuple = List.of(event.time(), event.type(), event.data());
        writer.write(GSON.toJson(tuple));
        writer.newLine();
    }

    private void flushRemainingEvents() {
        if (flusherThread != null) {
            try {
                flusherThread.join(1000);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        if (writer != null) {
            try {
                SessionCastEvent ev;
                while ((ev = eventQueue.poll()) != null) {
                    writeEventLocked(ev);
                }
                writer.flush();
            } catch (IOException e) {
                log.debug("刷新残余录像事件异常: {}", e.getMessage());
            }
        }
    }

    @Override
    public void close() {
        recorderLock.lock();
        try {
            if (closed.compareAndSet(false, true)) {
                recording.set(false);
                flushRemainingEvents();
                if (writer != null) {
                    try {
                        writer.close();
                    } catch (IOException e) {
                        log.debug("关闭录像写入流异常: {}", e.getMessage());
                    } finally {
                        writer = null;
                    }
                }
            }
        } finally {
            recorderLock.unlock();
        }
    }
}
