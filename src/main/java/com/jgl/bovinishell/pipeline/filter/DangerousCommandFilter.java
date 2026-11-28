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
 * 采用正则特征匹配识别系统格式化、根目录/系统核心目录强制递归删除、Fork 炸弹、
 * 远程脚本管道 RCE、主机强制关机重启、防火墙清空失联及数据库/容器毁灭性指令。
 */
@Singleton
public class DangerousCommandFilter implements CommandFilter {
    private static final Logger log = LoggerFactory.getLogger(DangerousCommandFilter.class);

    private record DangerPattern(Pattern pattern, String description) {}

    private final List<DangerPattern> dangerRules = new ArrayList<>();

    public DangerousCommandFilter() {
        // 1. 根目录递归强制删除 (涵盖 rm -rf /, rm -rf /*, rm -fr /, /bin/rm, 引号/反斜杠变种及 --no-preserve-root)
        dangerRules.add(new DangerPattern(
                Pattern.compile("(?:^|[\\s;&|])(?:\\\\)?(?:/[a-zA-Z0-9_.-]+/)?[\"']?rm[\"']?\\s+(?:-[a-zA-Z0-9_-]*\\s+)*(?:-[a-zA-Z0-9]*r[a-zA-Z0-9]*f|-[a-zA-Z0-9]*f[a-zA-Z0-9]*r|(?:-[a-zA-Z0-9]*r[a-zA-Z0-9]*\\s+-[a-zA-Z0-9]*f)|(?:-[a-zA-Z0-9]*f[a-zA-Z0-9]*\\s+-[a-zA-Z0-9]*r)|--no-preserve-root)(?:\\s+-[a-zA-Z0-9_-]+)*\\s+/(?:\\*|/|\\s|$)", Pattern.CASE_INSENSITIVE),
                "Recursive root deletion (rm -rf /)"
        ));

        // 2. 系统核心目录或用户主目录强制递归删除 (/etc, /var, /usr, /boot, /lib, /bin, /sbin, /home, /root, ~)
        dangerRules.add(new DangerPattern(
                Pattern.compile("(?:^|[\\s;&|])(?:\\\\)?(?:/[a-zA-Z0-9_.-]+/)?[\"']?rm[\"']?\\s+(?:-[a-zA-Z0-9_-]*\\s+)*(?:-[a-zA-Z0-9]*r[a-zA-Z0-9]*f|-[a-zA-Z0-9]*f[a-zA-Z0-9]*r)(?:\\s+-[a-zA-Z0-9_-]+)*\\s+(?:/(?:etc|var|usr|boot|lib|lib64|bin|sbin|home|root|opt|sys|proc)/?(?:\\*)?|~/?(?:\\*)?)(?:\\s|$|;|&|\\|)", Pattern.CASE_INSENSITIVE),
                "Critical system/home directory recursive deletion (rm -rf)"
        ));

        // 3. 格式化与擦除磁盘设备 (mkfs / wipefs / shred /dev/)
        dangerRules.add(new DangerPattern(
                Pattern.compile("(?:^|[\\s;&|])(?:\\\\)?(?:/[a-zA-Z0-9_.-]+/)?[\"']?(?:mkfs(?:\\.[a-zA-Z0-9]+)?|wipefs|shred)[\"']?\\s+.*?(?:/dev/|\\s/dev/)", Pattern.CASE_INSENSITIVE),
                "Disk filesystem formatting (mkfs)"
        ));

        // 4. dd 擦除整盘或直接重定向覆盖裸块设备
        dangerRules.add(new DangerPattern(
                Pattern.compile("(?:^|[\\s;&|])(?:\\\\)?(?:/[a-zA-Z0-9_.-]+/)?[\"']?dd[\"']?\\s+.*if=/dev/(?:zero|urandom)\\s+.*of=/dev/|>>?\\s*/dev/(?:sd[a-z]|hd[a-z]|vd[a-z]|xvd[a-z]|nvme\\d+n\\d+|mmcblk\\d+)", Pattern.CASE_INSENSITIVE),
                "Raw disk overwriting (dd)"
        ));

        // 5. Linux Fork 炸弹
        dangerRules.add(new DangerPattern(
                Pattern.compile(":\\(\\)\\s*\\{\\s*:\\s*\\|\\s*:\\s*&\\s*\\}\\s*;\\s*:", Pattern.CASE_INSENSITIVE),
                "Fork bomb exploit"
        ));

        // 6. 根目录全量提权或属主破坏 (chmod -R 777 / 或 chown -R ... /)
        dangerRules.add(new DangerPattern(
                Pattern.compile("(?:^|[\\s;&|])(?:\\\\)?(?:/[a-zA-Z0-9_.-]+/)?[\"']?chmod[\"']?\\s+(?:-[a-zA-Z0-9_-]*R[a-zA-Z0-9_-]*\\s+)?777\\s+/(?:\\s|$)|(?:^|[\\s;&|])(?:\\\\)?(?:/[a-zA-Z0-9_.-]+/)?[\"']?chown[\"']?\\s+-[a-zA-Z0-9_-]*R[a-zA-Z0-9_-]*\\s+\\S+\\s+/(?:\\s|$)", Pattern.CASE_INSENSITIVE),
                "Global permission escalation (chmod -R 777 /)"
        ));

        // 7. 远端脚本管道直接执行 (curl/wget ... | sh/bash/python) 或 base64 解码管道执行
        dangerRules.add(new DangerPattern(
                Pattern.compile("(?:\\b(?:curl|wget)\\b[^;|&\\n]*\\|\\s*(?:sudo\\s+)?(?:/[a-zA-Z0-9_.-]+/)?(?:sh|bash|zsh|dash|python3?|perl)\\b|\\bbase64\\s+(?:-d|--decode)\\b[^;|&\\n]*\\|\\s*(?:sudo\\s+)?(?:/[a-zA-Z0-9_.-]+/)?(?:sh|bash|zsh)\\b)", Pattern.CASE_INSENSITIVE),
                "Remote/encoded script pipe execution (RCE risk)"
        ));

        // 8. 强制关机、重启或切换运行级别 (shutdown / reboot / poweroff / halt / init 0|6 / systemctl poweroff|reboot)
        dangerRules.add(new DangerPattern(
                Pattern.compile("(?:^|[\\s;&|])(?:sudo\\s+)?(?:/[a-zA-Z0-9_.-]+/)?(?:shutdown|reboot|poweroff|halt)\\b|(?:^|[\\s;&|])(?:sudo\\s+)?(?:/[a-zA-Z0-9_.-]+/)?(?:tel)?init\\s+[06](?:\\s|$)|(?:^|[\\s;&|])(?:sudo\\s+)?systemctl\\s+(?:poweroff|reboot|halt|kexec)\\b", Pattern.CASE_INSENSITIVE),
                "Host shutdown/reboot command"
        ));

        // 9. 防火墙全量清空或锁死 (iptables -F / ufw disable / firewall-cmd --panic-on)
        dangerRules.add(new DangerPattern(
                Pattern.compile("(?:^|[\\s;&|])(?:sudo\\s+)?(?:ip6?tables)\\s+(?:.*\\s)?(?:-F|--flush|-X)\\b|(?:^|[\\s;&|])(?:sudo\\s+)?ufw\\s+(?:disable|reset)\\b|(?:^|[\\s;&|])(?:sudo\\s+)?firewall-cmd\\s+.*--panic-on\\b", Pattern.CASE_INSENSITIVE),
                "Firewall flush or lockout command"
        ));

        // 10. 数据库与缓存毁灭性清库指令 (DROP DATABASE / DROP SCHEMA / TRUNCATE TABLE / FLUSHALL / FLUSHDB)
        dangerRules.add(new DangerPattern(
                Pattern.compile("\\b(?:DROP\\s+(?:DATABASE|SCHEMA)|TRUNCATE\\s+TABLE|FLUSHALL|FLUSHDB)\\b", Pattern.CASE_INSENSITIVE),
                "Destructive database/cache wipe command"
        ));

        // 11. 容器与 Kubernetes 大规模销毁指令 (docker system prune -a / -af / kubectl delete namespace)
        dangerRules.add(new DangerPattern(
                Pattern.compile("(?:^|[\\s;&|])(?:sudo\\s+)?(?:docker|podman)\\s+system\\s+prune\\s+(?:.*\\s)?(?:-[a-zA-Z]*a[a-zA-Z]*|--all)\\b|(?:^|[\\s;&|])(?:sudo\\s+)?kubectl\\s+delete\\s+(?:ns|namespace|namespaces)\\b", Pattern.CASE_INSENSITIVE),
                "Mass container/cluster destruction command"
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
