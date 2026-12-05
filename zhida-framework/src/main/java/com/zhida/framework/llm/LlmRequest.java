package com.zhida.framework.llm;

import java.util.List;

/**
 * 一次 LLM 调用请求。
 *
 * @param scene      业务场景（LlmScenes 常量）
 * @param messages   消息列表
 * @param jsonMode   true 时要求模型输出 JSON（response_format）
 * @param bizId      业务对象标识（resume:12 / session:5 / application:3），写入 ai_call_log 便于排障归因
 * @param jsonSchema 期望输出结构的 JSON Schema（由 {@link LlmSchemas} 从 DTO 生成）；
 *                   支持服务端 schema 的厂商会直接下发，其余厂商注入提示并由业务侧规则校验兜底
 */
public record LlmRequest(String scene, List<ChatMessage> messages, boolean jsonMode, String bizId, String jsonSchema) {

    public static LlmRequest of(String scene, List<ChatMessage> messages) {
        return of(scene, messages, null);
    }

    public static LlmRequest of(String scene, List<ChatMessage> messages, String bizId) {
        return new LlmRequest(scene, messages, false, bizId, null);
    }

    public static LlmRequest json(String scene, List<ChatMessage> messages) {
        return json(scene, messages, null);
    }

    public static LlmRequest json(String scene, List<ChatMessage> messages, String bizId) {
        return new LlmRequest(scene, messages, true, bizId, null);
    }

    /** 带 JSON Schema 的结构化输出请求。 */
    public static LlmRequest json(String scene, List<ChatMessage> messages, String bizId, String jsonSchema) {
        return new LlmRequest(scene, messages, true, bizId, jsonSchema);
    }
}
