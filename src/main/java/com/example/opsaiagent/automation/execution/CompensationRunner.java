package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 补偿后台任务。
 *
 * 由执行线程池调度：重新加载记录后跑补偿编排（回退到变更前快照 + 补偿后对账），
 * 结论交 {@link ExecutionStateWriter} 按条件落 COMPENSATED 或 FAILED；
 * 未预期异常兜底落 FAILED，避免记录悬挂在补偿中。线程上下文由线程池装饰器恢复。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CompensationRunner {

    private static final int SUMMARY_LIMIT = 300;

    private final ExecutionMapper executions;
    private final ExecutionOrchestrator orchestrator;
    private final ExecutionStateWriter stateWriter;

    /**
     * 后台执行补偿编排并回写终态。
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

        try {
            ExecutionOrchestrator.ExecutionOutcome outcome = orchestrator.compensate(execution);
            stateWriter.finalizeCompensation(executionId, tenantId, token, outcome.succeeded(),
                    outcome.code(), outcome.message());
        } catch (Throwable t) {
            log.error("补偿编排异常，记录 {}", executionId, t);
            stateWriter.finalizeCompensation(executionId, tenantId, token, false,
                    ErrorCode.EXECUTION_COMPENSATION_FAILED.name(), summarize(t));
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
