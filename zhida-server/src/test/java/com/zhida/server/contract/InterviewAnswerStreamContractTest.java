package com.zhida.server.contract;

import com.zhida.framework.handler.GlobalExceptionHandler;
import com.zhida.framework.llm.AiQuotaService;
import com.zhida.framework.security.LoginUser;
import com.zhida.interview.controller.InterviewCandidateController;
import com.zhida.interview.dto.InterviewDtos.AnswerResp;
import com.zhida.interview.dto.InterviewDtos.NextQuestion;
import com.zhida.interview.service.InterviewService;
import com.zhida.interview.service.report.InterviewReportPdfGenerator;
import com.zhida.system.mapper.SysUserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 流式答题接口的 SSE 契约：协议帧名、增量文本、结束帧里的完整结果，以及配额记账时机。
 *
 * <p>这条测试盯住的坑：SseEmitter 在虚拟线程里执行，SecurityContext 不会自动继承——
 * 之前漏了传递，真实调用直接返回 "未登录"，而一次性接口是好的，光看单测发现不了。
 */
class InterviewAnswerStreamContractTest {

    private InterviewService interviewService;
    private AiQuotaService quotaService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        interviewService = mock(InterviewService.class);
        quotaService = mock(AiQuotaService.class);
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new InterviewCandidateController(
                        interviewService, quotaService, mock(InterviewReportPdfGenerator.class), mock(SysUserMapper.class)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .build();
        LoginUser user = new LoginUser(1L, "candidate", "", "CANDIDATE");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void streamPushesDeltaFramesThenDoneWithFullResult() throws Exception {
        when(interviewService.answer(eq(11L), any(), any())).thenAnswer(invocation -> {
            Consumer<String> onText = invocation.getArgument(2);
            onText.accept("点评");
            onText.accept("清晰");
            return AnswerResp.next("点评清晰", new NextQuestion(2, "谈谈分布式事务", "LLM"));
        });

        MvcResult pending = mvc.perform(post("/api/candidate/interviews/sessions/11/answer/stream")
                        .contentType(APPLICATION_JSON)
                        .content("{\"answerText\":\"我先说结论\",\"seq\":1}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        MvcResult finished = mvc.perform(asyncDispatch(pending))
                .andExpect(status().isOk())
                .andReturn();
        String body = finished.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertTrue(body.contains("event:delta"), "应有增量帧，实际：" + body);
        assertTrue(body.contains("\"text\":\"点评\""), "增量帧应带文本，实际：" + body);
        assertTrue(body.contains("\"text\":\"清晰\""), "第二段增量也应推送，实际：" + body);
        assertTrue(body.contains("event:done"), "应有结束帧，实际：" + body);
        assertTrue(body.contains("\"feedback\":\"点评清晰\""), "结束帧应带完整结果，实际：" + body);
        assertTrue(body.contains("\"nextQuestion\""), "结束帧应带下一题，实际：" + body);
        verify(quotaService).incr("CANDIDATE", 1L);
    }

    @Test
    void streamReportsBusinessErrorAsErrorFrameInsteadOfHanging() throws Exception {
        when(interviewService.answer(eq(11L), any(), any()))
                .thenThrow(new com.zhida.common.exception.BizException("该题已提交，请勿重复作答"));

        MvcResult pending = mvc.perform(post("/api/candidate/interviews/sessions/11/answer/stream")
                        .contentType(APPLICATION_JSON)
                        .content("{\"answerText\":\"重复提交\",\"seq\":1}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        String body = mvc.perform(asyncDispatch(pending)).andReturn().getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(body.contains("event:error"), "应回错误帧而不是空流，实际：" + body);
        assertTrue(body.contains("该题已提交"), "错误帧应带业务原因，实际：" + body);
    }
}
