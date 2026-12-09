package com.example.opsaiagent.agent.worker;

import com.example.opsaiagent.agent.core.AgentBudget;
import com.example.opsaiagent.agent.core.AgentContext;
import com.example.opsaiagent.agent.core.AgentEvidence;
import com.example.opsaiagent.agent.core.AgentOutcome;
import com.example.opsaiagent.automation.troubleshoot.RootCauseAgent;
import com.example.opsaiagent.automation.troubleshoot.RootCauseDecision;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 验证根因综合 Worker：服务端校验决策结构与证据引用后才采纳；
 * 模型不可用转失败，非法证据引用转人工。
 */
class RootCauseWorkerTest {

    private final RootCauseAgent agent = mock(RootCauseAgent.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final RootCauseWorker worker = new RootCauseWorker(agent, mapper);

    private AgentContext context(List<AgentEvidence> evidence, String evidenceIds) {
        long end = 1_700_000_000_000L;
        AgentBudget budget = new AgentBudget(120_000, 0, end + 120_000);
        Map<String, Object> facts = Map.of("evidence", evidence, "baseline", Map.of("status", "UNHEALTHY"));
        return new AgentContext("svc-1", "tenant-1", "dept-1", "alice", end - 600_000, end, budget, facts);
    }

    private AgentEvidence evidence(String id) {
        return AgentEvidence.available(id, "METRIC_ANALYST", "METRIC_WINDOW", 1_700_000_000_000L, Map.of("v", 1));
    }

    private RootCauseDecision decision(String evidenceIds) {
        return new RootCauseDecision("指标上升导致响应变慢", "process.cpu.usage", "METRIC", "HIGH",
                evidenceIds, "MANUAL_INVESTIGATE", "建议人工核对", "未覆盖日志面");
    }

    @Test
    void acceptsDecisionWhenEvidenceReferenceMatches() {
        List<AgentEvidence> evidence = List.of(evidence("e1"));
        when(agent.decide(any(String.class))).thenReturn(decision("e1"));

        AgentOutcome outcome = worker.execute(context(evidence, "e1"));

        assertThat(outcome.status()).isEqualTo(AgentOutcome.SUCCEEDED);
        assertThat(outcome.conclusion()).isEqualTo("指标上升导致响应变慢");
    }

    @Test
    void needsManualWhenEvidenceReferenceMissing() {
        List<AgentEvidence> evidence = List.of(evidence("e1"));
        when(agent.decide(any(String.class))).thenReturn(decision("e99"));

        AgentOutcome outcome = worker.execute(context(evidence, "e99"));

        assertThat(outcome.status()).isEqualTo(AgentOutcome.NEEDS_MANUAL);
    }

    @Test
    void failedWhenModelUnavailable() {
        List<AgentEvidence> evidence = List.of(evidence("e1"));
        when(agent.decide(any(String.class))).thenThrow(new RuntimeException("model down"));

        AgentOutcome outcome = worker.execute(context(evidence, "e1"));

        assertThat(outcome.status()).isEqualTo(AgentOutcome.FAILED);
        assertThat(outcome.error().causeType()).isEqualTo("MODEL_UNAVAILABLE");
        assertThat(outcome.error().retryable()).isTrue();
    }
}
