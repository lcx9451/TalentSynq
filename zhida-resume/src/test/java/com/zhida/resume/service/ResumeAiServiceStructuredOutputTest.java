package com.zhida.resume.service;

import com.zhida.framework.llm.ChatMessage;
import com.zhida.framework.llm.LlmClient;
import com.zhida.framework.llm.LlmException;
import com.zhida.framework.llm.LlmRequest;
import com.zhida.framework.llm.LlmResponse;
import com.zhida.resume.dto.ResumeDtos;
import com.zhida.resume.service.ResumeAssembler.StructuredView;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 结构化输出与规则校验：schema 要下发，模型输出残缺时要报错重试而不是静默落空数据。
 */
class ResumeAiServiceStructuredOutputTest {

    private final LlmClient llmClient = mock(LlmClient.class);
    private final ResumeService resumeService = mock(ResumeService.class);
    private final ResumeAssembler assembler = mock(ResumeAssembler.class);

    private ResumeAiService service() {
        return new ResumeAiService(llmClient, resumeService, assembler);
    }

    private void respond(String content) {
        when(llmClient.chat(any())).thenReturn(
                new LlmResponse(content, 10, 20, 5, "deepseek", "deepseek-chat", false));
    }

    @Test
    void 解析请求携带由ParseResult生成的schema() {
        respond("""
                {"name":"张三","phone":null,"email":null,"intendedPosition":null,
                 "summary":"Java 后端","skills":[],"educations":[],"works":[],"projects":[]}
                """);

        ResumeDtos.ParseResult result = service().parse("简历原文：张三，Java 后端", "resume:1");

        assertEquals("张三", result.name());
        ArgumentCaptor<LlmRequest> captor = ArgumentCaptor.forClass(LlmRequest.class);
        verify(llmClient).chat(captor.capture());
        LlmRequest request = captor.getValue();
        assertTrue(request.jsonMode());
        assertTrue(request.jsonSchema() != null && request.jsonSchema().contains("\"name\""),
                "应带上 ParseResult 的 JSON Schema");
    }

    @Test
    void 解析结果全空时报可重试异常_不落空简历() {
        respond("""
                {"name":null,"phone":null,"email":null,"intendedPosition":null,
                 "summary":null,"skills":[],"educations":[],"works":[],"projects":[]}
                """);

        LlmException error = assertThrows(LlmException.class,
                () -> service().parse("简历原文", "resume:1"));
        assertTrue(error.isRetryable(), "残缺输出应交给客户端重试一次");
        assertTrue(error.getMessage().contains("解析结果为空"));
    }

    @Test
    void 评分超范围时报可重试异常() {
        StructuredView view = mock(StructuredView.class);
        when(resumeService.loadView(1L)).thenReturn(view);
        when(assembler.toPlainText(view)).thenReturn("简历内容");
        respond("""
                {"total":180,"dimensions":[{"name":"内容完整度","score":80,"comment":"ok"},
                 {"name":"亮点与量化","score":70,"comment":"ok"},
                 {"name":"关键词密度","score":60,"comment":"ok"}],
                 "problems":[],"suggestions":[]}
                """);

        LlmException error = assertThrows(LlmException.class, () -> service().score(1L));
        assertTrue(error.isRetryable());
        assertTrue(error.getMessage().contains("越界"));
    }

    @Test
    void 维度不足三个时报错_达标时正常返回() {
        StructuredView view = mock(StructuredView.class);
        when(resumeService.loadView(1L)).thenReturn(view);
        when(assembler.toPlainText(view)).thenReturn("简历内容");
        respond("""
                {"total":80,"dimensions":[{"name":"内容完整度","score":80,"comment":"ok"}],
                 "problems":[],"suggestions":[]}
                """);
        assertThrows(LlmException.class, () -> service().score(1L));

        respond("""
                {"total":80,"dimensions":[{"name":"内容完整度","score":80,"comment":"ok"},
                 {"name":"亮点与量化","score":75,"comment":"ok"},
                 {"name":"格式结构","score":70,"comment":"ok"}],
                 "problems":["缺量化"],"suggestions":["补指标"]}
                """);
        ResumeDtos.ScoreResp resp = service().score(1L);
        assertEquals(80, resp.total());
        assertEquals(3, resp.dimensions().size());
        assertFalse(resp.problems().isEmpty());
    }
}
