package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.runtime.core.AbstractEventBus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 执行链路内存事件总线：单实例本地订阅表，多实例部署下跨实例推送不保证，前端轮询兜底。
 */
@Component
@ConditionalOnProperty(name = "ops-agent.runtime.event-bus.type", havingValue = "memory", matchIfMissing = true)
public class InMemoryExecutionEventBus extends AbstractEventBus implements ExecutionEventBus {
}
