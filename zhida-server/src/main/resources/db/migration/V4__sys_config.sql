-- 系统配置表（键值对，管理端可视化编辑，即时生效）
CREATE TABLE IF NOT EXISTS sys_config (
  config_key   VARCHAR(80)  NOT NULL PRIMARY KEY,
  config_value VARCHAR(500) NULL,
  remark       VARCHAR(200) NULL,
  update_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统配置';

-- 默认值：AI 配额（角色→每日次数）
INSERT IGNORE INTO sys_config (config_key, config_value, remark) VALUES
('ai.quota.candidate', '50', '求职者每日AI调用上限'),
('ai.quota.hr',        '100', 'HR每日AI调用上限'),
('ai.quota.admin',     '200', '管理员每日AI调用上限'),
('interview.max_rounds', '5', '单场面试最大轮数（1-10）'),
('interview.allow_video', '1', '面试是否录像 1是 0否');
