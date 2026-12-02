package com.jgl.bovinishell.rag.embedding;

import com.jgl.bovinishell.config.AppConstants;

import java.util.List;

/**
 * 运维知识向量化可插拔驱动接口 (EmbeddingProvider)。
 */
public interface EmbeddingProvider {

    default int dimensions() {
        return AppConstants.DEFAULT_RAG_VECTOR_DIM;
    }

    float[] embed(String text);

    default float[][] embedBatch(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return new float[0][0];
        }
        float[][] matrix = new float[texts.size()][];
        for (int i = 0; i < texts.size(); i++) {
            matrix[i] = embed(texts.get(i));
        }
        return matrix;
    }
}
