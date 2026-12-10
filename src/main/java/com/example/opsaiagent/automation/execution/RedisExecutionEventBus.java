package com.example.opsaiagent.automation.execution;

import com.example.opsaiagent.runtime.core.AbstractRedisEventBus;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 执行链路 Redis Pub/Sub 事件总线：跨实例广播变更信号，命名空间 execution。
 */
@Component
@ConditionalOnProperty(name = "ops-agent.runtime.event-bus.type", havingValue = "redis")
public class RedisExecutionEventBus extends AbstractRedisEventBus implements ExecutionEventBus {

    public RedisExecutionEventBus(StringRedisTemplate redisTemplate, RedisConnectionFactory connectionFactory) {
        super(redisTemplate, connectionFactory, "execution");
    }
}
