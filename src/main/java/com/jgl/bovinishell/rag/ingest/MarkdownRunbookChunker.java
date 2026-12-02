package com.jgl.bovinishell.rag.ingest;

import com.jgl.bovinishell.mcp.security.McpSecretRedactor;
import com.jgl.bovinishell.rag.model.KnowledgeChunk;
import com.jgl.bovinishell.rag.model.RagSourceType;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 标题层级感知与代码块保护型 Markdown 运维知识分块器 (MarkdownRunbookChunker)。
 * <p>
 * 铁律级安全约束：任何原始文本在切分入库前强制通过 {@link McpSecretRedactor#redact(String)} 执行凭据脱敏，
 * 严禁明文密码、私钥、API Key 或数据库连接口令写入本地索引或外发 Embedding 接口。
 */
public final class MarkdownRunbookChunker {

    private static final int TARGET_MAX_CHARS = 1200;
    private static final Pattern HEADING_PATTERN = Pattern.compile("^(#{1,4})\\s+(.+)$");
    private static final Pattern TAG_LINE_PATTERN = Pattern.compile("(?i)^(?:tags|标签)\\s*[:：]\\s*(.+)$");

    private MarkdownRunbookChunker() {
    }

    public static List<KnowledgeChunk> chunkMarkdown(
            String docId,
            RagSourceType sourceType,
            String fallbackTitle,
            String rawMarkdown,
            String sourcePath,
            long updatedEpochMs
    ) {
        if (rawMarkdown == null || rawMarkdown.isBlank()) {
            return List.of();
        }
        // 入库前无条件执行敏感凭据脱敏
        String safeText = McpSecretRedactor.redact(rawMarkdown);
        String[] lines = safeText.split("\r?\n", -1);

        String docTitle = (fallbackTitle != null && !fallbackTitle.isBlank()) ? fallbackTitle.strip() : "Runbook";
        Set<String> docTags = new LinkedHashSet<>();
        for (int i = 0; i < Math.min(lines.length, 20); i++) {
            String trimmed = lines[i].strip();
            Matcher hm = HEADING_PATTERN.matcher(trimmed);
            if (hm.matches() && "#".equals(hm.group(1))) {
                docTitle = hm.group(2).strip();
            }
            Matcher tm = TAG_LINE_PATTERN.matcher(trimmed);
            if (tm.matches()) {
                for (String part : tm.group(1).split("[,，\\s#`]+")) {
                    String tag = part.strip().toLowerCase(Locale.ROOT);
                    if (!tag.isEmpty()) {
                        docTags.add(tag);
                    }
                }
            }
        }

        List<KnowledgeChunk> chunks = new ArrayList<>();
        String[] headingStack = new String[4];
        headingStack[0] = docTitle;

        StringBuilder sectionBuf = new StringBuilder();
        int sectionStartLine = 1;
        boolean inCodeFence = false;

        for (int idx = 0; idx < lines.length; idx++) {
            int lineNo = idx + 1;
            String line = lines[idx];
            String trimmed = line.strip();

            if (trimmed.startsWith("```")) {
                inCodeFence = !inCodeFence;
                sectionBuf.append(line).append('\n');
                continue;
            }

            if (!inCodeFence) {
                Matcher hm = HEADING_PATTERN.matcher(trimmed);
                if (hm.matches()) {
                    if (hasSubstantiveBody(sectionBuf.toString())) {
                        flushSection(chunks, docId, sourceType, docTitle, buildHeadingPath(headingStack),
                                sectionBuf.toString(), sourcePath, sectionStartLine, lineNo - 1,
                                new ArrayList<>(docTags), updatedEpochMs);
                        sectionBuf.setLength(0);
                        sectionStartLine = lineNo;
                    } else if (sectionBuf.isEmpty()) {
                        sectionStartLine = lineNo;
                    }
                    int level = Math.clamp(hm.group(1).length(), 1, 4) - 1;
                    headingStack[level] = hm.group(2).strip();
                    for (int clearIdx = level + 1; clearIdx < headingStack.length; clearIdx++) {
                        headingStack[clearIdx] = null;
                    }
                    sectionBuf.append(line).append('\n');
                    continue;
                }

                // 超长自然段且不在代码块内时按空行安全分段，绝不劈开 ```bash 代码块
                if (sectionBuf.length() >= TARGET_MAX_CHARS && trimmed.isEmpty()) {
                    flushSection(chunks, docId, sourceType, docTitle, buildHeadingPath(headingStack),
                            sectionBuf.toString(), sourcePath, sectionStartLine, lineNo,
                            new ArrayList<>(docTags), updatedEpochMs);
                    sectionBuf.setLength(0);
                    sectionStartLine = lineNo + 1;
                    continue;
                }
            }

            sectionBuf.append(line).append('\n');
        }

        if (!sectionBuf.toString().isBlank()) {
            flushSection(chunks, docId, sourceType, docTitle, buildHeadingPath(headingStack),
                    sectionBuf.toString(), sourcePath, sectionStartLine, lines.length,
                    new ArrayList<>(docTags), updatedEpochMs);
        }

        return chunks;
    }

    private static void flushSection(
            List<KnowledgeChunk> out,
            String docId,
            RagSourceType sourceType,
            String docTitle,
            String headingPath,
            String rawContent,
            String sourcePath,
            int startLine,
            int endLine,
            List<String> tags,
            long updatedEpochMs
    ) {
        String content = rawContent.strip();
        if (content.isEmpty()) {
            return;
        }
        String suggestedCmd = extractFirstExecutableCommand(content);
        String chunkId = shortSha256(docId + ":" + startLine + ":" + content);
        out.add(new KnowledgeChunk(
                chunkId,
                docId,
                sourceType,
                docTitle,
                headingPath,
                content,
                suggestedCmd,
                sourcePath,
                startLine,
                endLine,
                tags,
                updatedEpochMs
        ));
    }

    static String extractFirstExecutableCommand(String markdownChunk) {
        boolean inShellBlock = false;
        for (String line : markdownChunk.split("\r?\n")) {
            String trimmed = line.strip();
            if (trimmed.startsWith("```")) {
                if (!inShellBlock) {
                    String lang = trimmed.substring(3).strip().toLowerCase(Locale.ROOT);
                    inShellBlock = lang.isEmpty() || lang.equals("bash") || lang.equals("sh")
                            || lang.equals("zsh") || lang.equals("shell") || lang.equals("console");
                } else {
                    inShellBlock = false;
                }
                continue;
            }
            if (inShellBlock && !trimmed.isEmpty() && !trimmed.startsWith("#")) {
                return trimmed.startsWith("$ ") ? trimmed.substring(2).strip() : trimmed;
            }
        }
        return "";
    }

    private static boolean hasSubstantiveBody(String sectionText) {
        if (sectionText == null || sectionText.isBlank()) {
            return false;
        }
        for (String line : sectionText.split("\r?\n")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (HEADING_PATTERN.matcher(trimmed).matches()) {
                continue;
            }
            if (TAG_LINE_PATTERN.matcher(trimmed).matches()) {
                continue;
            }
            return true;
        }
        return false;
    }

    private static String buildHeadingPath(String[] stack) {
        StringBuilder sb = new StringBuilder();
        for (String h : stack) {
            if (h != null && !h.isBlank()) {
                if (!sb.isEmpty()) {
                    sb.append(" > ");
                }
                sb.append(h);
            }
        }
        return sb.toString();
    }

    public static String shortSha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 16);
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}
