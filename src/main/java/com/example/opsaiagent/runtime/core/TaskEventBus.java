package com.example.opsaiagent.runtime.core;

import org.springframework.stereotype.Component;

/**
 * 通用后台任务事件总线（内存）。
 *
 * 任务链路单例：按任务 ID 维护订阅者，状态迁移或步骤落库后发布变更信号，SSE 端点收到信号后
 * 重新组装任务快照推送前端。实现复用 {@link InMemoryEventBus}，与执行链路各自持有独立订阅表。
 */
@Component
public class TaskEventBus extends InMemoryEventBus {
}
