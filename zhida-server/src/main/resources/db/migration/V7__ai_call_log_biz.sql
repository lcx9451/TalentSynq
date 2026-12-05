-- V7：AI 调用可追溯性
-- biz_id：这次调用服务于哪个业务对象（resume:12 / session:5 / application:3），
--         用于把"某份简历评语很离谱"这类问题从日志精准定位到业务数据。
-- request_id：一次 HTTP 请求的追踪 ID（异步任务为空），与访问日志串联。
ALTER TABLE ai_call_log
    ADD COLUMN biz_id VARCHAR(64) NULL COMMENT '业务对象标识：resume:{id} / session:{id} / application:{id} / config:{id}',
    ADD COLUMN request_id VARCHAR(40) NULL COMMENT '一次 HTTP 请求的追踪 ID，异步任务为空',
    ADD KEY idx_ai_call_log_biz (biz_id, create_time);
