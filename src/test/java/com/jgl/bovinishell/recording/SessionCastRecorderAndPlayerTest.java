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
}
