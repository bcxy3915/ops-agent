package com.example.opsaiagent.agent.supervisor;

import com.example.opsaiagent.agent.core.AgentOutcome;

import java.util.List;

/**
 * 总控一轮调度的完整结果。
 *
 * @param decision 服务端校验后的路由决策
 * @param workerResults 各选中 Worker 的执行结果
 * @param conclusion 综合 Worker 基于汇聚证据产出的结果；综合不可用时为失败结果
 */
public record SupervisorOutcome(SupervisorDecision decision, List<WorkerResult> workerResults,
                                AgentOutcome conclusion) {

    /**
     * 单个 Worker 的执行结果。
     *
     * @param workerId Worker 标识
     * @param outcome 统一执行结果
     */
    public record WorkerResult(String workerId, AgentOutcome outcome) {
    }
}
