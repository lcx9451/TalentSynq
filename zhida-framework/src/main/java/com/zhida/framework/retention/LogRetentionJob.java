package com.zhida.framework.retention;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 每日归档任务：凌晨跑，避开业务高峰。
 *
 * <p>注意它和 {@code @Scheduled} 的其他任务一样是"单实例假设"——多实例部署时会重复执行。
 * 归档+删除本身是幂等的（按时间条件取数，取不到就空转），重复执行的代价只是多扫两次表，
 * 不会造成数据错删；真要上多实例，仍建议加一把 DB 锁。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LogRetentionJob {

    private final LogRetentionService retentionService;

    @Scheduled(cron = "${zhida.retention.cron:0 30 3 * * ?}")
    public void archiveAndPurge() {
        if (!retentionService.isEnabled()) {
            return;
        }
        try {
            LogRetentionService.Result ai = retentionService.purgeAiCallLogs();
            LogRetentionService.Result audit = retentionService.purgeAuditLogs();
            log.info("[RETENTION] 每日归档完成: ai_call_log 删除 {} 行 / sys_audit_log 删除 {} 行",
                    ai.deleted(), audit.deleted());
        } catch (Exception e) {
            log.error("[RETENTION] 每日归档失败（本轮不删数据）", e);
        }
    }
}
