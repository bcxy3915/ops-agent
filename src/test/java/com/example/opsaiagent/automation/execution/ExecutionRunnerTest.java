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

/** 验证后台编排任务的终态回写与异常兜底，不连接数据库。 */
class ExecutionRunnerTest {

    private final ExecutionMapper executions = mock(ExecutionMapper.class);
    private final ExecutionOrchestrator orchestrator = mock(ExecutionOrchestrator.class);
    private final ExecutionStateWriter stateWriter = mock(ExecutionStateWriter.class);
    private final ExecutionRunner runner = new ExecutionRunner(executions, orchestrator, stateWriter);

    private ExecutionEntity execution(String status) {
        var e = new ExecutionEntity();
        e.setId("exec-1");
        e.setTenantId("t1");
        e.setExecutionToken("token-1");
        e.setStatus(status);
        return e;
    }

    /**
     * 编排通过时按成功结论回写终态。
     * 无入参。
     */
    @Test
    void runFinalizesSuccessOutcome() {
        when(executions.selectById("exec-1")).thenReturn(execution(ExecutionStatus.EXECUTING));
        when(orchestrator.executeAndVerify(any()))
                .thenReturn(new ExecutionOrchestrator.ExecutionOutcome(true, "VERIFY_PASSED", "对账通过"));

        assertThatCode(() -> runner.run("exec-1", "t1", "token-1")).doesNotThrowAnyException();

        Mockito.verify(stateWriter).finalizeOutcome(eq("exec-1"), eq("t1"), eq("token-1"),
                eq(true), eq("VERIFY_PASSED"), eq("对账通过"));
        Mockito.verify(stateWriter, never()).finalizeFailure(any(), any(), any(), any(), any());
    }

    /**
     * 编排抛出未预期异常时兜底落 FAILED，不向上抛。
     * 无入参。
     */
    @Test
    void runCatchesUnexpectedErrorAndFinalizesFailure() {
        when(executions.selectById("exec-1")).thenReturn(execution(ExecutionStatus.EXECUTING));
        when(orchestrator.executeAndVerify(any())).thenThrow(new IllegalStateException("boom"));

        assertThatCode(() -> runner.run("exec-1", "t1", "token-1")).doesNotThrowAnyException();

        Mockito.verify(stateWriter).finalizeFailure(eq("exec-1"), eq("t1"), eq("token-1"),
                eq(ErrorCode.EXECUTION_RUNTIME_ERROR.name()), org.mockito.ArgumentMatchers.contains("boom"));
        Mockito.verify(stateWriter, never()).finalizeOutcome(any(), any(), any(), anyBoolean(), any(), any());
    }

    /**
     * 令牌已变更的记录不重复执行。
     * 无入参。
     */
    @Test
    void runSkipsTokenMismatch() {
        when(executions.selectById("exec-1")).thenReturn(execution(ExecutionStatus.EXECUTING));

        runner.run("exec-1", "t1", "stale-token");

        Mockito.verify(orchestrator, never()).executeAndVerify(any());
        Mockito.verify(stateWriter, never()).finalizeOutcome(any(), any(), any(), anyBoolean(), any(), any());
    }

    /**
     * 已离开执行中状态的记录不重复执行。
     * 无入参。
     */
    @Test
    void runSkipsTerminalRecord() {
        when(executions.selectById("exec-1")).thenReturn(execution(ExecutionStatus.SUCCEEDED));

        runner.run("exec-1", "t1", "token-1");

        Mockito.verify(orchestrator, never()).executeAndVerify(any());
        Mockito.verify(stateWriter, never()).finalizeOutcome(any(), any(), any(), anyBoolean(), any(), any());
    }
}
