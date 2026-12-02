package com.jgl.bovinishell.rag.model;

import java.util.List;

/**
 * 经过安全脱敏与结构化分块后的单条运维知识切片 (KnowledgeChunk)。
 */
public record KnowledgeChunk(
        String chunkId,
        String docId,
        RagSourceType sourceType,
        String title,
        String headingPath,
        String content,
        String suggestedCommand,
        String sourcePath,
        int startLine,
        int endLine,
        List<String> tags,
        long updatedEpochMs
) {
    public KnowledgeChunk {
        chunkId = chunkId != null ? chunkId : "";
        docId = docId != null ? docId : "";
        sourceType = sourceType != null ? sourceType : RagSourceType.RUNBOOK;
        title = title != null ? title : "";
        headingPath = headingPath != null ? headingPath : "";
        content = content != null ? content : "";
        suggestedCommand = suggestedCommand != null ? suggestedCommand : "";
        sourcePath = sourcePath != null ? sourcePath : "";
        startLine = Math.max(1, startLine);
        endLine = Math.max(startLine, endLine);
        tags = tags != null ? List.copyOf(tags) : List.of();
    }
}
