package com.example.opsaiagent.automation.execution;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

/** 验证启动兜底只处理遗留的执行中 / 验证中记录，不连接数据库。 */
class ExecutionRecoveryRunnerTest {

    private final ExecutionMapper executions = mock(ExecutionMapper.class);
    private final ExecutionStateWriter stateWriter = mock(ExecutionStateWriter.class);
    private final ExecutionRecoveryRunner runner = new ExecutionRecoveryRunner(executions, stateWriter);

    /**
     * 存在悬挂记录（含补偿中）时统一标记为 UNKNOWN。
     * 无入参。
     */
    @Test
    void marksHangingRecordsInterrupted() {
        var hanging = List.of(execution("exec-1", ExecutionStatus.EXECUTING),
                execution("exec-2", ExecutionStatus.COMPENSATING));
        when(executions.selectList(Mockito.any())).thenReturn(hanging);

        runner.run(null);

        Mockito.verify(stateWriter).markInterrupted(anyList());
    }

    /**
     * 无悬挂记录时不写库。
     * 无入参。
     */
    @Test
    void skipsWhenNoHangingRecords() {
        when(executions.selectList(Mockito.any())).thenReturn(List.of());

        runner.run(null);

        Mockito.verify(stateWriter, never()).markInterrupted(anyList());
    }

    private ExecutionEntity execution(String id, String status) {
        var e = new ExecutionEntity();
        e.setId(id);
        e.setTenantId("t1");
        e.setStatus(status);
        return e;
    }
}
