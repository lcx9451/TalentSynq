package com.zhida.framework.llm;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhida.common.exception.BizException;
import com.zhida.framework.config.mapper.SysConfigMapper;
import com.zhida.framework.metrics.BusinessMetrics;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;

/**
 * AI 每日调用配额（Redis 实现，无 Redis 时自动放行不设限）。
 * key: ai:quota:{role}:{userId}:{yyyyMMdd}，防真实 Key 被刷。
 *
 * <p>语义是"先校验、业务受理成功后再计数"：
 * <ul>
 *   <li>{@link #check} 只读判定，超限直接拒绝，失败/越权请求不消耗额度；</li>
 *   <li>{@link #incr} / {@link #incrBy} 在调用真正成功（同步）或任务受理（异步）后计数。</li>
 * </ul>
 * 并发下是软限：两个请求同时读到 n-1 都可能放行，允许少量超出，换取"失败不计费"。
 */
@Slf4j
@Service
public class AiQuotaService {

    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final LlmProperties properties;
    private final SysConfigMapper configMapper;
    private final BusinessMetrics metrics;
    private final TokenCostService tokenCost;

    public AiQuotaService(ObjectProvider<StringRedisTemplate> redisProvider, LlmProperties properties,
                          SysConfigMapper configMapper, BusinessMetrics metrics, TokenCostService tokenCost) {
        this.redisProvider = redisProvider;
        this.properties = properties;
        this.configMapper = configMapper;
        this.metrics = metrics;
        this.tokenCost = tokenCost;
    }

    /** 校验今日额度，超限抛业务异常；不写计数。 */
    public void check(String role, Long userId) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return;
        }
        int limit = limitOf(role);
        long used = used(redis, key(role, userId));
        if (used >= limit) {
            metrics.quotaExceeded(role);
            // 429：让前端能拿到"今日额度已用完"的原文，而不是被兜底成"系统繁忙"
            throw new BizException(429, "今日AI调用次数已达上限（" + limit + "次），请明日再试");
        }
        // 第二道闸：token 成本。次数相同但成本可能差几十倍，所以次数没超也要看 token。
        // 未配置（0）表示不限，只记账不拦截——默认不改变现有行为，避免上线即误杀。
        long tokenLimit = tokenLimitOf(role);
        if (tokenLimit > 0) {
            long tokens = tokenCost.usedTokens(role, userId);
            if (tokens >= tokenLimit) {
                metrics.quotaExceeded(role);
                throw new BizException(429, "今日AI token 用量已达上限（" + tokenLimit + "），请明日再试");
            }
        }
    }

    /** 调用成功后记 1 次。 */
    public void incr(String role, Long userId) {
        incrBy(role, userId, 1);
    }

    /** 调用成功后记 n 次（批量任务按受理条数计）。 */
    public void incrBy(String role, Long userId, int n) {
        if (n <= 0) {
            return;
        }
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return;
        }
        String key = key(role, userId);
        Long after = redis.opsForValue().increment(key, n);
        redis.expire(key, Duration.ofDays(2));
        int limit = limitOf(role);
        if (after != null && after > limit) {
            log.warn("[QUOTA] 并发放行导致超额: role={} userId={} used={} limit={}", role, userId, after, limit);
        }
    }

    private String key(String role, Long userId) {
        return "ai:quota:" + role + ":" + userId + ":" + LocalDate.now();
    }

    private long used(StringRedisTemplate redis, String key) {
        try {
            String value = redis.opsForValue().get(key);
            return value == null ? 0L : Long.parseLong(value.trim());
        } catch (Exception e) {
            log.warn("[QUOTA] 读取计数失败，按 0 处理: {}", e.getMessage());
            return 0L;
        }
    }

    /** 角色级日配额：优先读 sys_config（管理端可调），默认 50/100/200 */
    private int limitOf(String role) {
        return switch (role == null ? "" : role) {
            case "CANDIDATE" -> readQuota("ai.quota.candidate", 50);
            case "HR" -> readQuota("ai.quota.hr", 100);
            case "ADMIN" -> readQuota("ai.quota.admin", 200);
            default -> 20;
        };
    }

    /** 角色级日 token 预算：sys_config 里 {@code ai.quota.tokens.*}，默认 0（只记账、不拦截）。 */
    private long tokenLimitOf(String role) {
        String key = switch (role == null ? "" : role) {
            case "CANDIDATE" -> "ai.quota.tokens.candidate";
            case "HR" -> "ai.quota.tokens.hr";
            case "ADMIN" -> "ai.quota.tokens.admin";
            default -> "ai.quota.tokens.default";
        };
        try {
            var cfg = configMapper.selectById(key);
            if (cfg != null && cfg.getConfigValue() != null && !cfg.getConfigValue().isBlank()) {
                return Long.parseLong(cfg.getConfigValue().trim());
            }
        } catch (Exception ignored) {
        }
        return 0L;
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
