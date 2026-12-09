package com.jgl.bovinishell.rag.embedding;

import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.utils.PinyinUtils;

import java.util.List;
import java.util.Locale;
import java.util.ArrayList;

/**
 * 零网络依赖、纯离线 512 维带符号特征哈希投影向量化引擎 (OfflineFeatureHashEmbeddingProvider)。
 * <p>
 * 结合中文字词一元/二元切分、拼音首字母簇、英文词根三元子串 (char 3-gram) 与运维专业符号权重，
 * 在内网隔离机房或未配置外部 Embedding API 场景下提供亚毫秒级本地向量投影与 L2 归一化。
 */
public class OfflineFeatureHashEmbeddingProvider implements EmbeddingProvider {

    private final int dim;

    public OfflineFeatureHashEmbeddingProvider() {
        this(AppConstants.DEFAULT_RAG_VECTOR_DIM);
    }

    public OfflineFeatureHashEmbeddingProvider(int dim) {
        this.dim = dim > 0 ? dim : AppConstants.DEFAULT_RAG_VECTOR_DIM;
    }

    @Override
    public int dimensions() {
        return dim;
    }

    @Override
    public float[] embed(String text) {
        float[] vec = new float[dim];
        if (text == null || text.isBlank()) {
            return vec;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        List<String> tokens = tokenizeForProjection(lower);
        for (String tok : tokens) {
            accumulateFeature(vec, tok, 1.0f);
            // 对长运维标识符（如 crashloopbackoff / outofmemoryerror）追加字符 3-gram 提升局部拼写鲁棒性
            if (tok.length() >= 5 && isAsciiAlphaNum(tok)) {
                for (int i = 0; i <= tok.length() - 3; i++) {
                    accumulateFeature(vec, "#" + tok.substring(i, i + 3), 0.35f);
                }
            }
        }
        l2NormalizeInPlace(vec);
        return vec;
    }

    private void accumulateFeature(float[] vec, String feature, float weight) {
        long h = mix64(feature);
        int idx = (int) (Long.remainderUnsigned(h, dim));
        float sign = ((h >>> 63) == 0L) ? 1.0f : -1.0f;
        vec[idx] += sign * weight;
    }

    public static List<String> tokenizeForProjection(String lower) {
        ArrayList<String> out = new ArrayList<>(64);
        StringBuilder asciiBuf = new StringBuilder();
        StringBuilder pinyinCluster = new StringBuilder();
        char prevCjk = 0;

        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (PinyinUtils.isChinese(c)) {
                if (!asciiBuf.isEmpty()) {
                    out.add(asciiBuf.toString());
                    asciiBuf.setLength(0);
                }
                out.add(String.valueOf(c));
                if (prevCjk != 0) {
                    out.add(new String(new char[]{prevCjk, c}));
                }
                prevCjk = c;
                pinyinCluster.append(Character.toLowerCase(PinyinUtils.getChinesePinyinInitial(c)));
                if (pinyinCluster.length() >= 4) {
                    out.add("py:" + pinyinCluster);
                    pinyinCluster.delete(0, 2);
                }
            } else if (Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.' || c == '/') {
                prevCjk = 0;
                if (pinyinCluster.length() >= 2) {
                    out.add("py:" + pinyinCluster);
                }
                pinyinCluster.setLength(0);
                asciiBuf.append(c);
            } else {
                prevCjk = 0;
                if (pinyinCluster.length() >= 2) {
                    out.add("py:" + pinyinCluster);
                }
                pinyinCluster.setLength(0);
                if (!asciiBuf.isEmpty()) {
                    String rawTok = stripEdgePunctuation(asciiBuf.toString());
                    if (!rawTok.isEmpty()) {
                        out.add(rawTok);
                        // 同步拆分点号/横杠复合词（如 fs.file-max -> fs, file, max）
                        if (rawTok.indexOf('.') >= 0 || rawTok.indexOf('-') >= 0 || rawTok.indexOf('/') >= 0) {
                            for (String sub : rawTok.split("[.\\-/]+")) {
                                if (sub.length() >= 2) {
                                    out.add(sub);
                                }
                            }
                        }
                    }
                    asciiBuf.setLength(0);
                }
            }
        }
        if (pinyinCluster.length() >= 2) {
            out.add("py:" + pinyinCluster);
        }
        if (!asciiBuf.isEmpty()) {
            String rawTok = stripEdgePunctuation(asciiBuf.toString());
            if (!rawTok.isEmpty()) {
                out.add(rawTok);
                if (rawTok.indexOf('.') >= 0 || rawTok.indexOf('-') >= 0 || rawTok.indexOf('/') >= 0) {
                    for (String sub : rawTok.split("[.\\-/]+")) {
                        if (sub.length() >= 2) {
                            out.add(sub);
                        }
                    }
                }
            }
        }
        return out;
    }

    private static String stripEdgePunctuation(String s) {
        int start = 0;
        int end = s.length();
        while (start < end && (s.charAt(start) == '.' || s.charAt(start) == '/')) {
            start++;
        }
        while (end > start && (s.charAt(end - 1) == '.' || s.charAt(end - 1) == '-' || s.charAt(end - 1) == '/')) {
            end--;
        }
        return s.substring(start, end);
    }

    private static boolean isAsciiAlphaNum(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9'))) {
                return false;
            }
        }
        return true;
    }

    private static long mix64(String s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i);
            h *= 0x100000001b3L;
        }
        h ^= (h >>> 33);
        h *= 0xff51afd7ed558ccdL;
        h ^= (h >>> 33);
        return h;
    }

    public static void l2NormalizeInPlace(float[] vec) {
        double sumSq = 0.0;
        for (float v : vec) {
            sumSq += (double) v * v;
        }
        if (sumSq > 1e-12) {
            float invNorm = (float) (1.0 / Math.sqrt(sumSq));
            for (int i = 0; i < vec.length; i++) {
                vec[i] *= invNorm;
            }
        }
    }
}
