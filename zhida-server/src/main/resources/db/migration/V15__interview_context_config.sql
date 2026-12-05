-- 面试上下文相关配置：窗口轮数（此前为手工插入）与窗口外摘要开关
INSERT IGNORE INTO sys_config (config_key, config_value, remark) VALUES
('interview.context_rounds', '5', '面试带多少轮原文上下文（1-20）；调小省 token，窗口外轮次由 digest 压缩'),
('interview.context_digest',  '1', '窗口外轮次是否压缩成摘要 1是 0否；0=直接丢弃（省 token 但会重复追问）');
