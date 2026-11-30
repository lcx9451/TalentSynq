package com.zhida.interview.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import com.zhida.common.api.PageResult;
import com.zhida.common.exception.BizException;
import com.zhida.framework.llm.ChatMessage;
import com.zhida.framework.llm.LlmClient;
import com.zhida.framework.llm.LlmRequest;
import com.zhida.framework.llm.LlmResponse;
import com.zhida.framework.llm.LlmScenes;
import com.zhida.framework.llm.LlmJsonUtil;
import com.zhida.framework.security.SecurityUtils;
import com.zhida.framework.storage.StorageService;
import com.zhida.framework.task.TaskService;
import com.zhida.interview.dto.InterviewDtos;
import com.zhida.interview.dto.InterviewDtos.AnswerReq;
import com.zhida.interview.dto.InterviewDtos.AnswerResp;
import com.zhida.framework.config.mapper.SysConfigMapper;
import com.zhida.interview.dto.InterviewDtos.CreateSessionReq;
import com.zhida.interview.dto.InterviewDtos.CreateSessionResp;
import com.zhida.interview.dto.InterviewDtos.NextQuestion;
import com.zhida.interview.dto.InterviewDtos.QaVO;
import com.zhida.interview.dto.InterviewDtos.ReportDetailResp;
import com.zhida.interview.dto.InterviewDtos.ReportVO;
import com.zhida.interview.dto.InterviewDtos.SessionVO;
import com.zhida.interview.entity.InterviewQa;
import com.zhida.interview.entity.InterviewQuestion;
import com.zhida.interview.entity.InterviewReport;
import com.zhida.interview.entity.InterviewSession;
import com.zhida.interview.entity.JobPosition;
import com.zhida.interview.mapper.InterviewQaMapper;
import com.zhida.interview.mapper.InterviewQuestionMapper;
import com.zhida.interview.mapper.InterviewReportMapper;
import com.zhida.interview.mapper.InterviewSessionMapper;
import com.zhida.interview.mapper.JobPositionRefMapper;
import com.zhida.interview.service.report.ReportJsonParser;
import com.zhida.interview.service.report.ReportModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 面试会话核心流程：开题、逐题问答、收尾；报告生成交给 InterviewReportAsyncService。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class InterviewService {

    private static final String STATUS_ONGOING = "ONGOING";
    private static final String STATUS_FINISHED = "FINISHED";

    private static final String TASK_TYPE_REPORT = "INTERVIEW_REPORT";
    private static final int VIDEO_MAX_BYTES = 200 * 1024 * 1024;
    private static final List<String> VIDEO_EXTS = List.of("webm", "mp4");
    private static final int CONTEXT_ROUNDS = 5;

    private static final String INTERVIEWER_SYSTEM_PROMPT = """
            你是一位资深的技术面试官，正在对候选人进行一对一模拟面试。要求：
            1. 一次只提出一个问题，问题要贴合候选人的回答自然追问或递进；
            2. 语气专业、简短，不要客套寒暄，不要重复提问；
            3. 严格只输出一个 JSON 对象，不要输出任何其他文字或代码块围栏，格式：
               {"feedback": "对候选人上一轮回答的简短点评（首次开题可为空字符串）", "nextQuestion": "下一道面试题", "referencePoints": "nextQuestion 这道题的参考答案要点（100字内，分号分隔关键点）", "shouldContinue": true 或 false}
            """;

    private final InterviewSessionMapper sessionMapper;
    private final SysConfigMapper configMapper;
    private final InterviewQaMapper qaMapper;
    private final InterviewQuestionMapper questionMapper;
    private final InterviewReportMapper reportMapper;
    private final JobPositionRefMapper jobPositionMapper;
    private final LlmClient llmClient;
    private final InterviewReportAsyncService reportAsyncService;
    private final TaskService taskService;
    private final StorageService storageService;
    private final Random random = new Random();

    // ==================== 会话 ====================

    /** 创建会话并生成第一题。 */
    public CreateSessionResp createSession(CreateSessionReq req) {
        Long userId = SecurityUtils.currentId();
        String direction = req.direction();
        Long positionId = req.positionId();
        if (positionId == null && !StringUtils.hasText(direction)) {
            throw new BizException("positionId 与 direction 至少提供一个");
        }
        String positionName = null;
        if (positionId != null) {
            JobPosition position = jobPositionMapper.selectById(positionId);
            if (position == null) {
                throw new BizException("职位不存在");
            }
            positionName = position.getName();
            if (!StringUtils.hasText(direction)) {
                direction = positionName;
            }
        }

        InterviewSession session = new InterviewSession();
        session.setUserId(userId);
        session.setPositionId(positionId);
        session.setDirection(direction);
        session.setStatus(STATUS_ONGOING);
        session.setMaxRounds(readIntConfig("interview.max_rounds", 5, 1, 10));
        sessionMapper.insert(session);

        NextQuestion first = firstQuestion(session, direction);
        InterviewQa qa = new InterviewQa();
        qa.setSessionId(session.getId());
        qa.setSeq(1);
        qa.setQuestion(first.question());
        qa.setQuestionSource(first.source());
        qaMapper.insert(qa);
        return new CreateSessionResp(session.getId(), first.seq(), first.question(), first.source());
    }

    /** 第一题：优先题库随机一题，无匹配题库时由 LLM 生成。 */
    private NextQuestion firstQuestion(InterviewSession session, String direction) {
        List<InterviewQuestion> pool = questionMapper.selectList(Wrappers.<InterviewQuestion>lambdaQuery()
                .like(InterviewQuestion::getPositionTag, direction)
                .orderByAsc(InterviewQuestion::getId));
        if (!pool.isEmpty()) {
            InterviewQuestion q = pool.get(random.nextInt(pool.size()));
            return new NextQuestion(1, q.getContent(), "BANK");
        }
        LlmNext next = llmNextQuestion(session, List.of(), null,
                "候选人的面试方向是「" + direction + "」，请作为面试官提出第一道开场面试题（feedback 为空字符串）。");
        String question = StringUtils.hasText(next.nextQuestion()) ? next.nextQuestion()
                : "请先做一个简单的自我介绍，并说说你为什么选择「" + direction + "」这个方向？";
        return new NextQuestion(1, question, "LLM");
    }

    /** 我的会话分页列表。 */
    public PageResult<SessionVO> pageSessions(long pageNum, long pageSize, String status) {
        Long userId = SecurityUtils.currentId();
        Page<InterviewSession> page = sessionMapper.selectPage(new Page<>(pageNum, pageSize),
                Wrappers.<InterviewSession>lambdaQuery()
                        .eq(InterviewSession::getUserId, userId)
                        .eq(StringUtils.hasText(status), InterviewSession::getStatus, status)
                        .orderByDesc(InterviewSession::getId));
        List<SessionVO> records = page.getRecords().stream().map(s -> {
            Long asked = qaMapper.selectCount(Wrappers.<InterviewQa>lambdaQuery()
                    .eq(InterviewQa::getSessionId, s.getId()));
            Long reportCount = reportMapper.selectCount(Wrappers.<InterviewReport>lambdaQuery()
                    .eq(InterviewReport::getSessionId, s.getId()));
            return SessionVO.of(s, positionName(s.getPositionId()), asked.intValue(), reportCount > 0);
        }).toList();
        return new PageResult<>(page.getTotal(), page.getPages(), page.getCurrent(), page.getSize(), records);
    }

    /** 会话详情：会话信息 + 全部 QA + 报告（若已生成）。 */
    public ReportDetailResp detail(Long id) {
        InterviewSession session = ownedSession(id);
        List<QaVO> qas = qaMapper.selectList(Wrappers.<InterviewQa>lambdaQuery()
                        .eq(InterviewQa::getSessionId, id)
                        .orderByAsc(InterviewQa::getSeq)).stream()
                .map(q -> new QaVO(q.getSeq(), q.getQuestion(), q.getQuestionSource(),
                        q.getAnswerText(), q.getAiFeedback(), q.getDurationSec(),
                        resolveAnswerPoints(q)))
                .toList();
        InterviewReport report = reportMapper.selectOne(Wrappers.<InterviewReport>lambdaQuery()
                .eq(InterviewReport::getSessionId, id));
        ReportVO reportVO = null;
        if (report != null) {
            reportVO = ReportVO.of(report, toDims(ReportJsonParser.parseDims(report.getDims())));
        }
        return new ReportDetailResp(session, qas, reportVO);
    }

    // ==================== 答题 ====================

    /**
     * 提交当前题的回答：
     * 1. 校验会话归属与状态；
     * 2. 写入最新未答题的 answer_text / duration_sec；
     * 3. 调 LLM（INTERVIEW_NEXT，jsonMode）得到点评与追问；
     * 4. 追加下一题或返回结束标记。
     */
    public AnswerResp answer(Long sessionId, AnswerReq req) {
        InterviewSession session = ownedSession(sessionId);
        if (!STATUS_ONGOING.equals(session.getStatus())) {
            throw new BizException("会话已结束");
        }
        InterviewQa current = qaMapper.selectOne(Wrappers.<InterviewQa>lambdaQuery()
                .eq(InterviewQa::getSessionId, sessionId)
                .isNull(InterviewQa::getAnswerText)
                .orderByAsc(InterviewQa::getSeq)
                .last("LIMIT 1"));
        if (current == null) {
            throw new BizException("没有待回答的题目");
        }
        current.setAnswerText(req.answerText());
        if (req.durationSec() != null) {
            current.setDurationSec(req.durationSec());
        }
        qaMapper.updateById(current);

        List<InterviewQa> history = recentContext(sessionId);
        int nextSeq = current.getSeq() + 1;
        boolean canContinue = nextSeq <= session.getMaxRounds();
        var next = llmNextQuestion(session, history, current,
                "这是第 " + nextSeq + " 轮提问，请根据候选人上一轮回答给出点评并追问或递进。");
        String feedback = StringUtils.hasText(next.feedback()) ? next.feedback() : "收到你的回答。";
        current.setAiFeedback(feedback);
        qaMapper.updateById(current);
        if (next.shouldContinue() && canContinue && StringUtils.hasText(next.nextQuestion())) {
            InterviewQa qa = new InterviewQa();
            qa.setSessionId(sessionId);
            qa.setSeq(nextSeq);
            qa.setQuestion(next.nextQuestion());
            qa.setQuestionSource("LLM");
            qa.setAnswerPoints(next.referencePoints());
            qaMapper.insert(qa);
            return AnswerResp.next(feedback, new NextQuestion(nextSeq, next.nextQuestion(), "LLM"));
        }
        return AnswerResp.finish(feedback);
    }

    // ==================== 收尾 ====================

    /**
     * 结束会话：可选上传录像；状态置 FINISHED；创建报告任务并异步生成。
     * 返回 taskId，前端轮询 /api/common/tasks/{taskId}。
     */
    public Long finish(Long sessionId, org.springframework.web.multipart.MultipartFile file) {
        InterviewSession session = ownedSession(sessionId);
        if (!STATUS_ONGOING.equals(session.getStatus())) {
            throw new BizException("会话已结束");
        }
        boolean videoAllowed = readIntConfig("interview.allow_video", 1, 0, 1) == 1;
        if (!videoAllowed) {
            file = null; // 管理端关闭录像：忽略上传文件
        }
        if (file != null && !file.isEmpty()) {
            String ext = extension(file.getOriginalFilename());
            if (!VIDEO_EXTS.contains(ext)) {
                throw new BizException("仅支持 webm/mp4 录像");
            }
            if (file.getSize() > VIDEO_MAX_BYTES) {
                throw new BizException("录像不能超过200MB");
            }
            String key = "interviews/" + session.getUserId() + "/" + sessionId + "." + ext;
            try (var in = file.getInputStream()) {
                storageService.put(key, in, file.getSize(), file.getContentType());
            } catch (BizException e) {
                throw e;
            } catch (Exception e) {
                log.error("保存面试录像失败 sessionId={}", sessionId, e);
                throw new BizException("保存录像失败，请稍后重试");
            }
            session.setVideoObjectKey(key);
            session.setVideoSize(file.getSize());
        }
        session.setStatus(STATUS_FINISHED);
        sessionMapper.updateById(session);

        var task = taskService.create(TASK_TYPE_REPORT, sessionId);
        reportAsyncService.generateReport(task.getId(), sessionId);
        return task.getId();
    }

    /** 中途放弃：状态置 FINISHED，不生成报告。 */
    public void abandon(Long sessionId) {
        InterviewSession session = ownedSession(sessionId);
        if (!STATUS_ONGOING.equals(session.getStatus())) {
            throw new BizException("会话已结束");
        }
        session.setStatus(STATUS_FINISHED);
        sessionMapper.updateById(session);
    }

    // ==================== 报告查询/导出 ====================

    /** 报告查询：未生成时抛 code=2 的业务异常，由前端结合任务轮询处理。 */
    public ReportVO report(Long sessionId) {
        ownedSession(sessionId);
        InterviewReport report = reportMapper.selectOne(Wrappers.<InterviewReport>lambdaQuery()
                .eq(InterviewReport::getSessionId, sessionId));
        if (report == null) {
            throw new BizException(2, "报告生成中");
        }
        return ReportVO.of(report, toDims(ReportJsonParser.parseDims(report.getDims())));
    }

    /** 标记报告已导出。 */
    public void markExported(Long sessionId) {
        InterviewReport report = reportMapper.selectOne(Wrappers.<InterviewReport>lambdaQuery()
                .eq(InterviewReport::getSessionId, sessionId));
        if (report != null && !Integer.valueOf(1).equals(report.getExported())) {
            report.setExported(1);
            reportMapper.updateById(report);
        }
    }

    // ==================== 内部工具 ====================

    /** 模型维度 → VO 维度。 */
    private static List<InterviewDtos.Dimension> toDims(List<ReportModel.Dim> dims) {
        return dims.stream()
                .map(d -> new InterviewDtos.Dimension(d.name(), d.score(), d.comment()))
                .toList();
    }

    /** 取当前会话，并校验归属当前用户。 */
    private InterviewSession ownedSession(Long sessionId) {
        InterviewSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BizException("会话不存在");
        }
        if (!session.getUserId().equals(SecurityUtils.currentId())) {
            throw new BizException(403, "无权访问该会话");
        }
        return session;
    }

    private String positionName(Long positionId) {
        if (positionId == null) {
            return null;
        }
        JobPosition position = jobPositionMapper.selectById(positionId);
        return position == null ? null : position.getName();
    }

    /** 最近 CONTEXT_ROUNDS 轮问答上下文（含当前题），控制 token 长度。 */
    private List<InterviewQa> recentContext(Long sessionId) {
        List<InterviewQa> all = qaMapper.selectList(Wrappers.<InterviewQa>lambdaQuery()
                .eq(InterviewQa::getSessionId, sessionId)
                .orderByAsc(InterviewQa::getSeq));
        int from = Math.max(0, all.size() - CONTEXT_ROUNDS);
        return all.subList(from, all.size());
    }

    /** 调 LLM 生成下一题（INTERVIEW_NEXT，jsonMode），返回解析后的结构。 */
    /** 读整型系统配置（限幅），默认值兜底。 */
    private int readIntConfig(String key, int defaultValue, int min, int max) {
        try {
            var cfg = configMapper.selectById(key);
            if (cfg != null && cfg.getConfigValue() != null) {
                int v = Integer.parseInt(cfg.getConfigValue().trim());
                return Math.max(min, Math.min(max, v));
            }
        } catch (Exception ignored) {
        }
        return defaultValue;
    }

    /** 参考答案解析：优先用已落库的（AI追问生成时写入），题库题按题目文本回查 answer_points。 */
    private String resolveAnswerPoints(InterviewQa qa) {
        if (StringUtils.hasText(qa.getAnswerPoints())) {
            return qa.getAnswerPoints();
        }
        if (!"BANK".equals(qa.getQuestionSource())) {
            return null;
        }
        InterviewQuestion banked = questionMapper.selectOne(Wrappers.<InterviewQuestion>lambdaQuery()
                .eq(InterviewQuestion::getContent, qa.getQuestion())
                .last("LIMIT 1"));
        return banked == null ? null : banked.getAnswerPoints();
    }

    private LlmNext llmNextQuestion(InterviewSession session, List<InterviewQa> history,
                                    InterviewQa lastAnswered, String extraInstruction) {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.system(INTERVIEWER_SYSTEM_PROMPT));
        if (StringUtils.hasText(session.getDirection())) {
            messages.add(ChatMessage.system("本场面试方向：" + session.getDirection()));
        }
        for (InterviewQa qa : history) {
            messages.add(ChatMessage.user("【第" + qa.getSeq() + "问】" + qa.getQuestion()));
            messages.add(ChatMessage.assistant("【候选人回答】"
                    + (qa.getAnswerText() == null ? "（未作答）" : qa.getAnswerText())));
        }
        String instruction = lastAnswered == null
                ? extraInstruction
                : "候选人刚回答了第 " + lastAnswered.getSeq() + " 题，请点评其回答（feedback）并决定是否追问。" + extraInstruction;
        messages.add(ChatMessage.user(instruction));
        LlmResponse resp = llmClient.chat(LlmRequest.json(LlmScenes.INTERVIEW_NEXT, messages));
        return parseLlmNext(resp.content());
    }

    private LlmNext parseLlmNext(String raw) {
        JsonNode root = LlmJsonUtil.extractJson(raw);
        String feedback = root.path("feedback").asText("");
        String refPoints = root.path("referencePoints").asText("");
        String question = root.path("nextQuestion").asText("");
        boolean shouldContinue = !root.has("shouldContinue") || root.path("shouldContinue").asBoolean(true);
        return new LlmNext(feedback, question, refPoints, shouldContinue);
    }

    private String extension(String filename) {
        if (!StringUtils.hasText(filename) || !filename.contains(".")) {
            return "";
        }
        return filename.substring(filename.lastIndexOf('.') + 1).toLowerCase();
    }

    /** LLM 追问解析结果。 */
    private record LlmNext(String feedback, String nextQuestion, String referencePoints, boolean shouldContinue) {
    }
}
