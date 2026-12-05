-- 硬过滤结论下沉为独立列
-- 背景：筛选池按 verdict 过滤原先需要全量取回后在应用层过滤（JSON 字段无法索引），
-- 数据量上去后是典型的全表扫描 + 手工分页。这里加冗余列 + 复合索引，让过滤和分页回到 SQL。
ALTER TABLE job_application
  ADD COLUMN verdict VARCHAR(16) NULL COMMENT '硬过滤结论 PASS/REVIEW/OUT（filter_result 的冗余列，便于索引查询）' AFTER filter_result,
  ADD KEY idx_position_verdict (position_id, verdict);

-- 回填存量数据（filter_result 为 JSON，取 $.verdict）
UPDATE job_application
SET verdict = JSON_UNQUOTE(JSON_EXTRACT(filter_result, '$.verdict'))
WHERE filter_result IS NOT NULL
  AND JSON_VALID(filter_result)
  AND verdict IS NULL;
