package com.zhida.framework.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhida.framework.audit.entity.AuditLog;
import com.zhida.framework.audit.mapper.AuditLogMapper;
import com.zhida.framework.security.LoginUser;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 审计切面：成功才写、写的内容不含密钥、失败不影响主流程。
 * 这里直接调用切面方法（不启 Spring AOP），验证的是"记录什么"这部分逻辑。
 */
class AuditAspectTest {

    public record SaveReq(String provider, String apiKey, String model) {
    }

    static class Sample {
        @Audit(action = "llm_config.update", target = "llm_config")
        public void run() {
        }

        @Audit(action = "settings.save", target = "sys_config")
        public void boom() {
        }
    }

    private AuditLogMapper mapper;
    private AuditAspect aspect;
    private Audit updateAudit;
    private Audit boomAudit;

    @BeforeEach
    void setUp() throws Exception {
        mapper = mock(AuditLogMapper.class);
        aspect = new AuditAspect(mapper, new ObjectMapper());
        updateAudit = Sample.class.getMethod("run").getAnnotation(Audit.class);
        boomAudit = Sample.class.getMethod("boom").getAnnotation(Audit.class);
        LoginUser admin = new LoginUser(9L, "admin", "", "ADMIN");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, admin.getAuthorities()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void writesRedactedRecordAfterSuccess() throws Throwable {
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        when(pjp.proceed()).thenReturn("ok");
        when(pjp.getArgs()).thenReturn(new Object[]{1L, new SaveReq("deepseek", "sk-real-secret-key", "deepseek-chat")});

        Object result = aspect.around(pjp, updateAudit);

        assertEquals("ok", result);
        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(mapper).insert(captor.capture());
        AuditLog entry = captor.getValue();
        assertEquals("llm_config.update", entry.getAction());
        assertEquals("llm_config", entry.getTargetType());
        assertEquals("1", entry.getTargetId());
        assertEquals(9L, entry.getOperatorId());
        assertEquals("admin", entry.getOperatorName());
        assertEquals("ADMIN", entry.getRole());
        assertEquals("SUCCESS", entry.getResult());
        assertTrue(entry.getDetail().contains("deepseek"));
        assertFalse(entry.getDetail().contains("sk-real-secret-key"), "apiKey 原文不能落审计");
        assertTrue(entry.getDetail().contains("\"apiKey\":\"***\""));
    }

    @Test
    void failingCallWritesNothing() {
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        try {
            when(pjp.proceed()).thenThrow(new IllegalStateException("业务失败"));
        } catch (Throwable ignored) {
        }
        assertThrows(IllegalStateException.class, () -> aspect.around(pjp, boomAudit));
        verify(mapper, never()).insert(any(AuditLog.class));
    }

    @Test
    void auditWriteFailureDoesNotBreakBusiness() throws Throwable {
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        when(pjp.proceed()).thenReturn("ok");
        when(pjp.getArgs()).thenReturn(new Object[]{});
        when(mapper.insert(any(AuditLog.class))).thenThrow(new RuntimeException("db down"));

        assertEquals("ok", aspect.around(pjp, boomAudit));
    }

    @Test
    void longDetailIsTruncated() {
        StringBuilder sb = new StringBuilder("x".repeat(5000));
        String out = aspect.redact(sb.toString());
        assertTrue(out.length() <= 2001);
        assertTrue(out.endsWith("…"));
    }

    @Test
    void redactsPasswordAndTokenFields() {
        String json = "[{\"username\":\"hr\",\"password\":\"p@ss\",\"refreshToken\":\"t-123\"}]";
        String out = aspect.redact(json);
        assertFalse(out.contains("p@ss"));
        assertFalse(out.contains("t-123"));
        assertTrue(out.contains("\"username\":\"hr\""));
    }
}
