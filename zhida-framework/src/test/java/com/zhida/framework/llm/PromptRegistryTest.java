package com.zhida.framework.llm;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** 提示词版本与指纹：同一提示词必须稳定，改一个字必须变。 */
class PromptRegistryTest {

    @Test
    void 已登记场景返回声明版本() {
        assertEquals(3, PromptRegistry.version(LlmScenes.RESUME_SCORE));
        assertEquals(2, PromptRegistry.version(LlmScenes.RESUME_PARSE));
    }

    @Test
    void 未登记场景为0而不是报错() {
        assertEquals(0, PromptRegistry.version("UNKNOWN_SCENE"));
        assertEquals(0, PromptRegistry.version(null));
    }

    @Test
    void 相同消息指纹稳定且为16位小写十六进制() {
        List<ChatMessage> messages = List.of(ChatMessage.system("你是面试官"), ChatMessage.user("简历内容"));

        String first = PromptRegistry.fingerprint(messages);
        String second = PromptRegistry.fingerprint(messages);

        assertEquals(first, second);
        assertEquals(16, first.length());
        assertFalse(first.matches(".*[A-F].*"));
    }

    @Test
    void 文案变动会导致指纹变化() {
        String before = PromptRegistry.fingerprint(List.of(ChatMessage.system("给简历打分")));
        String after = PromptRegistry.fingerprint(List.of(ChatMessage.system("给简历打分。")));

        assertNotEquals(before, after);
    }

    @Test
    void 角色变动也会导致指纹变化() {
        String asSystem = PromptRegistry.fingerprint(List.of(ChatMessage.system("同一段文字")));
        String asUser = PromptRegistry.fingerprint(List.of(ChatMessage.user("同一段文字")));

        assertNotEquals(asSystem, asUser);
    }

    @Test
    void 空消息返回空指纹() {
        assertNull(PromptRegistry.fingerprint(null));
        assertNull(PromptRegistry.fingerprint(List.of()));
    }
}
