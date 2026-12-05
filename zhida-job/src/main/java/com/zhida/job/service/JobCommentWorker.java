package com.zhida.job.service;

import com.zhida.framework.task.TaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 批量 AI 评语 Worker（独立 Bean，保证 @Async("taskExecutor") 经代理生效）。
 * 逐份调用 {@link ApplicationService#generateComment}（scene=RESUME_COMMENT，纯文本输出）写 ai_comment，
 * 全部完成后任务 DONE；单份失败记录并继续，不中断批次。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JobCommentWorker {

    private final TaskService taskService;
    private final ObjectProvider<ApplicationService> applicationServiceProvider;

    @Async("taskExecutor")
    public void commentBatchAsync(Long taskId, List<Long> applicationIds) {
        try {
            taskService.running(taskId);
            int ok = 0;
            int fail = 0;
            if (applicationIds != null) {
                for (Long applicationId : applicationIds) {
                    try {
                        ApplicationService applicationService = applicationServiceProvider.getObject();
                        var application = applicationService.listByIds(List.of(applicationId));
                        if (application.isEmpty()) {
                            fail++;
                            continue;
                        }
                        String comment = applicationService.generateComment(application.get(0));
                        applicationService.saveAiComment(applicationId, comment);
                        ok++;
                    } catch (Exception e) {
                        fail++;
                        log.error("批量评语单份失败: taskId={} applicationId={}", taskId, applicationId, e);
                    }
                }
            }
            taskService.done(taskId, "评语完成: 成功" + ok + " 份, 失败 " + fail + " 份");
            log.info("批量 AI 评语完成: taskId={} total={} ok={} fail={}",
                    taskId, applicationIds == null ? 0 : applicationIds.size(), ok, fail);
        } catch (Exception e) {
            log.error("批量 AI 评语任务失败: taskId={}", taskId, e);
            taskService.failed(taskId, e.getMessage() == null ? "批量评语失败" : e.getMessage());
        }
    }
}
