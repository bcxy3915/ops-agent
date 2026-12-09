package com.example.opsaiagent.automation.execution;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 执行详情实时推送总线（内存）。
 *
 * 按执行记录 ID 维护订阅者；状态迁移或步骤落库后发布变更信号，SSE 端点收到信号后重新组装详情快照
 * 推送前端。总线为单实例内存实现：多实例部署下跨实例推送不保证，前端轮询作为降级兜底。
 */
@Slf4j
@Component
public class ExecutionEventBus {

    private final Map<String, Sinks.Many<String>> sinks = new ConcurrentHashMap<>();

    /**
     * 订阅某条执行记录的变更信号。
     *
     * @param executionId 执行记录 ID
     * @return 变更信号流，元素为执行记录 ID
     */
    public Flux<String> subscribe(String executionId) {
        Sinks.Many<String> sink = sinks.computeIfAbsent(executionId,
                k -> Sinks.many().multicast().onBackpressureBuffer());
        return sink.asFlux();
    }

    /**
     * 发布变更信号：通知所有订阅者重新拉取详情快照。
     *
     * @param executionId 执行记录 ID
     */
    public void publish(String executionId) {
        Sinks.Many<String> sink = sinks.get(executionId);
        if (sink != null) {
            sink.tryEmitNext(executionId);
        }
    }

    /**
     * 落终态后关闭订阅并清理，避免悬挂连接。
     *
     * @param executionId 执行记录 ID
     */
    public void complete(String executionId) {
        Sinks.Many<String> sink = sinks.remove(executionId);
        if (sink != null) {
            sink.tryEmitComplete();
        }
    }
}
