package com.jgl.bovinishell.rag.model;

/**
 * 混合检索命中结果载体 (RagSearchHit)。
 */
public record RagSearchHit(
        KnowledgeChunk chunk,
        double finalScore,
        double bm25Score,
        double vectorScore,
        String snippet
) {
}
