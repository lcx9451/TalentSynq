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
import com.zhida.interview.entity.ResumeRefRow;
import com.zhida.interview.mapper.InterviewQaMapper;
import com.zhida.interview.mapper.InterviewQuestionMapper;
import com.zhida.interview.mapper.InterviewReportMapper;
import com.zhida.interview.mapper.InterviewSessionMapper;
import com.zhida.interview.mapper.JobPositionRefMapper;
import com.zhida.interview.mapper.ResumeContextMapper;
import com.zhida.interview.service.report.ReportJsonParser;
import com.zhida.interview.service.report.ReportModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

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

    private static final String INTERVIEWER_SYSTEM_PROMPT = """
            你是一位资深的技术面试官，正在对候选人进行一对一模拟面试。要求：
            1. 一次只提出一个问题；每道新题必须换一个考察维度（实现细节 → 故障排查 → 方案取舍 → 容量评估 → 边界与异常），可以顺着同一段经历深挖，但不能换个说法重复问同一个知识点；
            2. 语气专业、简短，不要客套寒暄，不要重复提问；
            3. 严格只输出一个 JSON 对象，不要输出任何其他文字或代码块围栏，格式：
               {"feedback": "对候选人上一轮回答的简短点评（首次开题可为空字符串）", "nextQuestion": "下一道面试题", "shouldContinue": true 或 false}
            """;

    /**
     * 流式版本的面试官提示词：先输出给候选人看的自然语言点评，再输出结构化 JSON。
     *
     * <p>为什么流式要换提示词：流式接口的用户体验在于"点评逐字出现"，而 JSON 是给后端存的，
     * 没法边生成边展示。所以让模型把两段分开、用 ###JSON 作分隔，前端只显示分隔符之前的部分，
     * 后端只解析分隔符之后的部分。
     */
    private static final String INTERVIEWER_STREAM_PROMPT = """
            你是一位资深的技术面试官，正在对候选人进行一对一模拟面试。要求：
            1. 一次只提出一个问题；每道新题必须换一个考察维度（实现细节 → 故障排查 → 方案取舍 → 容量评估 → 边界与异常），可以顺着同一段经历深挖，但不能换个说法重复问同一个知识点；
            2. 语气专业、简短，不要客套寒暄，不要重复提问；
            3. 严格按下面两段格式输出，不要加代码块围栏：
               第一段：2~4 句自然语言点评，直接说给候选人听。这一段里禁止出现任何 JSON、大括号和字段名。
               第二段：单独一行输出 ###JSON，紧跟着输出一个 JSON 对象，格式：
               {"feedback": "把第一段点评压缩成一句（30字内）", "nextQuestion": "下一道面试题", "shouldContinue": true 或 false}
            """;

    /** 参考答案点按需生成用的提示词：只出要点，不出点评，避免把追问调用的输出体积又拉回来。 */
    private static final String POINTS_SYSTEM_PROMPT = """
            你是资深 Java 后端面试官。针对给定的面试题，给出参考答案要点。
            要求：3~5 个关键点，用中文分号分隔，总长不超过 100 字；只输出要点本身，
            不要写"参考答案："之类的前缀，不要解释，不要分段。
            """;

    private final InterviewSessionMapper sessionMapper;
    private final SysConfigMapper configMapper;
    private final InterviewQaMapper qaMapper;
    private final InterviewQuestionMapper questionMapper;
    private final InterviewReportMapper reportMapper;
    private final JobPositionRefMapper jobPositionMapper;
    private final ResumeContextMapper resumeContextMapper;
    private final LlmClient llmClient;
    private final InterviewReportAsyncService reportAsyncService;
    private final TaskService taskService;
    private final StorageService storageService;
    private final Random random = new Random();

    // ==================== 会话 ====================

    /**
     * 创建会话并生成第一题。
     *
     * <p>传了 resumeId 就进入"按简历追问"模式：开题跳过通用题库，改由 LLM 挑简历里
     * 最贴近方向的一段经历提问；后续每轮追问都带简历摘要。
     */
    public CreateSessionResp createSession(CreateSessionReq req) {
        Long userId = SecurityUtils.currentId();
        String direction = req.direction();
        Long positionId = req.positionId();
        Long resumeId = req.resumeId();
        if (positionId == null && !StringUtils.hasText(direction) && resumeId == null) {
            throw new BizException("positionId、direction 与 resumeId 至少提供一个");
        }
        // 校验简历归属：越权读别人的简历内容去面试，比越权看列表更严重
        if (resumeId != null) {
            ResumeRefRow resume = resumeContextMapper.findResume(resumeId);
            if (resume == null || !userId.equals(resume.getUserId())) {
                throw new BizException(403, "简历不存在或不属于当前用户");
            }
            if (!StringUtils.hasText(resumeSnippet(resumeId))) {
                throw new BizException("这份简历还没有可提问的内容，先补充经历或等待解析完成");
            }
            if (!StringUtils.hasText(direction)) {
                direction = ResumeContextAssembler.intendedPosition(resume.getBaseInfo());
                if (!StringUtils.hasText(direction)) {
                    direction = "通用";
                }
            }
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
        session.setResumeId(resumeId);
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

    /** 第一题：绑定简历时由 LLM 围绕简历开题；否则题库随机一题，无匹配时 LLM 生成。 */
    private NextQuestion firstQuestion(InterviewSession session, String direction) {
        if (session.getResumeId() != null) {
            LlmNext next = llmNextQuestion(session, List.of(), null, null,
                    "请围绕候选人的简历提出第一道面试题：挑他简历里最贴近本场方向的一段项目或一条技术栈，"
                            + "问具体的实现细节（怎么做、为什么这么做、遇到什么问题），不要问自我介绍。", null);
            if (StringUtils.hasText(next.nextQuestion())) {
                return new NextQuestion(1, next.nextQuestion(), "LLM");
            }
            // 模型失败才退回题库，保证"开始面试"这个动作不会因为一次调用失败就卡死
        }
        // 题库只有几十条，全量取出后在内存里做双向匹配：规则可读、可单测。
        // 之前用 position_tag LIKE '%方向%'，职位名"Java后端工程师"匹配不到标签"Java后端"，题库实际失效。
        List<InterviewQuestion> pool = questionMapper.selectList(Wrappers.<InterviewQuestion>lambdaQuery()
                        .orderByAsc(InterviewQuestion::getId))
                .stream()
                .filter(q -> directionMatches(q.getPositionTag(), direction))
                .toList();
        if (!pool.isEmpty()) {
            InterviewQuestion q = pool.get(random.nextInt(pool.size()));
            return new NextQuestion(1, q.getContent(), "BANK");
        }
        LlmNext next = llmNextQuestion(session, List.of(), null, null,
                "候选人的面试方向是「" + direction + "」，请作为面试官提出第一道开场面试题（feedback 为空字符串）。", null);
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
        List<InterviewSession> rows = page.getRecords();
        List<Long> sessionIds = rows.stream().map(InterviewSession::getId).toList();
        // 批量化：题目数、报告存在性、职位名各一次查询，避免每行 3 次往返（3N+1）
        Map<Long, Integer> askedMap = new HashMap<>();
        if (!sessionIds.isEmpty()) {
            for (Map<String, Object> row : qaMapper.countBySessionIds(sessionIds)) {
                askedMap.put(((Number) row.get("sid")).longValue(), ((Number) row.get("asked")).intValue());
            }
        }
        Set<Long> reportedIds = sessionIds.isEmpty() ? Set.of()
                : reportMapper.selectList(Wrappers.<InterviewReport>lambdaQuery()
                        .in(InterviewReport::getSessionId, sessionIds)
                        .select(InterviewReport::getSessionId)).stream()
                .map(InterviewReport::getSessionId).collect(Collectors.toSet());
        Map<Long, String> positionNames = positionNames(rows.stream()
                .map(InterviewSession::getPositionId).filter(Objects::nonNull).distinct().toList());
        List<SessionVO> records = rows.stream()
                // 注意 Map.of() 不接受 null key，positionId 为空时必须先判空
                .map(s -> SessionVO.of(s, s.getPositionId() == null ? null : positionNames.get(s.getPositionId()),
                        askedMap.getOrDefault(s.getId(), 0), reportedIds.contains(s.getId())))
                .toList();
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
        String resumeTitle = null;
        if (session.getResumeId() != null) {
            ResumeRefRow resume = resumeContextMapper.findResume(session.getResumeId());
            resumeTitle = resume == null ? null : resume.getTitle();
        }
        return new ReportDetailResp(session, qas, reportVO, resumeTitle);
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
        return answer(sessionId, req, null);
    }

    /**
     * {@link #answer(Long, AnswerReq)} 的流式版本：{@code onText} 非空时，模型边生成
     * 点评边回调，调用方（SSE 接口）负责往下推；返回值与一次性调用完全一致。
     */
    public AnswerResp answer(Long sessionId, AnswerReq req, java.util.function.Consumer<String> onText) {
        InterviewSession session = ownedSession(sessionId);
        if (!STATUS_ONGOING.equals(session.getStatus())) {
            throw new BizException("会话已结束");
        }
        // 优先按客户端回传的题号定题：重复提交/双击会被确定性拒绝（而不是被当成"答下一题"）
        InterviewQa current;
        if (req.seq() != null) {
            current = qaMapper.selectOne(Wrappers.<InterviewQa>lambdaQuery()
                    .eq(InterviewQa::getSessionId, sessionId)
                    .eq(InterviewQa::getSeq, req.seq())
                    .last("LIMIT 1"));
            if (current == null) {
                throw new BizException("题目不存在或不属于该会话");
            }
            if (StringUtils.hasText(current.getAnswerText())) {
                throw new BizException("该题已提交，请勿重复作答");
            }
        } else {
            // 兼容旧客户端：不传题号时取最早一道未答题
            current = qaMapper.selectOne(Wrappers.<InterviewQa>lambdaQuery()
                    .eq(InterviewQa::getSessionId, sessionId)
                    .isNull(InterviewQa::getAnswerText)
                    .orderByAsc(InterviewQa::getSeq)
                    .last("LIMIT 1"));
            if (current == null) {
                throw new BizException("没有待回答的题目");
            }
        }
        // 原子认领：并发下只有一个请求能把 answer_text 从 NULL 改为实际值
        int claimed = qaMapper.update(null, Wrappers.<InterviewQa>lambdaUpdate()
                .set(InterviewQa::getAnswerText, req.answerText())
                .set(req.durationSec() != null, InterviewQa::getDurationSec, req.durationSec())
                .eq(InterviewQa::getId, current.getId())
                .isNull(InterviewQa::getAnswerText));
        if (claimed == 0) {
            throw new BizException("该题已提交，请勿重复作答");
        }
        current.setAnswerText(req.answerText());
        if (req.durationSec() != null) {
            current.setDurationSec(req.durationSec());
        }

        Context ctx = recentContext(sessionId);
        int nextSeq = current.getSeq() + 1;
        boolean canContinue = nextSeq <= session.getMaxRounds();
        var next = llmNextQuestion(session, ctx.recent(), ctx.digest(), current,
                "这是第 " + nextSeq + " 轮提问，请根据候选人上一轮回答给出点评并追问或递进。", onText);
        String feedback = StringUtils.hasText(next.feedback()) ? next.feedback() : "收到你的回答。";
        current.setAiFeedback(feedback);
        qaMapper.updateById(current);
        if (next.shouldContinue() && canContinue && StringUtils.hasText(next.nextQuestion())) {
            InterviewQa qa = new InterviewQa();
            qa.setSessionId(sessionId);
            qa.setSeq(nextSeq);
            qa.setQuestion(next.nextQuestion());
            qa.setQuestionSource("LLM");
            // 参考答案点改为按需生成（见 answerPoints），这里不再让追问调用一并产出：
            // 12 轮长会话实测，光这一项就能把输出 token 砍掉一成以上，而候选人未必每题都看答案。
            qa.setAnswerPoints(next.referencePoints());
            try {
                qaMapper.insert(qa);
            } catch (org.springframework.dao.DuplicateKeyException e) {
                // 并发下同一 seq 已被写入（uk_session_seq 兜底），复用已存在的题目，保证接口幂等
                InterviewQa existing = qaMapper.selectOne(Wrappers.<InterviewQa>lambdaQuery()
                        .eq(InterviewQa::getSessionId, sessionId)
                        .eq(InterviewQa::getSeq, nextSeq)
                        .last("LIMIT 1"));
                if (existing == null) {
                    throw e;
                }
                return AnswerResp.next(feedback,
                        new NextQuestion(existing.getSeq(), existing.getQuestion(), existing.getQuestionSource()));
            }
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

    /** 标记报告已导出（只能标记自己的会话）。 */
    public void markExported(Long sessionId) {
        ownedSession(sessionId);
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

    /** 一次查出多个职位的名称（列表页批量化用）。 */
    private Map<Long, String> positionNames(List<Long> positionIds) {
        if (positionIds.isEmpty()) {
            return Map.of();
        }
        return jobPositionMapper.selectList(Wrappers.<JobPosition>lambdaQuery()
                        .in(JobPosition::getId, positionIds)
                        .select(JobPosition::getId, JobPosition::getName)).stream()
                .collect(Collectors.toMap(JobPosition::getId, p -> p.getName() == null ? "" : p.getName()));
    }

    /**
     * 最近 N 轮问答上下文（含当前题），N 由配置 `interview.context_rounds` 控制（默认 5，范围 1~20）。
     *
     * <p>为什么做成可配置而不是常量：这是"追问质量 vs token 成本"的直接旋钮。同一场面试，
     * 带满历史与只带最近 1 轮，第 5 轮的输入 token 能差一倍以上（实测见 docs/06 Q8）；
     * 演示环境想省钱可以调到 1~2，真实面试想保上下文就保持 5。
     */
    private Context recentContext(Long sessionId) {
        List<InterviewQa> all = qaMapper.selectList(Wrappers.<InterviewQa>lambdaQuery()
                .eq(InterviewQa::getSessionId, sessionId)
                .orderByAsc(InterviewQa::getSeq));
        int rounds = readIntConfig("interview.context_rounds", 5, 1, 20);
        int from = Math.max(0, all.size() - rounds);
        // 窗口外的那部分不直接丢：压成百来字摘要，避免窗口调小后模型反复问同一个点
        boolean digestEnabled = readIntConfig("interview.context_digest", 1, 0, 1) == 1;
        String digest = digestEnabled
                ? InterviewContextDigest.build(all.subList(0, from))
                : null;
        return new Context(all.subList(from, all.size()), digest);
    }

    /** 一次拼 prompt 的上下文切片：窗口内原文 + 窗口外摘要（可空）。 */
    private record Context(List<InterviewQa> recent, String digest) {
    }

    /**
     * 读取并裁剪绑定简历，返回给 prompt 用的摘要；简历被删除或内容为空时返回 null。
     *
     * <p>为什么每次重新读而不是在建会话时存快照：面试只有 5 轮、一两分钟，
     * 简历在此期间被改的概率很低；而存一份快照要再写一张表或一个大 JSON 列，
     * 收益不抵复杂度（什么时候需要"按当时的简历复盘"，再补快照）。
     */
    private String resumeSnippet(Long resumeId) {
        ResumeRefRow row = resumeContextMapper.findResume(resumeId);
        if (row == null) {
            return null;
        }
        return ResumeContextAssembler.assemble(row,
                resumeContextMapper.findItems(resumeId),
                resumeContextMapper.findSkills(resumeId));
    }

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

    /**
     * 题库标签与面试方向是否匹配：双向包含，但英文/数字要求词边界，避免 "Java" 命中 "JavaScript"。
     * 例：标签"Java后端" ↔ 方向"Java后端工程师" 命中；标签"Java" vs 方向"JavaScript开发" 不命中。
     */
    static boolean directionMatches(String tag, String direction) {
        if (!StringUtils.hasText(tag) || !StringUtils.hasText(direction)) {
            return false;
        }
        String t = normalizeKey(tag);
        String d = normalizeKey(direction);
        return containsToken(d, t) || containsToken(t, d);
    }

    private static String normalizeKey(String text) {
        return text.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT);
    }

    /** 子串命中且两侧不能紧邻英文/数字（中文边界视为分隔符）。 */
    private static boolean containsToken(String haystack, String needle) {
        int idx = haystack.indexOf(needle);
        while (idx >= 0) {
            int end = idx + needle.length();
            boolean leftOk = idx == 0 || !isWordChar(haystack.charAt(idx - 1));
            boolean rightOk = end == haystack.length() || !isWordChar(haystack.charAt(end));
            if (leftOk && rightOk) {
                return true;
            }
            idx = haystack.indexOf(needle, idx + 1);
        }
        return false;
    }

    private static boolean isWordChar(char c) {
        return c < 128 && (Character.isLetterOrDigit(c) || c == '+' || c == '#');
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

    /**
     * 按需生成某道题的参考答案要点：已有（题库自带或之前生成过）就直接返回，
     * 没有才调一次模型并落库，同一个候选人反复点只烧一次 token。
     */
    public String answerPoints(Long sessionId, int seq) {
        InterviewSession session = ownedSession(sessionId);
        InterviewQa qa = qaMapper.selectOne(Wrappers.<InterviewQa>lambdaQuery()
                .eq(InterviewQa::getSessionId, sessionId)
                .eq(InterviewQa::getSeq, seq)
                .last("LIMIT 1"));
        if (qa == null) {
            throw new BizException("题目不存在或不属于该会话");
        }
        String existing = resolveAnswerPoints(qa);
        if (StringUtils.hasText(existing)) {
            return existing;
        }
        StringBuilder ask = new StringBuilder();
        ask.append("【面试题】").append(qa.getQuestion()).append('\n');
        if (StringUtils.hasText(session.getDirection())) {
            ask.append("【面试方向】").append(session.getDirection()).append('\n');
        }
        LlmResponse resp = llmClient.chat(LlmRequest.of(LlmScenes.INTERVIEW_POINTS,
                List.of(ChatMessage.system(POINTS_SYSTEM_PROMPT), ChatMessage.user(ask.toString())),
                "qa:" + qa.getId()));
        String points = resp.content() == null ? "" : resp.content().trim();
        if (!StringUtils.hasText(points)) {
            throw new BizException("参考答案生成失败，请稍后重试");
        }
        qa.setAnswerPoints(points);
        qaMapper.updateById(qa);
        return points;
    }

    private LlmNext llmNextQuestion(InterviewSession session, List<InterviewQa> history, String earlierDigest,
                                    InterviewQa lastAnswered, String extraInstruction,
                                    java.util.function.Consumer<String> onText) {
        boolean streaming = onText != null;
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.system(streaming ? INTERVIEWER_STREAM_PROMPT : INTERVIEWER_SYSTEM_PROMPT));
        if (StringUtils.hasText(session.getDirection())) {
            messages.add(ChatMessage.system("本场面试方向：" + session.getDirection()));
        }
        // 绑定简历时，每一轮都带一份裁剪过的简历摘要：追问必须落在候选人真写过的项目与技能上
        if (session.getResumeId() != null) {
            String snippet = resumeSnippet(session.getResumeId());
            if (StringUtils.hasText(snippet)) {
                messages.add(ChatMessage.system(snippet
                        + "\n【要求】提问必须落在这份简历里的具体项目或技能上，考察他实际做了什么、为什么这么做；"
                        + "简历里没有的内容不要编造，也不要重复问已经问过的点。"));
            }
        }
        // 窗口外的早期轮次只留一段压缩摘要：既保住"问过什么"，又不把 token 拉回满量级
        if (StringUtils.hasText(earlierDigest)) {
            messages.add(ChatMessage.system(earlierDigest));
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
        String bizId = "session:" + session.getId();
        if (!streaming) {
            LlmResponse resp = llmClient.chat(LlmRequest.json(LlmScenes.INTERVIEW_NEXT, messages, bizId));
            return parseLlmNext(resp.content());
        }

        InterviewAnswerStream splitter = new InterviewAnswerStream();
        // 流式走普通文本模式：json_object 模式会强制整段是 JSON，和"先点评后 JSON"冲突
        LlmResponse resp = llmClient.chatStream(LlmRequest.of(LlmScenes.INTERVIEW_NEXT, messages, bizId), delta -> {
            String visible = splitter.accept(delta);
            if (!visible.isEmpty()) {
                onText.accept(visible);
            }
        });
        String tail = splitter.flush();
        if (!tail.isEmpty()) {
            onText.accept(tail);
        }
        // 模型没给分隔符（或 JSON 写坏）时，点评照常展示，追问改用一次非流式重取，不让面试卡死
        if (!StringUtils.hasText(splitter.jsonPart())) {
            log.warn("[INTERVIEW] 流式输出缺少 JSON 段，回退非流式重取 session={} 全文={}B", session.getId(), resp.content().length());
            LlmNext fallback = llmNextQuestion(session, history, earlierDigest, lastAnswered, extraInstruction, null);
            String review = splitter.reviewText();
            return new LlmNext(StringUtils.hasText(review) ? review : fallback.feedback(),
                    fallback.nextQuestion(), fallback.referencePoints(), fallback.shouldContinue());
        }
        try {
            LlmNext parsed = parseLlmNext(splitter.jsonPart());
            String review = splitter.reviewText();
            return new LlmNext(StringUtils.hasText(parsed.feedback()) ? parsed.feedback() : review,
                    parsed.nextQuestion(), parsed.referencePoints(), parsed.shouldContinue());
        } catch (Exception e) {
            log.warn("[INTERVIEW] 流式 JSON 段解析失败，回退非流式重取 session={} err={}", session.getId(), e.getMessage());
            LlmNext fallback = llmNextQuestion(session, history, earlierDigest, lastAnswered, extraInstruction, null);
            String review = splitter.reviewText();
            return new LlmNext(StringUtils.hasText(review) ? review : fallback.feedback(),
                    fallback.nextQuestion(), fallback.referencePoints(), fallback.shouldContinue());
        }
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
