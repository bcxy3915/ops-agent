package com.example.opsaiagent.automation.troubleshoot;

import com.example.opsaiagent.agent.core.AgentContext;
import com.example.opsaiagent.agent.supervisor.SupervisorRouter;
import com.example.opsaiagent.inspection.dto.InspectionReport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 验证排障编排的预算控制、证据引用校验与转人工路径，不调用真实模型。 */
class TroubleshootOrchestratorTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final RootCauseAgent agent = mock(RootCauseAgent.class);
    private final EvidenceCollector collector = mock(EvidenceCollector.class);

    /**
     * 构造异常基线巡检报告。
     * 无入参。
     * @return 异常巡检报告
     */
    private InspectionReport abnormal() {
        return new InspectionReport("svc-1", "order-service", 0, 1_000, "ABNORMAL",
                List.of("连接池等待"), List.of());
    }

    /**
     * 构造注入固定时钟的编排器（无总控，降级全量取证）。
     * @param clock 时间源
     * @return 编排器
     */
    private TroubleshootOrchestrator orchestrator(LongSupplier clock) {
        return new TroubleshootOrchestrator(agent, mapper, collector, null, clock);
    }

    /**
     * 健康基线直接短路，不触发取证与模型。
     * 无入参。
     */
    @Test
    void healthyBaselineSkipsCollectionAndModel() {
        var baseline = new InspectionReport("svc-1", "order-service", 0, 1, "HEALTHY", List.of(), List.of());
        var report = orchestrator(() -> 0L).run(baseline);
        assertThat(report.status()).isEqualTo("COMPLETED");
        assertThat(report.reason()).isEqualTo("NO_ANOMALY");
        assertThat(report.evidence()).hasSize(1);
        assertThat(report.steps()).isEmpty();
    }

    /**
     * 模型引用不存在的证据时转人工，不采纳结论。
     * 无入参。
     */
    @Test
    void invalidEvidenceReferenceFallsBackToManual() {
        when(collector.collectAll(any(), anyLong(), any())).thenReturn(List.of());
        when(agent.decide(anyString())).thenReturn(new RootCauseDecision(
                "慢 SQL 导致连接池耗尽", "select * from orders", "SQL", "HIGH",
                "e1,e2", "SQL_OPTIMIZE", "优化该查询", "未检查数据库侧"));
        var report = orchestrator(() -> 0L).run(abnormal());
        assertThat(report.status()).isEqualTo("NEEDS_MANUAL");
        assertThat(report.reason()).isEqualTo("INVALID_EVIDENCE_REFERENCE");
        assertThat(report.recommendation()).isEqualTo("MANUAL_INVESTIGATE");
    }

    /**
     * 引用真实证据的合法决策被采纳，含定位与建议。
     * 无入参。
     */
    @Test
    void validDecisionIsAcceptedWithLocationAndRecommendation() {
        var evidence = new TroubleshootReport.Evidence("e1", "SQL_ANALYZE", "SQL_ANALYST", 2_000,
                mapper.valueToTree(java.util.Map.of("status", "AVAILABLE")), "AVAILABLE", null, "AVAILABLE");
        when(collector.collectAll(any(), anyLong(), any())).thenReturn(List.of(
                new EvidenceCollector.Collected("SQL_ANALYST", "SQL_ANALYZE", "sql-src", false, evidence)));
        when(agent.decide(anyString())).thenReturn(new RootCauseDecision(
                "慢 SQL 占满连接池", "select * from orders where status = ?", "SQL", "HIGH",
                "e0,e1", "SQL_OPTIMIZE", "为该查询补充索引并优化", "未验证数据库执行计划"));
        var report = orchestrator(() -> 0L).run(abnormal());
        assertThat(report.status()).isEqualTo("COMPLETED");
        assertThat(report.locationType()).isEqualTo("SQL");
        assertThat(report.locationCode()).isEqualTo("select * from orders where status = ?");
        assertThat(report.recommendation()).isEqualTo("SQL_OPTIMIZE");
        assertThat(report.evidenceChain()).containsExactly("e0", "e1");
        assertThat(report.steps()).hasSize(1);
        assertThat(report.steps().getFirst().agent()).isEqualTo("SQL_ANALYST");
    }

    /**
     * 未知建议枚举被拒绝并转人工。
     * 无入参。
     */
    @Test
    void unknownRecommendationIsRejected() {
        when(collector.collectAll(any(), anyLong(), any())).thenReturn(List.of());
        when(agent.decide(anyString())).thenReturn(new RootCauseDecision(
                "根因", "loc", "SQL", "HIGH", "e0", "EXECUTE_SHELL", "执行脚本", "无"));
        var report = orchestrator(() -> 0L).run(abnormal());
        assertThat(report.status()).isEqualTo("NEEDS_MANUAL");
        assertThat(report.reason()).isEqualTo("INVALID_DECISION");
    }

    /**
     * 模型异常转人工，保留已采集证据。
     * 无入参。
     */
    @Test
    void modelFailureKeepsEvidence() {
        var evidence = new TroubleshootReport.Evidence("e1", "LOGS", "LOG_ANALYST", 2_000,
                mapper.valueToTree(java.util.Map.of("status", "AVAILABLE")), "AVAILABLE", null, "AVAILABLE");
        when(collector.collectAll(any(), anyLong(), any())).thenReturn(List.of(
                new EvidenceCollector.Collected("LOG_ANALYST", "LOGS", "log-src", false, evidence)));
        when(agent.decide(anyString())).thenThrow(new IllegalStateException("model down"));
        var report = orchestrator(() -> 0L).run(abnormal());
        assertThat(report.status()).isEqualTo("NEEDS_MANUAL");
        assertThat(report.reason()).isEqualTo("MODEL_UNAVAILABLE");
        assertThat(report.evidence()).hasSize(2);
    }

    /**
     * 取证后预算耗尽直接转人工。
     * 无入参。
     */
    @Test
    void exhaustedBudgetAfterCollectionTransfersToManual() {
        when(collector.collectAll(any(), anyLong(), any())).thenReturn(List.of());
        AtomicInteger ticks = new AtomicInteger();
        LongSupplier clock = () -> ticks.incrementAndGet() >= 3 ? Long.MAX_VALUE : 0L;
        var report = orchestrator(clock).run(abnormal());
        assertThat(report.status()).isEqualTo("NEEDS_MANUAL");
        assertThat(report.reason()).isEqualTo("TIME_BUDGET_EXHAUSTED");
    }

    /**
     * 总控选中能力域后，采集器只跑选中分组。
     * 无入参。
     */
    @Test
    void supervisorSelectionFiltersCollectedAgents() {
        SupervisorRouter router = mock(SupervisorRouter.class);
        when(router.selectForensicWorkers(any(AgentContext.class)))
                .thenReturn(List.of("SQL_ANALYST", "METRIC_ANALYST"));
        var evidence = new TroubleshootReport.Evidence("e1", "SQL_ANALYZE", "SQL_ANALYST", 2_000,
                mapper.valueToTree(java.util.Map.of("status", "AVAILABLE")), "AVAILABLE", null, "AVAILABLE");
        when(collector.collectAll(any(), anyLong(), any())).thenReturn(List.of(
                new EvidenceCollector.Collected("SQL_ANALYST", "SQL_ANALYZE", "sql-src", false, evidence)));
        when(agent.decide(anyString())).thenReturn(new RootCauseDecision(
                "慢 SQL 占满连接池", "select * from orders where status = ?", "SQL", "HIGH",
                "e0,e1", "SQL_OPTIMIZE", "补索引并优化", "未验证执行计划"));
        var orch = new TroubleshootOrchestrator(agent, mapper, collector, router, () -> 0L);
        var report = orch.run(abnormal());
        assertThat(report.status()).isEqualTo("COMPLETED");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Set<String>> captor = ArgumentCaptor.forClass(Set.class);
        verify(collector).collectAll(any(), anyLong(), captor.capture());
        assertThat(captor.getValue()).containsExactlyInAnyOrder("SQL_ANALYST", "METRIC_ANALYST");
    }

    /**
     * 总控选路异常时降级全量取证，不阻断排障。
     * 无入参。
     */
    @Test
    void supervisorFailureFallsBackToAllAgents() {
        SupervisorRouter router = mock(SupervisorRouter.class);
        when(router.selectForensicWorkers(any(AgentContext.class))).thenThrow(new RuntimeException("model down"));
        when(collector.collectAll(any(), anyLong(), any())).thenReturn(List.of());
        when(agent.decide(anyString())).thenThrow(new IllegalStateException("model down"));
        var orch = new TroubleshootOrchestrator(agent, mapper, collector, router, () -> 0L);
        var report = orch.run(abnormal());
        assertThat(report.status()).isEqualTo("NEEDS_MANUAL");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Set<String>> captor = ArgumentCaptor.forClass(Set.class);
        verify(collector).collectAll(any(), anyLong(), captor.capture());
        assertThat(captor.getValue()).isEmpty();
    }

    /**
     * 租约续期未命中时停止本轮并转人工，不继续取证综合。
     * 无入参。
     */
    @Test
    void leaseLostStopsAfterRenewalFailure() {
        when(collector.collectAll(any(), anyLong(), any())).thenReturn(List.of());
        var report = orchestrator(() -> 0L).run(abnormal(), () -> false);
        assertThat(report.status()).isEqualTo("NEEDS_MANUAL");
        assertThat(report.reason()).isEqualTo("LEASE_LOST");
    }
}
