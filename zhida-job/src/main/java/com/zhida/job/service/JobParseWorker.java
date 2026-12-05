package com.zhida.job.service;

import com.zhida.framework.llm.ChatMessage;
import com.zhida.framework.llm.LlmClient;
import com.zhida.framework.llm.LlmJsonUtil;
import com.zhida.framework.llm.LlmRequest;
import com.zhida.framework.llm.LlmScenes;
import com.zhida.framework.task.TaskService;
import com.zhida.framework.text.PiiMasker;
import com.zhida.resume.dto.ResumeDtos.ParseResult;
import com.zhida.resume.service.ResumeParseSupport;
import com.zhida.resume.service.ResumeService;
import com.zhida.resume.service.ResumeTextExtractor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 职位域简历解析 Worker（独立 Bean，保证 @Async("taskExecutor") 经代理生效）。
 * 与 zhida-resume 模块解析职责重叠，但批量上传场景的 resume 归 HR 职位（user_id=0），
 * 且需要逐份维护独立 sys_task，故在本模块编排：
 * 抽文本（复用 ResumeTextExtractor）→ LlmClient(RESUME_PARSE, jsonMode) 结构化
 * → 落库（复用 ResumeService.saveParsedResume，requireExists 不校验归属）→ 补跑硬过滤 → 任务 DONE/FAILED。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JobParseWorker {

    private final TaskService taskService;
    private final ResumeTextExtractor textExtractor;
    private final ResumeAiClient aiClient;
    private final ResumeService resumeService;
    private final ObjectProvider<ApplicationService> applicationServiceProvider;
    private final PositionService positionService;

    @Async("taskExecutor")
    public void parseAsync(Long resumeId, Long taskId, String objectKey, String ext, Long applicationId) {
        try {
            taskService.running(taskId);
            String text = textExtractor.extractText(objectKey, ext);
            ParseResult parsed = aiClient.parse(text, "resume:" + resumeId);
            resumeService.saveParsedResume(resumeId, parsed);
            // 解析完成后补跑硬过滤（上传创建 application 时简历尚未解析，无法过滤）
            if (applicationId != null) {
                try {
                    ApplicationService applicationService = applicationServiceProvider.getObject();
                    var application = applicationService.listByIds(List.of(applicationId));
                    if (!application.isEmpty()) {
                        var position = positionService.requireExists(application.get(0).getPositionId());
                        applicationService.saveFilterResult(applicationId,
                                applicationService.runHardFilter(position, resumeId));
                    }
                } catch (Exception fe) {
                    log.warn("解析后硬过滤失败（不影响解析任务）: applicationId={} resumeId={}",
                            applicationId, resumeId, fe);
                }
            }
            taskService.done(taskId, "解析完成");
            log.info("职位简历解析完成: resumeId={} taskId={} applicationId={}", resumeId, taskId, applicationId);
        } catch (Exception e) {
            log.error("职位简历解析失败: resumeId={} taskId={}", resumeId, taskId, e);
            taskService.failed(taskId, e.getMessage() == null ? "解析失败" : e.getMessage());
        }
    }

    /** LLM 解析薄封装（独立 Bean，便于替换与复用）。 */
    @Component
    @RequiredArgsConstructor
    public static class ResumeAiClient {

        private static final String PARSE_SYSTEM = """
                你是资深 HR 与简历解析专家。请把用户提供的简历全文解析为 JSON，字段约定：
                {"name":"姓名","phone":"电话","email":"邮箱","intendedPosition":"求职意向","summary":"个人优势摘要",
                 "skills":[{"name":"技能名","level":"了解|熟练|精通"}],
                 "educations":[{"school":"学校","major":"专业","degree":"学历","startDate":"yyyy-MM","endDate":"yyyy-MM"}],
                 "works":[{"company":"公司","title":"职位","startDate":"yyyy-MM","endDate":"yyyy-MM 或 至今","highlights":"主要业绩"}],
                 "projects":[{"name":"项目名","role":"角色","startDate":"yyyy-MM","endDate":"yyyy-MM","highlights":"项目业绩"}]}
                只输出 JSON，不要输出任何解释文字；缺失字段用 null 或空数组。""";

        private final LlmClient llmClient;

        public ParseResult parse(String resumeText, String bizId) {
            // 外发脱敏，联系方式解析后从原文回填
            String raw = llmClient.chat(LlmRequest.json(LlmScenes.RESUME_PARSE,
                    List.of(ChatMessage.system(PARSE_SYSTEM),
                            ChatMessage.user("【简历全文】\n" + PiiMasker.mask(resumeText))), bizId)).content();
            return ResumeParseSupport.restoreContact(LlmJsonUtil.parse(raw, ParseResult.class), resumeText);
        }
    }
}
