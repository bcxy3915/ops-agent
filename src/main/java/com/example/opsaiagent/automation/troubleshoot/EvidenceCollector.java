package com.example.opsaiagent.automation.troubleshoot;

import com.example.opsaiagent.agent.core.ObservationClassifier;
import com.example.opsaiagent.agent.core.ObservationStatus;
import com.example.opsaiagent.inspection.config.BusinessProbeProperties;
import com.example.opsaiagent.inspection.config.InspectionLogProperties;
import com.example.opsaiagent.inspection.dto.InspectionReport;
import com.example.opsaiagent.inspection.service.BusinessProbeService;
import com.example.opsaiagent.inspection.service.InspectionLogService;
import com.example.opsaiagent.inspection.service.InspectionMetricWindowService;
import com.example.opsaiagent.inspection.service.SqlLogAnalyzer;
import com.example.opsaiagent.rbac.context.RbacContextSnapshot;
import com.example.opsaiagent.runtime.core.CancellationHandle;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/** 并行取证采集：四类只读专家并行执行，失败记录为缺口证据而不是中断排障。 */
@Service
public class EvidenceCollector {
    private static final Logger log = LoggerFactory.getLogger(EvidenceCollector.class);
    /** 单次取证并行扇出上限，对齐下游有界连接池，避免绑定源/指标/探针过多时失控。 */
    private static final int MAX_PARALLEL = 8;
    private static final List<String> METRICS = List.of("process.cpu.usage", "hikaricp.connections.active",
            "hikaricp.connections.max", "hikaricp.connections.pending");
    private final SqlLogAnalyzer sqlAnalyzer;
    private final InspectionLogService logService;
    private final InspectionMetricWindowService windows;
    private final BusinessProbeService probes;
    private final InspectionLogProperties logProperties;
    private final BusinessProbeProperties probeProperties;
    private final ObjectMapper mapper;
    private final Executor forensicExecutor;
    private final Semaphore parallelism = new Semaphore(MAX_PARALLEL);

    public EvidenceCollector(SqlLogAnalyzer sqlAnalyzer, InspectionLogService logService,
                             InspectionMetricWindowService windows, BusinessProbeService probes,
                             InspectionLogProperties logProperties, BusinessProbeProperties probeProperties,
                             ObjectMapper mapper, @Qualifier("forensicVirtualExecutor") Executor forensicExecutor) {
        this.sqlAnalyzer = sqlAnalyzer;
        this.logService = logService;
        this.windows = windows;
        this.probes = probes;
        this.logProperties = logProperties;
        this.probeProperties = probeProperties;
        this.mapper = mapper;
        this.forensicExecutor = forensicExecutor;
    }

    /** 单个取证任务：专家、动作、参数与实际工作。 */
    private record Task(String agent, String action, String argument, Supplier<Object> work) {
    }

    /**
     * 单个专家采集结果。
     * @param agent 专家名
     * @param action 动作名
     * @param argument 参数
     * @param failed 是否失败
     * @param evidence 证据
     */
    public record Collected(String agent, String action, String argument, boolean failed,
                            TroubleshootReport.Evidence evidence) {
    }

    /**
     * 并行执行全部绑定专家取证，单专家失败不阻塞其他专家。
     * @param baseline 当前巡检报告
     * @param remainingBudgetMs 剩余时间预算
     * @return 采集结果，按证据 ID 稳定排序
     */
    public List<Collected> collectAll(InspectionReport baseline, long remainingBudgetMs) {
        return collectAll(baseline, remainingBudgetMs, null, CancellationHandle.NONE);
    }

    /**
     * 并行执行选中能力域的绑定专家取证，单专家失败不阻塞其他专家。
     * selectedAgents 为空或空集合时跑全部能力域；按专家标识（SQL_ANALYST 等）分组过滤。
     * @param baseline 当前巡检报告
     * @param remainingBudgetMs 剩余时间预算
     * @param selectedAgents 选中能力域标识集合，可为空表示全量
     * @return 采集结果，按证据 ID 稳定排序
     */
    public List<Collected> collectAll(InspectionReport baseline, long remainingBudgetMs,
                                     java.util.Set<String> selectedAgents) {
        return collectAll(baseline, remainingBudgetMs, selectedAgents, CancellationHandle.NONE);
    }

    /**
     * 并行执行选中能力域的绑定专家取证，单专家失败不阻塞其他专家；取证前后经句柄复查取消信号。
     * @param baseline 当前巡检报告
     * @param remainingBudgetMs 剩余时间预算
     * @param selectedAgents 选中能力域标识集合，可为空表示全量
     * @param handle 取消句柄，为空实现表示不接收取消信号
     * @return 采集结果，按证据 ID 稳定排序
     */
    public List<Collected> collectAll(InspectionReport baseline, long remainingBudgetMs,
                                     java.util.Set<String> selectedAgents,
                                     CancellationHandle handle) {
        CancellationHandle cancellation = handle == null ? CancellationHandle.NONE : handle;
        AtomicInteger ids = new AtomicInteger(1);
        long endMs = baseline.completedAt();
        long startMs = endMs - 600_000;
        String serviceId = baseline.serviceId();
        List<Task> tasks = new ArrayList<>();
        for (String sourceId : boundSources(serviceId)) {
            tasks.add(new Task("SQL_ANALYST", "SQL_ANALYZE", sourceId,
                    () -> sqlAnalyzer.analyze(serviceId, sourceId, startMs, endMs)));
        }
        for (String sourceId : boundSources(serviceId)) {
            tasks.add(new Task("LOG_ANALYST", "LOGS", sourceId,
                    () -> logService.read(serviceId, sourceId, startMs, endMs, 100)));
        }
        for (String metric : METRICS) {
            tasks.add(new Task("METRIC_ANALYST", "METRIC_WINDOW", metric,
                    () -> windows.compare(serviceId, metric, 5, endMs)));
        }
        for (String probeId : boundProbes(serviceId)) {
            tasks.add(new Task("PROBE_ANALYST", "BUSINESS_PROBE", probeId,
                    () -> probes.check(serviceId, probeId)));
        }
        if (selectedAgents != null && !selectedAgents.isEmpty()) {
            tasks.removeIf(task -> !selectedAgents.contains(task.agent()));
        }
        List<Collected> results = new ArrayList<>();
        if (tasks.isEmpty() || cancellation.isCancelRequested()) {
            return results;
        }
        // 取证在虚拟线程并行扇出，提交线程先捕获租户 / 部门 / 用户上下文，子线程恢复后再做鉴权与采集，
        // 避免 ThreadLocal 上下文跨线程丢失导致可见性校验误判为无身份。
        RbacContextSnapshot snapshot = RbacContextSnapshot.capture();
        long waitMs = Math.max(1, Math.min(remainingBudgetMs, 120_000));
        try {
            List<CompletableFuture<Collected>> futures = tasks.stream()
                    .map(task -> CompletableFuture.supplyAsync(
                            withContext(snapshot, () -> collectWithPermit(task, ids, cancellation)),
                            forensicExecutor))
                    .toList();
            boolean canceled = cancellation.isCancelRequested();
            if (!canceled) {
                CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                        .get(waitMs, TimeUnit.MILLISECONDS);
            }
            futures.forEach(future -> {
                if (future.isDone()) {
                    results.add(future.join());
                }
            });
        } catch (TimeoutException timeout) {
            log.warn("并行取证达到等待上限，仅保留已完成专家结果");
            appendMissing(tasks, results, ids, cancellation);
        } catch (Exception failure) {
            log.warn("并行取证失败：{}", failure.getClass().getSimpleName());
            appendMissing(tasks, results, ids, cancellation);
        }
        results.sort(Comparator.comparing(item -> item.evidence().id()));
        return results;
    }

    /**
     * 超时或失败后补齐未完成专家为不可用证据；已完成的按 agent+argument 去重保留。
     */
    private void appendMissing(List<Task> tasks, List<Collected> results, AtomicInteger ids,
                               CancellationHandle cancellation) {
        for (Task task : tasks) {
            boolean present = results.stream()
                    .anyMatch(item -> item.agent().equals(task.agent()) && item.argument().equals(task.argument()));
            if (!present) {
                results.add(cancellation.isCancelRequested()
                        ? unavailable(task, ids, "CANCELED") : collect(task, ids, cancellation));
            }
        }
    }

    /**
     * 当前可参与取证的专家名。
     * @return 专家标识列表
     */
    public List<String> agentNames() {
        return List.of("SQL_ANALYST", "LOG_ANALYST", "METRIC_ANALYST", "PROBE_ANALYST");
    }

    /**
     * 在恢复的身份上下文里执行取证 Supplier。虚拟线程不继承 ThreadLocal，提交时捕获的快照
     * 在子线程还原，保证可见性校验拿到租户 / 部门 / 用户身份。
     * @param snapshot 提交线程捕获的上下文快照
     * @param supplier 取证动作
     * @param <T> 返回类型
     * @return 取证结果
     */
    private <T> Supplier<T> withContext(RbacContextSnapshot snapshot, Supplier<T> supplier) {
        return () -> {
            try {
                return snapshot.call(supplier::get);
            } catch (Exception failure) {
                if (failure instanceof RuntimeException runtime) {
                    throw runtime;
                }
                throw new IllegalStateException(failure);
            }
        };
    }

    /**
     * 获取并发许可后采集；许可获取被中断时记为缺口证据，不抛出中断终止其他专家。
     * @param task 取证任务
     * @param ids 证据 ID 计数器
     * @param cancellation 取消句柄
     * @return 采集结果
     */
    private Collected collectWithPermit(Task task, AtomicInteger ids, CancellationHandle cancellation) {
        try {
            parallelism.acquire();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return unavailable(task, ids, "INTERRUPTED");
        }
        try {
            return collect(task, ids, cancellation);
        } finally {
            parallelism.release();
        }
    }

    /**
     * 统一采集包装：异常转为失败证据，证据 ID 由计数器唯一分配；取消命中记 CANCELED 缺口。
     */
    private Collected collect(Task task, AtomicInteger ids, CancellationHandle cancellation) {
        if (cancellation.isCancelRequested()) {
            return unavailable(task, ids, "CANCELED");
        }
        String evidenceId = "e" + ids.getAndIncrement();
        long collectedAt = System.currentTimeMillis();
        try {
            Object result = task.work().get();
            return new Collected(task.agent(), task.action(), task.argument(), false,
                    buildEvidence(evidenceId, task.action(), task.agent(), collectedAt, result));
        } catch (Exception failure) {
            log.warn("取证任务执行失败，记为缺口证据：agent={} action={} 异常={}",
                    task.agent(), task.action(), failure.getClass().getSimpleName());
            return unavailable(task, ids, "TOOL_EXECUTION_FAILED");
        }
    }

    /**
     * 构造不可用缺口证据；reason 记入证据载荷，供前端与人工排查识别。
     */
    private Collected unavailable(Task task, AtomicInteger ids, String reason) {
        String evidenceId = "e" + ids.getAndIncrement();
        long collectedAt = System.currentTimeMillis();
        Map<String, Object> payload = Map.of("status", "UNAVAILABLE", "reason", reason);
        return new Collected(task.agent(), task.action(), task.argument(), true,
                new TroubleshootReport.Evidence(evidenceId, task.action(), task.agent(), collectedAt,
                        mapper.valueToTree(payload), ObservationStatus.UNAVAILABLE.name(), reason, null));
    }

    /**
     * 组装步骤级证据：按载荷归一采集观察状态，健康结论原样透传。
     *
     * @param id 证据 ID
     * @param type 动作类型
     * @param agent 采集专家
     * @param collectedAt 采集完成时间
     * @param payload 取证载荷
     * @return 报告证据
     */
    private TroubleshootReport.Evidence buildEvidence(String id, String type, String agent, long collectedAt,
                                                      Object payload) {
        var observation = ObservationClassifier.classify(payload);
        String reason = observation == ObservationStatus.UNAVAILABLE ? readReason(payload) : null;
        return new TroubleshootReport.Evidence(id, type, agent, collectedAt, mapper.valueToTree(payload),
                observation.name(), reason, ObservationClassifier.healthStatus(payload));
    }

    /**
     * 从载荷读取失败原因码；非 Map/JsonNode 载荷返回空。
     *
     * @param payload 取证载荷
     * @return 原因码，可为空
     */
    private String readReason(Object payload) {
        if (payload instanceof Map<?, ?> map) {
            Object reason = map.get("reason");
            return reason == null ? null : String.valueOf(reason);
        }
        if (payload instanceof com.fasterxml.jackson.databind.JsonNode node) {
            var reason = node.get("reason");
            return reason == null || reason.isNull() ? null : reason.asText();
        }
        return null;
    }

    /**
     * 服务绑定的日志源标识。
     */
    private List<String> boundSources(String serviceId) {
        return logProperties.getSources().entrySet().stream()
                .filter(item -> serviceId.equals(item.getValue().getServiceId()))
                .map(Map.Entry::getKey).sorted().toList();
    }

    /**
     * 服务绑定的业务探针标识。
     */
    private List<String> boundProbes(String serviceId) {
        return probeProperties.getProbes().entrySet().stream()
                .filter(item -> serviceId.equals(item.getValue().getServiceId()))
                .map(Map.Entry::getKey).sorted().toList();
    }
}
