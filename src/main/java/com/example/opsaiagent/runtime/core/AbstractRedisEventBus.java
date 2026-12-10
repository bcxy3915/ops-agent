package com.example.opsaiagent.runtime.core;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.core.StringRedisTemplate;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;

/**
 * Redis Pub/Sub 事件总线基类。
 *
 * 本地维护订阅表；发布变更信号时先转发本地订阅者，再广播到 Redis 通道；其他实例监听到信号后
 * 转发到各自本地订阅者，实现跨实例推送。通道按业务域命名空间隔离，任务与执行链路互不串流。
 *
 * 广播为至多投递语义：消息丢失时前端轮询作为降级兜底。本实例广播的消息会回流到自身监听，
 * 造成重复发射，前端按快照幂等渲染即可。
 */
@Slf4j
public abstract class AbstractRedisEventBus extends AbstractEventBus {

    private static final String COMPLETE_PREFIX = "__complete__:";

    private final StringRedisTemplate redisTemplate;
    private final String channel;
    private final RedisConnectionFactory connectionFactory;
    private RedisMessageListenerContainer container;

    protected AbstractRedisEventBus(StringRedisTemplate redisTemplate,
                                    RedisConnectionFactory connectionFactory,
                                    String namespace) {
        this.redisTemplate = redisTemplate;
        this.connectionFactory = connectionFactory;
        this.channel = "ops:agent:event:" + namespace;
    }

    @PostConstruct
    void startListener() {
        container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(new RelayListener(), new ChannelTopic(channel));
        try {
            container.afterPropertiesSet();
            container.start();
            log.info("事件总线 Redis 监听已注册: {}", channel);
        } catch (Exception e) {
            log.warn("事件总线 Redis 监听启动失败，降级为本实例本地信号: {}", e.getMessage());
        }
    }

    @Override
    public void publish(String recordId) {
        publishLocally(recordId);
        broadcast(channel, recordId);
    }

    @Override
    public void complete(String recordId) {
        completeLocally(recordId);
        broadcast(channel, COMPLETE_PREFIX + recordId);
    }

    /**
     * 广播为至多投递辅助通道，失败仅记告警，不向上抛出打断主流程；其他实例由前端轮询兜底。
     */
    private void broadcast(String channel, String payload) {
        try {
            redisTemplate.convertAndSend(channel, payload);
        } catch (Exception e) {
            log.warn("事件总线 Redis 广播失败 channel={} recordId={}: {}", channel, payload, e.getMessage());
        }
    }

    @PreDestroy
    void stopListener() {
        if (container != null) {
            container.stop();
        }
    }

    private class RelayListener implements MessageListener {
        @Override
        public void onMessage(Message message, byte[] pattern) {
            String payload = new String(message.getBody(), StandardCharsets.UTF_8);
            if (payload.startsWith(COMPLETE_PREFIX)) {
                completeLocally(payload.substring(COMPLETE_PREFIX.length()));
            } else {
                publishLocally(payload);
            }
        }
    }
}
