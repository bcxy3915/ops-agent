package com.example.opsaiagent.runtime.core;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 任务链路内存事件总线：单实例本地订阅表，多实例部署下跨实例推送不保证，前端轮询兜底。
 */
@Component
@ConditionalOnProperty(name = "ops-agent.runtime.event-bus.type", havingValue = "memory", matchIfMissing = true)
public class InMemoryTaskEventBus extends AbstractEventBus implements TaskEventBus {
}
