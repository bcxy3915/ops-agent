package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.runtime.core.InMemoryEventBus;
import org.springframework.stereotype.Component;

/**
 * 执行详情实时推送总线（内存）。
 *
 * 按执行记录 ID 维护订阅者；状态迁移或步骤落库后发布变更信号，SSE 端点收到信号后重新组装
 * 详情快照推送前端。实现复用 {@link InMemoryEventBus}，与任务链路各自持有独立订阅表。
 * 总线为单实例内存实现：多实例部署下跨实例推送不保证，前端轮询作为降级兜底。
 */
@Component
public class ExecutionEventBus extends InMemoryEventBus {
}
