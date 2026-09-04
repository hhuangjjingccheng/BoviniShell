package com.jgl.bovinishell.pipeline.impl;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.pipeline.CommandExecutionContext;
import com.jgl.bovinishell.pipeline.CommandFilter;
import com.jgl.bovinishell.pipeline.CommandFilterChain;
import com.jgl.bovinishell.pipeline.CommandPipeline;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 命令执行管道默认调度器实现。
 * <p>
 * 负责收集所有注册的过滤器，按优先级降序组装责任链并调度执行。
 */
@Singleton
public class DefaultCommandPipeline implements CommandPipeline {
    private static final Logger log = LoggerFactory.getLogger(DefaultCommandPipeline.class);

    private final List<CommandFilter> filters = new CopyOnWriteArrayList<>();

    @Inject
    public DefaultCommandPipeline(Set<CommandFilter> injectedFilters) {
        if (injectedFilters != null) {
            this.filters.addAll(injectedFilters);
            log.info("Initialized CommandPipeline with {} injected filters", injectedFilters.size());
        }
    }

    public DefaultCommandPipeline() {
    }

    @Override
    public void addFilter(CommandFilter filter) {
        if (filter != null && !filters.contains(filter)) {
            filters.add(filter);
            log.info("Registered CommandFilter: {} (order: {})", filter.getClass().getSimpleName(), filter.getOrder());
        }
    }

    @Override
    public List<CommandFilter> getFilters() {
        return new ArrayList<>(filters);
    }

    @Override
    public CommandExecutionContext execute(CommandExecutionContext context) {
        if (context == null) {
            throw new IllegalArgumentException("CommandExecutionContext cannot be null");
        }

        // 按 getOrder() 降序排序（order 越大越先执行）
        List<CommandFilter> orderedFilters = new ArrayList<>(filters);
        orderedFilters.sort(Comparator.comparingInt(CommandFilter::getOrder).reversed());

        CommandFilterChain chain = new DefaultFilterChain(orderedFilters, 0);
        chain.doFilter(context);
        return context;
    }

    private static class DefaultFilterChain implements CommandFilterChain {
        private final List<CommandFilter> filterList;
        private final int index;

        DefaultFilterChain(List<CommandFilter> filterList, int index) {
            this.filterList = filterList;
            this.index = index;
        }

        @Override
        public void doFilter(CommandExecutionContext context) {
            if (context.isCancelled()) {
                log.debug("Command pipeline cancelled early: {}", context.getCancelReason());
                return;
            }

            if (index < filterList.size()) {
                CommandFilter current = filterList.get(index);
                CommandFilterChain nextChain = new DefaultFilterChain(filterList, index + 1);
                current.doFilter(context, nextChain);
            }
        }
    }
}
