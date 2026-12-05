package com.zhida.resume.service;

import com.zhida.framework.task.TaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * 简历解析异步执行器：独立 Bean，保证 @Async("taskExecutor") 经代理生效。
 * 流程：{@link ResumeTextExtractor} 抽取文本 → LlmClient(RESUME_PARSE, jsonMode) 结构化 → 落库 → 任务 DONE/FAILED。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ResumeParseExecutor {

    private final TaskService taskService;
    private final ResumeTextExtractor textExtractor;
    private final ResumeAiService aiService;
    private final ResumeService resumeService;

    @Async("taskExecutor")
    public void parseAsync(Long resumeId, Long taskId, String objectKey, String ext) {
        try {
            taskService.running(taskId);
            String text = textExtractor.extractText(objectKey, ext);
            var parsed = aiService.parse(text, "resume:" + resumeId);
            resumeService.saveParsedResume(resumeId, parsed);
            taskService.done(taskId, "解析完成");
            log.info("简历解析完成: resumeId={} taskId={}", resumeId, taskId);
        } catch (Exception e) {
            log.error("简历解析失败: resumeId={} taskId={}", resumeId, taskId, e);
            resumeService.markParseFailed(resumeId);
            taskService.failed(taskId, e.getMessage() == null ? "解析失败" : e.getMessage());
        }
    }
}