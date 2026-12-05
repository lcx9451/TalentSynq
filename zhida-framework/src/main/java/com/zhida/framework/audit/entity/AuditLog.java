package com.zhida.framework.audit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 管理端操作审计记录。detail 为脱敏后的入参摘要。 */
@Data
@TableName("sys_audit_log")
public class AuditLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long operatorId;

    private String operatorName;

    private String role;

    /** 动作标识，如 llm_config.update */
    private String action;

    private String targetType;

    private String targetId;

    private String detail;

    private String ip;

    private String requestId;

    private String result;

    private LocalDateTime createTime;
}
