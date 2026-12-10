package com.example.opsaiagent.automation.troubleshoot;

import com.example.opsaiagent.agent.core.AgentContext;
import com.example.opsaiagent.agent.core.ObservationStatus;
import com.example.opsaiagent.agent.supervisor.SupervisorRouter;
import com.example.opsaiagent.automation.service.PriorEvidence;
import com.example.opsaiagent.inspection.dto.InspectionReport;
import com.example.opsaiagent.runtime.core.CancellationHandle;
import com.example.opsaiagent.runtime.core.TaskLeaseRenewal;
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

/** 排障编排器：总控选路 → 并行只读取证 → 根因综合，全程无写动作，结论必须引用真实证据。
 *  综合结论由根因 Worker 依据汇聚证据单次归纳，不在本链路内做观察—假设—验证的 ReAct 循环；
 *  多步取证的 ReAct 决策归诊断链路 DiagnosisLoop。 */
@Service
public class TroubleshootOrchestrator {
    private static final Logger log = LoggerFactory.getLogger(TroubleshootOrchestrator.class);
    private final RootCauseAgent agent;
    private final ObjectMapper mapper;
    private final LongSupplier clock;
    private final EvidenceCollector collector;
    private final SupervisorRouter supervisorRouter;
    @Value("${ops-agent.inspection.troubleshoot.timeout-seconds:180}")
    private int timeoutSeconds = 180;
    private static final int MAX_CONTEXT_CHARS = 150_000;
    private static final Set<String> LOCATIONS = Set.of("SQL", "LOG", "METRIC", "PROBE", "RESOURCE", "UNKNOWN");
    private static final Set<String> CONFIDENCES = Set.of("HIGH", "MEDIUM", "LOW", "INSUFFICIENT");
    private static final Set<String> RECOMMENDATIONS = Set.of("NONE", "MANUAL_INVESTIGATE", "ROLLBACK",
            "REDEPLOY", "SCALE_UP", "CONFIG_FIX", "SQL_OPTIMIZE");

    /**
     * 使用单调时钟创建编排器。
     * @param agent 根因综合代理
     * @param mapper JSON 映射器
     * @param collector 取证采集器
     * @param supervisorRouter 总控选路路由，可为空表示降级为全量取证
     */
    @Autowired
    public TroubleshootOrchestrator(RootCauseAgent agent, ObjectMapper mapper, EvidenceCollector collector,
                                    SupervisorRouter supervisorRouter) {
        this(agent, mapper, collector, supervisorRouter, System::nanoTime);
    }

    /**
     * 注入时钟用于确定性测试。
     * @param agent 根因代理
     * @param mapper JSON 映射器
     * @param collector 采集器
     * @param supervisorRouter 总控选路路由，可为空表示降级为全量取证
     * @param clock 单调纳秒时钟
     */
    TroubleshootOrchestrator(RootCauseAgent agent, ObjectMapper mapper, EvidenceCollector collector,
                             SupervisorRouter supervisorRouter, LongSupplier clock) {
        this.agent = agent;
        this.mapper = mapper;
        this.collector = collector;
        this.supervisorRouter = supervisorRouter;
        this.clock = clock;
    }

    /**
     * 执行完整排障：基线巡检 → 并行专家取证 → 根因综合 → 校验采纳。
     *
     * @param baseline 当前实际巡检报告
     * @return 根因报告与全部证据
     */
    public TroubleshootReport run(InspectionReport baseline) {
        return run(baseline, null, List.of(), CancellationHandle.NONE);
    }

    /**
     * 执行完整排障：基线巡检 → 并行专家取证 → 根因综合 → 校验采纳，编排间隙经回调续期租约。
     *
     * @param baseline 当前实际巡检报告
     * @param renewal 租约续期回调，可为空表示不续期
     * @return 根因报告与全部证据
     */
    public TroubleshootReport run(InspectionReport baseline, TaskLeaseRenewal renewal) {
        return run(baseline, renewal, List.of(), CancellationHandle.NONE);
    }

    /**
     * 执行完整排障：基线巡检 → 并行专家取证 → 根因综合 → 校验采纳，参考同服务前序结论证据。
     *
     * @param baseline 当前实际巡检报告
     * @param renewal 租约续期回调，可为空表示不续期
     * @param priorEvidence 同服务近序任务结论证据
     * @return 根因报告与全部证据
     */
    public TroubleshootReport run(InspectionReport baseline, TaskLeaseRenewal renewal,
                                  List<PriorEvidence> priorEvidence) {
        return run(baseline, renewal, priorEvidence, CancellationHandle.NONE);
    }

    /**
     * 执行完整排障：基线巡检 → 并行专家取证 → 根因综合 → 校验采纳；编排间隙复查取消信号。
     *
     * @param baseline 当前实际巡检报告
     * @param renewal 租约续期回调，可为空表示不续期
     * @param priorEvidence 同服务近序任务结论证据
     * @param handle 取消句柄，为空实现表示不接收取消信号
     * @return 根因报告与全部证据
     */
    public TroubleshootReport run(InspectionReport baseline, TaskLeaseRenewal renewal,
                                  List<PriorEvidence> priorEvidence, CancellationHandle handle) {
        CancellationHandle cancellation = handle == null ? CancellationHandle.NONE : handle;
        long deadline = clock.getAsLong() + Math.clamp(timeoutSeconds, 10, 600) * 1_000_000_000L;
        List<TroubleshootReport.Evidence> evidence = new ArrayList<>();
        evidence.add(new TroubleshootReport.Evidence("e0", "INSPECTION_REPORT", "ORCHESTRATOR",
                baseline.completedAt(), mapper.valueToTree(baseline),
                ObservationStatus.AVAILABLE.name(), null, baseline.status()));
        if ("HEALTHY".equals(baseline.status())) {
            return completed("NO_ANOMALY", null, "UNKNOWN",
                    "基线巡检未发现规则异常，未触发多路取证", "HIGH", List.of("e0"), "NONE", null,
                    "仅覆盖已配置巡检项，未做深度取证", List.of(), List.copyOf(evidence));
        }
        if (renewal != null && !renewal.renew()) {
            return needsManual("LEASE_LOST", List.of(), evidence);
        }
        if (cancellation.isCancelRequested()) {
            return needsManual("CANCELED", List.of(), evidence);
        }
        List<TroubleshootReport.Step> steps = new ArrayList<>();
        Set<String> selectedAgents = selectForensicWorkers(baseline);
        List<EvidenceCollector.Collected> collected = collector.collectAll(baseline, deadline - clock.getAsLong(),
                selectedAgents, cancellation);
        int number = 2;
        for (var item : collected) {
            evidence.add(item.evidence());
            steps.add(new TroubleshootReport.Step(number++, item.agent(), item.action(), item.argument(),
                    item.evidence().id(), item.failed() ? "FAILED" : "SUCCEEDED"));
        }
        supplementGaps(baseline, evidence, steps, cancellation, deadline, number);
        if (clock.getAsLong() >= deadline) {
            return needsManual("TIME_BUDGET_EXHAUSTED", steps, evidence);
        }
        if (cancellation.isCancelRequested()) {
            return needsManual("CANCELED", steps, evidence);
        }
        if (renewal != null && !renewal.renew()) {
            return needsManual("LEASE_LOST", steps, evidence);
        }
        RootCauseDecision decision;
        String context;
        try {
            context = mapper.writeValueAsString(Map.of("baseline", baseline,
                    "evidence", evidence, "availableAgents", collector.agentNames(),
                    "priorEvidence", priorEvidence));
        } catch (Exception failure) {
            return needsManual("CONTEXT_INVALID", steps, evidence);
        }
        if (context.length() > MAX_CONTEXT_CHARS) {
            return needsManual("CONTEXT_BUDGET_EXHAUSTED", steps, evidence);
        }
        try {
            decision = agent.decide(context);
        } catch (Exception failure) {
            return needsManual("MODEL_UNAVAILABLE", steps, evidence);
        }
        if (!valid(decision)) {
            return needsManual("INVALID_DECISION", steps, evidence);
        }
        List<String> refs = Arrays.stream(decision.evidenceIds().split(",")).map(String::strip)
                .filter(value -> !value.isBlank()).distinct().toList();
        var known = evidence.stream().map(TroubleshootReport.Evidence::id).toList();
        if (refs.isEmpty() || !known.containsAll(refs)) {
            return needsManual("INVALID_EVIDENCE_REFERENCE", steps, evidence);
        }
        return completed("AGENT_FINISHED", decision.locationCode(), decision.locationType(),
                decision.rootCause(), decision.confidence(), refs, decision.recommendation(),
                decision.recommendationSummary(), decision.limitations(), List.copyOf(steps), List.copyOf(evidence));
    }

    /**
     * 首轮取证后评估缺口，预算与取消状态允许时定向补取证一轮：只补未产出可用证据的能力域，
     * 已覆盖能力域不重复采集。补证轮次与综合阶段预留最小时间预算，超时即不再补。
     *
     * @param baseline 当前巡检报告
     * @param evidence 累计证据列表，补证结果并入此列表
     * @param steps 累计步骤列表，补证步骤并入此列表
     * @param selectedAgents 首轮选中能力域，可为空表示全量
     * @param cancellation 取消句柄
     * @param deadline 编排截止时刻（单调纳秒）
     * @param startNumber 补证步骤起始编号
     */
    private void supplementGaps(InspectionReport baseline, List<TroubleshootReport.Evidence> evidence,
                                List<TroubleshootReport.Step> steps,
                                CancellationHandle cancellation, long deadline, int startNumber) {
        Set<String> covered = evidence.stream()
                .filter(item -> !ObservationStatus.UNAVAILABLE.name().equals(item.status()))
                .map(TroubleshootReport.Evidence::agent)
                .collect(Collectors.toSet());
        List<String> gaps = collector.agentNames().stream()
                .filter(agent -> !covered.contains(agent))
                .toList();
        long remainingNs = deadline - clock.getAsLong();
        if (cancellation.isCancelRequested() || gaps.isEmpty() || remainingNs < SUPPLEMENT_RESERVE_NS) {
            return;
        }
        List<EvidenceCollector.Collected> supplement = collector.collectAll(baseline, remainingNs,
                Set.copyOf(gaps), cancellation);
        int number = startNumber;
        for (var item : supplement) {
            evidence.add(item.evidence());
            steps.add(new TroubleshootReport.Step(number++, item.agent(), item.action(), item.argument(),
                    item.evidence().id(), item.failed() ? "FAILED" : "SUCCEEDED"));
        }
    }

    /** 补取证一轮加综合阶段的预留预算（纳秒）。 */
    private static final long SUPPLEMENT_RESERVE_NS = 60_000_000_000L;

    /**
     * 由总控按基线事实选相关能力域；总控不可用或选路异常时返回空集合，降级全量取证。
     * @param baseline 当前巡检报告
     * @return 选中能力域标识集合，空集合表示全量
     */
    private Set<String> selectForensicWorkers(InspectionReport baseline) {
        if (supervisorRouter == null) {
            return Set.of();
        }
        try {
            AgentContext context = new AgentContext(baseline.serviceId(), null, null, null,
                    baseline.startedAt(), baseline.completedAt(), null, Map.of("baseline", baseline));
            return Set.copyOf(supervisorRouter.selectForensicWorkers(context));
        } catch (Exception failure) {
            log.warn("总控选路失败，降级全量取证: {}", failure.getClass().getSimpleName());
            return Set.of();
        }
    }

    /**
     * 校验模型输出结构，超长或未知枚举一律转人工。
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

    /**
     * 构造已完成报告；定位与建议允许为空，由前端按置信度展示。
     */
    private TroubleshootReport completed(String reason, String locationCode, String locationType, String rootCause,
                                          String confidence, List<String> evidenceChain, String recommendation,
                                          String recommendationSummary, String limitations,
                                          List<TroubleshootReport.Step> steps, List<TroubleshootReport.Evidence> evidence) {
        return new TroubleshootReport("COMPLETED", reason, locationCode, locationType, rootCause, confidence,
                evidenceChain, recommendation, recommendationSummary, limitations, steps, evidence);
    }

    /**
     * 保留真实证据并明确转人工，不编造根因。
     */
    private TroubleshootReport needsManual(String reason, List<TroubleshootReport.Step> steps,
                                           List<TroubleshootReport.Evidence> evidence) {
        return new TroubleshootReport("NEEDS_MANUAL", reason, null, "UNKNOWN",
                "自动排障未形成可信根因结论，请依据已采集证据继续排查", "INSUFFICIENT", List.of(),
                "MANUAL_INVESTIGATE", null, "证据或模型输出未满足自动结论要求", List.copyOf(steps), List.copyOf(evidence));
    }
}
