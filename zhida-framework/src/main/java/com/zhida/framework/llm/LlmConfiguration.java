package com.zhida.framework.llm;

import com.zhida.framework.llm.mapper.AiCallLogMapper;
import com.zhida.framework.llm.mapper.LlmConfigMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 装配路由客户端：application.yml 的 mock 为兜底，管理端 llm_config 可即时切换真实模型。 */
@Configuration
public class LlmConfiguration {

    @Bean
    public LlmClient llmClient(LlmProperties properties, LlmConfigMapper configMapper, AiCallLogMapper callLogMapper) {
        return new DbAwareLlmClient(properties, configMapper, callLogMapper);
    }
}
