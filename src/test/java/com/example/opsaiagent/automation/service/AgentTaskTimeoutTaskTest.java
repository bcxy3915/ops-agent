package com.example.opsaiagent.automation.service;

import com.example.opsaiagent.automation.entity.AgentTaskEntity;
import com.example.opsaiagent.automation.mapper.AgentTaskMapper;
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

/** 验证租约超时扫描只兜底过期任务，未过期归属任务不误标，不连接数据库。 */
class AgentTaskTimeoutTaskTest {

    private final AgentTaskMapper tasks = mock(AgentTaskMapper.class);
    private final InspectionTaskPersistence persistence = mock(InspectionTaskPersistence.class);
    private final TaskRuntimeProperties properties = new TaskRuntimeProperties();
    private final TaskLease lease = new TaskLease(properties, new InstanceIdentity("instance-A"));
    private final AgentTaskTimeoutTask task = new AgentTaskTimeoutTask(tasks, persistence, lease);

    private final LocalDateTime past = LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1);
    private final LocalDateTime future = LocalDateTime.now(ZoneOffset.UTC).plusMinutes(5);

    /**
     * 归属当前实例且租约过期的任务标记结果未知转人工。
     * 无入参。
     */
    @Test
    void reclaimsExpiredLeaseHeldByCurrentInstance() {
        var t = task("task-1", "instance-A", past);
        when(tasks.selectList(Mockito.any())).thenReturn(List.of(t));

        task.reclaimExpiredLeases();

        Mockito.verify(persistence).markInterrupted(anyList());
    }

    /**
     * 归属其他实例但租约已过期的任务按丢失兜底转人工。
     * 无入参。
     */
    @Test
    void reclaimsExpiredLeaseHeldByOtherInstance() {
        var t = task("task-1", "instance-B", past);
        when(tasks.selectList(Mockito.any())).thenReturn(List.of(t));

        task.reclaimExpiredLeases();

        Mockito.verify(persistence).markInterrupted(anyList());
    }

    /**
     * 租约未过期且归属当前实例的任务仍在执行，扫描不误标。
     * 无入参。
     */
    @Test
    void skipsAliveLeaseHeldByCurrentInstance() {
        var t = task("task-1", "instance-A", future);
        when(tasks.selectList(Mockito.any())).thenReturn(List.of(t));

        task.reclaimExpiredLeases();

        Mockito.verify(persistence, never()).markInterrupted(anyList());
    }

    /**
     * 无过期任务时不写库。
     * 无入参。
     */
    @Test
    void skipsWhenNoExpiredRecord() {
        when(tasks.selectList(Mockito.any())).thenReturn(List.of());

        task.reclaimExpiredLeases();

        Mockito.verify(persistence, never()).markInterrupted(anyList());
    }

    private AgentTaskEntity task(String id, String owner, LocalDateTime leaseExpireAt) {
        var t = new AgentTaskEntity();
        t.setId(id);
        t.setTenantId("t1");
        t.setStatus("RUNNING");
        t.setOwnerInstance(owner);
        t.setLeaseExpireAt(leaseExpireAt);
        return t;
    }
}
