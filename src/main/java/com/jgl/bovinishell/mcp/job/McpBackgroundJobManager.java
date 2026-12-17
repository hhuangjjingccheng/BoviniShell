package com.jgl.bovinishell.mcp.job;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.mcp.core.McpCancellationToken;
import com.jgl.bovinishell.mcp.security.McpSecretRedactor;
import com.jgl.bovinishell.mcp.security.McpSecurityGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

/**
 * MCP 异步后台作业管理器 ({@code McpBackgroundJobManager})。
 * <p>
 * 面向构建编译、压测、{@code tail -f}、{@code docker logs -f} 等长耗时/流式任务：
 * <ul>
 *     <li>有界配额：单会话最多 {@value #MAX_JOBS_PER_SESSION} 个、全局最多 {@value #MAX_TOTAL_JOBS} 个、单作业输出缓冲上限 2 MiB</li>
 *     <li>严格按 {@code Mcp-Session-Id} 隔离归属，禁止跨会话轮询或停止作业</li>
 *     <li>自动监听策略降级（{@link McpSecurityGateway#addPolicyDowngradeListener}）并在会话销毁/服务停机时立即强停全部关联远端通道</li>
 *     <li>全程采用 {@link ReentrantLock} + {@link Condition} 支持无忙等短长轮询（0~15s），严禁 {@code synchronized}</li>
 * </ul>
 */
@Singleton
public class McpBackgroundJobManager {
    private static final Logger log = LoggerFactory.getLogger(McpBackgroundJobManager.class);

    public static final int MAX_JOBS_PER_SESSION = 8;
    public static final int MAX_TOTAL_JOBS = 32;
    public static final int MAX_JOB_BUFFER_CHARS = 2 * 1024 * 1024;
    public static final long JOB_TTL_MS = 30 * 60 * 1000L;
    public static final String DEFAULT_OWNER = "__stateless__";

    /**
     * 后台作业生命周期状态。
     */
    public enum JobStatus {
        RUNNING,
        EXITED,
        STOPPED,
        FAILED
    }

    /**
     * 可插拔的后台作业执行体（便于生产接入 SSHD 通道与单元测试注入模拟流）。
     */
    @FunctionalInterface
    public interface JobRunner {
        int run(Consumer<String> outputConsumer, McpCancellationToken cancelToken) throws Exception;
    }

    /**
     * 启动结果封装。
     */
    public record JobStartResult(boolean started, String jobId, JobStatus status, String errorMessage) {
        public static JobStartResult ok(String jobId) {
            return new JobStartResult(true, jobId, JobStatus.RUNNING, null);
        }

        public static JobStartResult error(String message) {
            return new JobStartResult(false, null, JobStatus.FAILED, message);
        }
    }

    /**
     * 增量轮询快照。
     */
    public record JobPollResult(
            boolean found,
            String errorMessage,
            String jobId,
            String targetSession,
            String command,
            JobStatus status,
            Integer exitCode,
            String newOutput,
            int cursor,
            int totalChars,
            boolean bufferTruncated,
            long elapsedMs
    ) {
        public static JobPollResult error(String message) {
            return new JobPollResult(false, message, null, null, null, JobStatus.FAILED, null, "", 0, 0, false, 0L);
        }
    }

    /**
     * 停止结果封装。
     */
    public record JobStopResult(boolean stopped, String errorMessage, String jobId, JobStatus status) {
        public static JobStopResult error(String message) {
            return new JobStopResult(false, message, null, JobStatus.FAILED);
        }
    }

    private static final class ManagedJob {
        final String jobId;
        final String ownerKey;
        final String targetSession;
        final String command;
        final long startedAtMs;
        final McpCancellationToken cancelToken = new McpCancellationToken();
        final ReentrantLock stateLock = new ReentrantLock();
        final Condition outputOrStateChanged = stateLock.newCondition();
        final StringBuilder outputBuffer = new StringBuilder();
        int readCursor = 0;
        boolean bufferCapped = false;
        volatile JobStatus status = JobStatus.RUNNING;
        volatile Integer exitCode = null;
        volatile String failureMessage = null;
        volatile long finishedAtMs = 0L;

        ManagedJob(String jobId, String ownerKey, String targetSession, String command) {
            this.jobId = jobId;
            this.ownerKey = ownerKey;
            this.targetSession = targetSession;
            this.command = command;
            this.startedAtMs = System.currentTimeMillis();
        }

        void appendOutput(String chunk) {
            if (chunk == null || chunk.isEmpty()) {
                return;
            }
            stateLock.lock();
            try {
                if (outputBuffer.length() < MAX_JOB_BUFFER_CHARS) {
                    int remaining = MAX_JOB_BUFFER_CHARS - outputBuffer.length();
                    if (chunk.length() <= remaining) {
                        outputBuffer.append(chunk);
                    } else {
                        outputBuffer.append(chunk, 0, remaining);
                        bufferCapped = true;
                    }
                } else {
                    bufferCapped = true;
                }
                outputOrStateChanged.signalAll();
            } finally {
                stateLock.unlock();
            }
        }

        void finish(JobStatus finalStatus, Integer code, String errorMsg) {
            stateLock.lock();
            try {
                if (this.status == JobStatus.RUNNING) {
                    this.status = finalStatus;
                    this.exitCode = code;
                    this.failureMessage = errorMsg;
                    this.finishedAtMs = System.currentTimeMillis();
                }
                outputOrStateChanged.signalAll();
            } finally {
                stateLock.unlock();
            }
        }

        boolean stop(String reason) {
            boolean triggered = cancelToken.cancel(reason != null ? reason : "Stopped by client");
            finish(JobStatus.STOPPED, -1, null);
            return triggered;
        }
    }

    private final Map<String, ManagedJob> jobs = new ConcurrentHashMap<>();
    private final ReentrantLock registryLock = new ReentrantLock();

    @Inject
    public McpBackgroundJobManager(McpSecurityGateway securityGateway) {
        if (securityGateway != null) {
            securityGateway.addPolicyDowngradeListener(newPolicy ->
                    stopAllJobs("Stopped due to MCP security policy downgrade to " + newPolicy.name()));
        }
    }

    public McpBackgroundJobManager() {
        this(null);
    }

    /**
     * 启动一个受管后台异步作业。
     */
    public JobStartResult startJob(String ownerSessionId, String targetSession, String command, JobRunner runner) {
        if (runner == null) {
            return JobStartResult.error("Job runner is null.");
        }
        String ownerKey = normalizeOwner(ownerSessionId);
        long now = System.currentTimeMillis();

        registryLock.lock();
        ManagedJob job;
        try {
            cleanupExpiredFinishedJobsLocked(now);
            if (jobs.size() >= MAX_TOTAL_JOBS) {
                return JobStartResult.error("Maximum total MCP background jobs reached (" + MAX_TOTAL_JOBS + "). Stop an existing job first.");
            }
            long ownerCount = jobs.values().stream()
                    .filter(j -> Objects.equals(j.ownerKey, ownerKey) && j.status == JobStatus.RUNNING)
                    .count();
            if (ownerCount >= MAX_JOBS_PER_SESSION) {
                return JobStartResult.error("Maximum running jobs per MCP session reached (" + MAX_JOBS_PER_SESSION + ").");
            }
            String jobId = "job_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
            job = new ManagedJob(jobId, ownerKey, targetSession != null ? targetSession : "local",
                    command != null ? command : "");
            jobs.put(jobId, job);
        } finally {
            registryLock.unlock();
        }

        AppExecutors.virtualExecutor().execute(() -> {
            try {
                int code = runner.run(job::appendOutput, job.cancelToken);
                if (job.cancelToken.isCancelled()) {
                    job.finish(JobStatus.STOPPED, -1, null);
                } else {
                    job.finish(JobStatus.EXITED, code, null);
                }
            } catch (Throwable t) {
                if (job.cancelToken.isCancelled()) {
                    job.finish(JobStatus.STOPPED, -1, null);
                } else {
                    log.debug("MCP 后台作业 [{}] 执行失败: {}", job.jobId, t.getMessage());
                    job.appendOutput("\n[job error] " + (t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName()));
                    job.finish(JobStatus.FAILED, -1, t.getMessage());
                }
            }
        });

        return JobStartResult.ok(job.jobId);
    }

    /**
     * 增量轮询指定作业的新输出与最新状态（支持 0~15 秒短长轮询）。
     */
    public JobPollResult pollJob(String ownerSessionId, String jobId, int waitSeconds, int maxChars) {
        if (jobId == null || jobId.isBlank()) {
            return JobPollResult.error("Parameter 'jobId' is required.");
        }
        String ownerKey = normalizeOwner(ownerSessionId);
        ManagedJob job = jobs.get(jobId.trim());
        if (job == null) {
            return JobPollResult.error("Background job not found: " + jobId);
        }
        if (!Objects.equals(job.ownerKey, ownerKey)) {
            return JobPollResult.error("Access denied: job [" + jobId + "] does not belong to the current MCP session.");
        }

        int safeWait = Math.clamp(waitSeconds, 0, 15);
        int safeMaxChars = Math.clamp(maxChars > 0 ? maxChars : 16384, 256, 65536);

        job.stateLock.lock();
        try {
            if (safeWait > 0 && job.status == JobStatus.RUNNING && job.readCursor >= job.outputBuffer.length()) {
                long deadlineNanos = TimeUnit.SECONDS.toNanos(safeWait);
                while (deadlineNanos > 0L && job.status == JobStatus.RUNNING && job.readCursor >= job.outputBuffer.length()) {
                    try {
                        deadlineNanos = job.outputOrStateChanged.awaitNanos(deadlineNanos);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
            int available = job.outputBuffer.length() - job.readCursor;
            String chunk = "";
            if (available > 0) {
                int end = Math.min(job.outputBuffer.length(), job.readCursor + safeMaxChars);
                chunk = job.outputBuffer.substring(job.readCursor, end);
                job.readCursor = end;
            }
            String redactedChunk = McpSecretRedactor.redact(chunk);
            long elapsed = (job.finishedAtMs > 0L ? job.finishedAtMs : System.currentTimeMillis()) - job.startedAtMs;
            return new JobPollResult(
                    true,
                    null,
                    job.jobId,
                    job.targetSession,
                    job.command,
                    job.status,
                    job.exitCode,
                    redactedChunk,
                    job.readCursor,
                    job.outputBuffer.length(),
                    job.bufferCapped,
                    Math.max(0L, elapsed)
            );
        } finally {
            job.stateLock.unlock();
        }
    }

    /**
     * 停止归属于当前会话的指定后台作业并立即释放远端通道。
     */
    public JobStopResult stopJob(String ownerSessionId, String jobId, String reason) {
        if (jobId == null || jobId.isBlank()) {
            return JobStopResult.error("Parameter 'jobId' is required.");
        }
        String ownerKey = normalizeOwner(ownerSessionId);
        ManagedJob job = jobs.get(jobId.trim());
        if (job == null) {
            return JobStopResult.error("Background job not found: " + jobId);
        }
        if (!Objects.equals(job.ownerKey, ownerKey)) {
            return JobStopResult.error("Access denied: job [" + jobId + "] does not belong to the current MCP session.");
        }
        job.stop(reason);
        return new JobStopResult(true, null, job.jobId, job.status);
    }

    /**
     * 停止并清理归属于指定 MCP 会话的全部后台作业（在 {@code DELETE /mcp} 时调用）。
     */
    public int stopSessionJobs(String ownerSessionId, String reason) {
        String ownerKey = normalizeOwner(ownerSessionId);
        int stopped = 0;
        for (ManagedJob job : jobs.values()) {
            if (Objects.equals(job.ownerKey, ownerKey)) {
                if (job.status == JobStatus.RUNNING) {
                    job.stop(reason != null ? reason : "MCP session closed");
                    stopped++;
                }
                jobs.remove(job.jobId);
            }
        }
        return stopped;
    }

    /**
     * 停止全部运行中的后台作业（策略降级或服务停机时调用）。
     */
    public int stopAllJobs(String reason) {
        int stopped = 0;
        for (ManagedJob job : jobs.values()) {
            if (job.status == JobStatus.RUNNING) {
                job.stop(reason != null ? reason : "Stopped by server");
                stopped++;
            }
        }
        return stopped;
    }

    /**
     * 获取当前仍处于 {@link JobStatus#RUNNING} 状态的作业数。
     */
    public int getRunningJobCount() {
        int count = 0;
        for (ManagedJob job : jobs.values()) {
            if (job.status == JobStatus.RUNNING) {
                count++;
            }
        }
        return count;
    }

    private void cleanupExpiredFinishedJobsLocked(long now) {
        Iterator<Map.Entry<String, ManagedJob>> it = jobs.entrySet().iterator();
        while (it.hasNext()) {
            ManagedJob j = it.next().getValue();
            if (j.status != JobStatus.RUNNING && j.finishedAtMs > 0L && (now - j.finishedAtMs) > JOB_TTL_MS) {
                it.remove();
            }
        }
    }

    private static String normalizeOwner(String ownerSessionId) {
        return (ownerSessionId != null && !ownerSessionId.isBlank()) ? ownerSessionId.trim() : DEFAULT_OWNER;
    }
}
