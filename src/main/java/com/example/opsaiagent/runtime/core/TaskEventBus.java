package com.example.opsaiagent.runtime.core;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 通用后台任务事件总线（内存）。
 *
 * 按任务 ID 维护订阅者；状态迁移或步骤落库后发布变更信号，SSE 端点收到信号后重新组装
 * 任务快照推送前端。总线为单实例内存实现：多实例部署下跨实例推送不保证，前端轮询作为降级兜底。
 */
@Slf4j
@Component
public class TaskEventBus {

    private final Map<String, Sinks.Many<String>> sinks = new ConcurrentHashMap<>();

    /**
     * 订阅某条任务的变更信号。
     *
     * @param taskId 任务 ID
     * @return 变更信号流，元素为任务 ID
     */
    public Flux<String> subscribe(String taskId) {
        Sinks.Many<String> sink = sinks.computeIfAbsent(taskId,
                k -> Sinks.many().multicast().onBackpressureBuffer());
        return sink.asFlux();
    }

    /**
     * 发布变更信号：通知所有订阅者重新拉取任务快照。
     *
     * @param taskId 任务 ID
     */
    public void publish(String taskId) {
        Sinks.Many<String> sink = sinks.get(taskId);
        if (sink != null) {
            sink.tryEmitNext(taskId);
        }
    }

    /**
     * 落终态后关闭订阅并清理，避免悬挂连接。
     *
     * @param taskId 任务 ID
     */
    public void complete(String taskId) {
        Sinks.Many<String> sink = sinks.remove(taskId);
        if (sink != null) {
            sink.tryEmitComplete();
        }
    }
}
