package com.zhida.framework.task;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhida.framework.metrics.BusinessMetrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 异步任务的"善后"逻辑。
 *
 * <p>任务队列在进程内（虚拟线程池），进程一重启，排队中的 PENDING 和执行中的 RUNNING 就永远没人管了，
 * 前端会一直转圈。这里做两件事：
 * <ol>
 *   <li>启动时把遗留的 PENDING / RUNNING 全部置为 FAILED，并写清原因，让前端能给"重试"入口；</li>
 *   <li>运行期定时扫描，把长时间停在 RUNNING 的任务（线程意外死亡等）同样置为 FAILED。</li>
 * </ol>
 *
 * <p>约束：启动恢复默认只在单实例下正确。多实例部署时需把 {@code zhida.task.recover-on-startup}
 * 置为 false，改用带 owner/lease 的分布式队列——否则 A 实例启动会把 B 实例正在跑的任务判死。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StaleTaskCloser implements ApplicationRunner {

    static final String INTERRUPTED = "服务重启，任务中断，请重新发起";
    static final String STUCK = "任务长时间无进展，已自动标记失败，请重新发起";

    private final SysTaskMapper taskMapper;
    private final BusinessMetrics metrics;

    /** 多实例部署时关掉：只有持有任务租约的实例才能判死任务。 */
    @Value("${zhida.task.recover-on-startup:true}")
    private boolean recoverOnStartup;

    /** 运行期判定"卡死"的阈值（分钟）。 */
    @Value("${zhida.task.stuck-minutes:30}")
    private long stuckMinutes;

    @Override
    public void run(ApplicationArguments args) {
        if (!recoverOnStartup) {
            log.info("[TASK] 已关闭启动恢复（zhida.task.recover-on-startup=false），跳过多实例环境下的遗留任务清理");
            return;
        }
        int n = recoverOnStartup();
        if (n > 0) {
            log.warn("[TASK] 启动恢复：{} 个中断任务已标记为 FAILED（进程内队列，重启即丢失）", n);
        }
    }

    /** 启动时调用：PENDING（还没轮到执行）与 RUNNING（执行中断）都不可能自己恢复。 */
    public int recoverOnStartup() {
        List<SysTask> pending = taskMapper.selectList(Wrappers.<SysTask>lambdaQuery()
                .in(SysTask::getStatus, TaskService.PENDING, TaskService.RUNNING));
        return failAll(pending, INTERRUPTED, "startup");
    }

    /** 运行期定时扫描：只处理超过阈值仍停在 RUNNING 的任务。 */
    @Scheduled(fixedDelayString = "${zhida.task.stuck-scan-ms:600000}")
    public void sweepStuck() {
        LocalDateTime threshold = LocalDateTime.now().minusMinutes(Math.max(1, stuckMinutes));
        List<SysTask> stuck = taskMapper.selectList(Wrappers.<SysTask>lambdaQuery()
                .eq(SysTask::getStatus, TaskService.RUNNING)
                .lt(SysTask::getUpdateTime, threshold));
        int n = failAll(stuck, STUCK, "stuck");
        if (n > 0) {
            log.warn("[TASK] 定时扫描：{} 个超过 {} 分钟无进展的任务已标记为 FAILED", n, stuckMinutes);
        }
    }

    /** 逐条置失败；单条失败不影响其余（历史脏数据不该阻塞整批善后）。 */
    private int failAll(List<SysTask> tasks, String reason, String metricReason) {
        int count = 0;
        for (SysTask task : tasks) {
            try {
                SysTask patch = new SysTask();
                patch.setId(task.getId());
                patch.setStatus(TaskService.FAILED);
                patch.setError(reason);
                taskMapper.updateById(patch);
                count++;
                metrics.taskFailed(metricReason);
            } catch (Exception e) {
                log.warn("[TASK] 标记任务失败时出错 taskId={}: {}", task.getId(), e.getMessage());
            }
        }
        return count;
    }
}
