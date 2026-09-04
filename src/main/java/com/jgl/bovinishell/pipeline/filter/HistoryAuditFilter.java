package com.jgl.bovinishell.pipeline.filter;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.pipeline.CommandExecutionContext;
import com.jgl.bovinishell.pipeline.CommandFilter;
import com.jgl.bovinishell.pipeline.CommandFilterChain;
import com.jgl.bovinishell.repository.HistoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 命令历史审计归档过滤器 (History Audit Filter)。
 * <p>
 * 在命令顺利通过前置安全校验后，自动将处理后的指令记录到历史命令仓储中，彻底收拢各处重复的记录调用。
 */
@Singleton
public class HistoryAuditFilter implements CommandFilter {
    private static final Logger log = LoggerFactory.getLogger(HistoryAuditFilter.class);

    private final HistoryRepository historyRepository;

    @Inject
    public HistoryAuditFilter(HistoryRepository historyRepository) {
        this.historyRepository = historyRepository;
    }

    @Override
    public int getOrder() {
        return 10; // 靠后执行，确保只记录最终有效指令
    }
    @Override
    public void doFilter(CommandExecutionContext context, CommandFilterChain chain) {
        if (!context.isCancelled() && !context.isDangerous()) {
            String cmd = context.getProcessedCommand();
            if (cmd != null && !cmd.isBlank() && historyRepository != null) {
                try {
                    historyRepository.addHistory(cmd.trim());
                } catch (Exception e) {
                    log.warn("Failed to audit command to HistoryRepository", e);
                }
            }
        }
        chain.doFilter(context);
    }
}
