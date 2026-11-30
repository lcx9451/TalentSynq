package com.zhida.framework.llm;

/** LLM 客户端统一接口：Mock 与 OpenAI 兼容 HTTP 实现可互换。 */
public interface LlmClient {

    LlmResponse chat(LlmRequest request);
}
