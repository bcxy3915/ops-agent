package com.example.opsaiagent.ratelimit.impl;

import com.example.opsaiagent.ratelimit.RateLimiter;
import com.example.opsaiagent.ratelimit.config.RateLimitProperties;
import com.example.opsaiagent.ratelimit.exception.RateLimitUnavailableException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 基于 Redis 的分布式令牌桶限流器。
 *
 * 与 Bucket4j 单机桶语义对齐：capacity 个令牌在 periodSeconds 秒内贪心补充，每次请求消耗一个。
 * 桶状态存 Redis Hash（剩余令牌、上次补充时间戳），Lua 脚本保证判定与扣减原子性，
 * 多实例共享同一额度。键在一个周期内无访问即过期淘汰，避免残留。
 *
 * 仅在 ops-agent.rate-limit.type=redis 时装配；Redis 不可用时抛出不可用异常，由切面按 503 处理。
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "ops-agent.rate-limit.type", havingValue = "redis")
public class RedisRateLimiter implements RateLimiter {

    private static final String LUA = """
            local capacity = tonumber(ARGV[1])
            local period = tonumber(ARGV[2])
            local now = tonumber(ARGV[3])
            local data = redis.call('HMGET', KEYS[1], 'tokens', 'last')
            local tokens = tonumber(data[1])
            local last = tonumber(data[2])
            if tokens == nil then
                tokens = capacity
                last = now
            end
            -- 时间戳为毫秒，补充速率按秒折算，避免毫秒差被当成秒导致令牌被补满
            local elapsedSec = (now - last) / 1000
            if elapsedSec > 0 then
                tokens = math.min(capacity, tokens + elapsedSec * capacity / period)
                last = now
            end
            local allowed = 0
            if tokens >= 1 then
                tokens = tokens - 1
                allowed = 1
            end
            redis.call('HMSET', KEYS[1], 'tokens', tokens, 'last', last)
            redis.call('EXPIRE', KEYS[1], period)
            return allowed
            """;

    private final StringRedisTemplate redisTemplate;
    private final RateLimitProperties properties;
    private final DefaultRedisScript<Long> script;

    public RedisRateLimiter(StringRedisTemplate redisTemplate, RateLimitProperties properties) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.script = new DefaultRedisScript<>(LUA, Long.class);
        log.info("限流实现装配: Redis 分布式令牌桶 (RedisRateLimiter)");
    }

    @Override
    public boolean tryAcquire(String key, int limit, long periodSeconds) {
        String redisKey = properties.getRedisKeyPrefix() + key;
        try {
            Long allowed = redisTemplate.execute(script, List.of(redisKey),
                    String.valueOf(limit), String.valueOf(periodSeconds),
                    String.valueOf(System.currentTimeMillis()));
            return allowed != null && allowed == 1;
        } catch (DataAccessException e) {
            log.warn("Redis 限流判定失败 key={}: {}", key, e.getMessage());
            throw new RateLimitUnavailableException(e);
        }
    }
}
