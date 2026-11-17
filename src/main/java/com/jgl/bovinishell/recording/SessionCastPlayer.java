package com.jgl.bovinishell.recording;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ProgramException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Asciinema v2 录像播放控制器 (SessionCastPlayer)。
 * <p>
 * 支持播放、暂停、停止、时间轴任意跳转以及 0.5x ~ 4.0x 动态倍速调节。
 */
public class SessionCastPlayer implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(SessionCastPlayer.class);
    private static final Gson GSON = new Gson();

    /**
     * 播放器运行态枚举。
     */
    public enum PlayerState {
        IDLE,
        PLAYING,
        PAUSED,
        STOPPED
    }

    private final Path castFile;
    private SessionCastHeader header;
    private final List<SessionCastEvent> events = new ArrayList<>();
    private double totalDurationSeconds = 0.0;

    private final AtomicReference<PlayerState> state = new AtomicReference<>(PlayerState.IDLE);
    private final AtomicBoolean loopRunning = new AtomicBoolean(false);
    private volatile double playbackSpeed = 1.0;
    private volatile int currentEventIndex = 0;
    private volatile double currentPlaySeconds = 0.0;
    private final ReentrantLock playerLock = new ReentrantLock();

    private final List<Consumer<String>> outputListeners = new CopyOnWriteArrayList<>();
    private final List<BiConsumer<Double, Double>> progressListeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<PlayerState>> stateListeners = new CopyOnWriteArrayList<>();

    private Thread playbackThread;

    public SessionCastPlayer(Path castFile) {
        if (castFile == null) {
            throw new ProgramException(ErrorCode.PROGRAM_INVALID_PARAMETER, "播放目标文件不能为空");
        }
        this.castFile = castFile;
        loadCastFile();
    }

    private void loadCastFile() {
        if (!Files.isRegularFile(castFile)) {
            throw new ProgramException(ErrorCode.PROGRAM_FILE_IO_ERROR, "录像文件不存在: " + castFile);
        }
        try (BufferedReader reader = Files.newBufferedReader(castFile, StandardCharsets.UTF_8)) {
            String firstLine = reader.readLine();
            if (firstLine == null || firstLine.isBlank()) {
                throw new ProgramException(ErrorCode.PROGRAM_CONFIG_LOAD_ERROR, "录像文件为空: " + castFile);
            }
            this.header = GSON.fromJson(firstLine, SessionCastHeader.class);

            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }
                try {
                    JsonElement elem = JsonParser.parseString(line);
                    if (elem.isJsonArray()) {
                        JsonArray arr = elem.getAsJsonArray();
                        if (arr.size() >= 3) {
                            double time = arr.get(0).getAsDouble();
                            String type = arr.get(1).getAsString();
                            String data = arr.get(2).getAsString();
                            events.add(new SessionCastEvent(time, type, data));
                            if (time > totalDurationSeconds) {
                                totalDurationSeconds = time;
                            }
                        }
                    }
                } catch (Exception e) {
                    log.debug("跳过畸变录像帧: {}", line);
                }
            }
            log.info("已加载录像文件: {} (共 {} 帧, 总时长 {} 秒)", castFile.getFileName(), events.size(), totalDurationSeconds);
        } catch (IOException e) {
            throw new ProgramException(ErrorCode.PROGRAM_FILE_IO_ERROR, "读取录像文件失败: " + castFile, e);
        }
    }

    public void play() {
        playerLock.lock();
        try {
            if (state.get() == PlayerState.PLAYING) {
                return;
            }
            if (currentEventIndex >= events.size()) {
                currentEventIndex = 0;
                currentPlaySeconds = 0.0;
            }
            transitionTo(PlayerState.PLAYING);
            loopRunning.set(true);
            playbackThread = Thread.ofVirtual()
                    .name("bovini-cast-player-" + castFile.getFileName())
                    .start(this::playbackLoop);
        } finally {
            playerLock.unlock();
        }
    }

    public void pause() {
        playerLock.lock();
        try {
            if (state.get() == PlayerState.PLAYING) {
                loopRunning.set(false);
                if (playbackThread != null) {
                    playbackThread.interrupt();
                }
                transitionTo(PlayerState.PAUSED);
            }
        } finally {
            playerLock.unlock();
        }
    }

    public void stop() {
        playerLock.lock();
        try {
            loopRunning.set(false);
            if (playbackThread != null) {
                playbackThread.interrupt();
            }
            currentEventIndex = 0;
            currentPlaySeconds = 0.0;
            transitionTo(PlayerState.STOPPED);
            notifyProgress(0.0, totalDurationSeconds);
        } finally {
            playerLock.unlock();
        }
    }

    public void seekToSeconds(double targetSeconds) {
        playerLock.lock();
        try {
            boolean wasPlaying = state.get() == PlayerState.PLAYING;
            if (wasPlaying) {
                pause();
            }
            double target = Math.clamp(targetSeconds, 0.0, totalDurationSeconds);
            // 二分/线性定位距离目标时间最近的帧索引
            int idx = 0;
            StringBuilder replayedText = new StringBuilder();
            while (idx < events.size() && events.get(idx).time() <= target) {
                SessionCastEvent ev = events.get(idx);
                if (SessionCastEvent.TYPE_OUTPUT.equals(ev.type())) {
                    replayedText.append(ev.data());
                }
                idx++;
            }
            this.currentEventIndex = idx;
            this.currentPlaySeconds = target;
            notifyOutput("\u001B[2J\u001B[H" + replayedText); // 清屏重绘至当前快照
            notifyProgress(target, totalDurationSeconds);

            if (wasPlaying) {
                play();
            }
        } finally {
            playerLock.unlock();
        }
    }

    public void setPlaybackSpeed(double speed) {
        this.playbackSpeed = Math.clamp(speed, 0.25, 8.0);
    }

    public double getPlaybackSpeed() {
        return playbackSpeed;
    }

    public double getTotalDurationSeconds() {
        return totalDurationSeconds;
    }

    public double getCurrentPlaySeconds() {
        return currentPlaySeconds;
    }

    public SessionCastHeader getHeader() {
        return header;
    }

    public List<SessionCastEvent> getEvents() {
        return Collections.unmodifiableList(events);
    }

    public PlayerState getState() {
        return state.get();
    }

    public void addOutputListener(Consumer<String> listener) {
        outputListeners.add(listener);
    }

    public void addProgressListener(BiConsumer<Double, Double> listener) {
        progressListeners.add(listener);
    }

    public void addStateListener(Consumer<PlayerState> listener) {
        stateListeners.add(listener);
    }

    private void playbackLoop() {
        while (loopRunning.get() && currentEventIndex < events.size()) {
            SessionCastEvent currentEvent = events.get(currentEventIndex);
            double nextTime = currentEvent.time();
            double delta = nextTime - currentPlaySeconds;
            if (delta > 0) {
                long sleepMillis = (long) ((delta / playbackSpeed) * 1000.0);
                if (sleepMillis > 0) {
                    try {
                        Thread.sleep(sleepMillis);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
            currentPlaySeconds = nextTime;
            if (SessionCastEvent.TYPE_OUTPUT.equals(currentEvent.type())) {
                notifyOutput(currentEvent.data());
            }
            notifyProgress(currentPlaySeconds, totalDurationSeconds);
            currentEventIndex++;
        }

        if (currentEventIndex >= events.size() && loopRunning.get()) {
            loopRunning.set(false);
            transitionTo(PlayerState.STOPPED);
            notifyProgress(totalDurationSeconds, totalDurationSeconds);
        }
    }

    private void transitionTo(PlayerState newState) {
        state.set(newState);
        for (Consumer<PlayerState> l : stateListeners) {
            try {
                l.accept(newState);
            } catch (Exception e) {
                log.debug("状态监听器处理异常: {}", e.getMessage());
            }
        }
    }

    private void notifyOutput(String data) {
        for (Consumer<String> l : outputListeners) {
            try {
                l.accept(data);
            } catch (Exception e) {
                log.debug("输出监听器处理异常: {}", e.getMessage());
            }
        }
    }

    private void notifyProgress(double cur, double total) {
        for (BiConsumer<Double, Double> l : progressListeners) {
            try {
                l.accept(cur, total);
            } catch (Exception e) {
                log.debug("进度监听器处理异常: {}", e.getMessage());
            }
        }
    }

    @Override
    public void close() {
        stop();
        outputListeners.clear();
        progressListeners.clear();
        stateListeners.clear();
    }
}
