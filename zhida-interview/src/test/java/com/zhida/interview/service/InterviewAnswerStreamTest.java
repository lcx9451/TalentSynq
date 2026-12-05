package com.zhida.interview.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.zhida.framework.llm.LlmJsonUtil;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 流式点评切分：模型输出是"点评 + ###JSON + JSON"两段式，前端只能看到第一段。
 * 这里盯住两件事——不该露的 JSON 一个字符都不能露，该露的点评一个字符都不能少。
 */
class InterviewAnswerStreamTest {

    private static final String FULL = """
            你提到的索引失效场景是对的，但没有说清最左前缀失效的具体条件。
            另外 EXPLAIN 的 type 列你只说了 ALL，再补充一下 range 和 index 的区别会更好。
            ###JSON
            {"feedback":"索引场景基本正确，最左前缀条件需补全","nextQuestion":"说说覆盖索引为什么能避免回表？","referencePoints":"索引包含查询列;不回表;索引下推","shouldContinue":true}
            """;

    @Test
    void streamsOnlyReviewTextAndNeverLeaksJson() {
        InterviewAnswerStream splitter = new InterviewAnswerStream();
        StringBuilder visible = new StringBuilder();
        // 按 7 个字符一片喂，模拟真实 chunk 边界（必然切在分隔符中间）
        for (int i = 0; i < FULL.length(); i += 7) {
            visible.append(splitter.accept(FULL.substring(i, Math.min(FULL.length(), i + 7))));
        }
        visible.append(splitter.flush());

        String shown = visible.toString();
        assertFalse(shown.contains("###"), "分隔符不应出现在展示文本里");
        assertFalse(shown.contains("nextQuestion"), "JSON 字段不应出现在展示文本里");
        assertFalse(shown.contains("{"), "JSON 大括号不应出现在展示文本里");
        assertTrue(shown.contains("索引失效场景是对的"), "点评正文应完整展示");
        assertTrue(shown.contains("range 和 index 的区别"), "点评结尾应完整展示");
        assertEquals(splitter.reviewText(), shown.strip());
    }

    @Test
    void holdsBackMarkerPrefixInsteadOfFlushingIt() {
        InterviewAnswerStream splitter = new InterviewAnswerStream();
        // 第一块结束时尾部 6 个字符可能是 "###JSON" 的前缀，先扣着不下发
        String first = splitter.accept("点评写完了。##");
        assertEquals("点评", first);

        // 下一块确认了分隔符：扣着的那段是点评正文，要补推；分隔符之后一个字都不推
        String second = splitter.accept("#JSON{\"feedback\":\"ok\"}");
        assertEquals("写完了。", second);
        assertEquals("", splitter.accept("{\"nextQuestion\":\"q\"}"));
        assertEquals("点评写完了。", splitter.reviewText());
        assertEquals("{\"feedback\":\"ok\"}{\"nextQuestion\":\"q\"}", splitter.jsonPart());
    }

    @Test
    void flushReleasesTailWhenModelForgetsMarker() {
        InterviewAnswerStream splitter = new InterviewAnswerStream();
        List<String> chunks = new ArrayList<>();
        chunks.add(splitter.accept("模型只写了点评没有 JSON"));
        chunks.add(splitter.flush());
        String shown = String.join("", chunks);
        assertTrue(shown.endsWith("没有 JSON"), "没有分隔符时流结束要补齐尾部");
        assertTrue(splitter.jsonPart().isEmpty());
    }

    @Test
    void jsonPartWithCodeFenceStillParses() {
        // 模型偶尔会把 JSON 包进 ```json 围栏，extractJson 负责容错，这里验证这条兜底链没断
        InterviewAnswerStream splitter = new InterviewAnswerStream();
        splitter.accept("点评\n###JSON\n```json\n{\"feedback\":\"x\",\"nextQuestion\":\"y\"}\n```");
        JsonNode node = LlmJsonUtil.extractJson(splitter.jsonPart());
        assertEquals("x", node.path("feedback").asText());
        assertEquals("y", node.path("nextQuestion").asText());
    }
}
