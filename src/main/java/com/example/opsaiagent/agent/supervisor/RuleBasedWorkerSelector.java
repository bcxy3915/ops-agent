package com.example.opsaiagent.agent.supervisor;

import com.example.opsaiagent.agent.worker.LogAnalystWorker;
import com.example.opsaiagent.agent.worker.MetricAnalystWorker;
import com.example.opsaiagent.agent.worker.ProbeAnalystWorker;
import com.example.opsaiagent.agent.worker.SqlLogWorker;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 规则化能力域选路：模型不可用时的中间档兜底。
 *
 * 依据基线线索（异常事实、观测指标名、服务名）中的关键词匹配能力域，不调用模型、不编造结论。
 * 规则命中为空时由上层回退全量并行；关键词映射只做粗粒度归并，细粒度判断仍以模型选路为准。
 */
@Component
public class RuleBasedWorkerSelector {

    /** 关键词到能力域 Worker 标识的映射，命中即归并，顺序稳定。 */
    private static final Map<String, List<String>> KEYWORD_PATTERNS = new LinkedHashMap<>();

    static {
        KEYWORD_PATTERNS.put(SqlLogWorker.WORKER_ID, List.of(
                "sql", "jdbc", "hikaricp", "connection pool", "slow sql", "deadlock",
                "数据库", "慢sql", "连接池"));
        KEYWORD_PATTERNS.put(LogAnalystWorker.WORKER_ID, List.of(
                "log", "error", "exception", "timeout", "warn", "fail", "超时", "失败", "堆栈", "异常"));
        KEYWORD_PATTERNS.put(MetricAnalystWorker.WORKER_ID, List.of(
                "cpu", "memory", "heap", "thread", "connections", "pending", "active", "max",
                "process.", "jvm", "metric", "指标"));
        KEYWORD_PATTERNS.put(ProbeAnalystWorker.WORKER_ID, List.of(
                "probe", "探针", "探测", "business probe", "响应"));
    }

    /**
     * 按基线线索规则选路。
     *
     * @param baseline 基线对象，可为 InspectionReport 或 Map，为空时返回空
     * @param registered 已注册可用 Worker 标识
     * @return 命中且已注册的 Worker 标识列表；未命中返回空列表
     */
    public List<String> select(Object baseline, List<String> registered) {
        String text = extractText(baseline);
        if (text.isBlank()) {
            return List.of();
        }
        String lower = text.toLowerCase();
        List<String> selected = new ArrayList<>();
        Set<String> registeredSet = Set.copyOf(registered);
        KEYWORD_PATTERNS.forEach((workerId, keywords) -> {
            boolean hit = keywords.stream().anyMatch(lower::contains);
            if (hit && registeredSet.contains(workerId)) {
                selected.add(workerId);
            }
        });
        return selected;
    }

    /**
     * 从基线对象抽取可用于关键词匹配的文本线索，兼容 record 与 Map 两种载体。
     *
     * @param baseline 基线对象
     * @return 拼接后的小写无关文本
     */
    @SuppressWarnings("unchecked")
    private String extractText(Object baseline) {
        if (baseline == null) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        if (baseline instanceof Map<?, ?> map) {
            addIfPresent(parts, map.get("serviceName"));
            addIfPresent(parts, map.get("serviceId"));
            Object findings = map.get("findings");
            if (findings instanceof List<?> findingList) {
                findingList.forEach(item -> addIfPresent(parts, item));
            }
            Object observations = map.get("observations");
            if (observations instanceof List<?> observationList) {
                observationList.forEach(item -> {
                    if (item instanceof Map<?, ?> obs) {
                        addIfPresent(parts, obs.get("name"));
                    } else {
                        addIfPresent(parts, item);
                    }
                });
            }
        } else {
            addIfPresent(parts, readProperty(baseline, "serviceName"));
            addIfPresent(parts, readProperty(baseline, "serviceId"));
            Object findings = readProperty(baseline, "findings");
            if (findings instanceof List<?> findingList) {
                findingList.forEach(item -> addIfPresent(parts, item));
            }
            Object observations = readProperty(baseline, "observations");
            if (observations instanceof List<?> observationList) {
                observationList.forEach(item -> {
                    if (item instanceof Map<?, ?> obs) {
                        addIfPresent(parts, obs.get("name"));
                    } else {
                        parts.add(String.valueOf(item));
                    }
                });
            }
        }
        return String.join(" ", parts);
    }

    private void addIfPresent(List<String> parts, Object value) {
        if (value != null) {
            parts.add(String.valueOf(value));
        }
    }

    private Object readProperty(Object target, String name) {
        try {
            var method = target.getClass().getMethod(name);
            return method.invoke(target);
        } catch (Exception ignored) {
            return null;
        }
    }
}
