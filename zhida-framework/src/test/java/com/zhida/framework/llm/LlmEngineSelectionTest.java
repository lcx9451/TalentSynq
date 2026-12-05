package com.zhida.framework.llm;

import com.zhida.framework.llm.mapper.AiCallLogMapper;
import com.zhida.framework.llm.mapper.LlmConfigMapper;
import com.zhida.framework.metrics.BusinessMetrics;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/** zhida.llm.engine 开关与 DashScope 协议路由的判定。 */
class LlmEngineSelectionTest {

    private final LlmProperties properties = new LlmProperties();
    private final LlmConfigMapper configMapper = mock(LlmConfigMapper.class);
    private final AiCallLogMapper callLogMapper = mock(AiCallLogMapper.class);
    private final BusinessMetrics metrics = mock(BusinessMetrics.class);
    private final TokenCostService tokenCost = mock(TokenCostService.class);

    private LlmTransport transportOf(String engine) {
        LlmClient client = new LlmConfiguration().llmClient(properties, configMapper, callLogMapper,
                metrics, tokenCost, engine);
        return ((DbAwareLlmClient) client).transport();
    }

    @Test
    void 默认走spring_ai_仅显式native才走自研传输() {
        assertEquals("spring-ai", transportOf("spring-ai").name());
        assertEquals("spring-ai", transportOf("SPRING-AI").name());
        assertEquals("spring-ai", transportOf("").name());
        assertEquals("spring-ai", transportOf("typo").name());
        assertEquals("native-http", transportOf("native").name());
        assertEquals("native-http", transportOf("NATIVE").name());
    }

    @Test
    void 千问按baseUrl区分原生协议与兼容口() {
        // 管理端现存配置是 compatible-mode/v1，属 OpenAI 兼容口，不能当原生协议发
        assertFalse(SpringAiLlmTransport.nativeDashScope("dashscope",
                "https://dashscope.aliyuncs.com/compatible-mode/v1"));
        // 原生域名才走 DashScope 协议
        assertTrue(SpringAiLlmTransport.nativeDashScope("dashscope", "https://dashscope.aliyuncs.com"));
        // 其它厂商一律 OpenAI 兼容
        assertFalse(SpringAiLlmTransport.nativeDashScope("deepseek", "https://api.deepseek.com"));
        assertFalse(SpringAiLlmTransport.nativeDashScope(null, null));
    }
}
