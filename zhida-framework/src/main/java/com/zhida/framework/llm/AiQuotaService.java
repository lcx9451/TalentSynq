package com.zhida.framework.llm;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhida.framework.config.mapper.SysConfigMapper;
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
    private final SysConfigMapper configMapper;

    public AiQuotaService(ObjectProvider<StringRedisTemplate> redisProvider, LlmProperties properties,
                          SysConfigMapper configMapper) {
        this.redisProvider = redisProvider;
        this.properties = properties;
        this.configMapper = configMapper;
    }

    /** 角色级日配额：优先读 sys_config（管理端可调），默认 50/100/200 */
    public void checkAndIncr(String role, Long userId) {
        int limit = switch (role == null ? "" : role) {
            case "CANDIDATE" -> readQuota("ai.quota.candidate", 50);
            case "HR" -> readQuota("ai.quota.hr", 100);
            case "ADMIN" -> readQuota("ai.quota.admin", 200);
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

    private int readQuota(String key, int defaultValue) {
        try {
            var cfg = configMapper.selectById(key);
            if (cfg != null && cfg.getConfigValue() != null) {
                return Integer.parseInt(cfg.getConfigValue().trim());
            }
        } catch (Exception ignored) {
        }
        return defaultValue;
    }
}
