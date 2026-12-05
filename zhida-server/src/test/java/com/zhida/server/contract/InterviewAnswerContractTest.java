package com.zhida.server.contract;

import com.zhida.common.exception.BizException;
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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 面试答题接口的 HTTP 契约：请求校验、登录态、配额先后顺序、异常到状态码的映射。
 * 用 standalone MockMvc，不启动 Spring 容器，跑得快也不依赖 MySQL/Redis。
 */
class InterviewAnswerContractTest {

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
    void answerReturnsFeedbackAndCountsQuotaAfterSuccess() throws Exception {
        when(interviewService.answer(eq(11L), any()))
                .thenReturn(AnswerResp.next("点评：思路清晰", new NextQuestion(2, "谈谈分布式事务", "LLM")));

        mvc.perform(post("/api/candidate/interviews/sessions/11/answer")
                        .contentType(APPLICATION_JSON)
                        .content("{\"answerText\":\"我先说结论\",\"seq\":1,\"durationSec\":30}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.feedback").value("点评：思路清晰"))
                .andExpect(jsonPath("$.data.nextQuestion.seq").value(2));

        verify(quotaService).check("CANDIDATE", 1L);
        verify(quotaService).incr("CANDIDATE", 1L);
    }

    @Test
    void answerToOthersSessionReturns403AndCountsNothing() throws Exception {
        when(interviewService.answer(eq(99L), any()))
                .thenThrow(new BizException(403, "无权访问该会话"));

        mvc.perform(post("/api/candidate/interviews/sessions/99/answer")
                        .contentType(APPLICATION_JSON)
                        .content("{\"answerText\":\"随便答\",\"seq\":1}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message").value("无权访问该会话"));

        verify(quotaService, never()).incr(any(), any());
    }

    @Test
    void emptyAnswerIsRejectedBeforeCallingService() throws Exception {
        mvc.perform(post("/api/candidate/interviews/sessions/11/answer")
                        .contentType(APPLICATION_JSON)
                        .content("{\"answerText\":\"  \",\"seq\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        verify(quotaService, never()).check(any(), any());
        verify(interviewService, never()).answer(any(), any());
    }

    @Test
    void quotaExceededBlocksCallWith429() throws Exception {
        org.mockito.Mockito.doThrow(new BizException(429, "今日AI调用次数已达上限（2次），请明日再试"))
                .when(quotaService).check("CANDIDATE", 1L);

        mvc.perform(post("/api/candidate/interviews/sessions/11/answer")
                        .contentType(APPLICATION_JSON)
                        .content("{\"answerText\":\"我的回答\",\"seq\":1}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(429))
                .andExpect(jsonPath("$.message").value("今日AI调用次数已达上限（2次），请明日再试"));

        verify(interviewService, never()).answer(any(), any());
    }
}
