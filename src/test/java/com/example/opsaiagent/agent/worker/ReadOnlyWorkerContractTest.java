package com.example.opsaiagent.agent.worker;

import com.example.opsaiagent.agent.core.AgentBudget;
import com.example.opsaiagent.agent.core.AgentContext;
import com.example.opsaiagent.agent.core.AgentOutcome;
import com.example.opsaiagent.inspection.service.BusinessProbeService;
import com.example.opsaiagent.inspection.service.InspectionLogService;
import com.example.opsaiagent.inspection.service.InspectionMetricWindowService;
import com.example.opsaiagent.inspection.service.SqlLogAnalyzer;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 验证专职 Worker 统一契约：成功产出可用证据，底层异常转为缺口证据且不抛出；
 * 每个 Worker 可脱离编排独立调用。
 */
class ReadOnlyWorkerContractTest {

    private final SqlLogAnalyzer sqlAnalyzer = mock(SqlLogAnalyzer.class);
    private final InspectionLogService logService = mock(InspectionLogService.class);
    private final InspectionMetricWindowService windows = mock(InspectionMetricWindowService.class);
    private final BusinessProbeService probes = mock(BusinessProbeService.class);

    private AgentContext context(String argument) {
        long end = 1_700_000_000_000L;
        AgentBudget budget = new AgentBudget(120_000, 0, end + 120_000);
        return new AgentContext("svc-1", "tenant-1", "dept-1", "alice", end - 600_000, end, budget,
                Map.of("argument", argument));
    }

    @Test
    void sqlWorkerReturnsAvailableEvidenceOnSuccess() {
        SqlLogWorker worker = new SqlLogWorker(sqlAnalyzer);
        when(sqlAnalyzer.analyze(eq("svc-1"), eq("main"), anyLong(), anyLong())).thenReturn(null);

        AgentOutcome outcome = worker.execute(context("main"));

        assertThat(outcome.status()).isEqualTo(AgentOutcome.SUCCEEDED);
        assertThat(outcome.evidence()).hasSize(1);
        assertThat(outcome.evidence().get(0).unavailable()).isFalse();
        verify(sqlAnalyzer).analyze(eq("svc-1"), eq("main"), anyLong(), anyLong());
    }

    @Test
    void logWorkerReturnsGapEvidenceOnFailure() {
        LogAnalystWorker worker = new LogAnalystWorker(logService);
        doThrow(new RuntimeException("boom")).when(logService)
                .read(eq("svc-1"), eq("main"), anyLong(), anyLong(), any(Integer.class));

        AgentOutcome outcome = worker.execute(context("main"));

        assertThat(outcome.status()).isEqualTo(AgentOutcome.FAILED);
        assertThat(outcome.evidence()).hasSize(1);
        assertThat(outcome.evidence().get(0).unavailable()).isTrue();
        assertThat(outcome.error().causeType()).isEqualTo("TOOL_FAILED");
    }

    @Test
    void metricWorkerReturnsAvailableEvidenceOnSuccess() {
        MetricAnalystWorker worker = new MetricAnalystWorker(windows);
        when(windows.compare(eq("svc-1"), eq("process.cpu.usage"), any(Integer.class), anyLong())).thenReturn(null);

        AgentOutcome outcome = worker.execute(context("process.cpu.usage"));

        assertThat(outcome.status()).isEqualTo(AgentOutcome.SUCCEEDED);
        assertThat(outcome.evidence().get(0).unavailable()).isFalse();
    }

    @Test
    void probeWorkerReturnsGapEvidenceOnFailure() {
        ProbeAnalystWorker worker = new ProbeAnalystWorker(probes);
        doThrow(new RuntimeException("boom")).when(probes).check(eq("svc-1"), eq("probe-1"));

        AgentOutcome outcome = worker.execute(context("probe-1"));

        assertThat(outcome.status()).isEqualTo(AgentOutcome.FAILED);
        assertThat(outcome.evidence().get(0).unavailable()).isTrue();
    }
}
