-- V8：管理端操作审计
-- 目的：谁在什么时候改了什么（启用/停用模型、改配额、禁用账号、删题库…），
-- 出事能追到人；detail 只存脱敏后的入参摘要，不落密码、不落 apiKey 原文。
CREATE TABLE IF NOT EXISTS sys_audit_log
(
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    operator_id   BIGINT       NOT NULL COMMENT '操作人用户 ID',
    operator_name VARCHAR(64)  NULL COMMENT '操作人账号',
    role          VARCHAR(20)  NULL COMMENT '操作人角色',
    action        VARCHAR(64)  NOT NULL COMMENT '动作标识，如 llm_config.update',
    target_type   VARCHAR(32)  NULL COMMENT '目标类型，如 llm_config',
    target_id     VARCHAR(64)  NULL COMMENT '目标主键',
    detail        TEXT         NULL COMMENT '脱敏后的入参摘要（≤2000 字符）',
    ip            VARCHAR(64)  NULL COMMENT '客户端 IP（优先 X-Forwarded-For 首个）',
    request_id    VARCHAR(40)  NULL COMMENT 'HTTP 请求追踪 ID',
    result        VARCHAR(16)  NOT NULL DEFAULT 'SUCCESS' COMMENT 'SUCCESS / FAILED',
    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间',
    PRIMARY KEY (id),
    KEY idx_audit_time (create_time),
    KEY idx_audit_operator (operator_id, create_time),
    KEY idx_audit_action (action, create_time)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='管理端操作审计日志';
