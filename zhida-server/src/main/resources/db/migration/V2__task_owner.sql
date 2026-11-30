-- 任务归属：限制任务轮询仅本人与管理员
ALTER TABLE sys_task ADD COLUMN user_id BIGINT NULL AFTER biz_id;
