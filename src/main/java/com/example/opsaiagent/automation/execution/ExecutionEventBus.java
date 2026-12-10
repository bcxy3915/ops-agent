package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.runtime.core.AgentEventBus;

/**
 * 执行详情实时推送总线。
 *
 * 按执行记录 ID 维护订阅者；状态迁移或步骤落库后发布变更信号，SSE 端点收到信号后重新组装
 * 详情快照推送前端。与任务链路各自持有独立订阅表，避免 ID 命名空间串流。
 */
public interface ExecutionEventBus extends AgentEventBus {
}
