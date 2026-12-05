package com.zhida.interview.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhida.common.exception.BizException;
import com.zhida.framework.llm.ChatMessage;
import com.zhida.framework.llm.LlmClient;
import com.zhida.framework.llm.LlmRequest;
import com.zhida.framework.llm.LlmResponse;
import com.zhida.framework.llm.LlmScenes;
import com.zhida.framework.task.TaskService;
import com.zhida.interview.entity.InterviewQa;
import com.zhida.interview.entity.InterviewReport;
import com.zhida.interview.entity.InterviewSession;
import com.zhida.interview.mapper.InterviewQaMapper;
import com.zhida.interview.mapper.InterviewReportMapper;
import com.zhida.interview.mapper.InterviewSessionMapper;
import com.zhida.interview.service.report.ReportJsonParser;
import com.zhida.interview.service.report.ReportModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * 面试报告异步生成（独立 Bean，避免同类自调用导致 @Async 失效）。
 * 汇总全部 QA 调 LlmClient(scene=INTERVIEW_REPORT, jsonMode)，结果写 interview_report（不存在则插入，存在则更新），任务 DONE。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class InterviewReportAsyncService {

    private static final String REPORT_SYSTEM_PROMPT = """
            你是一位严格的面试评估专家。你将收到一场模拟面试的完整问答记录，请输出面试评估报告。
            严格只输出一个 JSON 对象，不要输出任何解释、代码块围栏或多余文字，格式：
            {"totalScore": 0到100的数字, "dimensions": [{"name": "维度名", "score": 0到100的数字, "comment": "简短点评"}],
             "strengths": "优势总结", "weaknesses": "不足总结", "suggestions": "提升建议"}
            维度建议覆盖：专业能力、表达逻辑、岗位匹配、临场应变等 3-5 项。
            """;

    private final InterviewSessionMapper sessionMapper;
    private final InterviewQaMapper qaMapper;
    private final ReportDimWriter dimWriter;
    private final InterviewReportMapper reportMapper;
    private final LlmClient llmClient;
    private final TaskService taskService;
    private final ObjectMapper objectMapper;

    /** 异步生成报告；任何异常都记为任务 FAILED，不向上抛出。 */
    @Async("taskExecutor")
    public void generateReport(Long taskId, Long sessionId) {
        try {
            taskService.running(taskId);
            List<InterviewQa> qas = qaMapper.selectList(Wrappers.<InterviewQa>lambdaQuery()
                    .eq(InterviewQa::getSessionId, sessionId)
                    .orderByAsc(InterviewQa::getSeq));
            if (qas.isEmpty()) {
                throw new BizException("会话没有任何问答记录，无法生成报告");
            }
            InterviewSession session = sessionMapper.selectById(sessionId);
            StringBuilder transcript = new StringBuilder();
            transcript.append("面试方向：").append(session == null || session.getDirection() == null ? "通用" : session.getDirection()).append('\n');
            for (InterviewQa qa : qas) {
                transcript.append("【第").append(qa.getSeq()).append("问】").append(qa.getQuestion()).append('\n');
                transcript.append("【答】").append(qa.getAnswerText() == null ? "（未作答）" : qa.getAnswerText()).append('\n');
            }
            String userPrompt = """
                    以下是一次模拟面试的完整问答记录，请输出评估报告 JSON。
                    %s
                    """.formatted(transcript.toString());
            LlmResponse resp = llmClient.chat(LlmRequest.json(LlmScenes.INTERVIEW_REPORT,
                    List.of(ChatMessage.system(REPORT_SYSTEM_PROMPT), ChatMessage.user(userPrompt)),
                    "session:" + sessionId));
            ReportModel model = ReportJsonParser.parse(resp.content());

            InterviewReport report = reportMapper.selectOne(Wrappers.<InterviewReport>lambdaQuery()
                    .eq(InterviewReport::getSessionId, sessionId));
            boolean created = report == null;
            if (created) {
                report = new InterviewReport();
                report.setSessionId(sessionId);
            }
            report.setTotalScore(model.totalScore() == null ? null : BigDecimal.valueOf(model.totalScore()));
            report.setDims(objectMapper.writeValueAsString(model.dimensions()));
            report.setStrengths(model.strengths());
            report.setWeaknesses(model.weaknesses());
            report.setSuggestions(model.suggestions());
            report.setExported(0);
            if (created) {
                reportMapper.insert(report);
            } else {
                reportMapper.updateById(report);
            }
            // 维度分同步落成行：报告与统计口径在同一次生成里就位，不留给后续补录
            dimWriter.replaceFor(report.getId(), report.getDims());
            taskService.done(taskId, "报告已生成 reportId=" + report.getId());
        } catch (Exception e) {
            log.error("生成面试报告失败 sessionId={}", sessionId, e);
            taskService.failed(taskId, e.getMessage());
        }
    }
}
