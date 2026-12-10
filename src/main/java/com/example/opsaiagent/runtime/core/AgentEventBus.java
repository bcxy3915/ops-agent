package com.example.opsaiagent.runtime.core;

import reactor.core.publisher.Flux;

/**
 * 后台任务 / 执行记录的变更信号总线。
 *
 * 按记录 ID 维护订阅者；状态迁移或步骤落库后发布变更信号，SSE 端点收到信号后重新组装
 * 快照推送前端。不同业务域持有独立总线实例，各自维护订阅表，避免 ID 命名空间相互串流。
 *
 * 内存实现为单实例本地订阅表；跨实例实现经消息通道广播，再转发本地订阅者。信号丢失时
 * 前端轮询作为降级兜底。
 */
public interface AgentEventBus {

    /**
     * 订阅某条记录的变更信号。
     *
     * @param recordId 记录 ID
     * @return 变更信号流，元素为记录 ID
     */
    Flux<String> subscribe(String recordId);

    /**
     * 发布变更信号：通知所有订阅者重新拉取快照。
     *
     * @param recordId 记录 ID
     */
    void publish(String recordId);

    /**
     * 落终态后关闭订阅并清理，避免悬挂连接。
     *
     * @param recordId 记录 ID
     */
    void complete(String recordId);
}
