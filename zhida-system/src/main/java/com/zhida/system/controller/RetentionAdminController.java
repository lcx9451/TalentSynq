package com.zhida.system.controller;

import com.zhida.common.api.R;
import com.zhida.framework.audit.Audit;
import com.zhida.framework.retention.LogRetentionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 日志保留治理：先看"将要删多少"，再决定要不要立刻跑一次。
 * 定时任务每天凌晨自动跑；这里提供预览与手动触发，避免运维只能等。
 */
@Tag(name = "管理端-日志保留")
@RestController
@RequestMapping("/api/admin/retention")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class RetentionAdminController {

    private final LogRetentionService retentionService;

    @Operation(summary = "预览：超出保留期、将被归档删除的行数")
    @GetMapping("/preview")
    public R<Map<String, Object>> preview() {
        LocalDateTime aiCutoff = retentionService.aiCutoff();
        LocalDateTime auditCutoff = retentionService.auditCutoff();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("enabled", retentionService.isEnabled());
        data.put("aiCallLog", Map.of("cutoff", aiCutoff.toString(),
                "pending", retentionService.countAiCallLogsBefore(aiCutoff)));
        data.put("auditLog", Map.of("cutoff", auditCutoff.toString(),
                "pending", retentionService.countAuditLogsBefore(auditCutoff)));
        return R.ok(data);
    }

    @Operation(summary = "立即执行一次归档（先落 CSV 再删行）")
    @PostMapping("/run")
    @Audit(action = "retention.run", target = "log_retention")
    public R<List<LogRetentionService.Result>> run() {
        return R.ok(List.of(retentionService.purgeAiCallLogs(), retentionService.purgeAuditLogs()));
    }
}
