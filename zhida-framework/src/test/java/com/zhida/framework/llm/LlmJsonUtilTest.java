package com.zhida.framework.llm;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LLM 输出解析的容错测试。
 * 大模型并不保证严格 JSON：可能带 markdown 围栏、前后缀说明、字符串里含花括号。
 * 这里是"提示词约束失效时系统还能不能跑"的最后一道防线。
 */
class LlmJsonUtilTest {

    record Answer(String verdict, String comment) {
    }

    @Test
    void parsesPlainJson() {
        JsonNode node = LlmJsonUtil.extractJson("{\"verdict\":\"PASS\",\"score\":88}");
        assertEquals("PASS", node.path("verdict").asText());
        assertEquals(88, node.path("score").asInt());
    }

    @Test
    void stripsMarkdownFence() {
        String raw = "```json\n{\"verdict\":\"REVIEW\"}\n```";
        assertEquals("REVIEW", LlmJsonUtil.extractJson(raw).path("verdict").asText());
    }

    @Test
    void stripsFenceWithoutLanguageTag() {
        String raw = "```\n{\"a\":1}\n```";
        assertEquals(1, LlmJsonUtil.extractJson(raw).path("a").asInt());
    }

    @Test
    void toleratesLeadingAndTrailingProse() {
        String raw = "好的，以下是评估结果：{\"verdict\":\"OUT\",\"score\":42} 希望有帮助。";
        JsonNode node = LlmJsonUtil.extractJson(raw);
        assertEquals("OUT", node.path("verdict").asText());
        assertEquals(42, node.path("score").asInt());
    }

    @Test
    void toleratesBracesInsideStringLiteral() {
        String raw = "prefix {\"comment\":\"用 { } 表示代码块\",\"score\":60} suffix";
        JsonNode node = LlmJsonUtil.extractJson(raw);
        assertEquals("用 { } 表示代码块", node.path("comment").asText());
        assertEquals(60, node.path("score").asInt());
    }

    @Test
    void toleratesEscapedQuotes() {
        String raw = "{\"comment\":\"他说\\\"再改改\\\"\",\"score\":70}";
        assertEquals("他说\"再改改\"", LlmJsonUtil.extractJson(raw).path("comment").asText());
    }

    @Test
    void skipsUnbalancedCandidateAndFindsNextObject() {
        String raw = "{\"broken\": tru {\"verdict\":\"PASS\"}";
        JsonNode node = LlmJsonUtil.extractJson(raw);
        assertEquals("PASS", node.path("verdict").asText());
    }

    @Test
    void parsesIntoRecord() {
        Answer answer = LlmJsonUtil.parse("```json\n{\"verdict\":\"PASS\",\"comment\":\"不错\"}\n```", Answer.class);
        assertEquals("PASS", answer.verdict());
        assertEquals("不错", answer.comment());
    }

    @Test
    void throwsOnBlankOutput() {
        assertThrows(LlmException.class, () -> LlmJsonUtil.extractJson("   "));
        assertThrows(LlmException.class, () -> LlmJsonUtil.extractJson(null));
    }

    @Test
    void throwsWhenNoJsonPresent() {
        LlmException e = assertThrows(LlmException.class,
                () -> LlmJsonUtil.extractJson("抱歉，我无法完成该请求。"));
        assertTrue(e.getMessage().contains("无法从模型输出中解析 JSON"));
    }

    @Test
    void throwsOnTypeMismatch() {
        assertThrows(LlmException.class,
                () -> LlmJsonUtil.parse("{\"verdict\":{\"nested\":1}}", Answer.class));
    }

    @Test
    void keepsArrayAtRoot() {
        JsonNode node = LlmJsonUtil.extractJson("[{\"a\":1},{\"a\":2}]");
        assertTrue(node.isArray());
        assertEquals(2, node.size());
        assertEquals(List.of(1, 2),
                List.of(node.get(0).path("a").asInt(), node.get(1).path("a").asInt()));
    }
}
