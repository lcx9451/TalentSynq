package com.zhida.interview.dto;

import com.zhida.interview.entity.InterviewReport;
import com.zhida.interview.entity.InterviewSession;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

/** 面试域请求/响应对象。 */
public final class InterviewDtos {

    private InterviewDtos() {
    }

    /** 题库增改请求。 */
    public record QuestionUpsertReq(
            @NotBlank(message = "题干不能为空") @Size(max = 1000, message = "题干最长1000字") String content,
            @NotBlank(message = "岗位方向不能为空") @Size(max = 64, message = "岗位方向最长64字") String positionTag,
            @NotBlank(message = "题型不能为空") String type,
            Integer difficulty,
            String answerPoints) {
    }

    /** 题库分页响应行。 */
    public record QuestionVO(Long id, String positionTag, String type, Integer difficulty,
                             String content, String answerPoints, LocalDateTime createTime) {
    }

    /** 创建会话请求：positionId / direction 至少一个。 */
    /**
     * 创建会话请求。
     *
     * @param positionId 关联职位（可空）
     * @param direction  面试方向（可空，与 positionId 至少一个）
     * @param resumeId   绑定的简历（可空）；非空时开题跳过通用题库、直接围绕这份简历提问
     */
    public record CreateSessionReq(Long positionId, String direction, Long resumeId) {
    }

    /** 创建会话响应：会话id + 第一题。 */
    public record CreateSessionResp(Long sessionId, Integer seq, String question, String source) {
    }

    /** 答题请求。seq 为客户端当前题号（可选，传了就能挡住重复提交）。 */
    public record AnswerReq(@NotBlank(message = "回答内容不能为空") String answerText,
                            Integer durationSec,
                            Integer seq) {
    }

    /** 会话列表行。 */
    public record SessionVO(Long id, Long positionId, String positionName, String direction, String status,
                            Integer maxRounds, Integer askedRounds, Boolean hasReport,
                            LocalDateTime createTime) {

        public static SessionVO of(InterviewSession s, String positionName, int askedRounds, boolean hasReport) {
            return new SessionVO(s.getId(), s.getPositionId(), positionName, s.getDirection(), s.getStatus(),
                    s.getMaxRounds(), askedRounds, hasReport, s.getCreateTime());
        }
    }

    /** 答题响应：下一题 或 结束标记。 */
    public record AnswerResp(String feedback, NextQuestion nextQuestion, Boolean finished) {

        public static AnswerResp next(String feedback, NextQuestion q) {
            return new AnswerResp(feedback, q, false);
        }

        public static AnswerResp finish(String feedback) {
            return new AnswerResp(feedback, null, true);
        }
    }

    /** 下一题。 */
    public record NextQuestion(Integer seq, String question, String source) {
    }

    /** 报告 VO。 */
    public record ReportVO(Long id, Long sessionId, Double totalScore, List<Dimension> dimensions,
                           String strengths, String weaknesses, String suggestions,
                           Integer exported, LocalDateTime createTime) {

        public static ReportVO of(InterviewReport r, List<Dimension> dims) {
            return new ReportVO(r.getId(), r.getSessionId(),
                    r.getTotalScore() == null ? null : r.getTotalScore().doubleValue(),
                    dims, r.getStrengths(), r.getWeaknesses(), r.getSuggestions(),
                    r.getExported(), r.getCreateTime());
        }
    }

    /** 报告维度。 */
    public record Dimension(String name, Double score, String comment) {
    }

    /** 报告详情响应。 */
    public record ReportDetailResp(InterviewSession session, List<QaVO> qas, ReportVO report, String resumeTitle) {
    }

    /** 会话详情 QA 行。 */
    public record QaVO(Integer seq, String question, String questionSource, String answerText,
                       String aiFeedback, Integer durationSec, String answerPoints) {
    }
}
