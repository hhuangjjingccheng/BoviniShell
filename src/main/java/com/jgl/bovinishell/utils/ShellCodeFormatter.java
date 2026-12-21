package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.repository.ConfigRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.TimeUnit;

/**
 * Shell 脚本智能格式化引擎 (ShellCodeFormatter)
 * <p>
 * 支持双引擎架构：
 * 1. 外部引擎优先：检测系统或用户配置的工业级 shfmt 引擎 (shfmt -i 4 -ci -sr)；
 * 2. 内置纯 Java 引擎兜底：具备 Shell 语法树感知能力（缩进栈、控制流、操作符留白、HereDoc/字符串字面量保护）。
 */
public final class ShellCodeFormatter {
    private static final Logger log = LoggerFactory.getLogger(ShellCodeFormatter.class);
    private static final String INDENT = "    "; // 4 空格缩进

    // HereDoc 开启标记正则：如 <<EOF, <<- 'EOF', << "DELIM" 等
    private static final Pattern HEREDOC_START_PATTERN = Pattern.compile("<<-?\\s*['\"]?([A-Za-z0-9_]+)['\"]?");

    private ShellCodeFormatter() {
    }

    /**
     * 格式化指定的 Shell 脚本代码
     *
     * @param script 原始脚本内容
     * @return 格式化后的脚本内容
     */
    public static String format(String script) {
        if (script == null || script.trim().isEmpty()) {
            return script;
        }

        // 1. 尝试使用外部 shfmt 执行格式化
        String shfmtPath = getShfmtExecutablePath();
        if (shfmtPath != null && !shfmtPath.isBlank()) {
            String shfmtResult = formatWithShfmt(script, shfmtPath);
            if (shfmtResult != null && !shfmtResult.trim().isEmpty()) {
                return shfmtResult;
            }
        }

        // 2. 兜底使用内置 Shell 语法感知格式化器
        return formatWithInternalEngine(script);
    }

    /**
     * 获取有效的 shfmt 可执行程序路径
     * 优先级：用户配置自定义路径 > 系统环境 PATH
     *
     * @return 可执行绝对路径或命令名，不存在时返回 null
     */
    public static String getShfmtExecutablePath() {
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            AppConfig config = repo != null ? repo.loadConfig() : null;
            if (config != null && config.getCustomShfmtPath() != null && !config.getCustomShfmtPath().isBlank()) {
                File customFile = new File(config.getCustomShfmtPath().trim());
                if (customFile.exists() && customFile.canExecute()) {
                    return customFile.getAbsolutePath();
                }
            }
        } catch (Exception e) {
            log.trace("读取自定义 shfmt 路径配置异常: {}", e.getMessage());
        }

        // 自动探测常见的系统路径与 PATH
        return detectSystemShfmt();
    }

    /**
     * 检测系统环境中是否已安装 shfmt
     */
    public static String detectSystemShfmt() {
        String[] commonPaths = {
                "/usr/local/bin/shfmt",
                "/opt/homebrew/bin/shfmt",
                "/usr/bin/shfmt",
                "/bin/shfmt"
        };
        for (String p : commonPaths) {
            File f = new File(p);
            if (f.exists() && f.canExecute()) {
                return p;
            }
        }

        // 调用 which shfmt 或 where shfmt 探测
        try {
            boolean isWindows = System.getProperty("os.name", "").toLowerCase().contains("win");
            String cmd = isWindows ? "where shfmt" : "which shfmt";
            Process proc = Runtime.getRuntime().exec(cmd);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                String line = reader.readLine();
                if (line != null && !line.isBlank()) {
                    File f = new File(line.trim());
                    if (f.exists() && f.canExecute()) {
                        return f.getAbsolutePath();
                    }
                }
            }
        } catch (Exception e) {
            log.trace("执行 which/where shfmt 探测异常: {}", e.getMessage());
        }

        return null;
    }

    private static final int MAX_SHFMT_OUTPUT_BYTES = 4 * 1024 * 1024;

    /**
     * 调用外部 shfmt 命令进行格式化
     */
    private static String formatWithShfmt(String script, String shfmtPath) {
        if (script == null || script.length() > MAX_SHFMT_OUTPUT_BYTES) {
            return null;
        }
        Process process = null;
        try {
            // shfmt 常用生产参数：-i 4（缩进4格） -ci（case语句缩进） -sr（重定向操作符空格规范）
            ProcessBuilder pb = new ProcessBuilder(shfmtPath, "-i", "4", "-ci", "-sr");
            process = pb.start();

            final Process p = process;
            Thread errDrain = Thread.ofVirtual().start(() -> {
                try (InputStream es = p.getErrorStream()) {
                    // 排空 stderr 防止子进程管道阻塞
                    es.transferTo(OutputStream.nullOutputStream());
                } catch (Exception ignored) {
                }
            });

            try (OutputStream os = process.getOutputStream()) {
                os.write(script.getBytes(StandardCharsets.UTF_8));
                os.flush();
            }

            ByteArrayOutputStream outputBuffer = new ByteArrayOutputStream(Math.min(script.length() + 256, 65536));
            boolean exceeded = false;
            try (InputStream is = process.getInputStream()) {
                byte[] buf = new byte[8192];
                int total = 0;
                int n;
                while ((n = is.read(buf)) != -1) {
                    total += n;
                    if (total > MAX_SHFMT_OUTPUT_BYTES) {
                        exceeded = true;
                        break;
                    }
                    outputBuffer.write(buf, 0, n);
                }
            }

            if (exceeded) {
                process.destroyForcibly();
                log.warn("shfmt 输出超过 4 MB 安全上限，已中止并回退内置引擎");
                return null;
            }

            boolean finished = process.waitFor(10, TimeUnit.SECONDS);
            errDrain.join(500);
            if (!finished) {
                process.destroyForcibly();
                log.warn("shfmt 格式化超时 (10s)，已中止并回退内置引擎");
                return null;
            }
            int exitCode = process.exitValue();
            if (exitCode == 0) {
                return outputBuffer.toString(StandardCharsets.UTF_8);
            } else {
                log.debug("shfmt process returned non-zero exit code: {}", exitCode);
            }
        } catch (Exception e) {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
            log.warn("Failed to format script using shfmt: {}", e.getMessage());
        }
        return null;
    }

    /**
     * 内置纯 Java Shell 语法感知格式化引擎实现
     */
    public static String formatWithInternalEngine(String script) {
        if (script == null || script.trim().isEmpty()) {
            return script;
        }
        String normalized = script.replace("\r\n", "\n").replace("\r", "\n");
        if (!normalized.trim().contains("\n")) {
            normalized = expandSingleLineScript(normalized.trim());
        }
        String[] rawLines = normalized.split("\n", -1);
        List<String> outputLines = new ArrayList<>();

        int indentLevel = 0;
        boolean inHeredoc = false;
        String heredocEndMarker = null;
        boolean inCaseBlock = false;
        int caseBlockDepth = 0;
        boolean lastLineWasBlank = false;

        for (String rawLine : rawLines) {
            String trimmed = rawLine.trim();

            // 1. 处理空行
            if (trimmed.isEmpty()) {
                if (inHeredoc) {
                    outputLines.add("");
                } else if (!lastLineWasBlank && !outputLines.isEmpty()) {
                    outputLines.add("");
                    lastLineWasBlank = true;
                }
                continue;
            }
            lastLineWasBlank = false;

            // 2. HereDoc 保护区处理
            if (inHeredoc) {
                outputLines.add(rawLine.stripTrailing());
                if (trimmed.equals(heredocEndMarker)) {
                    inHeredoc = false;
                    heredocEndMarker = null;
                }
                continue;
            }

            // 检查当前行是否开启 HereDoc
            if (trimmed.contains("<<")) {
                Matcher m = HEREDOC_START_PATTERN.matcher(trimmed);
                if (m.find()) {
                    inHeredoc = true;
                    heredocEndMarker = m.group(1);
                }
            }

            // 3. 计算本行闭合关键字降级缩进
            boolean isElif = trimmed.startsWith("elif ") || trimmed.equals("elif") || trimmed.startsWith("elif[") || trimmed.startsWith("elif;");
            boolean isElse = trimmed.equals("else") || trimmed.startsWith("else ");
            boolean isFi = trimmed.equals("fi") || trimmed.startsWith("fi;") || trimmed.startsWith("fi ");
            boolean isDone = trimmed.equals("done") || trimmed.startsWith("done;") || trimmed.startsWith("done ");
            boolean isEsac = trimmed.equals("esac") || trimmed.startsWith("esac;") || trimmed.startsWith("esac ");
            boolean isCloseBrace = trimmed.equals("}") || trimmed.startsWith("};");
            boolean isCaseClauseEnd = trimmed.equals(";;") || trimmed.startsWith(";; ") || trimmed.equals(";&") || trimmed.equals(";;&");

            if (isFi || isDone || isCloseBrace) {
                indentLevel = Math.max(0, indentLevel - 1);
            } else if (isEsac) {
                indentLevel = Math.max(0, indentLevel - 1);
                if (caseBlockDepth > 0) caseBlockDepth--;
                inCaseBlock = caseBlockDepth > 0;
            } else if (isElse || isElif) {
                // else / elif 与开头的 if 平级
                indentLevel = Math.max(0, indentLevel - 1);
            } else if (isCaseClauseEnd) {
                // case 分支内容缩进退格
                indentLevel = Math.max(0, indentLevel - 1);
            }

            // 4. 规范行内符号间距（管道符、逻辑运算符、测试括号等）
            String formattedLine = formatLineTokens(trimmed);

            // 5. 应用计算出的缩进级别
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < indentLevel; i++) {
                sb.append(INDENT);
            }
            sb.append(formattedLine);
            outputLines.add(sb.toString().stripTrailing());

            // 6. 计算后续行需要开启的递增缩进
            boolean openThen = (trimmed.endsWith("then") || trimmed.contains("; then") || trimmed.contains(";then")) && !isFi;
            boolean openDo = (trimmed.endsWith("do") || trimmed.contains("; do") || trimmed.contains(";do")) && !isDone;
            boolean openBrace = trimmed.endsWith("{");
            boolean openCase = trimmed.startsWith("case ") && trimmed.contains(" in");
            boolean isCasePattern = inCaseBlock && !isEsac && !isCaseClauseEnd && trimmed.endsWith(")");

            if (isElse || isElif || openThen || openDo || openBrace) {
                indentLevel++;
            } else if (openCase) {
                indentLevel++;
                caseBlockDepth++;
                inCaseBlock = true;
            } else if (isCasePattern) {
                indentLevel++;
            }
        }

        // 拼接最终代码并在末尾规范单换行
        StringBuilder result = new StringBuilder();
        for (String line : outputLines) {
            result.append(line).append("\n");
        }
        return result.toString().stripTrailing() + "\n";
    }

    /**
     * 将密集的单行复合 Shell 语句安全展开为结构化多行脚本（严格保护单双引号、转义与子壳）。
     */
    private static String expandSingleLineScript(String script) {
        if (script.length() < 48 && !script.contains(";")) {
            return script;
        }
        StringBuilder out = new StringBuilder(script.length() + 64);
        char inQuote = 0;
        boolean escaped = false;
        int parenDepth = 0;
        int varBraceDepth = 0;
        int caseDepth = 0;
        int currentLineLen = 0;
        int len = script.length();

        for (int i = 0; i < len; i++) {
            char c = script.charAt(i);
            if (escaped) {
                out.append(c);
                currentLineLen++;
                escaped = false;
                continue;
            }
            if (c == '\\' && inQuote != '\'') {
                out.append(c);
                currentLineLen++;
                escaped = true;
                continue;
            }
            if (inQuote != 0) {
                out.append(c);
                currentLineLen++;
                if (c == inQuote) {
                    inQuote = 0;
                }
                continue;
            }
            if (c == '\'' || c == '"') {
                inQuote = c;
                out.append(c);
                currentLineLen++;
                continue;
            }
            if (c == '$' && i + 1 < len && script.charAt(i + 1) == '{') {
                varBraceDepth++;
                out.append("${");
                currentLineLen += 2;
                i++;
                continue;
            }
            if (varBraceDepth > 0) {
                if (c == '{') {
                    varBraceDepth++;
                } else if (c == '}') {
                    varBraceDepth--;
                }
                out.append(c);
                currentLineLen++;
                continue;
            }
            if (c == '(') {
                parenDepth++;
                out.append(c);
                currentLineLen++;
                continue;
            }
            if (c == ')') {
                if (parenDepth > 0) {
                    parenDepth--;
                    out.append(c);
                    currentLineLen++;
                    continue;
                }
                if (caseDepth > 0) {
                    out.append(")\n");
                    currentLineLen = 0;
                    i = skipSpaces(script, i + 1) - 1;
                    continue;
                }
            }
            if (parenDepth > 0) {
                out.append(c);
                currentLineLen++;
                continue;
            }

            // 顶层 case 分支终止符 ;;
            if (c == ';' && i + 1 < len && script.charAt(i + 1) == ';') {
                trimTrailingSpaces(out);
                if (currentLineLen > 0) {
                    out.append('\n');
                }
                out.append(";;\n");
                currentLineLen = 0;
                i = skipSpaces(script, i + 2) - 1;
                continue;
            }

            // 顶层分号 ;
            if (c == ';') {
                int nextIdx = skipSpaces(script, i + 1);
                if (matchesWordAt(script, nextIdx, "then")) {
                    out.append("; then\n");
                    currentLineLen = 0;
                    i = skipSpaces(script, nextIdx + 4) - 1;
                    continue;
                }
                if (matchesWordAt(script, nextIdx, "do")) {
                    out.append("; do\n");
                    currentLineLen = 0;
                    i = skipSpaces(script, nextIdx + 2) - 1;
                    continue;
                }
                trimTrailingSpaces(out);
                out.append('\n');
                currentLineLen = 0;
                i = nextIdx - 1;
                continue;
            }

            // 顶层逻辑连接符 && / ||
            if ((c == '&' && i + 1 < len && script.charAt(i + 1) == '&')
                    || (c == '|' && i + 1 < len && script.charAt(i + 1) == '|')) {
                String op = (c == '&') ? "&&" : "||";
                trimTrailingSpaces(out);
                out.append(' ').append(op);
                currentLineLen += 3;
                int nextIdx = skipSpaces(script, i + 2);
                boolean afterBlockClose = endsWithKeyword(out, "done", op)
                        || endsWithKeyword(out, "fi", op)
                        || endsWithKeyword(out, "esac", op);
                if (currentLineLen >= 58 || afterBlockClose) {
                    out.append('\n');
                    currentLineLen = 0;
                } else {
                    out.append(' ');
                    currentLineLen++;
                }
                i = nextIdx - 1;
                continue;
            }

            // 顶层命令组花括号 { / }
            if (c == '{' && isWordBoundaryBefore(script, i) && i + 1 < len && Character.isWhitespace(script.charAt(i + 1))) {
                out.append("{\n");
                currentLineLen = 0;
                i = skipSpaces(script, i + 1) - 1;
                continue;
            }
            if (c == '}' && isWordBoundaryBefore(script, i) && isWordBoundaryAfter(script, i + 1)) {
                trimTrailingSpaces(out);
                if (currentLineLen > 0) {
                    out.append('\n');
                }
                out.append('}');
                currentLineLen = 1;
                continue;
            }

            // 顶层 Shell 关键字检测
            if (isWordBoundaryBefore(script, i)) {
                if (matchesWordAt(script, i, "case")) {
                    caseDepth++;
                } else if (caseDepth > 0 && matchesWordAt(script, i, "in")) {
                    out.append("in\n");
                    currentLineLen = 0;
                    i = skipSpaces(script, i + 2) - 1;
                    continue;
                } else if (matchesWordAt(script, i, "else")) {
                    trimTrailingSpaces(out);
                    if (currentLineLen > 0) {
                        out.append('\n');
                    }
                    out.append("else\n");
                    currentLineLen = 0;
                    i = skipSpaces(script, i + 4) - 1;
                    continue;
                } else if (matchesWordAt(script, i, "elif")
                        || matchesWordAt(script, i, "fi")
                        || matchesWordAt(script, i, "done")
                        || matchesWordAt(script, i, "esac")) {
                    String kw = matchesWordAt(script, i, "elif") ? "elif"
                            : matchesWordAt(script, i, "done") ? "done"
                            : matchesWordAt(script, i, "esac") ? "esac" : "fi";
                    if ("esac".equals(kw) && caseDepth > 0) {
                        caseDepth--;
                    }
                    trimTrailingSpaces(out);
                    if (currentLineLen > 0) {
                        out.append('\n');
                    }
                    out.append(kw);
                    currentLineLen = kw.length();
                    i += kw.length() - 1;
                    continue;
                }
            }

            out.append(c);
            currentLineLen++;
        }

        return out.toString();
    }

    private static int skipSpaces(String s, int idx) {
        while (idx < s.length() && (s.charAt(idx) == ' ' || s.charAt(idx) == '\t')) {
            idx++;
        }
        return idx;
    }

    private static void trimTrailingSpaces(StringBuilder sb) {
        while (!sb.isEmpty() && (sb.charAt(sb.length() - 1) == ' ' || sb.charAt(sb.length() - 1) == '\t')) {
            sb.setLength(sb.length() - 1);
        }
    }

    private static boolean isWordBoundaryBefore(String s, int idx) {
        if (idx <= 0) {
            return true;
        }
        char prev = s.charAt(idx - 1);
        return Character.isWhitespace(prev) || prev == ';' || prev == '&' || prev == '|';
    }

    private static boolean isWordBoundaryAfter(String s, int endIdx) {
        if (endIdx >= s.length()) {
            return true;
        }
        char next = s.charAt(endIdx);
        return Character.isWhitespace(next) || next == ';' || next == '&' || next == '|';
    }

    private static boolean matchesWordAt(String s, int idx, String word) {
        int end = idx + word.length();
        if (idx < 0 || end > s.length()) {
            return false;
        }
        return s.regionMatches(idx, word, 0, word.length()) && isWordBoundaryAfter(s, end);
    }

    private static boolean endsWithKeyword(StringBuilder sb, String keyword, String trailingOp) {
        String suffix = keyword + " " + trailingOp;
        if (sb.length() < suffix.length()) {
            return false;
        }
        int start = sb.length() - suffix.length();
        if (!sb.substring(start).equals(suffix)) {
            return false;
        }
        return start == 0 || Character.isWhitespace(sb.charAt(start - 1));
    }

    /**
     * 规范单行内的运算符与关键词空格（严格保护字符串字面量与注释）
     */
    private static String formatLineTokens(String line) {
        if (line.startsWith("#")) {
            // 注释行保护，除 shebang 外保证 # 后有一个空格
            if (line.startsWith("#!") || line.length() == 1) {
                return line;
            }
            if (line.charAt(1) != ' ') {
                return "# " + line.substring(1).trim();
            }
            return line;
        }

        // 分离行内有效代码与行尾注释 (例如 echo "hi" # my comment)
        // 逐字符扫描以严格保护单双引号内的任何字符
        StringBuilder result = new StringBuilder();
        StringBuilder nonQuoted = new StringBuilder();
        char inQuote = 0;
        boolean escaped = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (escaped) {
                if (inQuote != 0) {
                    result.append('\\').append(c);
                } else {
                    nonQuoted.append('\\').append(c);
                }
                escaped = false;
                continue;
            }

            if (c == '\\') {
                escaped = true;
                continue;
            }

            if (inQuote == 0) {
                if (c == '\'' || c == '"') {
                    result.append(formatNonQuoted(nonQuoted.toString()));
                    nonQuoted.setLength(0);
                    inQuote = c;
                    result.append(c);
                } else {
                    nonQuoted.append(c);
                }
            } else {
                result.append(c);
                if (c == inQuote) {
                    inQuote = 0;
                }
            }
        }

        if (inQuote == 0 && nonQuoted.length() > 0) {
            result.append(formatNonQuoted(nonQuoted.toString()));
        } else if (nonQuoted.length() > 0) {
            result.append(nonQuoted);
        }

        return result.toString().trim();
    }

    /**
     * 规范非引号区域的运算符与关键词间距
     */
    private static String formatNonQuoted(String s) {
        // 规范逻辑运算符
        s = s.replaceAll("\\s*&&\\s*", " && ");
        s = s.replaceAll("\\s*\\|\\|\\s*", " || ");
        // 规范管道符 (排除 ||)
        s = s.replaceAll("(?<!\\|)\\s*\\|\\s*(?!\\|)", " | ");
        // 规范分号后紧跟 then/do
        s = s.replaceAll(";\\s*then\\b", "; then");
        s = s.replaceAll(";\\s*do\\b", "; do");
        // 规范测试方括号内侧留白: [ expr ]
        s = s.replaceAll("\\[\\s+", "[ ");
        s = s.replaceAll("\\s+\\]", " ]");
        // 规范双中括号: [[ expr ]]
        s = s.replaceAll("\\[\\[\\s+", "[[ ");
        s = s.replaceAll("\\s+\\]\\]", " ]]");
        return s;
    }
}
