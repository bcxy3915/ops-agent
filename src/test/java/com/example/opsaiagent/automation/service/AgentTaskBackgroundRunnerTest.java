package com.example.opsaiagent.automation.service;

import com.example.opsaiagent.automation.diagnosis.AutonomousDiagnosisReport;
import com.example.opsaiagent.automation.diagnosis.DiagnosisLoop;
import com.example.opsaiagent.automation.entity.AgentTaskEntity;
import com.example.opsaiagent.automation.recommendation.RecommendationService;
import com.example.opsaiagent.automation.troubleshoot.TroubleshootOrchestrator;
import com.example.opsaiagent.inspection.dto.InspectionReport;
import com.example.opsaiagent.inspection.service.InspectionService;
import com.example.opsaiagent.ops.entity.OpsServiceEntity;
import com.example.opsaiagent.runtime.core.TaskEventBus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 验证后台 Runner：重新加载校验身份状态，成功落库，异常兜底标 FAILED，归属漂移不写入旧租户；
 * 终态经事件总线推送。使用同步执行器保证断言确定性。
 */
class AgentTaskBackgroundRunnerTest {

    private InspectionService inspection;
    private InspectionTaskPersistence persistence;
    private TroubleshootOrchestrator orchestrator;
    private DiagnosisLoop loop;
    private RecommendationService recommendations;
    private TaskEventBus eventBus;
    private AgentTaskBackgroundRunner runner;
    private AgentTaskEntity task;

    @BeforeEach
    void setUp() {
        inspection = mock(InspectionService.class);
        persistence = mock(InspectionTaskPersistence.class);
        orchestrator = mock(TroubleshootOrchestrator.class);
        loop = mock(DiagnosisLoop.class);
        recommendations = mock(RecommendationService.class);
        eventBus = mock(TaskEventBus.class);
        runner = new AgentTaskBackgroundRunner(inspection, persistence, orchestrator, loop,
                recommendations, eventBus, Runnable::run);

        task = new AgentTaskEntity();
        task.setId("task");
        task.setTenantId("tenant-a");
        task.setDeptId(10L);
        task.setServiceId("svc");
        task.setTaskType("INSPECTION");
        task.setStatus("RUNNING");
        task.setExecutionToken("token");
        when(persistence.reload("task", "tenant-a")).thenReturn(task);

        OpsServiceEntity target = new OpsServiceEntity();
        target.setId("svc");
        target.setTenantId("tenant-a");
        target.setDeptId(10L);
        when(inspection.requireVisibleService("svc")).thenReturn(target);
    }

    @Test
    void completesTaskAndPublishesFinalState() throws Exception {
        InspectionReport report = new InspectionReport("svc", "mall", 1, 2, "ABNORMAL", List.of(), List.of());
        when(inspection.inspect("svc")).thenReturn(report);

        runner.submit(task);

        verify(persistence).renewLease(task);
        verify(persistence).complete(task, report);
        verify(persistence, never()).fail(any());
        verify(eventBus).publish("task");
        verify(eventBus).complete("task");
    }

    @Test
    void cancelsTaskWhenCancelRequested() throws Exception {
        task.setCancelRequested(true);

        runner.submit(task);

        verify(persistence).finalizeCanceled(task);
        verify(persistence, never()).complete(any(), any());
        verify(persistence, never()).fail(any());
        verify(eventBus).publish("task");
        verify(eventBus).complete("task");
    }

    @Test
    void recordsFailedTaskWhenCollectionThrows() throws Exception {
        doThrow(new IllegalStateException("private token and URL")).when(inspection).inspect("svc");

        runner.submit(task);

        verify(persistence).fail(task);
        verify(persistence, never()).complete(any(), any());
        verify(eventBus).publish("task");
        verify(eventBus).complete("task");
    }

    @Test
    void scopeDriftPreventsWriteToOldTenant() throws Exception {        OpsServiceEntity changed = new OpsServiceEntity();
        changed.setTenantId("tenant-b");
        when(inspection.requireVisibleService("svc")).thenReturn(changed);

        runner.submit(task);

        verify(persistence).fail(task);
        verify(persistence, never()).complete(any(), any());
    }

    @Test
    void diagnosisRenewsLeaseDuringOrchestration() throws Exception {
        task.setTaskType("DIAGNOSIS");
        InspectionReport report = new InspectionReport("svc", "mall", 1, 2, "ABNORMAL", List.of(), List.of());
        when(inspection.inspect("svc")).thenReturn(report);
        AutonomousDiagnosisReport diagnosis = new AutonomousDiagnosisReport(
                "COMPLETED", "AGENT_FINISHED", "结论", "", List.of("e0"), List.of(), List.of());
        when(loop.run(any(), any(), any(), any())).thenReturn(diagnosis);

        runner.submit(task);

        verify(persistence).renewLease(task);
        verify(loop).run(any(), any(), any(), any());
        verify(persistence).completeDiagnosis(task, report, diagnosis);
    }

    @Test
    void cancelsAfterOrchestrationWithoutSavingReport() throws Exception {
        task.setTaskType("DIAGNOSIS");
        InspectionReport report = new InspectionReport("svc", "mall", 1, 2, "ABNORMAL", List.of(), List.of());
        when(inspection.inspect("svc")).thenReturn(report);
        AgentTaskEntity canceled = new AgentTaskEntity();
        canceled.setId("task");
        canceled.setTenantId("tenant-a");
        canceled.setExecutionToken("token");
        canceled.setCancelRequested(true);
        when(persistence.reload("task", "tenant-a")).thenReturn(task, task, canceled);
        AutonomousDiagnosisReport diagnosis = new AutonomousDiagnosisReport(
                "COMPLETED", "AGENT_FINISHED", "结论", "", List.of("e0"), List.of(), List.of());
        when(loop.run(any(), any(), any(), any())).thenReturn(diagnosis);

        runner.submit(task);

        verify(persistence).finalizeCanceled(task);
        verify(persistence, never()).completeDiagnosis(any(), any(), any());
    }
}
