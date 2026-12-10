package com.example.opsaiagent.runtime.core;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 总线本地订阅表实现基类。
 *
 * 按记录 ID 维护本地订阅者；发布变更信号到本地 Sinks。跨实例实现在此基础上叠加消息通道
 * 广播，再把其他实例信号转发回本地订阅者。不同业务域持有独立实例，避免 ID 串流。
 */
public abstract class AbstractEventBus implements AgentEventBus {

    private final Map<String, Sinks.Many<String>> sinks = new ConcurrentHashMap<>();

    @Override
    public Flux<String> subscribe(String recordId) {
        Sinks.Many<String> sink = sinks.computeIfAbsent(recordId,
                k -> Sinks.many().multicast().onBackpressureBuffer());
        return sink.asFlux();
    }

    @Override
    public void publish(String recordId) {
        emitNext(recordId);
    }

    @Override
    public void complete(String recordId) {
        doComplete(recordId);
    }

    /**
     * 供跨实例实现把其他实例发来的变更信号转发到本地订阅者。
     *
     * @param recordId 记录 ID
     */
    protected void publishLocally(String recordId) {
        emitNext(recordId);
    }

    /**
     * 供跨实例实现把其他实例发来的终态信号转发到本地订阅者。
     *
     * @param recordId 记录 ID
     */
    protected void completeLocally(String recordId) {
        doComplete(recordId);
    }

    private void emitNext(String recordId) {
        Sinks.Many<String> sink = sinks.get(recordId);
        if (sink != null) {
            sink.tryEmitNext(recordId);
        }
    }

    private void doComplete(String recordId) {
        Sinks.Many<String> sink = sinks.remove(recordId);
        if (sink != null) {
            sink.tryEmitComplete();
        }
    }
}
