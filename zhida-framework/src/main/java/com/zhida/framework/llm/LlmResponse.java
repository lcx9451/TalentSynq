package com.zhida.framework.llm;

/** 一次 LLM 调用结果。 */
public record LlmResponse(String content, Integer tokensIn, Integer tokensOut,
                          long costMs, String provider, String model, boolean mock) {
}
