package com.jgl.bovinishell.recording;

/**
 * Asciinema v2 标准时间轴事件实体。
 *
 * @param time 距离录制起始点的相对时间偏移（秒）
 * @param type 事件类型（"o" 表示终端标准输出，"i" 表示用户标准输入）
 * @param data 事件携带的文本或转义序列
 */
public record SessionCastEvent(double time, String type, String data) {
    public static final String TYPE_OUTPUT = "o";
    public static final String TYPE_INPUT = "i";

    public SessionCastEvent {
        if (type == null || type.isBlank()) {
            type = TYPE_OUTPUT;
        }
        if (data == null) {
            data = "";
        }
    }
}
