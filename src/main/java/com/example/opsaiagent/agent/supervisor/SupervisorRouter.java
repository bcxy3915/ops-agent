package com.example.opsaiagent.agent.supervisor;

import com.example.opsaiagent.agent.core.AgentContext;
import com.example.opsaiagent.agent.core.AgentEvidence;
import com.example.opsaiagent.agent.core.AgentOutcome;
import com.example.opsaiagent.agent.core.OpsWorker;
import com.example.opsaiagent.agent.worker.RootCauseWorker;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * 总控调度服务：模型选 Worker，服务端校验决策后派发，汇聚证据交综合 Worker。
 *
 * 总控不直接取证、不落业务表；选中的 Worker 可独立调用，彼此不引用。模型决策非法或不可用时
 * 兜底为全部取证 Worker 并行，不编造根因。
 */
@Slf4j
@Service
public class SupervisorRouter {

    private final SupervisorAgent supervisorAgent;
    private final RootCauseWorker rootCauseWorker;
    private final RuleBasedWorkerSelector ruleSelector;
    private final ObjectMapper mapper;
    private final Executor taskExecutor;
    private final Map<String, OpsWorker> workersById = new LinkedHashMap<>();

    /**
     * 组装总控路由。
     *
     * @param supervisorAgent 路由决策 AI Service
     * @param rootCauseWorker 根因综合 Worker
     * @param ruleSelector 模型不可用时的规则选路器
     * @param workers 全部专职 Worker，由 Spring 自动收集
     * @param mapper JSON 映射器
     * @param taskExecutor 通用后台线程池
     */
    public SupervisorRouter(SupervisorAgent supervisorAgent, RootCauseWorker rootCauseWorker,
                            RuleBasedWorkerSelector ruleSelector,
                            List<OpsWorker> workers, ObjectMapper mapper,
                            @Qualifier("taskExecutor") Executor taskExecutor) {
        this.supervisorAgent = supervisorAgent;
        this.rootCauseWorker = rootCauseWorker;
        this.ruleSelector = ruleSelector;
        this.mapper = mapper;
        this.taskExecutor = taskExecutor;
        workers.forEach(worker -> workersById.put(worker.workerId(), worker));
    }

    /**
     * 执行一轮总控调度：选路 → 校验 → 派发取证 → 汇聚综合。
     *
     * @param context 执行上下文，facts 可携带 baseline 与既有证据
     * @return 调度完整结果
     */
    public SupervisorOutcome route(AgentContext context) {
        List<String> forensicWorkers = forensicWorkerIds();
        SupervisorDecision decision = decide(context, forensicWorkers);
        List<String> selected = normalize(decision, forensicWorkers);
        String strategy = decision.strategyValid() ? decision.strategy() : SupervisorDecision.PARALLEL;

        List<SupervisorOutcome.WorkerResult> workerResults = SupervisorDecision.PARALLEL.equals(strategy)
                ? runParallel(context, selected) : runSerial(context, selected);

        List<String> gaps = gapWorkers(coveredWorkers(workerResults));
        if (!gaps.isEmpty() && withinSupplementBudget(context)) {
            log.info("总控首轮取证存在缺口，定向补取证：{}", gaps);
            List<SupervisorOutcome.WorkerResult> supplement = SupervisorDecision.PARALLEL.equals(strategy)
                    ? runParallel(context, gaps) : runSerial(context, gaps);
            workerResults = new ArrayList<>(workerResults);
            workerResults.addAll(supplement);
        }

        List<AgentEvidence> merged = reindex(workerResults);
        AgentOutcome conclusion = rootCauseWorker.execute(
                context.withFacts(Map.of("evidence", merged, "baseline", context.fact("baseline"))));
        return new SupervisorOutcome(decision, workerResults, conclusion);
    }

    /**
     * 仅做能力域选路：模型决策经服务端校验归一化后返回，不派发取证、不做综合。
     * 供场景编排按选中能力域组织自有取证；模型不可用或空选路时兜底全部取证 Worker。
     *
     * @param context 执行上下文，facts 携带 baseline 与既有证据
     * @return 归一化后的取证 Worker 标识列表
     */
    public List<String> selectForensicWorkers(AgentContext context) {
        List<String> forensicWorkers = forensicWorkerIds();
        SupervisorDecision decision = decide(context, forensicWorkers);
        return normalize(decision, forensicWorkers);
    }

    /**
     * 调用模型选路；模型异常或返回空时兜底为全部取证 Worker 并行。
     *
     * @param context 执行上下文
     * @param forensicWorkers 可用取证 Worker 标识
     * @return 路由决策
     */
    private SupervisorDecision decide(AgentContext context, List<String> forensicWorkers) {
        Map<String, Object> contextPayload = Map.of(
                "serviceId", context.serviceId(),
                "baseline", context.fact("baseline"),
                "availableWorkers", forensicWorkers);
        String contextJson;
        try {
            contextJson = mapper.writeValueAsString(contextPayload);
        } catch (Exception failure) {
            return ruleOrFallback(context, forensicWorkers);
        }
        try {
            SupervisorDecision decision = supervisorAgent.decide(contextJson);
            if (isUsableDecision(decision, forensicWorkers)) {
                return decision;
            }
            log.warn("总控模型决策为空或含非法标识，转入规则选路");
        } catch (Exception failure) {
            log.warn("总控选路模型不可用，转入规则选路：{}", failure.getClass().getSimpleName());
        }
        return ruleOrFallback(context, forensicWorkers);
    }

    /**
     * 模型不可用或决策非法时的二级降级：先规则选路，规则未命中再全量并行兜底。
     *
     * @param context 执行上下文
     * @param forensicWorkers 可用取证 Worker 标识
     * @return 规则决策或全量兜底决策
     */
    private SupervisorDecision ruleOrFallback(AgentContext context, List<String> forensicWorkers) {
        List<String> ruleSelected = ruleSelector.select(context.fact("baseline"), forensicWorkers);
        if (!ruleSelected.isEmpty()) {
            return new SupervisorDecision(ruleSelected, SupervisorDecision.PARALLEL,
                    "模型不可用，按指标与异常关键词规则选路", false);
        }
        return fallbackDecision(forensicWorkers);
    }

    /**
     * 校验模型决策可用：选中集合非空且至少含一个已注册 Worker。
     *
     * @param decision 模型决策
     * @param registered 已注册 Worker 标识
     * @return 可用为 true
     */
    private boolean isUsableDecision(SupervisorDecision decision, List<String> registered) {
        if (decision == null || decision.selectedWorkers() == null) {
            return false;
        }
        return decision.selectedWorkers().stream().anyMatch(registered::contains);
    }

    /**
     * 返回尚未产出可用证据的取证 Worker 标识，供第二轮定向补取证。
     *
     * @param coveredWorkerIds 首轮已产出可用（AVAILABLE）证据的 Worker 标识
     * @return 待补取证 Worker 标识列表
     */
    public List<String> gapWorkers(Set<String> coveredWorkerIds) {
        Set<String> covered = coveredWorkerIds == null ? Set.of() : coveredWorkerIds;
        return forensicWorkerIds().stream().filter(id -> !covered.contains(id)).toList();
    }

    /**
     * 汇总首轮已产出可用证据的 Worker 标识；Worker 成功返回但证据缺失时按 Worker 标识计入覆盖。
     *
     * @param workerResults 首轮各 Worker 结果
     * @return 已覆盖 Worker 标识集合
     */
    private Set<String> coveredWorkers(List<SupervisorOutcome.WorkerResult> workerResults) {
        Set<String> covered = new HashSet<>();
        for (SupervisorOutcome.WorkerResult result : workerResults) {
            AgentOutcome outcome = result.outcome();
            if (outcome == null) {
                continue;
            }
            boolean hasEvidence = outcome.evidence() != null && outcome.evidence().stream()
                    .anyMatch(e -> !e.unavailable());
            if (hasEvidence) {
                covered.add(result.workerId());
            }
        }
        return covered;
    }

    /**
     * 预算闸门：剩余预算需覆盖补取证一轮与后续综合预留；预算缺失时保守允许补一轮。
     *
     * @param context 执行上下文
     * @return 允许补取证为 true
     */
    private boolean withinSupplementBudget(AgentContext context) {
        if (context.budget() == null) {
            return true;
        }
        return context.budget().usedMs() < context.budget().totalMs();
    }

    /**
     * 归一化选中集合：去重、只保留已注册 Worker；为空时回退全部取证 Worker。
     *
     * @param decision 模型决策
     * @param registered 已注册取证 Worker 标识
     * @return 合法去重后的 Worker 标识
     */
    private List<String> normalize(SupervisorDecision decision, List<String> registered) {
        if (decision == null || decision.selectedWorkers() == null) {
            return List.copyOf(registered);
        }
        List<String> kept = decision.selectedWorkers().stream()
                .filter(registered::contains)
                .distinct()
                .toList();
        return kept.isEmpty() ? List.copyOf(registered) : kept;
    }

    /**
     * 并行执行选中 Worker，单 Worker 失败不阻塞其余；等待受剩余预算约束。
     *
     * @param context 执行上下文
     * @param selected 选中 Worker 标识
     * @return 各 Worker 结果
     */
    private List<SupervisorOutcome.WorkerResult> runParallel(AgentContext context, List<String> selected) {
        long remaining = context.budget() == null ? 120_000L
                : context.budget().remainingMs(System.nanoTime());
        List<CompletableFuture<SupervisorOutcome.WorkerResult>> futures = selected.stream()
                .map(id -> CompletableFuture.supplyAsync(
                        () -> new SupervisorOutcome.WorkerResult(id, workersById.get(id).execute(context)),
                        taskExecutor))
                .toList();
        try {
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                    .get(Math.max(1, Math.min(remaining, 120_000L)), TimeUnit.MILLISECONDS);
        } catch (Exception failure) {
            log.warn("并行取证达到等待上限，仅保留已完成结果：{}", failure.getClass().getSimpleName());
        }
        List<SupervisorOutcome.WorkerResult> results = new ArrayList<>();
        for (CompletableFuture<SupervisorOutcome.WorkerResult> future : futures) {
            if (future.isDone()) {
                results.add(future.join());
            }
        }
        return results;
    }

    /**
     * 串行顺序执行选中 Worker。
     *
     * @param context 执行上下文
     * @param selected 选中 Worker 标识
     * @return 各 Worker 结果
     */
    private List<SupervisorOutcome.WorkerResult> runSerial(AgentContext context, List<String> selected) {
        List<SupervisorOutcome.WorkerResult> results = new ArrayList<>();
        for (String id : selected) {
            results.add(new SupervisorOutcome.WorkerResult(id, workersById.get(id).execute(context)));
        }
        return results;
    }

    /**
     * 汇聚各 Worker 证据并重编号为任务内唯一 ID，避免各 Worker 都用 e1 冲突。
     *
     * @param workerResults 各 Worker 结果
     * @return 重编号后的证据列表
     */
    private List<AgentEvidence> reindex(List<SupervisorOutcome.WorkerResult> workerResults) {
        List<AgentEvidence> merged = new ArrayList<>();
        int seq = 1;
        for (SupervisorOutcome.WorkerResult result : workerResults) {
            for (AgentEvidence evidence : result.outcome().evidence()) {
                merged.add(new AgentEvidence("e" + seq++, evidence.source(), evidence.kind(),
                        evidence.collectedAtMs(), evidence.payload(), evidence.status(),
                        evidence.errorCode(), evidence.healthStatus()));
            }
        }
        merged.sort(Comparator.comparing(AgentEvidence::id));
        return merged;
    }

    /**
     * 兜底决策：全部取证 Worker 并行。
     *
     * @param forensicWorkers 取证 Worker 标识
     * @return 兜底决策
     */
    private SupervisorDecision fallbackDecision(List<String> forensicWorkers) {
        return new SupervisorDecision(List.copyOf(forensicWorkers), SupervisorDecision.PARALLEL,
                "模型与规则选路均未命中，兜底并行全部取证能力域", false);
    }

    /**
     * 列出取证 Worker 标识，排除综合 Worker。
     *
     * @return 取证 Worker 标识列表
     */
    private List<String> forensicWorkerIds() {
        return workersById.keySet().stream()
                .filter(id -> !RootCauseWorker.WORKER_ID.equals(id))
                .sorted()
                .toList();
    }

    /**
     * 暴露已注册 Worker 标识集合，供场景编排与测试核对。
     *
     * @return 只读标识集合
     */
    public Set<String> registeredWorkerIds() {
        return Set.copyOf(workersById.keySet());
    }
}
