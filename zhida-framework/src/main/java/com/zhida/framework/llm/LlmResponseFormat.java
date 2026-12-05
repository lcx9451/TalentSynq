package com.zhida.framework.llm;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 结构化输出的厂商能力分级。
 *
 * <p>同一个"按 JSON Schema 输出"，各家支持程度不一样：
 * <ul>
 *   <li>OpenAI 官方支持 {@code response_format.json_schema}，服务端按 schema 生成；</li>
 *   <li>DeepSeek 等服务 OpenAPI 兼容厂商只支持 {@code json_object}（保证是合法 JSON，但字段结构不管）；</li>
 *   <li>DashScope 原生协议连 {@code response_format} 都没有。</li>
 * </ul>
 * 所以这里不做"一刀切"，而是按能力分三档：服务端 schema → 服务端 JSON 模式 + 提示注入 schema → 仅提示注入。
 * 无论哪一档，业务侧还会做规则校验，schema 是"尽量约束"，校验是"最终兜底"。
 */
public final class LlmResponseFormat {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private LlmResponseFormat() {
    }

    /** 该厂商是否接受 {@code response_format.json_schema}。 */
    public static boolean schemaSupported(String provider, String baseUrl) {
        String url = baseUrl == null ? "" : baseUrl.toLowerCase();
        if (url.contains("api.openai.com")) {
            return true;
        }
        // "openai" 作为一个 provider 名通常指官方或自建代理，其它兼容厂商一律按不支持处理
        return "openai".equalsIgnoreCase(provider) && !url.contains("azure") && !url.contains("compatible");
    }

    /** 是否至少要发 JSON 模式（json_object）而不是自由文本。 */
    public static boolean jsonModeSupported(String provider, String baseUrl) {
        return !"dashscope".equalsIgnoreCase(provider) || (baseUrl != null && baseUrl.contains("compatible"));
    }

    /**
     * native 请求体里的 response_format 片段。
     * schema 为空或厂商不支持时退回 json_object；jsonMode 关闭时返回 null（不设置该字段）。
     *
     * <p>OpenAI 要求 {@code json_schema.schema} 是 JSON 对象而不是字符串，
     * 所以这里把文本 schema 解析成 Map；解析失败就退回 json_object，不让发请求这一步失败。
     */
    public static Map<String, Object> body(boolean jsonMode, String schemaJson, boolean schemaSupported) {
        if (!jsonMode) {
            return null;
        }
        if (schemaJson != null && !schemaJson.isBlank() && schemaSupported) {
            Map<String, Object> parsed = parse(schemaJson);
            if (parsed != null) {
                Map<String, Object> jsonSchema = new LinkedHashMap<>();
                jsonSchema.put("name", "structured_result");
                jsonSchema.put("schema", parsed);
                // strict=true 要求 required 覆盖全部字段、additionalProperties=false，
                // 由反射生成的 schema 不保证满足，强行开会 400；这里只做引导不做强校验
                jsonSchema.put("strict", false);
                Map<String, Object> format = new LinkedHashMap<>();
                format.put("type", "json_schema");
                format.put("json_schema", jsonSchema);
                return format;
            }
        }
        return Map.of("type", "json_object");
    }

    /** 把 schema 文本解析成对象；失败返回 null（调用方退回 json_object）。 */
    public static Map<String, Object> parse(String schemaJson) {
        try {
            return MAPPER.readValue(schemaJson, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 厂商不支持服务端 schema 时，把 schema 拼进 system 提示。
     * 供应商不一致的情况下，这是唯一能让模型"知道字段长什么样"的手段。
     */
    public static List<ChatMessage> withSchemaHint(List<ChatMessage> messages, String schemaJson) {
        if (schemaJson == null || schemaJson.isBlank()) {
            return messages;
        }
        String hint = """

                【输出格式】必须严格符合下面的 JSON Schema，只输出一个 JSON 对象：
                不要新增字段，不要改变字段名，枚举/数值范围必须落在 schema 允许的范围内。
                %s
                """.formatted(schemaJson);
        List<ChatMessage> result = new ArrayList<>(messages.size() + 1);
        boolean merged = false;
        for (ChatMessage message : messages) {
            if (!merged && "system".equalsIgnoreCase(message.role())) {
                result.add(new ChatMessage(message.role(), message.content() + hint));
                merged = true;
            } else {
                result.add(message);
            }
        }
        if (!merged) {
            result.add(0, new ChatMessage("system", hint.trim()));
        }
        return result;
    }
}
