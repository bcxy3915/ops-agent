package com.example.opsaiagent.automation.diagnosis;

import com.example.opsaiagent.agent.core.AgentContext;
import com.example.opsaiagent.agent.core.ObservationClassifier;
import com.example.opsaiagent.agent.core.ObservationStatus;
import com.example.opsaiagent.agent.supervisor.SupervisorRouter;
import com.example.opsaiagent.automation.service.PriorEvidence;
import com.example.opsaiagent.inspection.dto.InspectionReport;
import com.example.opsaiagent.runtime.core.CancellationHandle;
import com.example.opsaiagent.runtime.core.TaskLeaseRenewal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

/**
 * 显式有界 ReAct 循环：模型决定下一项，服务端授权执行，再将真实反馈交给模型。
 *
 * 循环边界归位：多步取证的观察—假设—验证决策只存在于本诊断链路；排障综合由综合 Worker
 * 依据汇聚证据单次归纳，Supervisor 只做单跳选路，不在本链路内做循环决策。
 */
@Service
public class DiagnosisLoop {
    private static final Logger log = LoggerFactory.getLogger(DiagnosisLoop.class);

    /** 总控能力域标识到诊断工具动作的映射；未映射能力域（如 SQL_ANALYST）不在诊断目录开放。 */
    private static final Map<String, String> WORKER_TO_ACTION = Map.of(
            "METRIC_ANALYST", "METRIC_WINDOW",
            "LOG_ANALYST", "LOGS",
            "PROBE_ANALYST", "BUSINESS_PROBE");

    private final DiagnosisAgent agent;
    private final DiagnosisToolGateway tools;
    private final ObjectMapper mapper;
    private final LongSupplier clock;
    private final SupervisorRouter supervisorRouter;

    @Value("${ops-agent.inspection.diagnosis.max-rounds:8}")
    private int maxRounds = 8;
    @Value("${ops-agent.inspection.diagnosis.timeout-seconds:120}")
    private int timeoutSeconds = 120;
    private static final int MAX_CONTEXT_CHARS = 100_000;

    /**
     * 使用总控路由与单调时钟创建循环。
     *
     * @param agent 诊断决策代理
     * @param tools 受控工具网关
     * @param mapper JSON 映射器
     * @param supervisorRouter 总控选路路由，可为空表示不做能力域过滤、保留全量目录
     */
    @Autowired
    public DiagnosisLoop(DiagnosisAgent agent, DiagnosisToolGateway tools, ObjectMapper mapper,
                         SupervisorRouter supervisorRouter) {
        this(agent, tools, mapper, supervisorRouter, System::nanoTime);
    }

    /**
     * 兼容旧构造：无总控路由，降级全量目录。
     *
     * @param agent 决策代理
     * @param tools 工具网关
     * @param mapper JSON 映射器
     * @param clock 单调纳秒时钟
     */
    DiagnosisLoop(DiagnosisAgent agent, DiagnosisToolGateway tools, ObjectMapper mapper, LongSupplier clock) {
        this(agent, tools, mapper, null, clock);
    }

    /**
     * 注入路由与时钟用于确定性测试。
     *
     * @param agent 决策代理
     * @param tools 工具网关
     * @param mapper JSON 映射器
     * @param supervisorRouter 总控路由，可为空
     * @param clock 单调纳秒时钟
     */
    DiagnosisLoop(DiagnosisAgent agent, DiagnosisToolGateway tools, ObjectMapper mapper,
                  SupervisorRouter supervisorRouter, LongSupplier clock) {
        this.agent = agent;
        this.tools = tools;
        this.mapper = mapper;
        this.supervisorRouter = supervisorRouter;
        this.clock = clock;
    }

    /**
     * 从真实巡检快照开始有界取证，不正常时也不能开放写动作。
     *
     * @param baseline 当前实际巡检报告
     * @return 诊断报告与步骤证据；预算耗尽或非法决策转人工
     */
    public AutonomousDiagnosisReport run(InspectionReport baseline) {
        return run(baseline, null, List.of(), CancellationHandle.NONE);
    }

    /**
     * 从真实巡检快照开始有界取证，编排间隙经回调续期任务租约。
     *
     * @param baseline 当前实际巡检报告
     * @param renewal 租约续期回调，可为空表示不续期
     * @return 诊断报告与步骤证据；预算耗尽、租约丢失或非法决策转人工
     */
    public AutonomousDiagnosisReport run(InspectionReport baseline, TaskLeaseRenewal renewal) {
        return run(baseline, renewal, List.of(), CancellationHandle.NONE);
    }

    /**
     * 从真实巡检快照开始有界取证，编排间隙续期租约，并参考同服务前序结论证据。
     *
     * @param baseline 当前实际巡检报告
     * @param renewal 租约续期回调，可为空表示不续期
     * @param priorEvidence 同服务近序任务结论证据
     * @return 诊断报告与步骤证据；预算耗尽、租约丢失或非法决策转人工
     */
    public AutonomousDiagnosisReport run(InspectionReport baseline, TaskLeaseRenewal renewal,
                                         List<PriorEvidence> priorEvidence) {
        return run(baseline, renewal, priorEvidence, CancellationHandle.NONE);
    }

    /**
     * 从真实巡检快照开始有界取证；编排间隙复查取消信号，命中即停止后续动作并转人工。
     *
     * @param baseline 当前实际巡检报告
     * @param renewal 租约续期回调，可为空表示不续期
     * @param priorEvidence 同服务近序任务结论证据
     * @param handle 取消句柄，为空实现表示不接收取消信号
     * @return 诊断报告与步骤证据；预算耗尽、租约丢失、取消或非法决策转人工
     */
    public AutonomousDiagnosisReport run(InspectionReport baseline, TaskLeaseRenewal renewal,
                                         List<PriorEvidence> priorEvidence, CancellationHandle handle) {
        CancellationHandle cancellation = handle == null ? CancellationHandle.NONE : handle;
        long deadline = clock.getAsLong() + Math.clamp(timeoutSeconds, 1, 300) * 1_000_000_000L;
        List<AutonomousDiagnosisReport.Evidence> evidence = new ArrayList<>();
        List<AutonomousDiagnosisReport.Step> steps = new ArrayList<>();
        evidence.add(new AutonomousDiagnosisReport.Evidence("e0", "INSPECTION_REPORT",
                baseline.completedAt(), mapper.valueToTree(baseline),
                ObservationStatus.AVAILABLE.name(), null, baseline.status()));
        if ("HEALTHY".equals(baseline.status())) {
            return new AutonomousDiagnosisReport("COMPLETED", "NO_ANOMALY", "本次巡检未发现规则异常",
                    "仅覆盖已配置的巡检项目", List.of("e0"), List.of(), List.copyOf(evidence));
        }
        Set<String> selectedActions = selectActions(baseline);
        var catalog = filteredCatalog(baseline.serviceId(), selectedActions);
        HashSet<String> executed = new HashSet<>();
        for (int round = 0; round < Math.clamp(maxRounds, 1, 8); round++) {
            if (renewal != null && !renewal.renew()) {
                return stop("LEASE_LOST", steps, evidence);
            }
            if (cancellation.isCancelRequested()) {
                return stop("CANCELED", steps, evidence);
            }
            if (clock.getAsLong() >= deadline) return stop("TIME_BUDGET_EXHAUSTED", steps, evidence);
            String context;
            try {
                context = mapper.writeValueAsString(Map.of("catalog", catalog, "evidence", evidence,
                        "remainingRounds", Math.clamp(maxRounds, 1, 8) - round,
                        "priorEvidence", priorEvidence));
            } catch (Exception failure) {
                return stop("CONTEXT_INVALID", steps, evidence);
            }
            if (context.length() > MAX_CONTEXT_CHARS) return stop("CONTEXT_BUDGET_EXHAUSTED", steps, evidence);
            DiagnosisDecision decision;
            try {
                decision = agent.decide(context);
            } catch (Exception failure) {
                return stop("MODEL_UNAVAILABLE", steps, evidence);
            }
            if (clock.getAsLong() >= deadline) return stop("TIME_BUDGET_EXHAUSTED", steps, evidence);
            if (!valid(decision)) return stop("INVALID_DECISION", steps, evidence);
            if ("FINISH".equals(decision.action())) {
                List<String> refs = Arrays.stream(decision.evidenceIds().split(",")).map(String::strip)
                        .filter(value -> !value.isBlank()).distinct().toList();
                var known = evidence.stream().map(AutonomousDiagnosisReport.Evidence::id).toList();
                if (refs.isEmpty() || !known.containsAll(refs)) return stop("INVALID_EVIDENCE_REFERENCE", steps, evidence);
                return new AutonomousDiagnosisReport("COMPLETED", "AGENT_FINISHED", decision.summary(),
                        decision.limitations(), refs, List.copyOf(steps), List.copyOf(evidence));
            }
            String action = decision.action();
            String argument = decision.argument();
            if (!catalog.getOrDefault(action, List.of()).contains(argument)) return stop("TOOL_NOT_ALLOWED", steps, evidence);
            if (!executed.add(action + ":" + argument)) return stop("NO_NEW_EVIDENCE", steps, evidence);
            Object result;
            String status = "SUCCEEDED";
            try {
                result = tools.execute(baseline.serviceId(), action, argument, baseline.completedAt());
            } catch (Exception failure) {
                result = Map.of("status", "UNAVAILABLE", "reason", "TOOL_EXECUTION_FAILED");
                status = "FAILED";
            }
            String id = "e" + evidence.size();
            evidence.add(buildEvidence(id, action, System.currentTimeMillis(), result));
            steps.add(new AutonomousDiagnosisReport.Step(steps.size() + 2, action, argument, id, status));
            if (clock.getAsLong() >= deadline) return stop("TIME_BUDGET_EXHAUSTED", steps, evidence);
        }
        return stop("ROUND_BUDGET_EXHAUSTED", steps, evidence);
    }

    /**
     * 由总控按基线事实选相关能力域，映射为诊断目录动作；总控不可用或选路异常时返回空集合，保留全量目录。
     *
     * @param baseline 当前巡检报告
     * @return 选中动作集合；空集合或 null 表示全量目录
     */
    private Set<String> selectActions(InspectionReport baseline) {
        if (supervisorRouter == null) {
            return null;
        }
        try {
            AgentContext context = new AgentContext(baseline.serviceId(), null, null, null,
                    baseline.startedAt(), baseline.completedAt(), null, Map.of("baseline", baseline));
            Set<String> actions = supervisorRouter.selectForensicWorkers(context).stream()
                    .map(WORKER_TO_ACTION::get)
                    .filter(action -> action != null)
                    .collect(Collectors.toSet());
            return actions.isEmpty() ? null : actions;
        } catch (Exception failure) {
            log.warn("总控选路失败，诊断保留全量目录: {}", failure.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * 按选中动作过滤工具目录；选中集合为空时返回完整目录。
     *
     * @param serviceId 已授权服务 ID
     * @param selectedActions 选中动作集合，可为空表示全量
     * @return 过滤后的动作参数目录
     */
    private Map<String, List<String>> filteredCatalog(String serviceId, Set<String> selectedActions) {
        Map<String, List<String>> catalog = tools.catalog(serviceId);
        if (selectedActions == null || selectedActions.isEmpty()) {
            return catalog;
        }
        return catalog.entrySet().stream()
                .filter(entry -> selectedActions.contains(entry.getKey()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /**
     * 限制模型输出长度并要求最终引用字段存在。
     *
     * @param decision 模型输出
     * @return 是否符合最小结构约束
     */
    private boolean valid(DiagnosisDecision decision) {
        return decision != null && decision.action() != null && decision.argument() != null
                && decision.summary() != null && !decision.summary().isBlank() && decision.summary().length() <= 4000
                && decision.argument().length() <= 128 && decision.evidenceIds() != null
                && decision.evidenceIds().length() <= 512 && decision.limitations() != null
                && decision.limitations().length() <= 4000;
    }

    /**
     * 保留已有真实证据并明确要求人工处理，不编造最终根因。
     *
     * @param reason 停止原因
     * @param steps 已执行步骤
     * @param evidence 已取得证据
     * @return 需人工处理的报告
     */
    private AutonomousDiagnosisReport stop(String reason, List<AutonomousDiagnosisReport.Step> steps,
                                            List<AutonomousDiagnosisReport.Evidence> evidence) {
        return new AutonomousDiagnosisReport("NEEDS_MANUAL", reason, "自动诊断未完成，请依据已采集证据继续排查",
                "未形成可验证的完整结论", List.of(), List.copyOf(steps), List.copyOf(evidence));
    }

    /**
     * 组装步骤级证据：按载荷归一采集观察状态，不可用时保留原因码，健康结论原样透传。
     *
     * @param id 证据 ID
     * @param type 工具来源
     * @param collectedAt 采集完成时间
     * @param payload 取证载荷
     * @return 报告证据
     */
    private AutonomousDiagnosisReport.Evidence buildEvidence(String id, String type, long collectedAt,
                                                             Object payload) {
        JsonNode tree = mapper.valueToTree(payload);
        ObservationStatus observation = ObservationClassifier.classify(payload);
        String reason = readReason(payload);
        String health = ObservationClassifier.healthStatus(payload);
        return new AutonomousDiagnosisReport.Evidence(id, type, collectedAt, tree, observation.name(),
                observation == ObservationStatus.UNAVAILABLE ? reason : null, health);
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
        if (payload instanceof JsonNode node) {
            JsonNode reason = node.get("reason");
            return reason == null || reason.isNull() ? null : reason.asText();
        }
        return null;
    }
}
