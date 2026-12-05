package com.zhida.framework.retention;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhida.framework.audit.entity.AuditLog;
import com.zhida.framework.audit.mapper.AuditLogMapper;
import com.zhida.framework.llm.entity.AiCallLog;
import com.zhida.framework.llm.mapper.AiCallLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 日志归档与保留。
 *
 * <p>问题：{@code ai_call_log} 每次 AI 调用写一行、{@code sys_audit_log} 每次管理端写操作写一行，
 * 两张表只增不删，跑一年就是"库越来越慢、磁盘越来越满、备份越来越久"。
 *
 * <p>策略：先归档成 CSV 落盘（可按需再灌回、或转到对象存储），再分批删除。关键点是**先写文件后删行**，
 * 且按批次删（默认 2000 行/批，最多 50 批/次），避免一条 DELETE 长时间持锁把业务写阻塞。
 *
 * <p>删掉的日志即从"在线可查"变成"离线可查"，所以保留期是合规口径的一部分，不能随手改小。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LogRetentionService {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final AiCallLogMapper aiCallLogMapper;
    private final AuditLogMapper auditLogMapper;

    @Value("${zhida.retention.enabled:true}")
    private boolean enabled;

    /** AI 调用日志保留天数（含 token 用量，属于成本凭证，默认比业务日志久）。 */
    @Value("${zhida.retention.ai-log-days:90}")
    private int aiLogDays;

    /** 审计日志保留天数：合规通常要求 6 个月到 1 年。 */
    @Value("${zhida.retention.audit-log-days:365}")
    private int auditLogDays;

    @Value("${zhida.retention.archive-dir:./data/archive}")
    private String archiveDir;

    @Value("${zhida.retention.batch-size:2000}")
    private int batchSize;

    @Value("${zhida.retention.max-batches:50}")
    private int maxBatches;

    /** 一次清理的结果，便于管理端返回和日志留痕。 */
    public record Result(String table, LocalDateTime cutoff, int archived, int deleted, String archiveFile) {
    }

    public boolean isEnabled() {
        return enabled;
    }

    public long countAiCallLogsBefore(LocalDateTime cutoff) {
        return aiCallLogMapper.selectCount(Wrappers.<AiCallLog>lambdaQuery().lt(AiCallLog::getCreateTime, cutoff));
    }

    public long countAuditLogsBefore(LocalDateTime cutoff) {
        return auditLogMapper.selectCount(Wrappers.<AuditLog>lambdaQuery().lt(AuditLog::getCreateTime, cutoff));
    }

    public LocalDateTime aiCutoff() {
        return LocalDateTime.now().minusDays(Math.max(1, aiLogDays));
    }

    public LocalDateTime auditCutoff() {
        return LocalDateTime.now().minusDays(Math.max(1, auditLogDays));
    }

    /** 清理 AI 调用日志：归档 → 分批删除。 */
    public Result purgeAiCallLogs() {
        LocalDateTime cutoff = aiCutoff();
        if (!enabled) {
            return new Result("ai_call_log", cutoff, 0, 0, null);
        }
        int archived = 0;
        int deleted = 0;
        String file = null;
        for (int round = 0; round < Math.max(1, maxBatches); round++) {
            List<AiCallLog> batch = aiCallLogMapper.selectList(Wrappers.<AiCallLog>lambdaQuery()
                    .lt(AiCallLog::getCreateTime, cutoff)
                    .orderByAsc(AiCallLog::getId)
                    .last("LIMIT " + Math.max(1, batchSize)));
            if (batch.isEmpty()) {
                break;
            }
            file = archive(List.of("id", "scene", "biz_id", "request_id", "provider", "model",
                            "prompt_version", "prompt_hash", "tokens_in", "tokens_out", "cost_ms", "success", "create_time"),
                    "ai_call_log", file, batch.stream().map(l -> List.of(
                            str(l.getId()), str(l.getScene()), str(l.getBizId()), str(l.getRequestId()),
                            str(l.getProvider()), str(l.getModel()), str(l.getPromptVersion()), str(l.getPromptHash()),
                            str(l.getTokensIn()), str(l.getTokensOut()), str(l.getCostMs()), str(l.getSuccess()),
                            str(l.getCreateTime()))).toList());
            List<Long> ids = batch.stream().map(AiCallLog::getId).toList();
            deleted += aiCallLogMapper.deleteBatchIds(ids);
            archived += batch.size();
            if (batch.size() < batchSize) {
                break;
            }
        }
        if (archived > 0) {
            log.info("[RETENTION] ai_call_log 归档 {} 行并删除 {} 行（保留 {} 天），文件 {}", archived, deleted, aiLogDays, file);
        }
        return new Result("ai_call_log", cutoff, archived, deleted, file);
    }

    /** 清理审计日志：归档 → 分批删除。 */
    public Result purgeAuditLogs() {
        LocalDateTime cutoff = auditCutoff();
        if (!enabled) {
            return new Result("sys_audit_log", cutoff, 0, 0, null);
        }
        int archived = 0;
        int deleted = 0;
        String file = null;
        for (int round = 0; round < Math.max(1, maxBatches); round++) {
            List<AuditLog> batch = auditLogMapper.selectList(Wrappers.<AuditLog>lambdaQuery()
                    .lt(AuditLog::getCreateTime, cutoff)
                    .orderByAsc(AuditLog::getId)
                    .last("LIMIT " + Math.max(1, batchSize)));
            if (batch.isEmpty()) {
                break;
            }
            file = archive(List.of("id", "operator_id", "operator_name", "role", "action", "target_type",
                            "target_id", "detail", "ip", "request_id", "result", "create_time"),
                    "sys_audit_log", file, batch.stream().map(l -> List.of(
                            str(l.getId()), str(l.getOperatorId()), str(l.getOperatorName()), str(l.getRole()),
                            str(l.getAction()), str(l.getTargetType()), str(l.getTargetId()), str(l.getDetail()),
                            str(l.getIp()), str(l.getRequestId()), str(l.getResult()), str(l.getCreateTime()))).toList());
            List<Long> ids = batch.stream().map(AuditLog::getId).toList();
            deleted += auditLogMapper.deleteBatchIds(ids);
            archived += batch.size();
            if (batch.size() < batchSize) {
                break;
            }
        }
        if (archived > 0) {
            log.info("[RETENTION] sys_audit_log 归档 {} 行并删除 {} 行（保留 {} 天），文件 {}", archived, deleted, auditLogDays, file);
        }
        return new Result("sys_audit_log", cutoff, archived, deleted, file);
    }

    /**
     * 追加写一天一个 CSV：同一次清理的多个批次落到同一个文件，便于回灌。
     * 表头只在文件为空时写。
     */
    private String archive(List<String> header, String table, String existingFile, List<List<String>> rows) {
        try {
            Path dir = Paths.get(archiveDir).toAbsolutePath().normalize();
            Files.createDirectories(dir);
            Path file = existingFile == null
                    ? dir.resolve(table + "-" + LocalDateTime.now().format(STAMP) + ".csv")
                    : Paths.get(existingFile);
            boolean fresh = !Files.exists(file) || Files.size(file) == 0;
            try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                if (fresh) {
                    writer.write(String.join(",", header));
                    writer.newLine();
                }
                for (List<String> row : rows) {
                    writer.write(String.join(",", row.stream().map(LogRetentionService::csv).toList()));
                    writer.newLine();
                }
            }
            return file.toString();
        } catch (IOException e) {
            // 归档失败不能删数据：宁可这轮不清理，也不能让日志在"没备份"的情况下消失
            throw new IllegalStateException("归档文件写入失败，已中止清理: " + e.getMessage(), e);
        }
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    /** CSV 转义：统一加引号，内部引号翻倍。 */
    private static String csv(String value) {
        return "\"" + (value == null ? "" : value.replace("\"", "\"\"")) + "\"";
    }
}
