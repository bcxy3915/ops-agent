package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.automation.execution.config.LeaseProperties;
import com.example.opsaiagent.common.config.InstanceIdentity;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

/** 验证租约超时扫描只兜底过期记录，未过期归属记录不误标，不连接数据库。 */
class ExecutionTimeoutTaskTest {

    private final ExecutionMapper executionMapper = mock(ExecutionMapper.class);
    private final ExecutionStateWriter stateWriter = mock(ExecutionStateWriter.class);
    private final LeaseProperties properties = new LeaseProperties();
    private final InstanceIdentity instanceIdentity = new InstanceIdentity("instance-A");
    private final ExecutionTimeoutTask task =
            new ExecutionTimeoutTask(executionMapper, stateWriter, properties, instanceIdentity);

    private final LocalDateTime past = LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1);
    private final LocalDateTime future = LocalDateTime.now(ZoneOffset.UTC).plusMinutes(5);

    /**
     * 归属当前实例且租约过期的记录标记结果未知转人工。
     * 无入参。
     */
    @Test
    void reclaimsExpiredLeaseHeldByCurrentInstance() {
        var e = execution("exec-1", ExecutionStatus.EXECUTING, "instance-A", past);
        when(executionMapper.selectList(Mockito.any())).thenReturn(List.of(e));

        task.reclaimExpiredLeases();

        Mockito.verify(stateWriter).markInterrupted(anyList());
    }

    /**
     * 归属其他实例但租约已过期的记录按丢失兜底转人工。
     * 无入参。
     */
    @Test
    void reclaimsExpiredLeaseHeldByOtherInstance() {
        var e = execution("exec-1", ExecutionStatus.COMPENSATING, "instance-B", past);
        when(executionMapper.selectList(Mockito.any())).thenReturn(List.of(e));

        task.reclaimExpiredLeases();

        Mockito.verify(stateWriter).markInterrupted(anyList());
    }

    /**
     * 租约未过期且归属当前实例的记录仍在执行，扫描不误标。
     * 无入参。
     */
    @Test
    void skipsAliveLeaseHeldByCurrentInstance() {
        var e = execution("exec-1", ExecutionStatus.EXECUTING, "instance-A", future);
        when(executionMapper.selectList(Mockito.any())).thenReturn(List.of(e));

        task.reclaimExpiredLeases();

        Mockito.verify(stateWriter, never()).markInterrupted(anyList());
    }

    /**
     * 无过期记录时不写库。
     * 无入参。
     */
    @Test
    void skipsWhenNoExpiredRecord() {
        when(executionMapper.selectList(Mockito.any())).thenReturn(List.of());

        task.reclaimExpiredLeases();

        Mockito.verify(stateWriter, never()).markInterrupted(anyList());
    }

    private ExecutionEntity execution(String id, String status, String owner, LocalDateTime leaseExpireAt) {
        var e = new ExecutionEntity();
        e.setId(id);
        e.setTenantId("t1");
        e.setStatus(status);
        e.setOwnerInstance(owner);
        e.setLeaseExpireAt(leaseExpireAt);
        return e;
    }
}
