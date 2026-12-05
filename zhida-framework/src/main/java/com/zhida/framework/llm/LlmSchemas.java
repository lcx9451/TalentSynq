package com.zhida.framework.llm;

import org.springframework.ai.converter.BeanOutputConverter;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 用 Spring AI 的 {@link BeanOutputConverter} 从 Java 类型生成 JSON Schema。
 *
 * <p>为什么不用手写 schema 字符串：业务 DTO 已经用 record 定义了一次结构，
 * 再手写一份 schema 就有两个真相源，改字段必然漏改。这里由类型反射生成，
 * 结构变了 schema 自动跟着变；转换器按类型缓存，不会每次调用都反射。
 *
 * <p>生成的 schema 有两个用途：发给支持 {@code json_schema} 的厂商做服务端约束；
 * 不支持的服务商（如 DeepSeek 只认 {@code json_object}）则把 schema 注入提示词，
 * 再由业务侧的规则校验兜住关键字段。
 */
public final class LlmSchemas {

    private static final Map<Class<?>, BeanOutputConverter<?>> CONVERTERS = new ConcurrentHashMap<>();

    private LlmSchemas() {
    }

    /** JSON Schema 文本（用于提示注入与日志）。 */
    public static String json(Class<?> type) {
        return converter(type).getJsonSchema();
    }

    /** JSON Schema 结构化形式（用于 OpenAI 的 response_format.json_schema）。 */
    public static Map<String, Object> map(Class<?> type) {
        return converter(type).getJsonSchemaMap();
    }

    private static BeanOutputConverter<?> converter(Class<?> type) {
        return CONVERTERS.computeIfAbsent(type, BeanOutputConverter::new);
    }
}
