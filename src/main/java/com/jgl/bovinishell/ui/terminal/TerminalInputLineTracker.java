package com.jgl.bovinishell.ui.terminal;

import java.util.concurrent.locks.ReentrantLock;

/**
 * 终端当前命令行输入追踪器。
 * <p>
 * 通过监听用户在当前终端发出的原始按键字节流（键盘敲击、输入法上屏、粘贴），
 * 在本地增量维护“自上次回车以来用户键入的命令行文本”，作为内联自动补全的查询前缀。
 * <p>
 * 当出现无法在本地精确还原行内容的编辑操作（Tab 补全、方向键历史切换、光标移动、Ctrl+R 等）时，
 * 追踪器自动进入失效状态，直到下一次回车 / Ctrl+C / Ctrl+U 重新开始追踪，以确保补全前缀永远可信。
 *
 * @author BoviniShell
 */
public final class TerminalInputLineTracker {

    /**
     * 单行最大追踪长度，超出后视为非交互式输入（如大段粘贴）并停止追踪。
     */
    private static final int MAX_TRACKED_LENGTH = 256;

    private final StringBuilder buffer = new StringBuilder();
    private final ReentrantLock lock = new ReentrantLock();
    private boolean tracking = true;

    /**
     * 输入一段用户发往 TTY 的原始文本，并更新当前行追踪状态。
     *
     * @param text 用户输入的原始字符序列
     */
    public void feed(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        lock.lock();
        try {
            int len = text.length();
            for (int i = 0; i < len; i++) {
                char c = text.charAt(i);
                switch (c) {
                    case '\r', '\n', '\u0003', '\u0015' -> {
                        // 回车执行 / Ctrl+C 中断 / Ctrl+U 清行：开始新一行的追踪
                        buffer.setLength(0);
                        tracking = true;
                    }
                    case '\u007f', '\b' -> {
                        // Backspace / Ctrl+H：删除末尾一个字符
                        if (tracking && !buffer.isEmpty()) {
                            buffer.deleteCharAt(buffer.length() - 1);
                        }
                    }
                    case '\u0017' -> {
                        // Ctrl+W：删除光标前一个单词
                        if (tracking) {
                            deleteLastWord();
                        }
                    }
                    case '\u001b' -> {
                        // ESC 起始的控制序列（方向键、Home/End、Alt 组合键等）无法在本地精确还原，直接失效
                        buffer.setLength(0);
                        tracking = false;
                        return;
                    }
                    default -> {
                        if (c < 0x20) {
                            // Tab 补全、Ctrl+R 反向搜索、Ctrl+A/E 光标移动等其余控制字符：失效
                            buffer.setLength(0);
                            tracking = false;
                        } else if (tracking) {
                            buffer.append(c);
                            if (buffer.length() > MAX_TRACKED_LENGTH) {
                                buffer.setLength(0);
                                tracking = false;
                            }
                        }
                    }
                }
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 标记当前行追踪失效（直到下一次回车重新开始）。
     */
    public void invalidate() {
        lock.lock();
        try {
            buffer.setLength(0);
            tracking = false;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 强制重置为新的空行追踪状态（如会话重连后）。
     */
    public void reset() {
        lock.lock();
        try {
            buffer.setLength(0);
            tracking = true;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 当前是否处于可信的追踪状态。
     */
    public boolean isTracking() {
        lock.lock();
        try {
            return tracking;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 获取当前行用户已键入的文本（追踪失效时返回空串）。
     */
    public String getCurrentInput() {
        lock.lock();
        try {
            return tracking ? buffer.toString() : "";
        } finally {
            lock.unlock();
        }
    }

    private void deleteLastWord() {
        int end = buffer.length();
        while (end > 0 && buffer.charAt(end - 1) == ' ') {
            end--;
        }
        while (end > 0 && buffer.charAt(end - 1) != ' ') {
            end--;
        }
        buffer.setLength(end);
    }
}
