package com.example.opsaiagent.runtime.core;

/**
 * 内存事件总线实现，保留本地订阅表。
 *
 * 内存实现为单实例本地订阅表；多实例部署下跨实例推送不保证，前端轮询作为降级兜底。
 * 跨实例实现见 Redis Pub/Sub 总线。
 */
public class InMemoryEventBus extends AbstractEventBus {
}
