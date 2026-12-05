package com.zhida.framework.llm;

import com.zhida.framework.llm.mapper.AiCallLogMapper;
import com.zhida.framework.llm.mapper.LlmConfigMapper;
import com.zhida.framework.metrics.BusinessMetrics;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 装配路由客户端：application.yml 的 mock 为兜底，管理端 llm_config 可即时切换真实模型。
 *
 * <p>传输层由 {@code zhida.llm.engine} 选择：
 * <ul>
 *   <li>{@code spring-ai}（默认）：Spring AI Alibaba（DashScope 原生）+ Spring AI OpenAI 兼容客户端；</li>
 *   <li>{@code native}：自研 OpenAI 兼容 HTTP 客户端，保留为回滚开关。</li>
 * </ul>
 * 默认 spring-ai 是技术栈选择；留 native 是因为"换 SDK"这类改动必须有退路——
 * 线上某厂商协议对不上时，改一行配置即可回到自研实现，不用回滚发版。
 * 判定规则刻意简单：只有显式 {@code native} 走自研，其余取值一律 spring-ai，避免拼写差异导致线上行为漂移。
 */
@Slf4j
@Configuration
public class LlmConfiguration {

    @Bean
    public LlmClient llmClient(LlmProperties properties, LlmConfigMapper configMapper, AiCallLogMapper callLogMapper,
                               BusinessMetrics metrics, TokenCostService tokenCost,
                               @Value("${zhida.llm.engine:spring-ai}") String engine) {
        LlmTransport transport = "native".equalsIgnoreCase(engine)
                ? new NativeLlmTransport()
                : new SpringAiLlmTransport();
        log.info("[LLM] 引擎={} 传输={}", engine, transport.name());
        return new DbAwareLlmClient(properties, configMapper, callLogMapper, metrics, tokenCost, transport);
    }
}
