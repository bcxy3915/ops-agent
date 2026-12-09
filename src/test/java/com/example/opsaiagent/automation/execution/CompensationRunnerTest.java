package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.automation.execution.config.CompensationProperties;
import com.example.opsaiagent.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

/** 验证补偿后台任务的自动重试、上限收尾与异常兜底，不连接数据库。 */
class CompensationRunnerTest {

    private final ExecutionMapper executions = mock(ExecutionMapper.class);
    private final ExecutionOrchestrator orchestrator = mock(ExecutionOrchestrator.class);
    private final ExecutionStateWriter stateWriter = mock(ExecutionStateWriter.class);
    private final CompensationProperties properties = new CompensationProperties();
    private final CompensationRunner runner =
            new CompensationRunner(executions, orchestrator, stateWriter, properties);

    private ExecutionEntity execution() {
        var e = new ExecutionEntity();
        e.setId("exec-1");
        e.setTenantId("t1");
        e.setExecutionToken("token-1");
        e.setStatus(ExecutionStatus.COMPENSATING);
        e.setCompensateAttempts(0);
        return e;
    }

    /**
     * 补偿首次成功时落已补偿，不触发重试。
     * 无入参。
     */
    @Test
    void finalizesCompensatedOnFirstSuccess() {
        when(executions.selectById("exec-1")).thenReturn(execution());
        when(orchestrator.compensate(any()))
                .thenReturn(new ExecutionOrchestrator.ExecutionOutcome(true, "LOCAL_ROLLBACK_VERIFY_PASSED", "补偿对账通过"));

        assertThatCode(() -> runner.run("exec-1", "t1", "token-1")).doesNotThrowAnyException();

        Mockito.verify(stateWriter).finalizeCompensation(eq("exec-1"), eq("t1"), eq("token-1"),
                eq(true), eq((String) null), eq("补偿对账通过"));
        Mockito.verify(stateWriter, never()).incrementCompensateAttempt(any(), any(), any());
    }

    /**
     * 首次失败后重试成功，落已补偿。
     * 无入参。
     */
    @Test
    void retriesThenFinalizesCompensated() {
        when(executions.selectById("exec-1")).thenReturn(execution());
        when(orchestrator.compensate(any()))
                .thenReturn(new ExecutionOrchestrator.ExecutionOutcome(false, "LOCAL_ROLLBACK_FAILED", "回退中断"))
                .thenReturn(new ExecutionOrchestrator.ExecutionOutcome(true, "LOCAL_ROLLBACK_VERIFY_PASSED", "补偿对账通过"));
        when(stateWriter.incrementCompensateAttempt(any(), any(), any())).thenReturn(1);

        assertThatCode(() -> runner.run("exec-1", "t1", "token-1")).doesNotThrowAnyException();

        Mockito.verify(orchestrator, Mockito.times(2)).compensate(any());
        Mockito.verify(stateWriter).finalizeCompensation(eq("exec-1"), eq("t1"), eq("token-1"),
                eq(true), eq((String) null), eq("补偿对账通过"));
    }

    /**
     * 连续失败达到尝试上限后落失败终态转人工。
     * 无入参。
     */
    @Test
    void finalizesFailedWhenRetryExhausted() {
        when(executions.selectById("exec-1")).thenReturn(execution());
        when(orchestrator.compensate(any()))
                .thenReturn(new ExecutionOrchestrator.ExecutionOutcome(false, "LOCAL_ROLLBACK_FAILED", "回退中断"));
        when(stateWriter.incrementCompensateAttempt(any(), any(), any())).thenReturn(1, 2, 3);

        assertThatCode(() -> runner.run("exec-1", "t1", "token-1")).doesNotThrowAnyException();

        Mockito.verify(orchestrator, Mockito.times(3)).compensate(any());
        Mockito.verify(stateWriter).finalizeCompensation(eq("exec-1"), eq("t1"), eq("token-1"),
                eq(false), eq(ErrorCode.EXECUTION_COMPENSATION_FAILED.name()), eq("回退中断"));
    }

    /**
     * 补偿编排抛异常时计入重试，达到上限落失败终态。
     * 无入参。
     */
    @Test
    void retriesOnUnexpectedErrorThenFinalizesFailed() {
        when(executions.selectById("exec-1")).thenReturn(execution());
        when(orchestrator.compensate(any())).thenThrow(new IllegalStateException("boom"));
        when(stateWriter.incrementCompensateAttempt(any(), any(), any())).thenReturn(1, 2, 3);

        assertThatCode(() -> runner.run("exec-1", "t1", "token-1")).doesNotThrowAnyException();

        Mockito.verify(orchestrator, Mockito.times(3)).compensate(any());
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
        when(executions.selectById("exec-1")).thenReturn(execution());

        runner.run("exec-1", "t1", "stale-token");

        Mockito.verify(orchestrator, never()).compensate(any());
        Mockito.verify(stateWriter, never()).finalizeCompensation(any(), any(), any(),
                org.mockito.ArgumentMatchers.anyBoolean(), any(), any());
    }

    /**
     * 已离开补偿中状态的记录不重复补偿。
     * 无入参。
     */
    @Test
    void runSkipsNonCompensatingRecord() {
        var e = execution();
        e.setStatus(ExecutionStatus.FAILED);
        when(executions.selectById("exec-1")).thenReturn(e);

        runner.run("exec-1", "t1", "token-1");

        Mockito.verify(orchestrator, never()).compensate(any());
        Mockito.verify(stateWriter, never()).finalizeCompensation(any(), any(), any(),
                org.mockito.ArgumentMatchers.anyBoolean(), any(), any());
    }

    /**
     * 已收到取消请求的补偿任务在动作前协同停止，落取消终态，不再重试。
     * 无入参。
     */
    @Test
    void runStopsOnCancelRequest() {
        var e = execution();
        e.setCancelRequested(true);
        when(executions.selectById("exec-1")).thenReturn(e);

        runner.run("exec-1", "t1", "token-1");

        Mockito.verify(orchestrator, never()).compensate(any());
        Mockito.verify(stateWriter).finalizeCanceled(eq("exec-1"), eq("t1"), eq("token-1"), any());
        Mockito.verify(stateWriter, never()).finalizeCompensation(any(), any(), any(),
                org.mockito.ArgumentMatchers.anyBoolean(), any(), any());
    }
}
