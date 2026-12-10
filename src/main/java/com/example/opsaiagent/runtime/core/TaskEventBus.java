package com.example.opsaiagent.runtime.core;

/**
 * 通用后台任务事件总线。
 *
 * 任务链路单例：按任务 ID 维护订阅者，状态迁移或步骤落库后发布变更信号，SSE 端点收到信号后
 * 重新组装任务快照推送前端。与执行链路各自持有独立订阅表，避免 ID 命名空间串流。
 */
public interface TaskEventBus extends AgentEventBus {
}
