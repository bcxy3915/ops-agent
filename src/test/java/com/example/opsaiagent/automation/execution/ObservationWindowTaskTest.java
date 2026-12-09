package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.automation.execution.config.ObservationProperties;
import com.example.opsaiagent.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

/** 验证观察窗定时任务的到点扫描、自动补偿触发、不可补偿收尾与异常隔离，不连接数据库。 */
class ObservationWindowTaskTest {

    private final ExecutionMapper executionMapper = mock(ExecutionMapper.class);
    private final ObservationEvaluator evaluator = mock(ObservationEvaluator.class);
    private final ExecutionStateWriter stateWriter = mock(ExecutionStateWriter.class);
    private final ObservationProperties properties = new ObservationProperties();
    private final CompensationRunner compensationRunner = mock(CompensationRunner.class);
    private final Executor executor = mock(Executor.class);
    private final ObservationWindowTask task = new ObservationWindowTask(
            executionMapper, evaluator, stateWriter, properties, compensationRunner, executor);

    private ExecutionEntity execution(String actionType) {
        var e = new ExecutionEntity();
        e.setId("exec-1");
        e.setTenantId("t1");
        e.setExecutionToken("token-1");
        e.setStatus(ExecutionStatus.OBSERVING);
        e.setActionType(actionType);
        return e;
    }

    /**
     * 没有到点记录时不做复检与回写。
     * 无入参。
     */
    @Test
    void skipsWhenNoDueRecord() {
        when(executionMapper.selectList(any())).thenReturn(List.of());

        task.finalizeObservationWindows();

        Mockito.verifyNoInteractions(evaluator, stateWriter, compensationRunner);
    }

    /**
     * 复检通过时落成功终态，结论码为空。
     * 无入参。
     */
    @Test
    void finalizesSucceededOnPassedVerdict() {
        when(executionMapper.selectList(any())).thenReturn(List.of(execution("REDEPLOY")));
        when(evaluator.evaluate(any())).thenReturn(
                new ObservationEvaluator.ObservationVerdict(true, "观察窗内健康正常"));

        assertThatCode(() -> task.finalizeObservationWindows()).doesNotThrowAnyException();

        Mockito.verify(stateWriter).finalizeObservation(eq("exec-1"), eq("t1"), eq("token-1"),
                eq(true), eq((String) null), eq("观察窗内健康正常"));
        Mockito.verify(stateWriter, never()).claimObservationForCompensation(any(), any());
    }

    /**
     * 未通过的重新部署记录自动进入补偿，提交后台补偿任务。
     * 无入参。
     */
    @Test
    void startsAutomaticCompensationOnRejectedRedeploy() {
        when(executionMapper.selectList(any())).thenReturn(List.of(execution("REDEPLOY")));
        when(evaluator.evaluate(any())).thenReturn(
                new ObservationEvaluator.ObservationVerdict(false, "存在 2 条触发中告警"));

        assertThatCode(() -> task.finalizeObservationWindows()).doesNotThrowAnyException();

        Mockito.verify(stateWriter).claimObservationForCompensation(any(), eq("system"));
        Mockito.verify(executor).execute(any(Runnable.class));
        Mockito.verify(stateWriter, never()).finalizeObservation(any(), any(), any(),
                org.mockito.ArgumentMatchers.anyBoolean(), any(), any());
    }

    /**
     * 未通过的回退记录不自动补偿，落失败终态转人工。
     * 无入参。
     */
    @Test
    void finalizesFailedOnRejectedRollback() {
        when(executionMapper.selectList(any())).thenReturn(List.of(execution("ROLLBACK")));
        when(evaluator.evaluate(any())).thenReturn(
                new ObservationEvaluator.ObservationVerdict(false, "健康端点未通过"));

        assertThatCode(() -> task.finalizeObservationWindows()).doesNotThrowAnyException();

        Mockito.verify(stateWriter).finalizeObservation(eq("exec-1"), eq("t1"), eq("token-1"),
                eq(false), eq(ErrorCode.OBSERVATION_FAILED.name()), eq("健康端点未通过"));
        Mockito.verify(stateWriter, never()).claimObservationForCompensation(any(), any());
    }

    /**
     * 单条复检异常被隔离，不向上抛出，也不回写终态，留待下一轮扫描。
     * 无入参。
     */
    @Test
    void isolatesUnexpectedErrorAndKeepsObserving() {
        when(executionMapper.selectList(any())).thenReturn(List.of(execution("REDEPLOY")));
        when(evaluator.evaluate(any())).thenThrow(new IllegalStateException("boom"));

        assertThatCode(() -> task.finalizeObservationWindows()).doesNotThrowAnyException();

        Mockito.verify(stateWriter, never()).finalizeObservation(any(), any(), any(),
                org.mockito.ArgumentMatchers.anyBoolean(), any(), any());
        Mockito.verify(stateWriter, never()).claimObservationForCompensation(any(), any());
    }

    /**
     * 已收到取消请求的观察中记录落取消终态，不再复检健康与告警。
     * 无入参。
     */
    @Test
    void finalizesCanceledOnCancelRequest() {
        var e = execution("REDEPLOY");
        e.setCancelRequested(true);
        when(executionMapper.selectList(any())).thenReturn(List.of(e));

        assertThatCode(() -> task.finalizeObservationWindows()).doesNotThrowAnyException();

        Mockito.verify(evaluator, never()).evaluate(any());
        Mockito.verify(stateWriter).finalizeCanceled(eq("exec-1"), eq("t1"), eq("token-1"), any());
        Mockito.verify(stateWriter, never()).finalizeObservation(any(), any(), any(),
                org.mockito.ArgumentMatchers.anyBoolean(), any(), any());
    }
}
