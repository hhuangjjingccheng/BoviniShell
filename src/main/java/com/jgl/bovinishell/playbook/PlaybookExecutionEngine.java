package com.jgl.bovinishell.playbook;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.event.SendCommandEvent;
import com.jgl.bovinishell.pipeline.CommandExecutionContext;
import com.jgl.bovinishell.pipeline.filter.DangerousCommandFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 运维自动化剧本执行调度与编排引擎 (PlaybookExecutionEngine)。
 * <p>
 * 具备以下企业级生产特性：
 * 1. 采用有界信号量虚拟线程舱壁池 (Bounded Virtual Threads)，避免并发打满与资源抢占；
 * 2. 具备动态变量插值引擎，安全支持 `${VAR}` 占位符解析；
 * 3. 严格集成 {@link DangerousCommandFilter} 安全护栏，防御破坏性高危命令；
 * 4. 支持单步前置命令校验 (Pre-check) 与执行输出正则断言校验 (Regex Assertion)；
 * 5. 支持可配置的步骤级容错 (Ignore Failure) 与剧本级阻断策略 (Abort / Continue)。
 */
@Singleton
public class PlaybookExecutionEngine {
    private static final Logger log = LoggerFactory.getLogger(PlaybookExecutionEngine.class);

    private static final Pattern VAR_PATTERN = Pattern.compile("\\$\\{([a-zA-Z0-9_]+)}");

    /**
     * 单步执行结果载体
     */
    public record StepExecutionResult(int exitCode, String output) {
        public boolean isSuccess() {
            return exitCode == 0;
        }
    }

    /**
     * 底层命令执行适配器接口
     */
    @FunctionalInterface
    public interface CommandRunner {
        StepExecutionResult run(String command, int timeoutSeconds) throws Exception;
    }

    /**
     * 剧本执行进度与生命周期监听器
     */
    public interface PlaybookExecutionListener {
        void onPlaybookStart(Playbook playbook, int totalSteps);
        void onStepStart(PlaybookStep step, int stepIndex, int totalSteps);
        void onStepOutput(PlaybookStep step, String outputChunk);
        void onStepSuccess(PlaybookStep step, int stepIndex, long durationMs);
        void onStepFail(PlaybookStep step, int stepIndex, String reason, long durationMs);
        void onPlaybookComplete(Playbook playbook, boolean allPassed, long totalDurationMs);
        void onPlaybookAbort(Playbook playbook, String reason);
    }

    private final ExecutorService playbookVirtualExecutor;
    private final DangerousCommandFilter dangerFilter;
    private final Map<String, Boolean> activeCancellations = new ConcurrentHashMap<>();

    @Inject
    public PlaybookExecutionEngine() {
        this.playbookVirtualExecutor = AppExecutors.newBoundedVirtualExecutor(
                "bovini-vt-playbook",
                AppConstants.DEFAULT_PLAYBOOK_MAX_CONCURRENCY
        );
        this.dangerFilter = new DangerousCommandFilter();
    }

    /**
     * 异步调度执行指定的自动化剧本（默认从第 1 步开始）。
     *
     * @param playbook 剧本实体
     * @param runner   命令执行器
     * @param listener 状态回调监听器
     * @return 包含剧本最终执行结果（是否全量成功）的 CompletableFuture
     */
    public CompletableFuture<Boolean> executeAsync(Playbook playbook, CommandRunner runner, PlaybookExecutionListener listener) {
        return executeAsync(playbook, 0, runner, listener);
    }

    /**
     * 异步调度执行指定的自动化剧本，支持指定起始步骤索引（0-based）。
     *
     * @param playbook       剧本实体
     * @param startStepIndex 起始步骤索引（0-based，自动钳制在有效步骤范围内）
     * @param runner         命令执行器
     * @param listener       状态回调监听器
     * @return 包含剧本最终执行结果（是否全量成功）的 CompletableFuture
     */
    public CompletableFuture<Boolean> executeAsync(Playbook playbook, int startStepIndex, CommandRunner runner, PlaybookExecutionListener listener) {
        Objects.requireNonNull(playbook, "playbook 不能为空");
        Objects.requireNonNull(runner, "runner 不能为空");

        String executionId = playbook.getId();
        activeCancellations.put(executionId, false);

        return CompletableFuture.supplyAsync(() -> {
            long startTime = System.currentTimeMillis();
            var steps = playbook.getSteps();
            int totalSteps = steps.size();
            int effectiveStartIndex = totalSteps > 0 ? Math.clamp(startStepIndex, 0, totalSteps - 1) : 0;

            if (listener != null) {
                listener.onPlaybookStart(playbook, totalSteps);
            }

            boolean allPassed = true;

            for (int i = effectiveStartIndex; i < totalSteps; i++) {
                // 检查用户是否主动停止/取消
                if (Boolean.TRUE.equals(activeCancellations.get(executionId))) {
                    if (listener != null) {
                        listener.onPlaybookAbort(playbook, "用户手动终止剧本执行");
                    }
                    activeCancellations.remove(executionId);
                    return false;
                }

                PlaybookStep step = steps.get(i);
                int stepIndex = i + 1;
                long stepStartTime = System.currentTimeMillis();

                if (listener != null) {
                    listener.onStepStart(step, stepIndex, totalSteps);
                }

                // 1. 变量插值
                String rawCommand = step.getCommand();
                String interpolatedCommand = interpolateVariables(rawCommand, playbook.getVariables());

                // 2. 高危命令安全过滤检查
                try {
                    CommandExecutionContext ctx = new CommandExecutionContext(interpolatedCommand, SendCommandEvent.Target.CURRENT_SESSION, null);
                    dangerFilter.doFilter(ctx, c -> {});
                    if (ctx.isDangerous()) {
                        throw new SecurityException(ctx.getDangerReason());
                    }
                } catch (Exception dangerEx) {
                    long duration = System.currentTimeMillis() - stepStartTime;
                    String reason = "安全护栏拦截高危命令: " + dangerEx.getMessage();
                    log.warn("剧本 [{}] 步骤 [{}] 被高危护栏拦截: {}", playbook.getName(), step.getName(), dangerEx.getMessage());
                    if (listener != null) {
                        listener.onStepFail(step, stepIndex, reason, duration);
                    }
                    if (!step.isIgnoreFailure() && Playbook.POLICY_ABORT.equalsIgnoreCase(playbook.getFailurePolicy())) {
                        if (listener != null) {
                            listener.onPlaybookAbort(playbook, reason);
                        }
                        activeCancellations.remove(executionId);
                        return false;
                    }
                    allPassed = false;
                    continue;
                }

                // 3. 执行可选的前置检查命令
                String preCheck = step.getPreCheck();
                if (preCheck != null && !preCheck.isBlank()) {
                    String interpolatedPreCheck = interpolateVariables(preCheck, playbook.getVariables());
                    String preCheckDanger = DangerousCommandFilter.checkDangerous(interpolatedPreCheck);
                    if (preCheckDanger != null) {
                        long duration = System.currentTimeMillis() - stepStartTime;
                        String reason = "前置检查命令被安全拦截 (高危操作: " + preCheckDanger + ")";
                        log.warn("[Playbook Security] 拦截到高危前置检查: '{}'", interpolatedPreCheck);
                        if (listener != null) {
                            listener.onStepFail(step, stepIndex, reason, duration);
                        }
                        if (!step.isIgnoreFailure() && Playbook.POLICY_ABORT.equalsIgnoreCase(playbook.getFailurePolicy())) {
                            if (listener != null) {
                                listener.onPlaybookAbort(playbook, reason);
                            }
                            activeCancellations.remove(executionId);
                            return false;
                        }
                        allPassed = false;
                        continue;
                    }
                    try {
                        StepExecutionResult preCheckRes = runner.run(interpolatedPreCheck, 10);
                        if (!preCheckRes.isSuccess()) {
                            long duration = System.currentTimeMillis() - stepStartTime;
                            String reason = "前置条件检查未通过 (Exit " + preCheckRes.exitCode() + "): " + preCheckRes.output();
                            if (listener != null) {
                                listener.onStepFail(step, stepIndex, reason, duration);
                            }
                            if (!step.isIgnoreFailure() && Playbook.POLICY_ABORT.equalsIgnoreCase(playbook.getFailurePolicy())) {
                                if (listener != null) {
                                    listener.onPlaybookAbort(playbook, reason);
                                }
                                activeCancellations.remove(executionId);
                                return false;
                            }
                            allPassed = false;
                            continue;
                        }
                    } catch (Exception ex) {
                        long duration = System.currentTimeMillis() - stepStartTime;
                        String reason = "前置条件执行异常: " + ex.getMessage();
                        if (listener != null) {
                            listener.onStepFail(step, stepIndex, reason, duration);
                        }
                        if (!step.isIgnoreFailure() && Playbook.POLICY_ABORT.equalsIgnoreCase(playbook.getFailurePolicy())) {
                            if (listener != null) {
                                listener.onPlaybookAbort(playbook, reason);
                            }
                            activeCancellations.remove(executionId);
                            return false;
                        }
                        allPassed = false;
                        continue;
                    }
                }

                // 4. 正式执行核心步骤命令
                String cmdDanger = DangerousCommandFilter.checkDangerous(interpolatedCommand);
                if (cmdDanger != null) {
                    long duration = System.currentTimeMillis() - stepStartTime;
                    String reason = "核心步骤命令被安全拦截 (高危操作: " + cmdDanger + ")";
                    log.warn("[Playbook Security] 拦截到高危命令: '{}'", interpolatedCommand);
                    if (listener != null) {
                        listener.onStepFail(step, stepIndex, reason, duration);
                    }
                    if (!step.isIgnoreFailure() && Playbook.POLICY_ABORT.equalsIgnoreCase(playbook.getFailurePolicy())) {
                        if (listener != null) {
                            listener.onPlaybookAbort(playbook, reason);
                        }
                        activeCancellations.remove(executionId);
                        return false;
                    }
                    allPassed = false;
                    continue;
                }

                StepExecutionResult result;
                try {
                    result = runner.run(interpolatedCommand, step.getTimeoutSeconds());
                } catch (Exception runEx) {
                    long duration = System.currentTimeMillis() - stepStartTime;
                    String reason = "命令执行异常: " + runEx.getMessage();
                    if (listener != null) {
                        listener.onStepFail(step, stepIndex, reason, duration);
                    }
                    if (!step.isIgnoreFailure() && Playbook.POLICY_ABORT.equalsIgnoreCase(playbook.getFailurePolicy())) {
                        if (listener != null) {
                            listener.onPlaybookAbort(playbook, reason);
                        }
                        activeCancellations.remove(executionId);
                        return false;
                    }
                    allPassed = false;
                    continue;
                }

                if (listener != null && result.output() != null && !result.output().isEmpty()) {
                    listener.onStepOutput(step, result.output());
                }

                // 5. 校验退出码与正则断言
                long stepDuration = System.currentTimeMillis() - stepStartTime;
                boolean stepSuccess = result.isSuccess();
                String failureReason = null;

                if (!stepSuccess) {
                    failureReason = "非零退出码 (" + result.exitCode() + ")";
                } else if (step.getExpectedRegex() != null && !step.getExpectedRegex().isBlank()) {
                    try {
                        Pattern pattern = Pattern.compile(step.getExpectedRegex(), Pattern.CASE_INSENSITIVE | Pattern.MULTILINE);
                        String outputText = result.output() != null ? result.output() : "";
                        if (!pattern.matcher(outputText).find()) {
                            stepSuccess = false;
                            failureReason = "输出内容未匹配期望断言正则: " + step.getExpectedRegex();
                        }
                    } catch (Exception patEx) {
                        stepSuccess = false;
                        failureReason = "断言正则表达式非法: " + patEx.getMessage();
                    }
                }

                if (stepSuccess) {
                    if (listener != null) {
                        listener.onStepSuccess(step, stepIndex, stepDuration);
                    }
                } else {
                    if (listener != null) {
                        listener.onStepFail(step, stepIndex, failureReason, stepDuration);
                    }
                    if (!step.isIgnoreFailure()) {
                        allPassed = false;
                        if (Playbook.POLICY_ABORT.equalsIgnoreCase(playbook.getFailurePolicy())) {
                            if (listener != null) {
                                listener.onPlaybookAbort(playbook, "步骤 [" + step.getName() + "] 失败: " + failureReason);
                            }
                            activeCancellations.remove(executionId);
                            return false;
                        }
                    }
                }
            }

            long totalDuration = System.currentTimeMillis() - startTime;
            if (listener != null) {
                listener.onPlaybookComplete(playbook, allPassed, totalDuration);
            }
            activeCancellations.remove(executionId);
            return allPassed;
        }, playbookVirtualExecutor);
    }

    /**
     * 终止正在执行的剧本任务。
     *
     * @param playbookId 剧本 ID
     */
    public void cancel(String playbookId) {
        if (playbookId != null) {
            activeCancellations.put(playbookId, true);
        }
    }

    /**
     * 对命令字符串进行 ${VAR} 变量插值替换。
     *
     * @param template  原始模板字符串
     * @param variables 变量字典
     * @return 插值后的结果字符串
     */
    public static String interpolateVariables(String template, Map<String, String> variables) {
        if (template == null || template.isEmpty()) {
            return "";
        }
        if (variables == null || variables.isEmpty()) {
            return template;
        }

        Matcher matcher = VAR_PATTERN.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String varName = matcher.group(1);
            String val = variables.get(varName);
            if (val != null) {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(val));
            } else {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(0)));
            }
        }
        matcher.appendTail(sb);
        return sb.toString();
    }
}
