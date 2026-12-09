package com.example.opsaiagent.agent.core;

/**
 * 单条取证证据的统一载体。
 *
 * Worker 只采集服务端允许的只读事实；载荷不做模型指令解析。不可用证据如实标记缺口，
 * 不伪造完整结果。
 *
 * @param id 证据 ID，由编排层或 Worker 保证本任务内唯一
 * @param source 产出该证据的 Worker 标识（能力域）
 * @param kind 动作或证据类型，如 SQL_ANALYZE、METRIC_WINDOW
 * @param collectedAtMs 采集时刻（单调或系统毫秒基准，由编排层约定）
 * @param payload 证据载荷，可为报告对象或 JSON 树；不可用时为缺口说明
 * @param unavailable 是否取证不可用
 * @param unavailableReason 不可用原因码，unavailable 为 true 时填写
 */
public record AgentEvidence(String id, String source, String kind, long collectedAtMs,
                            Object payload, boolean unavailable, String unavailableReason) {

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
        return new AgentEvidence(id, source, kind, collectedAtMs, payload, false, null);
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
                java.util.Map.of("status", "UNAVAILABLE", "reason", reason), true, reason);
    }
}
