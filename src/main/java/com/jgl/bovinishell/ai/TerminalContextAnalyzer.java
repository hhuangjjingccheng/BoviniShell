package com.jgl.bovinishell.ai;

import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.TerminalErrorDetectedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.LinkedList;
import java.util.stream.Collectors;

/**
 * 终端上下文分析器，用于后台监听终端流并提取错误上下文
 */
public class TerminalContextAnalyzer {
    private static final Logger log = LoggerFactory.getLogger(TerminalContextAnalyzer.class);
    
    private static final TerminalContextAnalyzer INSTANCE = new TerminalContextAnalyzer();
    
    // 报错特征正则，这里主要匹配常见的异常，包含中英文常见报错，避免过于宽泛导致误报
    private static final Pattern ERROR_PATTERN = Pattern.compile(
        "(?i).*(Exception|Error|Traceback|failed|command not found|Permission denied|No such file|SyntaxError|未找到命令|没有那个文件或目录|权限不够|失败|错误|异常).*"
    );
    
    // 用于剔除 ANSI 转义序列的正则
    private static final Pattern ANSI_ESCAPE_PATTERN = Pattern.compile("\u001B\\[[;\\d]*[mK]");

    // 每个 IP 的流缓冲及状态
    private static class SessionState {
        final StringBuilder currentLine = new StringBuilder();
        final LinkedList<String> historyLines = new LinkedList<>();
        long lastErrorTime = 0;
        final int MAX_LINES = 100; // 保留最近100行上下文
    }

    private final Map<String, SessionState> sessions = new ConcurrentHashMap<>();
    
    private TerminalContextAnalyzer() {}

    public static TerminalContextAnalyzer getInstance() {
        return INSTANCE;
    }

    /**
     * 当收到新的终端输出时调用
     */
    public void onDataReceived(String ip, String chunk) {
        if (ip == null || chunk == null || chunk.isEmpty()) {
            return;
        }
        
        SessionState state = sessions.computeIfAbsent(ip, k -> new SessionState());
        
        // 处理收到的块，因为可能是零碎的字符
        for (int i = 0; i < chunk.length(); i++) {
            char c = chunk.charAt(i);
            if (c == '\n' || c == '\r') { // 行结束符
                if (state.currentLine.length() > 0) {
                    processLine(ip, state, state.currentLine.toString());
                    state.currentLine.setLength(0);
                }
            } else {
                state.currentLine.append(c);
            }
        }
    }
    
    private void processLine(String ip, SessionState state, String line) {
        // 清理 ANSI 字符
        String cleanLine = ANSI_ESCAPE_PATTERN.matcher(line).replaceAll("").trim();
        if (cleanLine.isEmpty()) return;
        
        synchronized(state.historyLines) {
            state.historyLines.add(cleanLine);
            if (state.historyLines.size() > state.MAX_LINES) {
                state.historyLines.removeFirst();
            }
        }
        
        Matcher matcher = ERROR_PATTERN.matcher(cleanLine);
        if (matcher.matches()) {
            long now = System.currentTimeMillis();
            // 简单节流：如果5秒内刚报过错，不再重复提醒，防止连续刷屏报错轰炸
            if (now - state.lastErrorTime > 5000) {
                state.lastErrorTime = now;
                
                // 收集上下文 (此时只包含了报错及之前的，若需要之后的需要延时，这里为了简单直接截取出错前后的已输入内容)
                String context;
                synchronized(state.historyLines) {
                    context = state.historyLines.stream()
                        .skip(Math.max(0, state.historyLines.size() - 20)) // 截取最后20行
                        .collect(Collectors.joining("\n"));
                }
                
                // 广播错误事件
                EventBusManager.post(new TerminalErrorDetectedEvent(ip, context, cleanLine));
            }
        }
    }
}
