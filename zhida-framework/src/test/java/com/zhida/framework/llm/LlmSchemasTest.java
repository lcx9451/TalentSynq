package com.zhida.framework.llm;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** JSON Schema 生成与厂商能力分级的判定。 */
class LlmSchemasTest {

    /** 模拟业务 DTO：嵌套对象 + 数组 + 数值。 */
    record Demo(String name, Integer score, List<Item> items) {
        record Item(String label, Integer weight) {
        }
    }

    @Test
    void 从类型生成schema_包含嵌套字段与类型() {
        String schema = LlmSchemas.json(Demo.class);

        assertTrue(schema.contains("\"name\""), schema);
        assertTrue(schema.contains("\"score\""), schema);
        assertTrue(schema.contains("\"items\""), schema);
        assertTrue(schema.contains("\"label\""), "嵌套对象字段应出现在 schema 里");
        assertTrue(schema.contains("\"type\""), "schema 应带类型信息");
    }

    @Test
    void schemaMap可供OpenAI直接下发() {
        Map<String, Object> schema = LlmSchemas.map(Demo.class);

        assertNotNull(schema);
        assertEquals("object", schema.get("type"));
        assertTrue(schema.containsKey("properties"));
    }

    @Test
    void 同一类型的schema会被缓存() {
        assertEquals(LlmSchemas.json(Demo.class), LlmSchemas.json(Demo.class),
                "重复调用应得到完全一致的 schema（内部按类型缓存 converter）");
    }

    @Test
    void 厂商能力分级() {
        // 官方 OpenAI：支持服务端 json_schema
        assertTrue(LlmResponseFormat.schemaSupported("openai", "https://api.openai.com"));
        assertTrue(LlmResponseFormat.schemaSupported("openai", ""));
        // DeepSeek 等兼容厂商：只支持 json_object
        assertFalse(LlmResponseFormat.schemaSupported("deepseek", "https://api.deepseek.com"));
        assertFalse(LlmResponseFormat.schemaSupported("openai", "https://xxx.com/compatible-mode/v1"));
        assertFalse(LlmResponseFormat.schemaSupported("openai", "https://x.openai.azure.com"));
    }

    @Test
    void 支持时下发json_schema_不支持时退回json_object() {
        String schema = LlmSchemas.json(Demo.class);

        Map<String, Object> strict = LlmResponseFormat.body(true, schema, true);
        assertEquals("json_schema", strict.get("type"));
        @SuppressWarnings("unchecked")
        Map<String, Object> jsonSchema = (Map<String, Object>) strict.get("json_schema");
        assertTrue(jsonSchema.get("schema") instanceof Map, "schema 必须是对象，不能是字符串");
        assertEquals(Boolean.FALSE, jsonSchema.get("strict"), "反射 schema 不满足 strict 要求，默认关闭");

        Map<String, Object> relaxed = LlmResponseFormat.body(true, schema, false);
        assertEquals("json_object", relaxed.get("type"));

        assertNull(LlmResponseFormat.body(false, schema, true), "非 JSON 场景不设置 response_format");
    }

    @Test
    void schema注入到system消息且不改动原请求() {
        List<ChatMessage> origin = List.of(
                ChatMessage.system("你是评审专家"),
                ChatMessage.user("简历内容"));

        List<ChatMessage> injected = LlmResponseFormat.withSchemaHint(origin, "{\"type\":\"object\"}");

        assertEquals(2, injected.size());
        assertTrue(injected.get(0).content().startsWith("你是评审专家"));
        assertTrue(injected.get(0).content().contains("\"type\":\"object\""));
        assertEquals("简历内容", injected.get(1).content());
        assertEquals("你是评审专家", origin.get(0).content(), "原消息列表不能被修改");
    }

    @Test
    void 没有system消息时插入到最前面() {
        List<ChatMessage> injected = LlmResponseFormat.withSchemaHint(
                List.of(ChatMessage.user("hello")), "{\"type\":\"object\"}");

        assertEquals(2, injected.size());
        assertEquals("system", injected.get(0).role());
        assertEquals("hello", injected.get(1).content());
    }

    @Test
    void 空schema不注入() {
        List<ChatMessage> origin = List.of(ChatMessage.user("hello"));
        assertEquals(origin, LlmResponseFormat.withSchemaHint(origin, null));
        assertEquals(origin, LlmResponseFormat.withSchemaHint(origin, " "));
    }
}
