package com.jgl.bovinishell.rag.index;

import com.jgl.bovinishell.rag.embedding.OfflineFeatureHashEmbeddingProvider;
import com.jgl.bovinishell.rag.model.KnowledgeChunk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.LinkedHashSet;

/**
 * 面向中英文运维排障语料的紧凑型 BM25F 词法倒排索引 (SreBm25InvertedIndex)。
 * <p>
 * 对标题 ({@code x3.0})、章节面包屑与标签 ({@code x2.5})、推荐命令 ({@code x2.0}) 及正文 ({@code x1.0}) 实施分域加权，
 * 精准捕捉报错码、端口、sysctl 内核键名与命令参数匹配。
 */
public class SreBm25InvertedIndex {
    private static final double K1 = 1.5;
    private static final double B = 0.75;

    private record Posting(int docOrdinal, float weightedTf) {
    }

    private final ReentrantReadWriteLock rwLock = new ReentrantReadWriteLock();
    private final Map<String, List<Posting>> postingsMap = new HashMap<>();
    private final List<Integer> docLengths = new ArrayList<>();
    private double avgDocLength = 1.0;

    public void clear() {
        rwLock.writeLock().lock();
        try {
            postingsMap.clear();
            docLengths.clear();
            avgDocLength = 1.0;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public void addChunk(int ordinal, KnowledgeChunk chunk) {
        rwLock.writeLock().lock();
        try {
            while (docLengths.size() <= ordinal) {
                docLengths.add(0);
            }
            Map<String, Float> termWeights = new HashMap<>();
            int totalLen = 0;

            totalLen += accumulateFieldTerms(termWeights, chunk.title(), 3.0f);
            totalLen += accumulateFieldTerms(termWeights, chunk.headingPath(), 2.5f);
            if (!chunk.tags().isEmpty()) {
                totalLen += accumulateFieldTerms(termWeights, String.join(" ", chunk.tags()), 2.5f);
            }
            totalLen += accumulateFieldTerms(termWeights, chunk.suggestedCommand(), 2.0f);
            totalLen += accumulateFieldTerms(termWeights, chunk.content(), 1.0f);

            docLengths.set(ordinal, Math.max(1, totalLen));

            for (Map.Entry<String, Float> entry : termWeights.entrySet()) {
                postingsMap.computeIfAbsent(entry.getKey(), k -> new ArrayList<>())
                        .add(new Posting(ordinal, entry.getValue()));
            }

            long sum = 0;
            for (int len : docLengths) {
                sum += len;
            }
            this.avgDocLength = docLengths.isEmpty() ? 1.0 : Math.max(1.0, (double) sum / docLengths.size());
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    private static int accumulateFieldTerms(Map<String, Float> termWeights, String text, float boost) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        List<String> tokens = OfflineFeatureHashEmbeddingProvider.tokenizeForProjection(text.toLowerCase(Locale.ROOT));
        for (String tok : tokens) {
            if (!tok.startsWith("py:")) {
                termWeights.merge(tok, boost, Float::sum);
            } else {
                termWeights.merge(tok, boost * 0.4f, Float::sum);
            }
        }
        return tokens.size();
    }

    public double[] scoreAll(String query) {
        rwLock.readLock().lock();
        try {
            int totalDocs = docLengths.size();
            if (totalDocs == 0 || query == null || query.isBlank()) {
                return new double[0];
            }
            double[] scores = new double[totalDocs];
            List<String> queryTokens = OfflineFeatureHashEmbeddingProvider.tokenizeForProjection(query.toLowerCase(Locale.ROOT));
            LinkedHashSet<String> uniqueTerms = new LinkedHashSet<>(queryTokens);

            for (String term : uniqueTerms) {
                List<Posting> postings = postingsMap.get(term);
                if (postings == null || postings.isEmpty()) {
                    continue;
                }
                int df = postings.size();
                double idf = Math.log(1.0 + (totalDocs - df + 0.5) / (df + 0.5));
                for (Posting p : postings) {
                    int docOrd = p.docOrdinal();
                    if (docOrd >= 0 && docOrd < totalDocs) {
                        int dl = docLengths.get(docOrd);
                        double tf = p.weightedTf();
                        double normTf = (tf * (K1 + 1.0)) / (tf + K1 * (1.0 - B + B * (dl / avgDocLength)));
                        scores[docOrd] += idf * normTf;
                    }
                }
            }
            return scores;
        } finally {
            rwLock.readLock().unlock();
        }
    }
}
