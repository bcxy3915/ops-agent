package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 受控变更后台执行任务。
 *
 * 由执行线程池调度：重新加载记录后跑编排（部署 / 回退 + 验证对账），结论交
 * {@link ExecutionStateWriter} 按条件落终态；未预期异常兜底落 FAILED，避免悬挂。
 * 线程上下文由线程池装饰器在提交时捕获、执行时恢复。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExecutionRunner {

    private static final int SUMMARY_LIMIT = 300;

    private final ExecutionMapper executions;
    private final ExecutionOrchestrator orchestrator;
    private final ExecutionStateWriter stateWriter;

    /**
     * 后台执行编排并回写终态。
     *
     * @param executionId 执行记录 ID
     * @param tenantId    租户 ID
     * @param token       执行令牌
     */
    public void run(String executionId, String tenantId, String token) {
        ExecutionEntity execution = executions.selectById(executionId);
        if (execution == null) {
            log.warn("后台执行：记录 {} 不存在，跳过", executionId);
            return;
        }
        if (!token.equals(execution.getExecutionToken())) {
            log.warn("后台执行：记录 {} 令牌已变更，跳过", executionId);
            return;
        }
        if (!ExecutionStatus.EXECUTING.equals(execution.getStatus())
                && !ExecutionStatus.VERIFYING.equals(execution.getStatus())) {
            log.warn("后台执行：记录 {} 状态为 {}，非执行中，跳过", executionId, execution.getStatus());
            return;
        }

        try {
            ExecutionOrchestrator.ExecutionOutcome outcome = orchestrator.executeAndVerify(execution);
            stateWriter.finalizeOutcome(executionId, tenantId, token, outcome.succeeded(),
                    outcome.code(), outcome.message());
        } catch (Throwable t) {
            log.error("后台执行编排异常，记录 {}", executionId, t);
            stateWriter.finalizeFailure(executionId, tenantId, token,
                    ErrorCode.EXECUTION_RUNTIME_ERROR.name(), summarize(t));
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
