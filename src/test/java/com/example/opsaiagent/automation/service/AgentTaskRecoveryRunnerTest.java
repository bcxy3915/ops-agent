package com.example.opsaiagent.automation.service;

import com.example.opsaiagent.automation.entity.AgentTaskEntity;
import com.example.opsaiagent.automation.mapper.AgentTaskMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

/** 验证启动兜底只处理租约过期的遗留执行中任务，未过期租约留给持有实例，不连接数据库。 */
class AgentTaskRecoveryRunnerTest {

    private final AgentTaskMapper tasks = mock(AgentTaskMapper.class);
    private final InspectionTaskPersistence persistence = mock(InspectionTaskPersistence.class);
    private final AgentTaskRecoveryRunner runner = new AgentTaskRecoveryRunner(tasks, persistence);

    /**
     * 无租约（老数据）或租约过期的遗留任务标记为 UNKNOWN。
     * 无入参。
     */
    @Test
    void marksExpiredHangingTasksInterrupted() {
        var hanging = List.of(task("task-1", null),
                task("task-2", LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1)));
        when(tasks.selectList(Mockito.any())).thenReturn(hanging);

        runner.run(null);

        Mockito.verify(persistence).markInterrupted(anyList());
    }

    /**
     * 租约未过期的任务视为仍由持有实例运行，启动兜底不误标。
     * 无入参。
     */
    @Test
    void skipsTasksWithAliveLease() {
        var alive = task("task-1", LocalDateTime.now(ZoneOffset.UTC).plusMinutes(5));
        when(tasks.selectList(Mockito.any())).thenReturn(List.of(alive));

        runner.run(null);

        Mockito.verify(persistence, never()).markInterrupted(anyList());
    }

    /**
     * 无悬挂任务时不写库。
     * 无入参。
     */
    @Test
    void skipsWhenNoHangingTasks() {
        when(tasks.selectList(Mockito.any())).thenReturn(List.of());

        runner.run(null);

        Mockito.verify(persistence, never()).markInterrupted(anyList());
    }

    private AgentTaskEntity task(String id, LocalDateTime leaseExpireAt) {
        var t = new AgentTaskEntity();
        t.setId(id);
        t.setTenantId("t1");
        t.setStatus("RUNNING");
        t.setLeaseExpireAt(leaseExpireAt);
        return t;
    }
}
