package com.jgl.bovinishell.ui.syntax;

/**
 * Shell 脚本词法单元实体 (ShellToken)
 */
public class ShellToken {
    private final ShellTokenType type;
    private final int startOffset;
    private final int endOffset;

    public ShellToken(ShellTokenType type, int startOffset, int endOffset) {
        this.type = type;
        this.startOffset = startOffset;
        this.endOffset = endOffset;
    }

    public ShellTokenType getType() {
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

    @Override
    public String toString() {
        return "Token{" + type + " [" + startOffset + ", " + endOffset + "]}";
    }
}
