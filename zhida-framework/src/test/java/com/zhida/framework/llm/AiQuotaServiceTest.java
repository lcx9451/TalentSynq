package com.zhida.framework.llm;

import com.zhida.common.exception.BizException;
import com.zhida.framework.config.entity.SysConfig;
import com.zhida.framework.config.mapper.SysConfigMapper;
import com.zhida.framework.metrics.BusinessMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 配额语义：先校验、成功后再计数。
 * check 不写计数（失败请求不消耗额度），incr 才落 Redis 并设置过期。
 */
class AiQuotaServiceTest {

    private StringRedisTemplate redis;
    private ValueOperations<String, String> ops;
    private ObjectProvider<StringRedisTemplate> provider;
    private AiQuotaService service;
    private SysConfigMapper configMapper;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        ops = mock(ValueOperations.class);
        provider = mock(ObjectProvider.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(provider.getIfAvailable()).thenReturn(redis);
        configMapper = mock(SysConfigMapper.class);
        service = new AiQuotaService(provider, new LlmProperties(), configMapper,
                new BusinessMetrics(new SimpleMeterRegistry()), new TokenCostService(provider));
    }

    @Test
    void rejectsWhenLimitReached() {
        when(ops.get(anyString())).thenReturn("50");
        BizException e = assertThrows(BizException.class, () -> service.check("CANDIDATE", 1L));
        assertEquals(429, e.getCode());
        assertTrue(e.getMessage().contains("今日AI调用次数已达上限"));
        verify(ops, never()).increment(anyString());
    }

    @Test
    void passesWhenUnderLimit() {
        when(ops.get(anyString())).thenReturn("49");
        assertDoesNotThrow(() -> service.check("CANDIDATE", 1L));
    }

    @Test
    void checkDoesNotConsumeQuota() {
        when(ops.get(anyString())).thenReturn("10");
        service.check("CANDIDATE", 1L);
        verify(ops, never()).increment(anyString());
        verify(ops, never()).increment(anyString(), anyLong());
    }

    @Test
    void incrWritesCountAndExpiry() {
        when(ops.increment(anyString(), eq(1L))).thenReturn(11L);
        service.incr("CANDIDATE", 1L);
        verify(ops).increment(anyString(), eq(1L));
        verify(redis).expire(anyString(), eq(Duration.ofDays(2)));
    }

    @Test
    void incrByCountsBatchSize() {
        when(ops.increment(anyString(), eq(5L))).thenReturn(15L);
        service.incrBy("HR", 2L, 5);
        verify(ops).increment(anyString(), eq(5L));
    }

    @Test
    void incrByZeroIsNoop() {
        service.incrBy("HR", 2L, 0);
        verify(ops, never()).increment(anyString(), anyLong());
    }

    @Test
    void withoutRedisEverythingPasses() {
        when(provider.getIfAvailable()).thenReturn(null);
        assertDoesNotThrow(() -> service.check("CANDIDATE", 1L));
        assertDoesNotThrow(() -> service.incr("CANDIDATE", 1L));
    }

    @Test
    void brokenCounterIsTreatedAsZero() {
        when(ops.get(anyString())).thenReturn("not-a-number");
        assertDoesNotThrow(() -> service.check("CANDIDATE", 1L));
    }

    @Test
    void token超限时拦截_即使调用次数没超() {
        SysConfig cfg = new SysConfig();
        cfg.setConfigKey("ai.quota.tokens.candidate");
        cfg.setConfigValue("1000");
        when(configMapper.selectById("ai.quota.tokens.candidate")).thenReturn(cfg);
        when(ops.get(anyString())).thenAnswer(inv ->
                ((String) inv.getArgument(0)).startsWith("ai:tokens:") ? "1200" : "1");

        BizException e = assertThrows(BizException.class, () -> service.check("CANDIDATE", 1L));
        assertEquals(429, e.getCode());
        assertTrue(e.getMessage().contains("token"));
    }

    @Test
    void token未配置时只记账不拦截() {
        when(ops.get(anyString())).thenAnswer(inv ->
                ((String) inv.getArgument(0)).startsWith("ai:tokens:") ? "999999" : "1");

        assertDoesNotThrow(() -> service.check("CANDIDATE", 1L));
    }
}
