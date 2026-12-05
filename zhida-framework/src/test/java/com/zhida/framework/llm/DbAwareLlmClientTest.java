package com.zhida.framework.llm;

import com.zhida.framework.llm.entity.LlmConfig;
import com.zhida.framework.llm.mapper.AiCallLogMapper;
import com.zhida.framework.llm.mapper.LlmConfigMapper;
import com.zhida.framework.metrics.BusinessMetrics;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 治理层与传输层解耦的契约测试。
 *
 * <p>这些断言与"用不用 Spring AI"无关：无论底层是自研 HTTP 还是 SDK，
 * 选配置、组装参数、重试一次、落 ai_call_log、记 token 的行为都必须一致。
 * 所以这里用假的 transport 验证，换 SDK 时这组测试不该改动。
 */
class DbAwareLlmClientTest {

    private final LlmProperties properties = new LlmProperties();
    private final LlmConfigMapper configMapper = mock(LlmConfigMapper.class);
    private final AiCallLogMapper callLogMapper = mock(AiCallLogMapper.class);
    private final BusinessMetrics metrics = mock(BusinessMetrics.class);
    private final TokenCostService tokenCost = mock(TokenCostService.class);
    private final LlmTransport transport = mock(LlmTransport.class);

    private DbAwareLlmClient client() {
        return new DbAwareLlmClient(properties, configMapper, callLogMapper, metrics, tokenCost, transport);
    }

    private void enabledConfig() {
        LlmConfig config = new LlmConfig();
        config.setId(1L);
        config.setProvider("deepseek");
        config.setBaseUrl("https://api.deepseek.com");
        config.setApiKey("sk-test");
        config.setModel("deepseek-chat");
        config.setTemperature(new java.math.BigDecimal("0.7"));
        config.setEnabled(1);
        config.setMock(0);
        when(configMapper.selectOne(any())).thenReturn(config);
    }

    @Test
    void 配置被解析成传输层参数_治理层不做协议假设() {
        enabledConfig();
        when(transport.name()).thenReturn("fake");
        when(transport.chat(any(), any())).thenReturn(
                new LlmResponse("ok", 10, 20, 5, "deepseek", "deepseek-chat", false));

        LlmResponse response = client().chat(LlmRequest.json("RESUME_SCORE", List.of(ChatMessage.user("hi")), "1"));

        assertEquals("ok", response.content());
        ArgumentCaptor<LlmTransport.ResolvedLlm> captor = ArgumentCaptor.forClass(LlmTransport.ResolvedLlm.class);
        verify(transport).chat(any(), captor.capture());
        LlmTransport.ResolvedLlm resolved = captor.getValue();
        assertEquals("deepseek", resolved.provider());
        assertEquals("https://api.deepseek.com", resolved.baseUrl());
        assertEquals("sk-test", resolved.apiKey());
        assertEquals("deepseek-chat", resolved.model());
        assertEquals(0.7, resolved.temperature());
        assertEquals(properties.getTimeoutSeconds(), resolved.timeoutSeconds());
    }

    @Test
    void 可重试异常会重试一次_不可重试直接抛出() {
        enabledConfig();
        when(transport.name()).thenReturn("fake");
        when(transport.chat(any(), any()))
                .thenThrow(new LlmException("超时", null, true))
                .thenReturn(new LlmResponse("ok", 1, 2, 3, "deepseek", "deepseek-chat", false));

        LlmResponse response = client().chat(LlmRequest.of("RESUME_SCORE", List.of(ChatMessage.user("hi"))));
        assertEquals("ok", response.content());
        verify(transport, times(2)).chat(any(), any());

        DeadTransport failing = new DeadTransport();
        DbAwareLlmClient another =
                new DbAwareLlmClient(properties, configMapper, callLogMapper, metrics, tokenCost, failing);
        assertThrows(LlmException.class,
                () -> another.chat(LlmRequest.of("RESUME_SCORE", List.of(ChatMessage.user("hi")))));
        assertEquals(1, failing.calls, "不可重试异常不应该被重试");
    }

    @Test
    void 成功调用落库并记token_失败也落一条success为0() {
        enabledConfig();
        when(transport.name()).thenReturn("fake");
        when(transport.chat(any(), any())).thenReturn(
                new LlmResponse("ok", 10, 20, 5, "deepseek", "deepseek-chat", false));

        client().chat(LlmRequest.json("RESUME_SCORE", List.of(ChatMessage.user("hi")), "1"));

        ArgumentCaptor<com.zhida.framework.llm.entity.AiCallLog> logCaptor =
                ArgumentCaptor.forClass(com.zhida.framework.llm.entity.AiCallLog.class);
        verify(callLogMapper).insert(logCaptor.capture());
        com.zhida.framework.llm.entity.AiCallLog entry = logCaptor.getValue();
        assertEquals("RESUME_SCORE", entry.getScene());
        assertEquals("deepseek", entry.getProvider());
        assertEquals(1, entry.getSuccess());
        assertEquals(10, entry.getTokensIn());
        verify(tokenCost).record(10, 20);
        verify(metrics).llmCall(anyString(), anyString(), org.mockito.ArgumentMatchers.eq(true),
                org.mockito.ArgumentMatchers.anyLong());

        when(transport.chat(any(), any())).thenThrow(new LlmException("挂了", null, false));
        assertThrows(LlmException.class,
                () -> client().chat(LlmRequest.of("RESUME_SCORE", List.of(ChatMessage.user("hi")))));
        ArgumentCaptor<com.zhida.framework.llm.entity.AiCallLog> failedCaptor =
                ArgumentCaptor.forClass(com.zhida.framework.llm.entity.AiCallLog.class);
        verify(callLogMapper, times(2)).insert(failedCaptor.capture());
        com.zhida.framework.llm.entity.AiCallLog failed = failedCaptor.getAllValues().get(1);
        assertEquals(0, failed.getSuccess());
        assertEquals("deepseek", failed.getProvider(), "失败记录也要能看出当时打算调谁");
        assertEquals("deepseek-chat", failed.getModel());
    }

    @Test
    void mock配置不发真实请求() {
        LlmConfig config = new LlmConfig();
        config.setMock(1);
        config.setEnabled(1);
        when(configMapper.selectOne(any())).thenReturn(config);
        when(transport.name()).thenReturn("fake");

        LlmResponse response = client().chat(LlmRequest.of("RESUME_SCORE", List.of(ChatMessage.user("hi"))));
        assertTrue(response.mock());
        verify(transport, times(0)).chat(any(), any());
    }

    /** 只统计被调用次数的假 transport，用来断言"不可重试异常不重试"。 */
    private static final class DeadTransport implements LlmTransport {
        private int calls;

        @Override
        public String name() {
            return "dead";
        }

        @Override
        public LlmResponse chat(LlmRequest request, ResolvedLlm config) {
            calls++;
            throw new LlmException("不可重试", null, false);
        }
    }
}
