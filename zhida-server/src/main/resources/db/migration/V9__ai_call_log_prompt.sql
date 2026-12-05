-- V9：AI 调用可复现
-- prompt_version：提示词的人工版本号（PromptRegistry 维护），改文案时 +1；
-- prompt_hash：messages 拼接的 SHA-256 前 16 位，能区分"同版本重复调用"和"偷偷改了提示词"。
-- 两列都允许为空：历史数据与 CONFIG_TEST 之外的临时场景可以为空，不影响既有查询。
ALTER TABLE ai_call_log
    ADD COLUMN prompt_version INT NULL COMMENT '提示词版本号，0 表示未受控',
    ADD COLUMN prompt_hash VARCHAR(16) NULL COMMENT '提示词指纹（SHA-256 前 16 位）',
    ADD KEY idx_ai_call_log_scene_ver (scene, prompt_version, create_time);
