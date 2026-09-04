package com.jgl.bovinishell.pipeline.filter;

import com.google.inject.Singleton;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.pipeline.CommandExecutionContext;
import com.jgl.bovinishell.pipeline.CommandFilter;
import com.jgl.bovinishell.pipeline.CommandFilterChain;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

/**
 * 宏变量与占位符动态替换过滤器 (Variable Interpolation Filter)。
 * <p>
 * 在命令发送前，将形如 ${HOST}, ${PORT}, ${USER}, ${DATE} 等宏变量插值展开为运行时实际值。
 */
@Singleton
public class VariableInterpolationFilter implements CommandFilter {

    @Override
    public int getOrder() {
        return 100; // 最先执行宏变量展开
    }

    @Override
    public void doFilter(CommandExecutionContext context, CommandFilterChain chain) {
        String cmd = context.getProcessedCommand();
        if (cmd != null && cmd.contains("${")) {
            Map<String, String> variables = buildVariableMap(context);
            for (Map.Entry<String, String> entry : variables.entrySet()) {
                String placeholder = "${" + entry.getKey() + "}";
                if (cmd.contains(placeholder)) {
                    cmd = cmd.replace(placeholder, entry.getValue() != null ? entry.getValue() : "");
                }
            }
            context.setProcessedCommand(cmd);
        }
        chain.doFilter(context);
    }

    private Map<String, String> buildVariableMap(CommandExecutionContext context) {
        Map<String, String> vars = new HashMap<>();
        SessionConfig cfg = context.getSessionConfig();

        // 基础会话与网络变量
        if (cfg != null) {
            vars.put("HOST", cfg.getHost() != null && !cfg.getHost().isBlank() ? cfg.getHost().trim() : "127.0.0.1");
            vars.put("PORT", String.valueOf(cfg.getEffectivePort()));
            vars.put("USER", cfg.getUsername() != null && !cfg.getUsername().isBlank() ? cfg.getUsername().trim() : System.getProperty("user.name"));
            vars.put("SESSION_NAME", cfg.getDisplayName());
            vars.put("FOLDER", cfg.getFolderName() != null ? cfg.getFolderName() : "default");
            vars.put("PROTOCOL", cfg.getProtocol() != null ? cfg.getProtocol() : (cfg.isLocal() ? "LOCAL" : "SSH"));
        } else {
            vars.put("HOST", "127.0.0.1");
            vars.put("PORT", "22");
            vars.put("USER", System.getProperty("user.name"));
            vars.put("SESSION_NAME", "Local");
            vars.put("FOLDER", "default");
            vars.put("PROTOCOL", "LOCAL");
        }

        // 时间与系统变量
        vars.put("DATE", LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE));
        vars.put("TIME", LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")));
        vars.put("TIMESTAMP", String.valueOf(System.currentTimeMillis()));

        return vars;
    }
}
