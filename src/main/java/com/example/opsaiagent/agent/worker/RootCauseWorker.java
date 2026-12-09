package com.example.opsaiagent.agent.worker;

import com.example.opsaiagent.agent.core.AgentContext;
import com.example.opsaiagent.agent.core.AgentError;
import com.example.opsaiagent.agent.core.AgentEvidence;
import com.example.opsaiagent.agent.core.AgentOutcome;
import com.example.opsaiagent.agent.core.OpsWorker;
import com.example.opsaiagent.automation.troubleshoot.RootCauseAgent;
import com.example.opsaiagent.automation.troubleshoot.RootCauseDecision;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 根因综合 Worker：只依据上下文提供的证据归纳，不产生新取证动作。
 * 模型输出由服务端校验结构与证据引用后才采纳；可脱离编排独立调用。
 */
@Component
@RequiredArgsConstructor
public class RootCauseWorker implements OpsWorker {

    /** 能力域标识。 */
    public static final String WORKER_ID = "ROOT_CAUSE";

    private static final Set<String> LOCATIONS = Set.of("SQL", "LOG", "METRIC", "PROBE", "RESOURCE", "UNKNOWN");
    private static final Set<String> CONFIDENCES = Set.of("HIGH", "MEDIUM", "LOW", "INSUFFICIENT");
    private static final Set<String> RECOMMENDATIONS = Set.of("NONE", "MANUAL_INVESTIGATE", "ROLLBACK",
            "REDEPLOY", "SCALE_UP", "CONFIG_FIX", "SQL_OPTIMIZE");
    private static final int MAX_CONTEXT_CHARS = 150_000;

    private final RootCauseAgent agent;
    private final ObjectMapper mapper;

    @Override
    public String workerId() {
        return WORKER_ID;
    }

    @Override
    @SuppressWarnings("unchecked")
    public AgentOutcome execute(AgentContext context) {
        List<AgentEvidence> evidence = context.fact("evidence") instanceof List<?> list
                ? (List<AgentEvidence>) list : new ArrayList<>();
        Object baseline = context.fact("baseline");
        String contextJson;
        try {
            contextJson = mapper.writeValueAsString(Map.of("baseline", baseline, "evidence", evidence,
                    "availableAgents", List.of(SqlLogWorker.WORKER_ID, LogAnalystWorker.WORKER_ID,
                            MetricAnalystWorker.WORKER_ID, ProbeAnalystWorker.WORKER_ID)));
        } catch (Exception failure) {
            return AgentOutcome.needsManual(evidence, "上下文证据序列化失败，转人工排查");
        }
        if (contextJson.length() > MAX_CONTEXT_CHARS) {
            return AgentOutcome.needsManual(evidence, "上下文超出预算，转人工排查");
        }
        RootCauseDecision decision;
        try {
            decision = agent.decide(contextJson);
        } catch (Exception failure) {
            return AgentOutcome.failed(evidence, AgentError.modelUnavailable(failure.getClass().getSimpleName()));
        }
        if (!valid(decision)) {
            return AgentOutcome.needsManual(evidence, "模型根因输出未满足结构约束，转人工排查");
        }
        List<String> refs = Arrays.stream(decision.evidenceIds().split(",")).map(String::strip)
                .filter(value -> !value.isBlank()).distinct().toList();
        List<String> known = evidence.stream().map(AgentEvidence::id).toList();
        if (refs.isEmpty() || !known.containsAll(refs)) {
            return AgentOutcome.needsManual(evidence, "根因结论引用了不存在的证据，转人工排查");
        }
        return AgentOutcome.succeeded(evidence, decision.rootCause());
    }

    /**
     * 校验模型输出结构；超长或未知枚举一律不采纳。
     *
     * @param decision 模型输出
     * @return 是否符合结构约束
     */
    private boolean valid(RootCauseDecision decision) {
        return decision != null && decision.rootCause() != null && !decision.rootCause().isBlank()
                && decision.rootCause().length() <= 4000
                && LOCATIONS.contains(decision.locationType())
                && CONFIDENCES.contains(decision.confidence())
                && RECOMMENDATIONS.contains(decision.recommendation())
                && decision.evidenceIds() != null && decision.evidenceIds().length() <= 512
                && decision.recommendationSummary() != null && decision.recommendationSummary().length() <= 2000
                && decision.limitations() != null && decision.limitations().length() <= 4000
                && (decision.locationCode() == null || decision.locationCode().length() <= 256);
    }
}
