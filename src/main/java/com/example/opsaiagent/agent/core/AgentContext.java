package com.example.opsaiagent.agent.core;

import java.util.Map;

/**
 * Worker 执行上下文。
 *
 * 承载目标服务、归属租户部门、时间窗、时间预算与已掌握事实。Worker 只读取上下文，
 * 不反向持有其他 Worker；facts 为编排层下发的只读事实集合（基线报告、既有证据等）。
 *
 * @param serviceId 已登记目标服务 ID
 * @param tenantId 目标租户 ID
 * @param deptId 目标部门 ID
 * @param requestedBy 触发用户
 * @param startMs 取证窗口起点（包含），可为空
 * @param endMs 取证窗口终点（不包含），可为空
 * @param budget 时间预算
 * @param facts 已掌握事实的只读映射
 */
public record AgentContext(String serviceId, String tenantId, String deptId, String requestedBy,
                           Long startMs, Long endMs, AgentBudget budget, Map<String, Object> facts) {

    /**
     * 取上下文事实，缺失时返回空值。
     *
     * @param key 事实键
     * @return 事实对象，可为空
     */
    public Object fact(String key) {
        return facts == null ? null : facts.get(key);
    }

    /**
     * 复制上下文并替换事实集合。
     *
     * @param facts 新的只读事实集合
     * @return 替换事实后的上下文
     */
    public AgentContext withFacts(Map<String, Object> facts) {
        return new AgentContext(serviceId, tenantId, deptId, requestedBy, startMs, endMs, budget, facts);
    }
}
