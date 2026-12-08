package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

/** 验证补偿后台任务的终态回写与异常兜底，不连接数据库。 */
class CompensationRunnerTest {

    private final ExecutionMapper executions = mock(ExecutionMapper.class);
    private final ExecutionOrchestrator orchestrator = mock(ExecutionOrchestrator.class);
    private final ExecutionStateWriter stateWriter = mock(ExecutionStateWriter.class);
    private final CompensationRunner runner = new CompensationRunner(executions, orchestrator, stateWriter);

    private ExecutionEntity execution(String status) {
        var e = new ExecutionEntity();
        e.setId("exec-1");
        e.setTenantId("t1");
        e.setExecutionToken("token-1");
        e.setStatus(status);
        return e;
    }

    /**
     * 补偿通过时按成功结论回写已补偿终态。
     * 无入参。
     */
    @Test
    void runFinalizesCompensatedOutcome() {
        when(executions.selectById("exec-1")).thenReturn(execution(ExecutionStatus.COMPENSATING));
        when(orchestrator.compensate(any()))
                .thenReturn(new ExecutionOrchestrator.ExecutionOutcome(true, "LOCAL_ROLLBACK_VERIFY_PASSED", "补偿对账通过"));

        assertThatCode(() -> runner.run("exec-1", "t1", "token-1")).doesNotThrowAnyException();

        Mockito.verify(stateWriter).finalizeCompensation(eq("exec-1"), eq("t1"), eq("token-1"),
                eq(true), eq("LOCAL_ROLLBACK_VERIFY_PASSED"), eq("补偿对账通过"));
    }

    /**
     * 补偿动作返回失败结论时落 FAILED，转人工接管。
     * 无入参。
     */
    @Test
    void runFinalizesFailedOnCompensateFailure() {
        when(executions.selectById("exec-1")).thenReturn(execution(ExecutionStatus.COMPENSATING));
        when(orchestrator.compensate(any()))
                .thenReturn(new ExecutionOrchestrator.ExecutionOutcome(false, "LOCAL_ROLLBACK_FAILED", "回退中断"));

        assertThatCode(() -> runner.run("exec-1", "t1", "token-1")).doesNotThrowAnyException();

        Mockito.verify(stateWriter).finalizeCompensation(eq("exec-1"), eq("t1"), eq("token-1"),
                eq(false), eq("LOCAL_ROLLBACK_FAILED"), eq("回退中断"));
    }

    /**
     * 补偿编排抛出未预期异常时兜底落 FAILED，不向上抛。
     * 无入参。
     */
    @Test
    void runCatchesUnexpectedErrorAndFinalizesFailure() {
        when(executions.selectById("exec-1")).thenReturn(execution(ExecutionStatus.COMPENSATING));
        when(orchestrator.compensate(any())).thenThrow(new IllegalStateException("boom"));

        assertThatCode(() -> runner.run("exec-1", "t1", "token-1")).doesNotThrowAnyException();

        Mockito.verify(stateWriter).finalizeCompensation(eq("exec-1"), eq("t1"), eq("token-1"),
                eq(false), eq(ErrorCode.EXECUTION_COMPENSATION_FAILED.name()),
                org.mockito.ArgumentMatchers.contains("boom"));
    }

    /**
     * 令牌已变更的记录不重复补偿。
     * 无入参。
     */
    @Test
    void runSkipsTokenMismatch() {
        when(executions.selectById("exec-1")).thenReturn(execution(ExecutionStatus.COMPENSATING));

        runner.run("exec-1", "t1", "stale-token");

        Mockito.verify(orchestrator, never()).compensate(any());
        Mockito.verify(stateWriter, never()).finalizeCompensation(any(), any(), any(),
                anyBoolean(), any(), any());
    }

    /**
     * 已离开补偿中状态的记录不重复补偿。
     * 无入参。
     */
    @Test
    void runSkipsNonCompensatingRecord() {
        when(executions.selectById("exec-1")).thenReturn(execution(ExecutionStatus.FAILED));

        runner.run("exec-1", "t1", "token-1");

        Mockito.verify(orchestrator, never()).compensate(any());
        Mockito.verify(stateWriter, never()).finalizeCompensation(any(), any(), any(),
                anyBoolean(), any(), any());
    }
}
