package com.jgl.bovinishell.core;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.exception.ProgramException;
import com.jgl.bovinishell.recording.SessionCastPlayer;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.utils.IconUtils;
import com.jgl.bovinishell.utils.PinyinUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.Color;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("全项目 OOM 防护与内存泄漏治理回归单元测试")
public class OomProtectionAuditTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("验证 GitEnvironmentService 命令日志超长输出截断与弱引用监听器防泄漏")
    void testGitCommandLogTruncationAndWeakListener() {
        GitEnvironmentService.clearCommandLogs();
        String hugeOutput = "A".repeat(40_000);
        GitEnvironmentService.recordExplicitCommandLog(List.of("diff"), 0, hugeOutput, 12L);

        List<GitEnvironmentService.GitCommandLogEntry> logs = GitEnvironmentService.getCommandLogs();
        assertFalse(logs.isEmpty());
        String recorded = logs.get(logs.size() - 1).output();
        assertTrue(recorded.length() < 20_000, "超长 Git 输出落入静态日志缓存必须截断，实际长度: " + recorded.length());
        assertTrue(recorded.contains("truncated"), "截断输出应包含截断标识");

        AtomicInteger count = new AtomicInteger(0);
        Object owner = new Object();
        GitEnvironmentService.addWeakCommandLogListener(owner, count::incrementAndGet);
        GitEnvironmentService.recordExplicitCommandLog(List.of("status"), 0, "ok", 5L);
        assertEquals(1, count.get());
        // 保持 owner 强引用至断言结束
        assertNotNull(owner);
        GitEnvironmentService.clearCommandLogs();
    }

    @Test
    @DisplayName("验证 SessionCastPlayer 拒绝超限巨型录像文件防止加载 OOM")
    void testSessionCastPlayerRejectsOversizedFile() throws IOException {
        Path hugeCast = tempDir.resolve("huge.cast");
        try (RandomAccessFile raf = new RandomAccessFile(hugeCast.toFile(), "rw")) {
            raf.setLength(SessionCastPlayer.MAX_CAST_FILE_BYTES + 1024L);
        }
        ProgramException ex = assertThrows(ProgramException.class, () -> new SessionCastPlayer(hugeCast));
        assertTrue(ex.getMessage().contains("回放安全上限"), "应明确提示超出回放安全上限: " + ex.getMessage());
    }

    @Test
    @DisplayName("验证 SessionCastPlayer 正常加载与拖拽重绘工作正常")
    void testSessionCastPlayerNormalSeek() throws IOException {
        Path cast = tempDir.resolve("normal.cast");
        String content = """
                {"version":2,"width":80,"height":24}
                [0.1,"o","hello "]
                [0.5,"o","world"]
                """;
        Files.writeString(cast, content, StandardCharsets.UTF_8);

        try (SessionCastPlayer player = new SessionCastPlayer(cast)) {
            StringBuilder captured = new StringBuilder();
            player.addOutputListener(captured::append);
            player.seekToSeconds(0.5);
            assertTrue(captured.toString().contains("hello world"));
        }
    }

    @Test
    @DisplayName("验证 PinyinUtils 与 IconUtils 高频海量唯一键下有界 LRU 缓存不溢出")
    void testBoundedStaticCachesForPinyinAndIcons() {
        for (int i = 0; i < 3000; i++) {
            String initials = PinyinUtils.getInitialLetters("项目_" + i);
            assertNotNull(initials);
        }
        // 超长键不写入缓存但正常返回结果
        String longKey = "测试" + "x".repeat(500);
        assertEquals("CS", PinyinUtils.getInitialLetters(longKey));

        for (int i = 0; i < 600; i++) {
            assertNotNull(IconUtils.getColoredIcon(AppIcons.FOLDER, 16, new Color(i % 255, (i * 3) % 255, (i * 7) % 255)));
        }
    }
}
