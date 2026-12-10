package com.example.opsaiagent.automation.troubleshoot;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.opsaiagent.automation.dto.AgentTaskDetail;
import com.example.opsaiagent.automation.entity.AgentTaskEntity;
import com.example.opsaiagent.automation.service.AgentTaskBackgroundRunner;
import com.example.opsaiagent.automation.service.AgentTaskQueryService;
import com.example.opsaiagent.automation.service.InspectionTaskPersistence;
import com.example.opsaiagent.inspection.service.InspectionService;
import com.example.opsaiagent.ops.entity.OpsServiceEntity;
import com.example.opsaiagent.ops.mapper.OpsServiceMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 验证告警自动排障入口：按服务登记解析、在途诊断/排障去重后再建受控任务，不依赖登录上下文。 */
class TroubleshootServiceTest {

    private final InspectionService inspection = mock(InspectionService.class);
    private final InspectionTaskPersistence persistence = mock(InspectionTaskPersistence.class);
    private final AgentTaskBackgroundRunner runner = mock(AgentTaskBackgroundRunner.class);
    private final AgentTaskQueryService queries = mock(AgentTaskQueryService.class);
    private final OpsServiceMapper serviceMapper = mock(OpsServiceMapper.class);
    private final TroubleshootService service = new TroubleshootService(
            inspection, persistence, runner, queries, serviceMapper);

    private OpsServiceEntity registeredService() {
        OpsServiceEntity service = new OpsServiceEntity();
        service.setId("svc-1");
        service.setTenantId("t-xinghai");
        service.setName("todo-service");
        return service;
    }

    @BeforeEach
    void setUp() {
        AgentTaskEntity task = new AgentTaskEntity();
        task.setId("task-1");
        when(persistence.beginTroubleshoot(any(OpsServiceEntity.class), eq("t-xinghai"),
                eq("system"), eq("42"))).thenReturn(task);
    }

    @Test
    void createsTroubleshootTaskWhenRegisteredAndNoActiveTask() {
        OpsServiceEntity target = registeredService();
        when(serviceMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(target);
        when(persistence.existsActiveDiagnosis("t-xinghai", "svc-1")).thenReturn(false);
        when(persistence.existsActiveTroubleshoot("t-xinghai", "svc-1")).thenReturn(false);

        service.triggerForAlert("t-xinghai", "todo-service", "42");

        verify(persistence).beginTroubleshoot(eq(target), eq("t-xinghai"), eq("system"), eq("42"));
        verify(runner).submit(Mockito.argThat(task -> "task-1".equals(task.getId())));
    }

    @Test
    void skipsWhenServiceNotRegistered() {
        when(serviceMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);

        service.triggerForAlert("t-xinghai", "unknown-service", "42");

        verify(persistence, never()).beginTroubleshoot(any(), any(), any(), any());
        verify(runner, never()).submit(any());
    }

    @Test
    void skipsWhenActiveDiagnosisAlreadyRunning() {
        when(serviceMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(registeredService());
        when(persistence.existsActiveDiagnosis("t-xinghai", "svc-1")).thenReturn(true);

        service.triggerForAlert("t-xinghai", "todo-service", "42");

        verify(persistence, never()).beginTroubleshoot(any(), any(), any(), any());
        verify(runner, never()).submit(any());
    }

    @Test
    void skipsWhenActiveTroubleshootAlreadyRunning() {
        when(serviceMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(registeredService());
        when(persistence.existsActiveDiagnosis("t-xinghai", "svc-1")).thenReturn(false);
        when(persistence.existsActiveTroubleshoot("t-xinghai", "svc-1")).thenReturn(true);

        service.triggerForAlert("t-xinghai", "todo-service", "42");

        verify(persistence, never()).beginTroubleshoot(any(), any(), any(), any());
        verify(runner, never()).submit(any());
    }

    @Test
    void skipsWhenServiceNameBlank() {
        service.triggerForAlert("t-xinghai", "  ", "42");

        verify(serviceMapper, never()).selectOne(any());
        verify(runner, never()).submit(any());
        assertThat(1).isEqualTo(1);
    }
}
