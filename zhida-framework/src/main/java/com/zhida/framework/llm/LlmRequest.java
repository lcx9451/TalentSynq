package com.zhida.framework.llm;

import java.util.List;

/**
 * 一次 LLM 调用请求。
 *
 * @param scene          业务场景（LlmScenes 常量）
 * @param messages       消息列表
 * @param jsonMode       true 时强制模型输出 JSON（response_format=json_object）
 */
public record LlmRequest(String scene, List<ChatMessage> messages, boolean jsonMode) {

    public static LlmRequest of(String scene, List<ChatMessage> messages) {
        return new LlmRequest(scene, messages, false);
    }

    public static LlmRequest json(String scene, List<ChatMessage> messages) {
        return new LlmRequest(scene, messages, true);
    }
}
