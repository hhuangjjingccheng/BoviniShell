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
        // 根目录递归强制删除 (rm -rf / 或 rm -rf /*)
        dangerRules.add(new DangerPattern(
                Pattern.compile("(^|\\s|;|&&|\\|\\|)rm\\s+-[a-zA-Z]*r[a-zA-Z]*f[a-zA-Z]*\\s+/(?:\\*|\\s|$)", Pattern.CASE_INSENSITIVE),
                "Recursive root deletion (rm -rf /)"
        ));

        // 格式化磁盘设备
        dangerRules.add(new DangerPattern(
                Pattern.compile("(^|\\s|;|&&|\\|\\|)mkfs(?:\\.[a-zA-Z0-9]+)?\\s+/dev/", Pattern.CASE_INSENSITIVE),
                "Disk filesystem formatting (mkfs)"
        ));

        // dd 擦除整盘
        dangerRules.add(new DangerPattern(
                Pattern.compile("(^|\\s|;|&&|\\|\\|)dd\\s+.*if=/dev/(?:zero|urandom)\\s+.*of=/dev/", Pattern.CASE_INSENSITIVE),
                "Raw disk overwriting (dd)"
        ));

        // Linux Fork 炸弹
        dangerRules.add(new DangerPattern(
                Pattern.compile(":\\(\\)\\s*\\{\\s*:\\s*\\|\\s*:\\s*&\\s*\\}\\s*;\\s*:", Pattern.CASE_INSENSITIVE),
                "Fork bomb exploit"
        ));

        // 根目录全量提权
        dangerRules.add(new DangerPattern(
                Pattern.compile("(^|\\s|;|&&|\\|\\|)chmod\\s+-[a-zA-Z]*R[a-zA-Z]*\\s+777\\s+/(?:\\s|$)", Pattern.CASE_INSENSITIVE),
                "Global permission escalation (chmod -R 777 /)"
        ));
    }

    @Override
    public int getOrder() {
        return 50; // 在变量插值后执行安全判定
    }

    @Override
    public void doFilter(CommandExecutionContext context, CommandFilterChain chain) {
        String cmd = context.getProcessedCommand();
        if (cmd != null && !cmd.isBlank()) {
            for (DangerPattern rule : dangerRules) {
                if (rule.pattern.matcher(cmd).find()) {
                    log.warn("[Security Alert] Dangerous command detected: '{}' -> {}", cmd, rule.description);
                    context.markDangerous(rule.description);
                    break;
                }
            }
        }
        chain.doFilter(context);
    }
}
