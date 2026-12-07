package com.example.opsaiagent.automation.troubleshoot;

import com.example.opsaiagent.inspection.config.BusinessProbeProperties;
import com.example.opsaiagent.inspection.config.InspectionLogProperties;
import com.example.opsaiagent.inspection.dto.InspectionReport;
import com.example.opsaiagent.inspection.service.BusinessProbeService;
import com.example.opsaiagent.inspection.service.InspectionLogService;
import com.example.opsaiagent.inspection.service.InspectionMetricWindowService;
import com.example.opsaiagent.inspection.service.SqlLogAnalyzer;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/** 并行取证采集：四类只读专家并行执行，失败记录为缺口证据而不是中断排障。 */
@Service
@RequiredArgsConstructor
public class EvidenceCollector {
    private static final Logger log = LoggerFactory.getLogger(EvidenceCollector.class);
    private static final List<String> METRICS = List.of("process.cpu.usage", "hikaricp.connections.active",
            "hikaricp.connections.max", "hikaricp.connections.pending");
    private final SqlLogAnalyzer sqlAnalyzer;
    private final InspectionLogService logService;
    private final InspectionMetricWindowService windows;
    private final BusinessProbeService probes;
    private final InspectionLogProperties logProperties;
    private final BusinessProbeProperties probeProperties;
    private final ObjectMapper mapper;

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
        List<Collected> results = new ArrayList<>();
        if (tasks.isEmpty()) return results;
        long waitMs = Math.max(1, Math.min(remainingBudgetMs, 120_000));
        ExecutorService executor = Executors.newFixedThreadPool(Math.min(tasks.size(), 8),
                Thread.ofVirtual().factory());
        try {
            List<CompletableFuture<Collected>> futures = tasks.stream()
                    .map(task -> CompletableFuture.supplyAsync(() -> collect(task, ids), executor))
                    .toList();
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                    .get(waitMs, TimeUnit.MILLISECONDS);
            futures.forEach(future -> results.add(future.join()));
        } catch (TimeoutException timeout) {
            log.warn("并行取证达到等待上限，仅保留已完成专家结果");
            appendMissing(tasks, results, ids);
        } catch (Exception failure) {
            log.warn("并行取证失败：{}", failure.getClass().getSimpleName());
            appendMissing(tasks, results, ids);
        } finally {
            executor.shutdownNow();
        }
        results.sort(Comparator.comparing(item -> item.evidence().id()));
        return results;
    }

    /**
     * 超时或失败后补齐未完成专家为不可用证据；已完成的按 agent+argument 去重保留。
     */
    private void appendMissing(List<Task> tasks, List<Collected> results, AtomicInteger ids) {
        for (Task task : tasks) {
            boolean present = results.stream()
                    .anyMatch(item -> item.agent().equals(task.agent()) && item.argument().equals(task.argument()));
            if (!present) {
                results.add(collect(task, ids));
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
     * 统一采集包装：异常转为失败证据，证据 ID 由计数器唯一分配。
     */
    private Collected collect(Task task, AtomicInteger ids) {
        String evidenceId = "e" + ids.getAndIncrement();
        long collectedAt = System.currentTimeMillis();
        try {
            Object result = task.work().get();
            return new Collected(task.agent(), task.action(), task.argument(), false,
                    new TroubleshootReport.Evidence(evidenceId, task.action(), task.agent(), collectedAt,
                            mapper.valueToTree(result)));
        } catch (Exception failure) {
            return new Collected(task.agent(), task.action(), task.argument(), true,
                    new TroubleshootReport.Evidence(evidenceId, task.action(), task.agent(), collectedAt,
                            mapper.valueToTree(Map.of("status", "UNAVAILABLE",
                                    "reason", "TOOL_EXECUTION_FAILED"))));
        }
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
