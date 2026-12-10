package com.example.opsaiagent.ratelimit.impl;

import com.example.opsaiagent.ratelimit.config.RateLimitProperties;
import com.example.opsaiagent.ratelimit.exception.RateLimitUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * RedisRateLimiter 单元测试
 * 覆盖：脚本放行/拦截判定、键前缀拼装、Redis 故障转不可用异常
 */
@DisplayName("Redis 限流器")
class RedisRateLimiterTest {

    private StringRedisTemplate redisTemplate;
    private RedisRateLimiter limiter;

    @BeforeEach
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        RateLimitProperties properties = new RateLimitProperties();
        limiter = new RedisRateLimiter(redisTemplate, properties);
    }

    @Test
    @DisplayName("tryAcquire：脚本返回 1 判定放行")
    void tryAcquire_allowed() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(1L);
        assertThat(limiter.tryAcquire("login:ip:1.2.3.4", 1, 60)).isTrue();
    }

    @Test
    @DisplayName("tryAcquire：脚本返回 0 判定拦截")
    void tryAcquire_blocked() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(0L);
        assertThat(limiter.tryAcquire("login:ip:1.2.3.4", 1, 60)).isFalse();
    }

    @Test
    @DisplayName("tryAcquire：脚本结果为 null 按拦截处理")
    void tryAcquire_nullResultBlocked() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(Object[].class))).thenReturn(null);
        assertThat(limiter.tryAcquire("login:ip:1.2.3.4", 1, 60)).isFalse();
    }

    @Test
    @DisplayName("tryAcquire：Redis 键带统一前缀")
    void tryAcquire_prefixesKey() {
        ArgumentCaptor<List<String>> keysCaptor = ArgumentCaptor.forClass(List.class);
        when(redisTemplate.execute(any(RedisScript.class), keysCaptor.capture(), any(Object[].class))).thenReturn(1L);
        limiter.tryAcquire("login:ip:1.2.3.4", 1, 60);
        assertThat(keysCaptor.getValue()).containsExactly("ops:ratelimit:v1:login:ip:1.2.3.4");
    }

    @Test
    @DisplayName("tryAcquire：Redis 故障转为不可用异常")
    void tryAcquire_redisDownThrowsUnavailable() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenThrow(new QueryTimeoutException("redis timeout"));
        assertThatThrownBy(() -> limiter.tryAcquire("k", 1, 60))
                .isInstanceOf(RateLimitUnavailableException.class)
                .hasCauseInstanceOf(QueryTimeoutException.class);
    }

    @Test
    @DisplayName("tryAcquire：透传限额与周期参数")
    void tryAcquire_passesLimitAndPeriod() {
        ArgumentCaptor<Object[]> argsCaptor = ArgumentCaptor.forClass(Object[].class);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), argsCaptor.capture())).thenReturn(1L);
        assertThat(limiter.tryAcquire("k", 3, 30)).isTrue();
        Object[] args = argsCaptor.getValue();
        assertThat(args[0]).isEqualTo("3");
        assertThat(args[1]).isEqualTo("30");
    }
}
