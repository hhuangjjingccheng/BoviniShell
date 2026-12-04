package com.jgl.bovinishell.ui.syntax;

/**
 * SRE 运维日志高亮词法单元 ({@code LogToken})。
 */
public class LogToken {
    private final LogTokenType type;
    private final int startOffset;
    private final int endOffset;

    public LogToken(LogTokenType type, int startOffset, int endOffset) {
        this.type = type;
        this.startOffset = startOffset;
        this.endOffset = endOffset;
    }

    public LogTokenType getType() {
        return type;
    }

    public int getStartOffset() {
        return startOffset;
    }

    public int getEndOffset() {
        return endOffset;
    }

    public int getLength() {
        return endOffset - startOffset;
    }
}
