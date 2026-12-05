-- V10：日志保留
-- 归档删除按 create_time 范围扫描，ai_call_log 只有 (scene, ...) 复合索引，走不到时间条件，需要单列索引。
-- sys_audit_log 在 V8 建表时已有 idx_audit_time，不重复加。
ALTER TABLE ai_call_log
    ADD KEY idx_ai_call_log_create_time (create_time);
