package com.jgl.bovinishell.pipeline.filter;

import com.google.inject.Singleton;
import com.jgl.bovinishell.pipeline.CommandExecutionContext;
import com.jgl.bovinishell.pipeline.CommandFilter;
import com.jgl.bovinishell.pipeline.CommandFilterChain;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 高危破坏性命令安全审计与拦截过滤器 (Dangerous Command Filter)。
 * <p>
 * 采用正则特征匹配识别系统格式化、根目录强制递归删除、Fork 炸弹等致命操作。
 */
@Singleton
public class DangerousCommandFilter implements CommandFilter {
    private static final Logger log = LoggerFactory.getLogger(DangerousCommandFilter.class);

    private record DangerPattern(Pattern pattern, String description) {}

    private final List<DangerPattern> dangerRules = new ArrayList<>();

    public DangerousCommandFilter() {
        // 根目录递归强制删除 (涵盖 rm -rf /, rm -fr /, rm -r -f /, /bin/rm, 引号变种及 --no-preserve-root)
        dangerRules.add(new DangerPattern(
                Pattern.compile("(?:^|[\\s;&|])(?:/[a-zA-Z0-9_.-]+/)?[\"']?rm[\"']?\\s+(?:-[a-zA-Z0-9_-]*\\s+)*(?:-[a-zA-Z0-9]*r[a-zA-Z0-9]*f|-[a-zA-Z0-9]*f[a-zA-Z0-9]*r|(?:-[a-zA-Z0-9]*r[a-zA-Z0-9]*\\s+-[a-zA-Z0-9]*f)|(?:-[a-zA-Z0-9]*f[a-zA-Z0-9]*\\s+-[a-zA-Z0-9]*r)|--no-preserve-root)(?:\\s+-[a-zA-Z0-9_-]+)*\\s+/(?:\\*|/|\\s|$)", Pattern.CASE_INSENSITIVE),
                "Recursive root deletion (rm -rf /)"
        ));

        // 格式化磁盘设备
        dangerRules.add(new DangerPattern(
                Pattern.compile("(?:^|[\\s;&|])(?:/[a-zA-Z0-9_.-]+/)?[\"']?mkfs(?:\\.[a-zA-Z0-9]+)?[\"']?\\s+/dev/", Pattern.CASE_INSENSITIVE),
                "Disk filesystem formatting (mkfs)"
        ));

        // dd 擦除整盘
        dangerRules.add(new DangerPattern(
                Pattern.compile("(?:^|[\\s;&|])(?:/[a-zA-Z0-9_.-]+/)?[\"']?dd[\"']?\\s+.*if=/dev/(?:zero|urandom)\\s+.*of=/dev/", Pattern.CASE_INSENSITIVE),
                "Raw disk overwriting (dd)"
        ));

        // Linux Fork 炸弹
        dangerRules.add(new DangerPattern(
                Pattern.compile(":\\(\\)\\s*\\{\\s*:\\s*\\|\\s*:\\s*&\\s*\\}\\s*;\\s*:", Pattern.CASE_INSENSITIVE),
                "Fork bomb exploit"
        ));

        // 根目录全量提权
        dangerRules.add(new DangerPattern(
                Pattern.compile("(?:^|[\\s;&|])(?:/[a-zA-Z0-9_.-]+/)?[\"']?chmod[\"']?\\s+(?:-[a-zA-Z0-9_-]*R[a-zA-Z0-9_-]*\\s+)?777\\s+/(?:\\s|$)", Pattern.CASE_INSENSITIVE),
                "Global permission escalation (chmod -R 777 /)"
        ));
    }

    private static final DangerousCommandFilter STATIC_INSTANCE = new DangerousCommandFilter();

    public static String checkDangerous(String cmd) {
        return STATIC_INSTANCE.findDangerDescription(cmd);
    }

    public String findDangerDescription(String cmd) {
        if (cmd == null || cmd.isBlank()) {
            return null;
        }
        for (DangerPattern rule : dangerRules) {
            if (rule.pattern.matcher(cmd).find()) {
                return rule.description;
            }
        }
        return null;
    }

    @Override
    public int getOrder() {
        return 50; // 在变量插值后执行安全判定
    }

    @Override
    public void doFilter(CommandExecutionContext context, CommandFilterChain chain) {
        String cmd = context.getProcessedCommand();
        if (cmd != null && !cmd.isBlank()) {
            String danger = findDangerDescription(cmd);
            if (danger != null) {
                log.warn("[Security Alert] Dangerous command detected: '{}' -> {}", cmd, danger);
                context.markDangerous(danger);
            }
        }
        chain.doFilter(context);
    }
}
