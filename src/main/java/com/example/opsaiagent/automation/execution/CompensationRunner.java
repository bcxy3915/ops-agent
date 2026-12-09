package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.automation.execution.config.CompensationProperties;
import com.example.opsaiagent.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 补偿后台任务。
 *
 * 由执行线程池调度：重新加载记录后跑补偿编排（回退到变更前快照 + 补偿后对账），
 * 结论交 {@link ExecutionStateWriter} 落 COMPENSATED 或 FAILED。补偿失败按固定间隔自动重试，
 * 达到尝试次数上限仍失败则落 FAILED 转人工；未预期异常同样计入重试，避免记录悬挂在补偿中。
 * 线程上下文由线程池装饰器恢复。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CompensationRunner {

    private static final int SUMMARY_LIMIT = 300;

    private final ExecutionMapper executions;
    private final ExecutionOrchestrator orchestrator;
    private final ExecutionStateWriter stateWriter;
    private final CompensationProperties properties;

    /**
     * 后台执行补偿编排并按重试上限回写终态。
     *
     * @param executionId 执行记录 ID
     * @param tenantId    租户 ID
     * @param token       执行令牌
     */
    public void run(String executionId, String tenantId, String token) {
        ExecutionEntity execution = executions.selectById(executionId);
        if (execution == null) {
            log.warn("补偿后台任务：记录 {} 不存在，跳过", executionId);
            return;
        }
        if (!token.equals(execution.getExecutionToken())) {
            log.warn("补偿后台任务：记录 {} 令牌已变更，跳过", executionId);
            return;
        }
        if (!ExecutionStatus.COMPENSATING.equals(execution.getStatus())) {
            log.warn("补偿后台任务：记录 {} 状态为 {}，非补偿中，跳过", executionId, execution.getStatus());
            return;
        }

        int maxAttempts = Math.max(1, properties.getMaxAttempts());
        int attempts = execution.getCompensateAttempts() == null ? 0 : execution.getCompensateAttempts();

        while (attempts < maxAttempts) {
            ExecutionEntity current = executions.selectById(executionId);
            if (current == null || !token.equals(current.getExecutionToken())) {
                log.warn("补偿后台任务：记录 {} 令牌已变更或不存在，停止", executionId);
                return;
            }
            if (!ExecutionStatus.COMPENSATING.equals(current.getStatus())) {
                log.warn("补偿后台任务：记录 {} 状态为 {}，非补偿中，停止", executionId, current.getStatus());
                return;
            }
            stateWriter.renewLease(executionId, tenantId, token);
            if (Boolean.TRUE.equals(current.getCancelRequested())) {
                log.info("补偿后台任务：记录 {} 已收到取消请求，协同停止", executionId);
                stateWriter.finalizeCanceled(executionId, tenantId, token, null);
                return;
            }
            try {
                ExecutionOrchestrator.ExecutionOutcome outcome = orchestrator.compensate(current);
                if (outcome.succeeded()) {
                    stateWriter.finalizeCompensation(executionId, tenantId, token, true,
                            null, outcome.message());
                    return;
                }
                attempts = stateWriter.incrementCompensateAttempt(executionId, tenantId, token);
                if (attempts >= maxAttempts) {
                    stateWriter.finalizeCompensation(executionId, tenantId, token, false,
                            ErrorCode.EXECUTION_COMPENSATION_FAILED.name(), outcome.message());
                    return;
                }
                if (sleepBeforeRetry()) {
                    stateWriter.finalizeCompensation(executionId, tenantId, token, false,
                            ErrorCode.EXECUTION_COMPENSATION_FAILED.name(), "补偿等待被中断，转人工接管");
                    return;
                }
            } catch (Throwable t) {
                log.error("补偿编排异常，记录 {}，第 {} 次尝试", executionId, attempts + 1, t);
                attempts = stateWriter.incrementCompensateAttempt(executionId, tenantId, token);
                if (attempts >= maxAttempts) {
                    stateWriter.finalizeCompensation(executionId, tenantId, token, false,
                            ErrorCode.EXECUTION_COMPENSATION_FAILED.name(), summarize(t));
                    return;
                }
                if (sleepBeforeRetry()) {
                    stateWriter.finalizeCompensation(executionId, tenantId, token, false,
                            ErrorCode.EXECUTION_COMPENSATION_FAILED.name(), "补偿等待被中断，转人工接管");
                    return;
                }
            }
        }
    }

    /**
     * 重试前固定间隔退避。
     *
     * @return true 表示等待被中断，应停止重试并按失败收尾
     */
    private boolean sleepBeforeRetry() {
        long interval = properties.getRetryIntervalMs();
        if (interval <= 0) {
            return false;
        }
        try {
            Thread.sleep(interval);
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return true;
        }
    }

    /**
     * 提取异常摘要落库：异常类型 + 截断 message，不堆完整堆栈。
     *
     * @param t 异常
     * @return 脱敏截断摘要
     */
    private String summarize(Throwable t) {
        String message = t.getMessage();
        String raw = t.getClass().getSimpleName() + (message == null || message.isBlank() ? "" : ": " + message);
        return raw.length() <= SUMMARY_LIMIT ? raw : raw.substring(0, SUMMARY_LIMIT);
    }
}
