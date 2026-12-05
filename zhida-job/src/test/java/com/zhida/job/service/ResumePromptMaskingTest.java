package com.zhida.job.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhida.resume.dto.ResumeDtos.BaseInfo;
import com.zhida.resume.dto.ResumeDtos.ParseResult;
import com.zhida.resume.service.ResumeAssembler;
import com.zhida.resume.service.ResumeAssembler.StructuredView;
import com.zhida.resume.service.ResumeParseSupport;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 送 LLM 的简历提示文本必须脱敏：手机号、邮箱不能原样出现在提示词里。 */
class ResumePromptMaskingTest {

    private final ResumeAssembler assembler = new ResumeAssembler(new ObjectMapper());

    @Test
    void promptTextHidesContact() {
        StructuredView view = new StructuredView(
                new BaseInfo("张三", "13912345678", "zhangsan@example.com", "Java后端"),
                "五年后端经验",
                List.of(), List.of(), List.of(), List.of());

        String text = assembler.toPlainText(view);

        assertFalse(text.contains("13912345678"), "手机号泄漏到提示词");
        assertFalse(text.contains("zhangsan@example.com"), "邮箱泄漏到提示词");
        assertTrue(text.contains("139****5678"));
        assertTrue(text.contains("zh***@example.com"));
        assertTrue(text.contains("张三"), "姓名保留（模型需要知道候选人是谁）");
    }

    @Test
    void restoresMaskedContactFromOriginalText() {
        String original = "张三 电话 13912345678 邮箱 zhangsan@example.com";
        ParseResult masked = new ParseResult("张三", "139****5678", "zh***@example.com",
                "Java后端", "简介", List.of(), List.of(), List.of(), List.of());

        ParseResult restored = ResumeParseSupport.restoreContact(masked, original);

        assertEquals("13912345678", restored.phone());
        assertEquals("zhangsan@example.com", restored.email());
        assertEquals("张三", restored.name());
    }
}
