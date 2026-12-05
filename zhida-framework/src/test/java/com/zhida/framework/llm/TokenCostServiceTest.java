package com.zhida.framework.llm;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.zhida.framework.security.LoginUser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** token 成本记账：有登录态记到人，没登录态记到 anonymous，绝不静默丢账。 */
class TokenCostServiceTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final ValueOperations<String, String> ops = mock(ValueOperations.class);

    @SuppressWarnings("unchecked")
    private TokenCostService service() {
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redis);
        when(redis.opsForValue()).thenReturn(ops);
        return new TokenCostService(provider);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void 未登录时记到anonymous桶_保证总量不丢() {
        when(ops.increment(anyString(), anyLong())).thenReturn(300L);

        service().record(100, 200);

        verify(ops).increment(eq("ai:tokens:anonymous:" + java.time.LocalDate.now()), eq(300L));
        verify(redis).expire(anyString(), any());
    }

    @Test
    void 有登录态时记到角色与用户() {
        LoginUser user = new LoginUser(7L, "candidate", "x", "CANDIDATE");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
        when(ops.increment(anyString(), anyLong())).thenReturn(120L);

        service().record(50, 70);

        verify(ops).increment(eq(TokenCostService.key("CANDIDATE", 7L)), eq(120L));
    }

    @Test
    void 零token不记账() {
        service().record(0, 0);
        service().record(null, null);

        verify(ops, never()).increment(anyString(), anyLong());
    }

    @Test
    void 读取当日用量() {
        when(ops.get(anyString())).thenReturn(" 4567 ");

        assertEquals(4567L, service().usedTokens("CANDIDATE", 1L));
    }

    @Test
    void 读取失败按0处理不影响业务() {
        when(ops.get(anyString())).thenThrow(new RuntimeException("redis down"));

        assertEquals(0L, service().usedTokens("CANDIDATE", 1L));
    }
}
