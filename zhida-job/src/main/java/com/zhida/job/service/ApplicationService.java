package com.zhida.job.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhida.common.api.PageResult;
import com.zhida.common.exception.BizException;
import com.zhida.framework.llm.ChatMessage;
import com.zhida.framework.llm.LlmClient;
import com.zhida.framework.llm.LlmRequest;
import com.zhida.framework.llm.LlmScenes;
import com.zhida.framework.security.SecurityUtils;
import com.zhida.framework.storage.StorageService;
import com.zhida.framework.task.TaskService;
import com.zhida.job.dto.JobDtos;
import com.zhida.job.dto.JobDtos.ApplicationDetailVO;
import com.zhida.job.dto.JobDtos.ApplicationListVO;
import com.zhida.job.dto.JobDtos.ApplicationStatusReq;
import com.zhida.job.dto.JobDtos.ApplyReq;
import com.zhida.job.dto.JobDtos.FilterResultVO;
import com.zhida.job.dto.JobDtos.MyApplicationVO;
import com.zhida.job.dto.JobDtos.ResumeDigest;
import com.zhida.job.dto.JobDtos.UploadResp;
import com.zhida.job.entity.JobApplication;
import com.zhida.job.entity.JobPosition;
import com.zhida.job.filter.FilterEngine;
import com.zhida.job.filter.FilterResult;
import com.zhida.job.filter.HardRules;
import com.zhida.job.filter.ResumeProfile;
import com.zhida.job.mapper.JobApplicationMapper;
import com.zhida.resume.dto.ResumeDtos.BaseInfo;
import com.zhida.resume.entity.Resume;
import com.zhida.resume.entity.ResumeItem;
import com.zhida.resume.entity.ResumeSkill;
import com.zhida.resume.mapper.ResumeItemMapper;
import com.zhida.resume.mapper.ResumeMapper;
import com.zhida.resume.mapper.ResumeSkillMapper;
import com.zhida.resume.service.ResumeAssembler;
import com.zhida.resume.service.ResumeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 投递/筛选池聚合服务：
 * - 求职者投递（同步硬过滤写 filter_result）；
 * - HR 批量上传（事务内建 resume(user_id=0) + application(UPLOAD) + sys_task(RESUME_PARSE)，
 *   事务提交后触发 {@link JobParseWorker} 异步解析）；
 * - 筛选池分页 / 详情 / AI 评语（单份即时 + 批量异步任务）/ HR 决策。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApplicationService {

    public static final String TASK_TYPE_RESUME_PARSE = "RESUME_PARSE";
    public static final String TASK_TYPE_RESUME_COMMENT = "RESUME_COMMENT";

    private static final Set<String> ALLOWED_EXT = Set.of("pdf", "doc", "docx");
    private static final DateTimeFormatter DTF = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** RESUME_COMMENT 提示词（非 JSON 模式，纯文本评语）。 */
    private static final String COMMENT_SYSTEM_PROMPT = """
            你是资深 HR 顾问，请针对给定候选人简历与目标岗位要求，输出一段 200 字以内的中文综合评语，
            内容涵盖：1) 简历与岗位要求的匹配度；2) 候选人核心亮点（量化优先）；3) 主要风险点或待核实项；
            4) 面试建议追问方向与结论（是否建议进入面试）。直接输出评语正文，不要 JSON、不要标题前缀。""";

    private final JobApplicationMapper applicationMapper;
    private final ResumeMapper resumeMapper;
    private final ResumeItemMapper resumeItemMapper;
    private final ResumeSkillMapper resumeSkillMapper;
    private final ResumeService resumeService;
    private final ResumeAssembler resumeAssembler;
    private final StorageService storageService;
    private final ResumeProfileBuilder profileBuilder;
    private final PositionService positionService;
    private final FilterEngine filterEngine;
    private final LlmClient llmClient;
    private final TaskService taskService;
    private final JobParseWorker parseWorker;
    private final JobCommentWorker commentWorker;

    // ==================== 求职者投递 ====================

    /** 求职者投递：校验简历归属与职位 OPEN，同步执行硬过滤写 filter_result。 */
    @Transactional
    public JobApplication apply(Long positionId, ApplyReq req) {
        Long userId = SecurityUtils.currentId();
        if (req == null || req.resumeId() == null) {
            throw new BizException("请选择要投递的简历");
        }
        JobPosition position = positionService.requireOpen(positionId);
        Resume resume = resumeService.requireExists(req.resumeId());
        if (!resume.getUserId().equals(userId)) {
            throw new BizException(403, "只能使用本人简历投递");
        }
        JobApplication application = new JobApplication();
        application.setPositionId(position.getId());
        application.setResumeId(resume.getId());
        application.setCandidateId(userId);
        application.setSource(JobApplication.SOURCE_APPLY);
        application.setStatus(JobApplication.STATUS_WAIT);
        application.setDeleted(0);
        applicationMapper.insert(application);
        // 投递后立即同步执行硬过滤
        application.setFilterResult(runHardFilter(position, resume.getId()));
        applicationMapper.updateById(application);
        log.info("求职者投递成功: applicationId={} positionId={} resumeId={} userId={}",
                application.getId(), positionId, resume.getId(), userId);
        return application;
    }

    /** 我的投递列表（含职位名/状态/过滤结论）。 */
    public PageResult<MyApplicationVO> myApplications(long pageNum, long pageSize, String status) {
        Long userId = SecurityUtils.currentId();
        Page<JobApplication> page = applicationMapper.selectPage(new Page<>(pageNum, pageSize),
                Wrappers.<JobApplication>lambdaQuery()
                        .eq(JobApplication::getCandidateId, userId)
                        .eq(JobApplication::getSource, JobApplication.SOURCE_APPLY)
                        .eq(StringUtils.hasText(status), JobApplication::getStatus, status)
                        .orderByDesc(JobApplication::getId));
        List<MyApplicationVO> records = page.getRecords().stream()
                .map(a -> MyApplicationVO.of(a, positionService.requireExists(a.getPositionId())))
                .toList();
        return new PageResult<>(page.getTotal(), page.getPages(), page.getCurrent(), page.getSize(), records);
    }

    // ==================== HR 批量上传 ====================

    /**
     * HR 批量上传简历到职位（事务内逐份：存文件 → 建 resume(user_id=0) → 建 application(UPLOAD)
     * → 建 sys_task(RESUME_PARSE)；事务提交后触发异步解析 Worker）。
     */
    @Transactional
    public UploadResp uploadResumes(Long positionId, List<MultipartFile> files) throws Exception {
        JobPosition position = positionService.requireExists(positionId);
        if (files == null || files.isEmpty()) {
            throw new BizException("请选择要上传的简历文件");
        }
        Long hrId = SecurityUtils.currentId();
        List<Long> applicationIds = new ArrayList<>();
        Long firstTaskId = null;
        List<Object[]> pending = new ArrayList<>();
        for (MultipartFile file : files) {
            if (file == null || file.isEmpty()) {
                continue;
            }
            String ext = extension(file.getOriginalFilename());
            if (!ALLOWED_EXT.contains(ext)) {
                throw new BizException("仅支持 pdf/doc/docx 格式: " + file.getOriginalFilename());
            }
            String objectKey = "positions/" + position.getId() + "/" + UUID.randomUUID() + "." + ext;
            try (InputStream in = file.getInputStream()) {
                storageService.put(objectKey, in, file.getSize(), file.getContentType());
            }
            Resume resume = new Resume();
            resume.setUserId(0L);
            resume.setTitle(stripExt(file.getOriginalFilename()));
            resume.setStatus("DRAFT");
            resume.setDeleted(0);
            resume.setFileObjectKey(objectKey);
            resumeMapper.insert(resume);

            JobApplication application = new JobApplication();
            application.setPositionId(position.getId());
            application.setResumeId(resume.getId());
            application.setCandidateId(0L);
            application.setSource(JobApplication.SOURCE_UPLOAD);
            application.setStatus(JobApplication.STATUS_WAIT);
            application.setDeleted(0);
            applicationMapper.insert(application);
            applicationIds.add(application.getId());

            Long itemTaskId = taskService.create(TASK_TYPE_RESUME_PARSE, application.getId()).getId();
            if (firstTaskId == null) {
                firstTaskId = itemTaskId;
            }
            pending.add(new Object[]{resume.getId(), itemTaskId, objectKey, ext, application.getId()});
        }
        if (applicationIds.isEmpty()) {
            throw new BizException("未收到有效文件");
        }
        // 事务提交后再触发异步解析，避免异步线程读库时记录尚未提交可见
        List<Object[]> tasks = List.copyOf(pending);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    for (Object[] t : tasks) {
                        parseWorker.parseAsync((Long) t[0], (Long) t[1], (String) t[2], (String) t[3], (Long) t[4]);
                    }
                }
            });
        } else {
            for (Object[] t : tasks) {
                parseWorker.parseAsync((Long) t[0], (Long) t[1], (String) t[2], (String) t[3], (Long) t[4]);
            }
        }
        log.info("HR 批量上传简历: positionId={} hrId={} count={}", positionId, hrId, applicationIds.size());
        return new UploadResp(applicationIds, firstTaskId);
    }

    // ==================== 筛选池 ====================

    /** HR 筛选池分页（status/source 走数据库过滤；verdict 为 JSON 字段，应用层过滤+手工分页）。 */
    public PageResult<ApplicationListVO> poolPage(Long positionId, long pageNum, long pageSize,
                                                  String verdict, String status, String source) {
        positionService.requireExists(positionId);
        boolean hasVerdict = StringUtils.hasText(verdict);
        var wrapper = Wrappers.<JobApplication>lambdaQuery()
                .eq(JobApplication::getPositionId, positionId)
                .eq(StringUtils.hasText(status), JobApplication::getStatus, status)
                .eq(StringUtils.hasText(source), JobApplication::getSource, source)
                .orderByAsc(JobApplication::getId);
        if (!hasVerdict) {
            Page<JobApplication> page = applicationMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
            return new PageResult<>(page.getTotal(), page.getPages(), page.getCurrent(), page.getSize(),
                    page.getRecords().stream().map(this::toListVO).toList());
        }
        // verdict 在 JSON 字段内，数据库层不便直接过滤：全量取出后应用层过滤 + 手工分页
        List<ApplicationListVO> all = applicationMapper.selectList(wrapper).stream()
                .map(this::toListVO)
                .filter(v -> v.filterResult() != null && verdict.equals(v.filterResult().verdict()))
                .toList();
        long total = all.size();
        long pages = pageSize == 0 ? 0 : (total + pageSize - 1) / pageSize;
        int from = (int) Math.min((long) Math.max(pageNum - 1, 0) * pageSize, total);
        int to = (int) Math.min((long) from + pageSize, total);
        return new PageResult<>(total, pages, pageNum, pageSize, all.subList(from, to));
    }

    /** 单份详情（含完整结构化简历）。 */
    public ApplicationDetailVO detail(Long positionId, Long applicationId) {
        positionService.requireExists(positionId);
        JobApplication application = requireOfPosition(applicationId, positionId);
        Object resumeVO = resumeService.detailOf(
                resumeService.requireExists(application.getResumeId()),
                List.of(ResumeItem.TYPE_EDU, ResumeItem.TYPE_WORK, ResumeItem.TYPE_PROJECT));
        return new ApplicationDetailVO(application.getId(), application.getPositionId(),
                application.getResumeId(), application.getCandidateId(),
                application.getSource(), application.getStatus(), application.getHrRemark(),
                FilterResultVO.parse(application.getFilterResult()), application.getAiComment(),
                resumeVO, fmt(application.getCreateTime()));
    }

    /** HR 决策（仅本职位）。 */
    @Transactional
    public void updateStatus(Long positionId, Long applicationId, ApplicationStatusReq req) {
        positionService.requireExists(positionId);
        req.validate();
        JobApplication application = requireOfPosition(applicationId, positionId);
        JobApplication patch = new JobApplication();
        patch.setId(application.getId());
        patch.setStatus(req.status());
        patch.setHrRemark(req.hrRemark());
        applicationMapper.updateById(patch);
        // source=APPLY 且 candidate_id>0 时，求职者通过轮询 my-applications 感知状态变化，无需额外通知
        log.info("HR 决策: applicationId={} status={} hrId={}", applicationId, req.status(), SecurityUtils.currentId());
    }

    // ==================== AI 评语 ====================

    /** 单份 AI 评语：组装简历结构化文本 + JD + hardRules 调 LLM（scene=RESUME_COMMENT），写 ai_comment 并返回。 */
    @Transactional
    public JobDtos.AiCommentResp aiComment(Long positionId, Long applicationId) {
        positionService.requireExists(positionId);
        JobApplication application = requireOfPosition(applicationId, positionId);
        String comment = generateComment(application);
        JobApplication patch = new JobApplication();
        patch.setId(application.getId());
        patch.setAiComment(comment);
        applicationMapper.updateById(patch);
        return new JobDtos.AiCommentResp(application.getId(), comment);
    }

    /** 批量 AI 评语：创建 sys_task(RESUME_COMMENT)，异步逐份执行，立即返回 taskId 供轮询。 */
    @Transactional
    public Long aiCommentBatch(Long positionId, List<Long> applicationIds) {
        positionService.requireExists(positionId);
        if (applicationIds == null || applicationIds.isEmpty()) {
            throw new BizException("请选择要生成评语的投递记录");
        }
        List<Long> valid = new ArrayList<>();
        for (Long id : applicationIds) {
            valid.add(requireOfPosition(id, positionId).getId());
        }
        Long taskId = taskService.create(TASK_TYPE_RESUME_COMMENT, positionId).getId();
        List<Long> ids = List.copyOf(valid);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    commentWorker.commentBatchAsync(taskId, ids);
                }
            });
        } else {
            commentWorker.commentBatchAsync(taskId, ids);
        }
        return taskId;
    }

    // ==================== 供 Worker 与内部复用 ====================

    /** 执行硬过滤并返回 filter_result JSON（投递时同步执行）。 */
    public String runHardFilter(JobPosition position, Long resumeId) {
        HardRules rules = HardRules.parse(position.getHardRules());
        ResumeProfile profile = profileBuilder.build(loadView(resumeId));
        FilterResult result = filterEngine.evaluate(profile, rules);
        return JobDtos.writeJson(result);
    }

    /** 组装评语提示词并调用 LLM（单份与批量 Worker 复用）。 */
    public String generateComment(JobApplication application) {
        JobPosition position = positionService.requireExists(application.getPositionId());
        String resumeText = resumeAssembler.toPlainText(loadView(application.getResumeId()));
        HardRules rules = HardRules.parse(position.getHardRules());
        StringBuilder user = new StringBuilder();
        user.append("【目标岗位】").append(safe(position.getName()))
                .append("（部门: ").append(safe(position.getDept()))
                .append("，地点: ").append(safe(position.getLocation())).append("）\n");
        if (StringUtils.hasText(position.getJdDesc())) {
            user.append("【职位描述】\n").append(position.getJdDesc()).append('\n');
        }
        user.append("【硬性要求】最低学历: ").append(StringUtils.hasText(rules.minEducation()) ? rules.minEducation() : "不限")
                .append("；最低年限: ").append(rules.minYears() == null ? "不限" : rules.minYears() + "年")
                .append("；必备技能: ").append(rules.must().isEmpty() ? "不限" : String.join("、", rules.must()))
                .append("；加分技能: ").append(rules.plus().isEmpty() ? "不限" : String.join("、", rules.plus()))
                .append('\n');
        if (StringUtils.hasText(application.getFilterResult())) {
            user.append("【硬过滤结论】").append(application.getFilterResult()).append('\n');
        }
        user.append("【候选人简历】\n").append(resumeText);
        List<ChatMessage> messages = List.of(
                ChatMessage.system(COMMENT_SYSTEM_PROMPT),
                ChatMessage.user(user.toString()));
        return llmClient.chat(LlmRequest.of(LlmScenes.RESUME_COMMENT, messages)).content();
    }

    /** 写入硬过滤结论 JSON（解析 Worker 解析完成后补跑过滤时复用）。 */
    @Transactional
    public void saveFilterResult(Long applicationId, String filterResultJson) {
        JobApplication patch = new JobApplication();
        patch.setId(applicationId);
        patch.setFilterResult(filterResultJson);
        applicationMapper.updateById(patch);
    }

    /** 写入单份 AI 评语（批量 Worker 复用，独立事务方法）。 */
    @Transactional
    public void saveAiComment(Long applicationId, String comment) {
        JobApplication patch = new JobApplication();
        patch.setId(applicationId);
        patch.setAiComment(comment);
        applicationMapper.updateById(patch);
    }

    /** 按 id 集合加载投递记录（批量 Worker 复用）。 */
    public List<JobApplication> listByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return applicationMapper.selectByIds(ids);
    }

    public JobApplication requireOfPosition(Long applicationId, Long positionId) {
        JobApplication application = applicationMapper.selectById(applicationId);
        if (application == null || !positionId.equals(application.getPositionId())) {
            throw new BizException("投递记录不存在");
        }
        return application;
    }

    // ==================== 内部工具 ====================

    /** 加载整份简历结构化视图（直接查 resume 模块 Mapper 组装）。 */
    private ResumeAssembler.StructuredView loadView(Long resumeId) {
        Resume resume = resumeService.requireExists(resumeId);
        return resumeAssembler.toView(resume, itemsOf(resumeId), skillsOf(resumeId));
    }

    private List<ResumeItem> itemsOf(Long resumeId) {
        return resumeItemMapper.selectList(Wrappers.<ResumeItem>lambdaQuery()
                .eq(ResumeItem::getResumeId, resumeId)
                .orderByAsc(ResumeItem::getSort)
                .orderByAsc(ResumeItem::getId));
    }

    private List<ResumeSkill> skillsOf(Long resumeId) {
        return resumeSkillMapper.selectList(Wrappers.<ResumeSkill>lambdaQuery()
                .eq(ResumeSkill::getResumeId, resumeId)
                .orderByAsc(ResumeSkill::getId));
    }

    private ApplicationListVO toListVO(JobApplication a) {
        ResumeDigest digest = null;
        try {
            Resume resume = resumeService.requireExists(a.getResumeId());
            ResumeProfile profile = profileBuilder.build(loadView(resume.getId()));
            BaseInfo base = BaseInfo.fromJson(resume.getBaseInfo());
            digest = new ResumeDigest(base.name(), base.intendedPosition(),
                    profile.highestDegree(), profile.totalYears(), List.copyOf(profile.skillList()));
        } catch (Exception e) {
            log.warn("简历摘要构建失败: applicationId={} resumeId={}", a.getId(), a.getResumeId(), e);
        }
        return new ApplicationListVO(a.getId(), a.getPositionId(), a.getResumeId(), a.getCandidateId(),
                a.getSource(), a.getStatus(), fmt(a.getCreateTime()),
                FilterResultVO.parse(a.getFilterResult()), a.getAiComment(), a.getHrRemark(), digest);
    }

    private static String fmt(java.time.LocalDateTime time) {
        return time == null ? null : DTF.format(time);
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static String extension(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            throw new BizException("文件缺少扩展名: " + filename);
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String stripExt(String filename) {
        if (filename == null) {
            return "未命名简历";
        }
        int dot = filename.lastIndexOf('.');
        String name = dot > 0 ? filename.substring(0, dot) : filename;
        return StringUtils.hasText(name) ? name : "未命名简历";
    }
}
