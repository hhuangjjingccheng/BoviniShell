package com.jgl.bovinishell.ui.editor;

import com.jgl.bovinishell.ui.dialog.GitDiffDialog;
import com.jgl.bovinishell.ui.dialog.GitDiffDialog.AlignedDiffRow;
import com.jgl.bovinishell.ui.dialog.GitDiffDialog.DiffRowType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 编辑器行级差异快速计算与块聚合器 (GutterDiffComputer)。
 * <p>
 * 基于 {@link GitDiffDialog#computeAlignedDiff(String, String)} 的动态规划 LCS 对齐结果，
 * 将连续差异行聚合为用于边栏标记与浮层预览的 {@link GutterChangeChunk} 集合。
 */
public final class GutterDiffComputer {

    private GutterDiffComputer() {
    }

    /**
     * 计算基准文本与当前文本之间的差异变更块集合。
     *
     * @param baseContent    原始基准文本（如 Git HEAD 或加载时的原始内容）
     * @param currentContent 当前编辑区最新文本
     * @return 连续差异块列表
     */
    public static List<GutterChangeChunk> computeChunks(String baseContent, String currentContent) {
        if (baseContent == null) baseContent = "";
        if (currentContent == null) currentContent = "";

        if (baseContent.equals(currentContent)) {
            return Collections.emptyList();
        }

        List<AlignedDiffRow> rows = GitDiffDialog.computeAlignedDiff(baseContent, currentContent);
        if (rows.isEmpty()) {
            return Collections.emptyList();
        }

        List<GutterChangeChunk> chunks = new ArrayList<>();
        int i = 0;
        int lastRightLine = 0;

        while (i < rows.size()) {
            AlignedDiffRow r = rows.get(i);
            if (r.type() == DiffRowType.EQUAL) {
                if (r.rightLineNum() != null) {
                    lastRightLine = r.rightLineNum();
                }
                i++;
                continue;
            }

            int startIdx = i;
            while (i < rows.size() && rows.get(i).type() != DiffRowType.EQUAL) {
                i++;
            }

            List<AlignedDiffRow> block = rows.subList(startIdx, i);
            boolean hasInsert = false;
            boolean hasDelete = false;
            boolean hasModify = false;
            List<String> baseLines = new ArrayList<>();
            List<String> currentLines = new ArrayList<>();
            int minRight = Integer.MAX_VALUE;
            int maxRight = Integer.MIN_VALUE;
            int minLeft = Integer.MAX_VALUE;
            int maxLeft = Integer.MIN_VALUE;

            for (AlignedDiffRow row : block) {
                if (row.type() == DiffRowType.INSERT) {
                    hasInsert = true;
                } else if (row.type() == DiffRowType.DELETE) {
                    hasDelete = true;
                } else if (row.type() == DiffRowType.MODIFY) {
                    hasModify = true;
                }

                if (row.leftLineNum() != null) {
                    baseLines.add(row.leftText());
                    minLeft = Math.min(minLeft, row.leftLineNum());
                    maxLeft = Math.max(maxLeft, row.leftLineNum());
                }
                if (row.rightLineNum() != null) {
                    currentLines.add(row.rightText());
                    minRight = Math.min(minRight, row.rightLineNum());
                    maxRight = Math.max(maxRight, row.rightLineNum());
                }
            }

            GutterChangeType chunkType;
            if (hasModify || (hasInsert && hasDelete)) {
                chunkType = GutterChangeType.MODIFY;
            } else if (hasInsert) {
                chunkType = GutterChangeType.INSERT;
            } else {
                chunkType = GutterChangeType.DELETE;
            }

            int startLine;
            int endLine;
            if (chunkType == GutterChangeType.DELETE) {
                startLine = Math.max(1, lastRightLine);
                endLine = startLine;
            } else {
                startLine = minRight;
                endLine = maxRight;
                lastRightLine = maxRight;
            }

            int baseStart = (minLeft != Integer.MAX_VALUE) ? minLeft : 1;
            int baseEnd = (maxLeft != Integer.MIN_VALUE) ? maxLeft : 1;

            chunks.add(new GutterChangeChunk(chunkType, startLine, endLine, baseLines, currentLines, baseStart, baseEnd));
        }

        return chunks;
    }
}
