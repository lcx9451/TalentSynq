package com.zhida.framework.llm;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;

/**
 * AI 每日调用配额（Redis 实现，无 Redis 时自动放行不设限）。
 * key: ai:quota:{role}:{userId}:{yyyyMMdd}，防真实 Key 被刷。
 */
@Service
public class AiQuotaService {

    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final LlmProperties properties;

    public AiQuotaService(ObjectProvider<StringRedisTemplate> redisProvider, LlmProperties properties) {
        this.redisProvider = redisProvider;
        this.properties = properties;
    }

    /** 角色级默认日配额：CANDIDATE 50 / HR 100 / ADMIN 200 */
    public void checkAndIncr(String role, Long userId) {
        int limit = switch (role == null ? "" : role) {
            case "CANDIDATE" -> 50;
            case "HR" -> 100;
            case "ADMIN" -> 200;
            default -> 20;
        };
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return;
        }
        String key = "ai:quota:" + role + ":" + userId + ":" + LocalDate.now();
        Long n = redis.opsForValue().increment(key);
        redis.expire(key, Duration.ofDays(2));
        if (n != null && n > limit) {
            throw new LlmException("今日AI调用次数已达上限（" + limit + "次），请明日再试");
        }
    }
}
