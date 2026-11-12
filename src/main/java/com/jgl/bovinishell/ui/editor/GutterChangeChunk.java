package com.jgl.bovinishell.ui.editor;

import java.util.Collections;
import java.util.List;

/**
 * 编辑器行号边栏差异变更块 (GutterChangeChunk)
 * <p>
 * 封装单处连续的代码修改信息，包含起始/终止行号、原始基准内容以及当前编辑区内容。
 */
public record GutterChangeChunk(
        GutterChangeType type,
        int startLine,
        int endLine,
        List<String> baseLines,
        List<String> currentLines,
        int baseStartLine,
        int baseEndLine
) {
    public GutterChangeChunk {
        baseLines = baseLines != null ? List.copyOf(baseLines) : Collections.emptyList();
        currentLines = currentLines != null ? List.copyOf(currentLines) : Collections.emptyList();
    }

    public boolean containsLine(int line) {
        return line >= startLine && line <= endLine;
    }

    public String getBaseText() {
        return String.join("\n", baseLines);
    }

    public String getCurrentText() {
        return String.join("\n", currentLines);
    }

    public int getLineCount() {
        return Math.max(1, endLine - startLine + 1);
    }
}
