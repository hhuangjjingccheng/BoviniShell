package com.jgl.bovinishell.playbook;

import com.jgl.bovinishell.mcp.security.McpSecretRedactor;
import com.jgl.bovinishell.rag.model.KnowledgeChunk;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 运维知识手册 (Markdown Runbook) 与自动化运维剧本 ({@link Playbook}) 双向无状态转换桥接器。
 * <p>
 * 打通「查知识 -> 一键转剧本执行」与「调通剧本 -> 一键沉淀为私有知识手册」的完整 SRE 运维闭环，
 * 同时保持底层 {@code runbooks/*.md} 与 {@code playbooks.json} 存储模型独立解耦。
 */
public final class RunbookPlaybookBridge {

    private static final Pattern HEADING_PATTERN = Pattern.compile("^#{1,6}\\s+(.+?)\\s*$");
    private static final Pattern FENCE_START_PATTERN = Pattern.compile("^```\\s*([a-zA-Z0-9_-]*)\\s*$");
    private static final Pattern ANGLE_PLACEHOLDER_PATTERN = Pattern.compile("<([A-Za-z][A-Za-z0-9_.-]{0,40})>");
    private static final Pattern BRACE_VAR_PATTERN = Pattern.compile("\\$\\{([A-Za-z_][A-Za-z0-9_]{0,40})}");

    private RunbookPlaybookBridge() {
    }

    /**
     * 将知识库检索命中的切片（优先读取其完整源 Markdown 文件）转换为可执行 {@link Playbook} 草稿。
     */
    public static Playbook fromKnowledgeChunk(KnowledgeChunk chunk) {
        if (chunk == null) {
            return new Playbook("Runbook Playbook", "");
        }
        String title = !chunk.title().isBlank() ? chunk.title() : "Runbook Playbook";
        if (chunk.sourcePath() != null && !chunk.sourcePath().isBlank()) {
            Path srcPath = Path.of(chunk.sourcePath());
            if (Files.isRegularFile(srcPath)) {
                try {
                    String rawMd = Files.readString(srcPath, StandardCharsets.UTF_8);
                    Playbook fromFile = fromRunbookMarkdown(title, rawMd);
                    if (!fromFile.getSteps().isEmpty()) {
                        return fromFile;
                    }
                } catch (IOException ignored) {
                    // 回退至当前切片内容转换
                }
            }
        }
        Playbook fromContent = fromRunbookMarkdown(title, chunk.content());
        if (!fromContent.getSteps().isEmpty()) {
            return fromContent;
        }
        if (chunk.suggestedCommand() != null && !chunk.suggestedCommand().isBlank()) {
            Map<String, String> vars = new LinkedHashMap<>();
            String normalizedCmd = normalizeCommandPlaceholders(chunk.suggestedCommand().strip(), vars);
            Playbook pb = new Playbook(title, chunk.headingPath());
            pb.setVariables(vars);
            String stepName = extractLeafHeading(chunk.headingPath(), title);
            pb.getSteps().add(new PlaybookStep(stepName, normalizedCmd, "", ""));
            return pb;
        }
        return fromContent;
    }

    /**
     * 解析 Markdown 知识文档中的全部 Shell 代码块并生成 {@link Playbook} 草稿。
     * 自动将 {@code <placeholder>} 风格参数标准化为 {@code ${PLACEHOLDER}} 动态变量并收集至变量表。
     */
    public static Playbook fromRunbookMarkdown(String fallbackTitle, String markdown) {
        String safeTitle = fallbackTitle != null && !fallbackTitle.isBlank() ? fallbackTitle.strip() : "Runbook Playbook";
        String text = markdown != null ? markdown : "";
        String[] lines = text.split("\r?\n", -1);

        String docTitle = safeTitle;
        String currentHeading = "";
        boolean inFence = false;
        boolean fenceIsShell = false;
        StringBuilder codeBuf = new StringBuilder();
        List<PlaybookStep> steps = new ArrayList<>();
        Map<String, String> variables = new LinkedHashMap<>();

        for (String line : lines) {
            String trimmed = line.trim();
            if (!inFence) {
                Matcher hMatcher = HEADING_PATTERN.matcher(trimmed);
                if (hMatcher.matches()) {
                    String heading = hMatcher.group(1).trim();
                    if (trimmed.startsWith("# ") && (docTitle.equals(safeTitle) || docTitle.isBlank())) {
                        docTitle = heading;
                    } else {
                        currentHeading = heading;
                    }
                    continue;
                }
                Matcher fMatcher = FENCE_START_PATTERN.matcher(trimmed);
                if (fMatcher.matches()) {
                    inFence = true;
                    String lang = fMatcher.group(1).toLowerCase(Locale.ROOT);
                    fenceIsShell = lang.isEmpty() || "bash".equals(lang) || "sh".equals(lang)
                            || "shell".equals(lang) || "zsh".equals(lang) || "console".equals(lang);
                    codeBuf.setLength(0);
                }
            } else {
                if (trimmed.startsWith("```")) {
                    inFence = false;
                    if (fenceIsShell) {
                        String command = extractExecutableCommand(codeBuf.toString());
                        if (!command.isEmpty()) {
                            String normalized = normalizeCommandPlaceholders(command, variables);
                            String stepTitle = !currentHeading.isBlank()
                                    ? currentHeading
                                    : ("Step " + (steps.size() + 1));
                            steps.add(new PlaybookStep(stepTitle, normalized, "", ""));
                        }
                    }
                    codeBuf.setLength(0);
                } else {
                    if (codeBuf.length() > 0) {
                        codeBuf.append('\n');
                    }
                    codeBuf.append(line);
                }
            }
        }

        Playbook playbook = new Playbook(docTitle, "Converted from Runbook: " + docTitle);
        playbook.setVariables(variables);
        playbook.setSteps(steps);
        return playbook;
    }

    /**
     * 将自动化运维剧本 ({@link Playbook}) 导出为结构化 Markdown 知识手册正文（已强制脱敏）。
     */
    public static String toRunbookMarkdown(Playbook playbook) {
        if (playbook == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        String desc = playbook.getDescription().strip();
        if (!desc.isEmpty()) {
            sb.append("## 概览 / Overview\n");
            sb.append(desc).append("\n\n");
        }
        sb.append("- **Failure Policy**: `").append(playbook.getFailurePolicy()).append("`\n");
        sb.append("- **Steps**: ").append(playbook.getSteps().size()).append("\n\n");

        if (!playbook.getVariables().isEmpty()) {
            sb.append("## 动态变量 / Variables\n");
            for (Map.Entry<String, String> entry : playbook.getVariables().entrySet()) {
                sb.append("- `${").append(entry.getKey()).append("}`");
                if (entry.getValue() != null && !entry.getValue().isBlank()) {
                    sb.append(" = `").append(entry.getValue()).append('`');
                }
                sb.append('\n');
            }
            sb.append('\n');
        }

        List<PlaybookStep> steps = playbook.getSteps();
        for (int i = 0; i < steps.size(); i++) {
            PlaybookStep step = steps.get(i);
            if (step == null) {
                continue;
            }
            String stepName = !step.getName().isBlank() ? step.getName().strip() : ("Step " + (i + 1));
            sb.append("## ").append(i + 1).append(". ").append(stepName).append('\n');
            if (!step.getPreCheck().isBlank()) {
                sb.append("- Pre-check: `").append(step.getPreCheck().strip()).append("`\n");
            }
            if (!step.getExpectedRegex().isBlank()) {
                sb.append("- Expected Regex: `").append(step.getExpectedRegex().strip()).append("`\n");
            }
            if (step.isIgnoreFailure()) {
                sb.append("- Ignore Failure: `true`\n");
            }
            sb.append("\n```bash\n");
            sb.append(step.getCommand().strip()).append('\n');
            sb.append("```\n\n");
        }
        return McpSecretRedactor.redact(sb.toString().strip());
    }

    /**
     * 将 Runbook 命令中的 {@code <placeholder>} 规范化为 Playbook 标准的 {@code ${PLACEHOLDER}}，并收集所有变量名。
     */
    static String normalizeCommandPlaceholders(String rawCommand, Map<String, String> variablesOut) {
        if (rawCommand == null || rawCommand.isEmpty()) {
            return "";
        }
        Matcher angleMatcher = ANGLE_PLACEHOLDER_PATTERN.matcher(rawCommand);
        StringBuilder replaced = new StringBuilder();
        while (angleMatcher.find()) {
            String varName = toCanonicalVarName(angleMatcher.group(1));
            variablesOut.putIfAbsent(varName, "");
            angleMatcher.appendReplacement(replaced, Matcher.quoteReplacement("${" + varName + "}"));
        }
        angleMatcher.appendTail(replaced);

        String result = replaced.toString();
        Matcher braceMatcher = BRACE_VAR_PATTERN.matcher(result);
        while (braceMatcher.find()) {
            variablesOut.putIfAbsent(braceMatcher.group(1), "");
        }
        return result;
    }

    private static String toCanonicalVarName(String raw) {
        String upper = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9_]", "_");
        if (upper.isEmpty() || Character.isDigit(upper.charAt(0))) {
            return "VAR_" + upper;
        }
        return upper;
    }

    private static String extractExecutableCommand(String codeBlock) {
        if (codeBlock == null || codeBlock.isBlank()) {
            return "";
        }
        List<String> kept = new ArrayList<>();
        boolean hasExecutableLine = false;
        for (String line : codeBlock.split("\r?\n", -1)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (!trimmed.startsWith("#")) {
                hasExecutableLine = true;
            }
            kept.add(line);
        }
        return hasExecutableLine ? String.join("\n", kept).strip() : "";
    }

    private static String extractLeafHeading(String headingPath, String fallback) {
        if (headingPath == null || headingPath.isBlank()) {
            return fallback;
        }
        int sep = headingPath.lastIndexOf('>');
        String leaf = sep >= 0 ? headingPath.substring(sep + 1).trim() : headingPath.trim();
        return leaf.isEmpty() ? fallback : leaf;
    }
}
