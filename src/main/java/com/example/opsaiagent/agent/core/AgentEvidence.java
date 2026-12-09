package com.example.opsaiagent.agent.core;

/**
 * 单条取证证据的统一载体。
 *
 * Worker 只采集服务端允许的只读事实；载荷不做模型指令解析。不可用或部分失败的证据如实标记，
 * 不伪造完整结果。采集观察状态与健康结论分开：status 描述采集完整性，healthStatus 透传底层
 * 健康/可达结论，二者不互相替代。
 *
 * @param id 证据 ID，由编排层或 Worker 保证本任务内唯一
 * @param source 产出该证据的 Worker 标识（能力域）
 * @param kind 动作或证据类型，如 SQL_ANALYZE、METRIC_WINDOW
 * @param collectedAtMs 采集时刻（单调或系统毫秒基准，由编排层约定）
 * @param payload 证据载荷，可为报告对象或 JSON 树；不可用时为缺口说明
 * @param status 采集观察状态，见 {@link ObservationStatus}
 * @param errorCode 缺口或失败原因码，完整可用时为空
 * @param healthStatus 底层健康/可达结论，无可识别结论时为空
 */
public record AgentEvidence(String id, String source, String kind, long collectedAtMs,
                            Object payload, ObservationStatus status, String errorCode, String healthStatus) {

    /**
     * 构造可用证据。
     *
     * @param id 证据 ID
     * @param source Worker 标识
     * @param kind 动作类型
     * @param collectedAtMs 采集时刻
     * @param payload 证据载荷
     * @return 可用证据
     */
    public static AgentEvidence available(String id, String source, String kind, long collectedAtMs,
                                          Object payload) {
        return available(id, source, kind, collectedAtMs, payload, ObservationClassifier.healthStatus(payload));
    }

    /**
     * 构造可用证据并指定健康结论。
     *
     * @param id 证据 ID
     * @param source Worker 标识
     * @param kind 动作类型
     * @param collectedAtMs 采集时刻
     * @param payload 证据载荷
     * @param healthStatus 健康/可达结论，可为空
     * @return 可用证据
     */
    public static AgentEvidence available(String id, String source, String kind, long collectedAtMs,
                                          Object payload, String healthStatus) {
        return new AgentEvidence(id, source, kind, collectedAtMs, payload, ObservationClassifier.classify(payload),
                null, healthStatus);
    }

    /**
     * 构造不可用（缺口）证据。
     *
     * @param id 证据 ID
     * @param source Worker 标识
     * @param kind 动作类型
     * @param collectedAtMs 采集时刻
     * @param reason 不可用原因码
     * @return 缺口证据
     */
    public static AgentEvidence unavailable(String id, String source, String kind, long collectedAtMs,
                                            String reason) {
        return new AgentEvidence(id, source, kind, collectedAtMs,
                java.util.Map.of("status", "UNAVAILABLE", "reason", reason),
                ObservationStatus.UNAVAILABLE, reason, null);
    }

    /**
     * 构造部分失败证据：已取得部分载荷，但证据不完整或样本不足。
     *
     * @param id 证据 ID
     * @param source Worker 标识
     * @param kind 动作类型
     * @param collectedAtMs 采集时刻
     * @param reason 部分失败原因码，可为空
     * @param payload 已取得的部分载荷
     * @param healthStatus 健康/可达结论，可为空
     * @return 部分证据
     */
    public static AgentEvidence partial(String id, String source, String kind, long collectedAtMs,
                                        String reason, Object payload, String healthStatus) {
        return new AgentEvidence(id, source, kind, collectedAtMs, payload, ObservationStatus.PARTIAL,
                reason, healthStatus);
    }

    /**
     * 是否取证不可用。
     *
     * @return 不可用为 true
     */
    public boolean unavailable() {
        return status == ObservationStatus.UNAVAILABLE;
    }

    /**
     * 是否部分失败。
     *
     * @return 部分失败为 true
     */
    public boolean partial() {
        return status == ObservationStatus.PARTIAL;
    }

    /**
     * 不可用原因码，兼容旧调用方。
     *
     * @return 原因码，完整可用时为空
     */
    public String unavailableReason() {
        return errorCode;
    }
}
