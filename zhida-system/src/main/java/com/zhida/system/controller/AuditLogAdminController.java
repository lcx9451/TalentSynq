package com.zhida.system.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhida.common.api.PageResult;
import com.zhida.common.api.R;
import com.zhida.framework.audit.entity.AuditLog;
import com.zhida.framework.audit.mapper.AuditLogMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理端操作审计查询：谁、什么时候、对什么、做了什么。 */
@Tag(name = "管理端-操作审计")
@RestController
@RequestMapping("/api/admin/audit-logs")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AuditLogAdminController {

    private final AuditLogMapper auditLogMapper;

    @Operation(summary = "分页查询审计日志（可按动作、操作人、目标筛选）")
    @GetMapping
    public R<PageResult<AuditLog>> page(@RequestParam(defaultValue = "1") long pageNum,
                                        @RequestParam(defaultValue = "20") long pageSize,
                                        @RequestParam(required = false) String action,
                                        @RequestParam(required = false) Long operatorId,
                                        @RequestParam(required = false) String targetType) {
        Page<AuditLog> page = auditLogMapper.selectPage(new Page<>(pageNum, pageSize),
                Wrappers.<AuditLog>lambdaQuery()
                        .eq(StringUtils.hasText(action), AuditLog::getAction, action)
                        .eq(operatorId != null, AuditLog::getOperatorId, operatorId)
                        .eq(StringUtils.hasText(targetType), AuditLog::getTargetType, targetType)
                        .orderByDesc(AuditLog::getId));
        return R.ok(new PageResult<>(page.getTotal(), page.getPages(), page.getCurrent(), page.getSize(),
                page.getRecords()));
    }
}
