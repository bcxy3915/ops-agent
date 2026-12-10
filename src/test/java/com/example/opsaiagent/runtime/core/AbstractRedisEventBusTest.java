package com.example.opsaiagent.runtime.core;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import reactor.core.publisher.Flux;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 验证 Redis 总线：发布 / 终态信号广播到命名空间通道，同时转发本地订阅者。
 * 测试不启动监听容器，避免单测依赖真实 Redis 连接。
 */
class AbstractRedisEventBusTest {

    private static class TestRedisBus extends AbstractRedisEventBus {
        TestRedisBus(StringRedisTemplate redisTemplate, RedisConnectionFactory factory) {
            super(redisTemplate, factory, "test");
        }
    }

    @Test
    void publishBroadcastsToChannelAndNotifiesLocalSubscriber() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        TestRedisBus bus = new TestRedisBus(redisTemplate, mock(RedisConnectionFactory.class));

        Flux<String> signals = bus.subscribe("t1");
        bus.publish("t1");

        assertEquals("t1", signals.next().block());
        verify(redisTemplate).convertAndSend("ops:agent:event:test", "t1");
    }

    @Test
    void completeBroadcastsCompletionMarker() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        TestRedisBus bus = new TestRedisBus(redisTemplate, mock(RedisConnectionFactory.class));

        bus.complete("t1");

        verify(redisTemplate).convertAndSend("ops:agent:event:test", "__complete__:t1");
    }

    @Test
    void publishBroadcastFailureDoesNotThrow() {
        StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
        when(redisTemplate.convertAndSend(anyString(), anyString()))
                .thenThrow(new RuntimeException("redis down"));
        TestRedisBus bus = new TestRedisBus(redisTemplate, mock(RedisConnectionFactory.class));

        Flux<String> signals = bus.subscribe("t1");
        assertThatCode(() -> bus.publish("t1")).doesNotThrowAnyException();
        assertEquals("t1", signals.next().block());
    }
}
