package com.example.opsaiagent.runtime.core;

import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 通用内存事件总线实现。
 *
 * 按记录 ID 维护订阅者；状态迁移或步骤落库后发布变更信号，SSE 端点收到信号后重新组装
 * 快照推送前端。总线为单实例内存实现：多实例部署下跨实例推送不保证，前端轮询作为降级兜底。
 * 不同业务域持有独立实例，各自维护订阅表，避免 ID 命名空间相互串流。
 */
@Slf4j
public class InMemoryEventBus {

    private final Map<String, Sinks.Many<String>> sinks = new ConcurrentHashMap<>();

    /**
     * 订阅某条记录的变更信号。
     *
     * @param recordId 记录 ID
     * @return 变更信号流，元素为记录 ID
     */
    public Flux<String> subscribe(String recordId) {
        Sinks.Many<String> sink = sinks.computeIfAbsent(recordId,
                k -> Sinks.many().multicast().onBackpressureBuffer());
        return sink.asFlux();
    }

    /**
     * 发布变更信号：通知所有订阅者重新拉取快照。
     *
     * @param recordId 记录 ID
     */
    public void publish(String recordId) {
        Sinks.Many<String> sink = sinks.get(recordId);
        if (sink != null) {
            sink.tryEmitNext(recordId);
        }
    }

    /**
     * 落终态后关闭订阅并清理，避免悬挂连接。
     *
     * @param recordId 记录 ID
     */
    public void complete(String recordId) {
        Sinks.Many<String> sink = sinks.remove(recordId);
        if (sink != null) {
            sink.tryEmitComplete();
        }
    }
}
