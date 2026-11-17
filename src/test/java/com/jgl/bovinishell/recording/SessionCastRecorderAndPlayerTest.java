package com.jgl.bovinishell.recording;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Asciinema v2 全景录像录制器与播放器单元测试。
 */
class SessionCastRecorderAndPlayerTest {

    @TempDir
    Path tempDir;

    @Test
    void testRecorderAndPlayerRoundtripWithSeekAndSpeed() throws Exception {
        Path castFile = tempDir.resolve("test_session.cast");
        SessionCastHeader header = new SessionCastHeader(100, 30, "CI Test Session", Map.of("TERM", "xterm-256color"));

        // 1. 录制过程测试
        try (SessionCastRecorder recorder = new SessionCastRecorder(castFile, header)) {
            recorder.start();
            assertTrue(recorder.isRecording());

            recorder.recordOutput("Welcome to BoviniShell Linux 6.8\r\n");
            Thread.sleep(50);
            recorder.recordOutput("root@prod-server:~# ls -la\r\n");
            Thread.sleep(50);
            recorder.recordOutput("total 42\r\n");

            assertTrue(recorder.getElapsedSeconds() > 0.05);
            recorder.stop();
            assertFalse(recorder.isRecording());
        }

        assertTrue(Files.exists(castFile), "录像文件应当生成");
        List<String> lines = Files.readAllLines(castFile);
        assertTrue(lines.size() >= 4, "至少应包含 1 行 Header 与 3 行事件");
        assertTrue(lines.get(0).contains("\"version\":2"), "头部必须符合 Asciinema v2 规范");
        assertTrue(lines.get(1).contains("\"o\""), "事件行必须包含输出标识");

        // 2. 播放器加载与状态流转测试
        try (SessionCastPlayer player = new SessionCastPlayer(castFile)) {
            assertEquals(2, player.getHeader().getVersion());
            assertEquals("CI Test Session", player.getHeader().getTitle());
            assertEquals(100, player.getHeader().getWidth());
            assertTrue(player.getTotalDurationSeconds() > 0.05);
            assertEquals(SessionCastPlayer.PlayerState.IDLE, player.getState());

            List<String> outputs = new ArrayList<>();
            CountDownLatch outputLatch = new CountDownLatch(1);
            player.addOutputListener(text -> {
                outputs.add(text);
                if (outputs.size() >= 1) {
                    outputLatch.countDown();
                }
            });

            // 动态调节 4.0x 倍速播放
            player.setPlaybackSpeed(4.0);
            assertEquals(4.0, player.getPlaybackSpeed());

            player.play();
            assertEquals(SessionCastPlayer.PlayerState.PLAYING, player.getState());

            assertTrue(outputLatch.await(3, TimeUnit.SECONDS), "应收到回放输出事件");

            player.pause();
            assertEquals(SessionCastPlayer.PlayerState.PAUSED, player.getState());

            // 测试时间轴 Seek 功能
            AtomicBoolean seekTriggered = new AtomicBoolean(false);
            player.addOutputListener(text -> {
                if (text.contains("\u001B[2J\u001B[H")) {
                    seekTriggered.set(true);
                }
            });

            player.seekToSeconds(0.01);
            assertTrue(seekTriggered.get(), "Seek 时应触发清屏重绘指令");

            player.stop();
            assertEquals(SessionCastPlayer.PlayerState.STOPPED, player.getState());
        }
    }

    @Test
    void testRecorderSnapshotAndInputEvents() throws Exception {
        Path castFile = tempDir.resolve("test_snapshot_input.cast");
        SessionCastHeader header = new SessionCastHeader(80, 24, "Snapshot Input Test", Map.of());

        try (SessionCastRecorder recorder = new SessionCastRecorder(castFile, header)) {
            recorder.start();
            // 写入初始全景快照
            recorder.recordSnapshot("Existing terminal welcome message\r\n");
            // 写入用户键盘输入
            recorder.recordInput("ls -lh\r\n");
            // 写入终端标准输出
            recorder.recordOutput("-rw-r--r-- 1 root root 1024 demo.txt\r\n");

            assertEquals(3, recorder.getRecordedEventCount(), "应成功记录快照、输入与输出三帧");
            recorder.stop();
        }

        assertTrue(Files.exists(castFile));
        List<String> lines = Files.readAllLines(castFile);
        assertEquals(4, lines.size(), "头部 1 行 + 3 行事件");
        assertTrue(lines.get(1).contains("\"o\""), "第 1 帧快照应为输出类型");
        assertTrue(lines.get(2).contains("\"i\""), "第 2 帧应为用户输入类型");
        assertTrue(lines.get(3).contains("\"o\""), "第 3 帧应为输出类型");

        try (SessionCastPlayer player = new SessionCastPlayer(castFile)) {
            assertEquals(3, player.getEvents().size());
            List<String> receivedEvents = new ArrayList<>();
            CountDownLatch latch = new CountDownLatch(3);
            player.addOutputListener(text -> {
                receivedEvents.add(text);
                latch.countDown();
            });
            player.setPlaybackSpeed(8.0);
            player.play();
            assertTrue(latch.await(3, TimeUnit.SECONDS), "应收到所有快照、输入与输出事件");
            player.stop();
        }
    }

    @Test
    void testZeroFrameRecordingDefensiveBehavior() throws Exception {
        Path castFile = tempDir.resolve("empty_zero_frame.cast");
        SessionCastHeader header = new SessionCastHeader(80, 24, "Empty Test", Map.of());

        // 仅启动并停止，无任何事件
        try (SessionCastRecorder recorder = new SessionCastRecorder(castFile, header)) {
            recorder.start();
            assertEquals(0, recorder.getRecordedEventCount());
            recorder.stop();
        }

        try (SessionCastPlayer player = new SessionCastPlayer(castFile)) {
            assertEquals(0, player.getEvents().size());
            assertEquals(0.0, player.getTotalDurationSeconds());
            // 播放 0 帧文件不应抛异常或挂起
            player.play();
            assertEquals(SessionCastPlayer.PlayerState.IDLE, player.getState());
            player.seekToSeconds(10.0);
            player.stop();
        }
    }

    @Test
    void testSmoothClockTickingAndProgressProgression() throws Exception {
        Path castFile = tempDir.resolve("smooth_clock.cast");
        // 创建相隔 0.3 秒的两帧
        String castContent = """
                {"version":2,"width":80,"height":24}
                [0.0,"o","Start line\\r\\n"]
                [0.3,"o","End line\\r\\n"]
                """;
        Files.writeString(castFile, castContent);

        try (SessionCastPlayer player = new SessionCastPlayer(castFile)) {
            List<Double> progressTicks = new ArrayList<>();
            CountDownLatch finishedLatch = new CountDownLatch(1);
            player.addProgressListener((cur, total) -> {
                progressTicks.add(cur);
            });
            player.addStateListener(st -> {
                if (st == SessionCastPlayer.PlayerState.STOPPED) {
                    finishedLatch.countDown();
                }
            });

            player.play();
            assertTrue(finishedLatch.await(3, TimeUnit.SECONDS), "应在短时间内平滑播放完成");
            // 验证时间轴至少被 50ms 时钟推进多次（而不是只派发 0.0 和 0.3 两次）
            assertTrue(progressTicks.size() >= 3, "平滑时钟应连续派发多次时间推进进度通知，当前派发数: " + progressTicks.size());
            // 验证进度是单调递增的
            for (int i = 1; i < progressTicks.size(); i++) {
                assertTrue(progressTicks.get(i) >= progressTicks.get(i - 1), "进度推进必须单调递增");
            }
        }
    }

    @Test
    void testMaxIdleTimeCompression() throws Exception {
        Path castFile = tempDir.resolve("idle_compression.cast");
        // 模拟第 1 帧与第 2 帧相隔整整 10 秒（长静止停顿）
        String castContent = """
                {"version":2,"width":80,"height":24}
                [0.0,"o","Idle start\\r\\n"]
                [10.0,"o","Idle end\\r\\n"]
                """;
        Files.writeString(castFile, castContent);

        try (SessionCastPlayer player = new SessionCastPlayer(castFile)) {
            assertEquals(10.0, player.getTotalDurationSeconds());
            assertEquals(0.0, player.getMaxIdleSeconds(), "默认必须为 0.0，保持 1:1 物理真实原速匀速播放");
            // 启用空闲压缩：将 10 秒静止等待压缩为 0.15 秒
            player.setMaxIdleSeconds(0.15);
            assertEquals(0.15, player.getMaxIdleSeconds());

            long start = System.currentTimeMillis();
            CountDownLatch finishedLatch = new CountDownLatch(1);
            player.addStateListener(st -> {
                if (st == SessionCastPlayer.PlayerState.STOPPED) {
                    finishedLatch.countDown();
                }
            });

            player.play();
            assertTrue(finishedLatch.await(2, TimeUnit.SECONDS), "启用空闲压缩后应在极短时间 (约 0.2s) 内播放完毕，而不是等待 10s");
            long elapsed = System.currentTimeMillis() - start;
            assertTrue(elapsed < 1500, "压缩后的总耗时必须远小于原始 10 秒间隔");
        }
    }
}
