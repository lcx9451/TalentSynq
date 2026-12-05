package com.zhida.framework.llm;

import com.zhida.framework.security.LoginUser;
import com.zhida.framework.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * AI 成本记账（按 token）。
 *
 * <p>为什么不能只看调用次数：一次简历解析可能烧 300 输入 + 1500 输出 token，而一次面试追问只有几十。
 * 按"次数"限额时，两者被当成等价，成本就被严重低估。
 *
 * <p>归属规则：能拿到登录态（同步请求）就记到 {@code 角色:用户}；拿不到（异步任务，如简历解析、
 * 报告生成）就记到 {@code anonymous} 桶，保证"总量不丢"，但承认这一部分暂时无法归到人。
 * 这是当前实现的真实边界，不假装精确。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TokenCostService {

    private static final String PREFIX = "ai:tokens:";
    private static final String ANONYMOUS = "anonymous";

    private final ObjectProvider<StringRedisTemplate> redisProvider;

    /** 记录一次调用的 token 成本（输入 + 输出）。 */
    public void record(Integer tokensIn, Integer tokensOut) {
        int tokens = (tokensIn == null ? 0 : tokensIn) + (tokensOut == null ? 0 : tokensOut);
        if (tokens <= 0) {
            return;
        }
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return;
        }
        LoginUser user = SecurityUtils.currentOrNull();
        String key = user == null
                ? PREFIX + ANONYMOUS + ":" + LocalDate.now()
                : key(user.getRole(), user.getId());
        try {
            Long after = redis.opsForValue().increment(key, tokens);
            redis.expire(key, Duration.ofDays(2));
            if (log.isDebugEnabled()) {
                log.debug("[COST] 记账 {} tokens → {} (累计 {})", tokens, key, after);
            }
        } catch (Exception e) {
            log.warn("[COST] token 记账失败（不影响主流程）: {}", e.getMessage());
        }
    }

    /** 某用户今天的 token 用量；未登录/Redis 不可用时返回 0。 */
    public long usedTokens(String role, Long userId) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null || userId == null) {
            return 0;
        }
        try {
            String value = redis.opsForValue().get(key(role, userId));
            return value == null ? 0L : Long.parseLong(value.trim());
        } catch (Exception e) {
            log.warn("[COST] 读取 token 用量失败，按 0 处理: {}", e.getMessage());
            return 0L;
        }
    }

    /** 当天全部 key 前缀，便于管理端做成本总览。 */
    public static String todayPrefix() {
        return PREFIX + "*:" + LocalDate.now();
    }

    /**
     * 当天所有归属桶的 token 用量（含 anonymous）。
     * 用 SCAN 而不是 KEYS：生产 Redis 上 KEYS 会阻塞整个实例。
     */
    public Map<String, Long> todayUsage() {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return Map.of();
        }
        Map<String, Long> result = new LinkedHashMap<>();
        try (Cursor<String> cursor = redis.scan(
                ScanOptions.scanOptions().match(todayPrefix()).count(1000).build())) {
            while (cursor.hasNext()) {
                String key = cursor.next();
                String value = redis.opsForValue().get(key);
                if (value != null && !value.isBlank()) {
                    result.put(key, Long.parseLong(value.trim()));
                }
            }
        } catch (Exception e) {
            log.warn("[COST] 汇总当日用量失败: {}", e.getMessage());
        }
        return result;
    }

    public static String key(String role, Long userId) {
        return PREFIX + (role == null ? "unknown" : role) + ":" + userId + ":" + LocalDate.now();
    }
}
