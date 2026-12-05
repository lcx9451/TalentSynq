package com.zhida.interview.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhida.framework.config.entity.SysConfig;
import com.zhida.framework.config.mapper.SysConfigMapper;
import com.zhida.interview.entity.InterviewSession;
import com.zhida.interview.mapper.InterviewSessionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 关闭超时未结束的面试会话。
 *
 * <p>候选人直接关掉标签页或断网时不会调用 abandon，会话会永久停在 ONGOING，
 * 越积越多且列表里仍可"继续"。这里按 update_time 兜底：应用启动补偿一次，之后每 10 分钟扫一次。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StaleInterviewCloser implements ApplicationRunner {

    private static final String STATUS_ONGOING = "ONGOING";
    private static final String STATUS_FINISHED = "FINISHED";
    private static final String CONFIG_KEY = "interview.stale_hours";
    private static final int DEFAULT_HOURS = 2;
    private static final int MIN_HOURS = 1;
    private static final int MAX_HOURS = 72;

    private final InterviewSessionMapper sessionMapper;
    private final SysConfigMapper configMapper;

    @Override
    public void run(ApplicationArguments args) {
        closeStaleSessions();
    }

    @Scheduled(fixedDelayString = "${zhida.interview.stale-scan-ms:600000}",
            initialDelayString = "${zhida.interview.stale-scan-ms:600000}")
    public void closeStaleSessions() {
        try {
            int hours = staleHours();
            LocalDateTime cutoff = LocalDateTime.now().minusHours(hours);
            int closed = sessionMapper.update(null, Wrappers.<InterviewSession>lambdaUpdate()
                    .set(InterviewSession::getStatus, STATUS_FINISHED)
                    .eq(InterviewSession::getStatus, STATUS_ONGOING)
                    .lt(InterviewSession::getUpdateTime, cutoff));
            if (closed > 0) {
                log.info("自动关闭超时会话 {} 条（超过 {} 小时未活动）", closed, hours);
            }
        } catch (Exception e) {
            log.warn("关闭超时会话失败: {}", e.getMessage());
        }
    }

    /** 阈值取自 sys_config[interview.stale_hours]，默认 2 小时，限幅 1~72，配置缺失或非法时用默认值。 */
    int staleHours() {
        try {
            SysConfig cfg = configMapper.selectById(CONFIG_KEY);
            if (cfg != null && cfg.getConfigValue() != null) {
                int value = Integer.parseInt(cfg.getConfigValue().trim());
                return Math.max(MIN_HOURS, Math.min(MAX_HOURS, value));
            }
        } catch (Exception ignored) {
            // 配置表不可用/值非法时退回默认阈值
        }
        return DEFAULT_HOURS;
    }
}
