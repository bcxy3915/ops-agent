package com.example.opsaiagent.runtime.core;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 任务链路 Redis Pub/Sub 事件总线：跨实例广播变更信号，命名空间 task。
 */
@Component
@ConditionalOnProperty(name = "ops-agent.runtime.event-bus.type", havingValue = "redis")
public class RedisTaskEventBus extends AbstractRedisEventBus implements TaskEventBus {

    public RedisTaskEventBus(StringRedisTemplate redisTemplate, RedisConnectionFactory connectionFactory) {
        super(redisTemplate, connectionFactory, "task");
    }
}
