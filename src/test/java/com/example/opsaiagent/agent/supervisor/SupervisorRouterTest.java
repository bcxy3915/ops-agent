package com.example.opsaiagent.agent.supervisor;

import com.example.opsaiagent.agent.core.AgentBudget;
import com.example.opsaiagent.agent.core.AgentContext;
import com.example.opsaiagent.agent.core.AgentEvidence;
import com.example.opsaiagent.agent.core.AgentOutcome;
import com.example.opsaiagent.agent.core.OpsWorker;
import com.example.opsaiagent.agent.worker.RootCauseWorker;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 验证总控路由：模型选路经服务端校验后派发；非法标识丢弃、模型异常兜底全量并行；
 * 汇聚证据重编号唯一，并交综合 Worker 产出结论。
 */
class SupervisorRouterTest {

    private SupervisorAgent supervisorAgent;
    private RootCauseWorker rootCauseWorker;
    private Executor taskExecutor;

    private AgentContext context() {
        long end = 1_700_000_000_000L;
        AgentBudget budget = new AgentBudget(120_000, 0, end + 120_000);
        return new AgentContext("svc-1", "tenant-1", "dept-1", "alice", end - 600_000, end, budget,
                Map.of("baseline", Map.of("status", "UNHEALTHY")));
    }

    private OpsWorker worker(String id) {
        OpsWorker worker = mock(OpsWorker.class);
        when(worker.workerId()).thenReturn(id);
        AgentEvidence evidence = AgentEvidence.available("e1", id, "ACTION", 1_700_000_000_000L, Map.of("v", 1));
        when(worker.execute(any(AgentContext.class))).thenReturn(AgentOutcome.succeeded(List.of(evidence), null));
        return worker;
    }

    @BeforeEach
    void setUp() {
        supervisorAgent = mock(SupervisorAgent.class);
        rootCauseWorker = mock(RootCauseWorker.class);
        when(rootCauseWorker.workerId()).thenReturn(RootCauseWorker.WORKER_ID);
        when(rootCauseWorker.execute(any(AgentContext.class)))
                .thenReturn(AgentOutcome.succeeded(List.of(), "综合结论"));
        taskExecutor = Executors.newFixedThreadPool(4);
    }

    @AfterEach
    void tearDown() {
        ((java.util.concurrent.ExecutorService) taskExecutor).shutdownNow();
    }

    private SupervisorRouter router(OpsWorker... workers) {
        return new SupervisorRouter(supervisorAgent, rootCauseWorker, new RuleBasedWorkerSelector(),
                List.of(workers), new ObjectMapper(), taskExecutor);
    }

    @Test
    void dispatchesOnlySelectedWorkersAndDelegatesToComposer() {
        OpsWorker sql = worker("SQL_ANALYST");
        OpsWorker log = worker("LOG_ANALYST");
        when(supervisorAgent.decide(any(String.class)))
                .thenReturn(new SupervisorDecision(List.of("SQL_ANALYST", "LOG_ANALYST"),
                        SupervisorDecision.PARALLEL, "按异常选路", false));

        SupervisorOutcome outcome = router(sql, log).route(context());

        List<String> dispatched = outcome.workerResults().stream()
                .map(SupervisorOutcome.WorkerResult::workerId).collect(Collectors.toList());
        assertThat(dispatched).containsExactlyInAnyOrder("SQL_ANALYST", "LOG_ANALYST");
        verify(rootCauseWorker).execute(any(AgentContext.class));
        assertThat(outcome.conclusion().conclusion()).isEqualTo("综合结论");
    }

    @Test
    void dropsUnknownWorkerIdsAndFallsBackWhenEmpty() {
        OpsWorker sql = worker("SQL_ANALYST");
        when(supervisorAgent.decide(any(String.class)))
                .thenReturn(new SupervisorDecision(List.of("SQL_ANALYST", "UNKNOWN_WORKER"),
                        SupervisorDecision.PARALLEL, "含非法标识", false));

        SupervisorOutcome outcome = router(sql).route(context());

        List<String> dispatched = outcome.workerResults().stream()
                .map(SupervisorOutcome.WorkerResult::workerId).collect(Collectors.toList());
        assertThat(dispatched).containsExactly("SQL_ANALYST");
    }

    @Test
    void fallsBackToAllForensicWorkersWhenModelUnavailable() {
        OpsWorker sql = worker("SQL_ANALYST");
        OpsWorker log = worker("LOG_ANALYST");
        when(supervisorAgent.decide(any(String.class))).thenThrow(new RuntimeException("model down"));

        SupervisorOutcome outcome = router(sql, log).route(context());

        List<String> dispatched = outcome.workerResults().stream()
                .map(SupervisorOutcome.WorkerResult::workerId).collect(Collectors.toList());
        assertThat(dispatched).containsExactlyInAnyOrder("SQL_ANALYST", "LOG_ANALYST");
        assertThat(outcome.decision().strategy()).isEqualTo(SupervisorDecision.PARALLEL);
    }

    @Test
    void ruleSelectionIntermediateFallbackWhenModelUnavailable() {
        OpsWorker sql = worker("SQL_ANALYST");
        OpsWorker metric = worker("METRIC_ANALYST");
        OpsWorker log = worker("LOG_ANALYST");
        when(supervisorAgent.decide(any(String.class))).thenThrow(new RuntimeException("model down"));
        AgentContext ctx = new AgentContext("svc-1", "tenant-1", "dept-1", "alice",
                1_700_000_000_000L - 600_000, 1_700_000_000_000L,
                new AgentBudget(120_000, 0, 1_700_000_000_000L + 120_000),
                Map.of("baseline", Map.of("findings", List.of("slow sql deadlock 堆积"))));

        SupervisorOutcome outcome = router(sql, metric, log).route(ctx);

        assertThat(outcome.decision().reason()).contains("规则选路");
        assertThat(outcome.decision().selectedWorkers()).containsExactly("SQL_ANALYST");
    }

    @Test
    void supplementRoundRetriesGapWorkerWithoutAvailableEvidence() {
        OpsWorker sql = worker("SQL_ANALYST");
        OpsWorker log = mock(OpsWorker.class);
        when(log.workerId()).thenReturn("LOG_ANALYST");
        AgentEvidence missing = AgentEvidence.unavailable("e1", "LOG_ANALYST", "LOGS",
                1_700_000_000_000L, "TOOL_EXECUTION_FAILED");
        when(log.execute(any(AgentContext.class))).thenReturn(AgentOutcome.succeeded(List.of(missing), null));
        when(supervisorAgent.decide(any(String.class)))
                .thenReturn(new SupervisorDecision(List.of("SQL_ANALYST", "LOG_ANALYST"),
                        SupervisorDecision.PARALLEL, "并行", false));

        SupervisorOutcome outcome = router(sql, log).route(context());

        verify(log, times(2)).execute(any(AgentContext.class));
        assertThat(outcome.workerResults()).hasSize(3);
    }

    @Test
    void reindexesEvidenceIdsToBeUnique() {
        OpsWorker sql = worker("SQL_ANALYST");
        OpsWorker log = worker("LOG_ANALYST");
        when(supervisorAgent.decide(any(String.class)))
                .thenReturn(new SupervisorDecision(List.of("SQL_ANALYST", "LOG_ANALYST"),
                        SupervisorDecision.PARALLEL, "并行", false));

        SupervisorOutcome outcome = router(sql, log).route(context());

        org.mockito.ArgumentCaptor<AgentContext> captor = org.mockito.ArgumentCaptor.forClass(AgentContext.class);
        verify(rootCauseWorker).execute(captor.capture());
        @SuppressWarnings("unchecked")
        List<AgentEvidence> merged = (List<AgentEvidence>) captor.getValue().fact("evidence");
        List<String> ids = merged.stream().map(AgentEvidence::id).collect(Collectors.toList());
        assertThat(ids).hasSize(2).doesNotHaveDuplicates();
    }
}
