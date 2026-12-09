package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.common.config.InstanceIdentity;
import com.example.opsaiagent.runtime.core.TaskLease;
import com.example.opsaiagent.runtime.core.TaskRuntimeProperties;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

/** 验证启动兜底只处理租约过期的遗留在途记录，未过期租约留给持有实例，不连接数据库。 */
class ExecutionRecoveryRunnerTest {

    private final ExecutionMapper executions = mock(ExecutionMapper.class);
    private final ExecutionStateWriter stateWriter = mock(ExecutionStateWriter.class);
    private final TaskLease taskLease = new TaskLease(new TaskRuntimeProperties(),
            new InstanceIdentity("instance-A"));
    private final ExecutionRecoveryRunner runner = new ExecutionRecoveryRunner(executions, stateWriter, taskLease);

    /**
     * 无租约（老数据）或租约过期的遗留记录标记为 UNKNOWN。
     * 无入参。
     */
    @Test
    void marksExpiredHangingRecordsInterrupted() {
        var hanging = List.of(execution("exec-1", ExecutionStatus.EXECUTING, null),
                execution("exec-2", ExecutionStatus.COMPENSATING, LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1)));
        when(executions.selectList(Mockito.any())).thenReturn(hanging);

        runner.run(null);

        Mockito.verify(stateWriter).markInterrupted(anyList());
    }

    /**
     * 租约未过期的记录视为仍由持有实例运行，启动兜底不误标。
     * 无入参。
     */
    @Test
    void skipsRecordsWithAliveLease() {
        var alive = execution("exec-1", ExecutionStatus.EXECUTING,
                LocalDateTime.now(ZoneOffset.UTC).plusMinutes(5));
        when(executions.selectList(Mockito.any())).thenReturn(List.of(alive));

        runner.run(null);

        Mockito.verify(stateWriter, never()).markInterrupted(anyList());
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

    private ExecutionEntity execution(String id, String status, LocalDateTime leaseExpireAt) {
        var e = new ExecutionEntity();
        e.setId(id);
        e.setTenantId("t1");
        e.setStatus(status);
        e.setLeaseExpireAt(leaseExpireAt);
        return e;
    }
}
