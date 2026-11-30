-- 逐题参考答案要点（幂等：列存在则跳过）
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'interview_qa' AND COLUMN_NAME = 'answer_points');
SET @ddl = IF(@col_exists = 0,
  'ALTER TABLE interview_qa ADD COLUMN answer_points TEXT NULL AFTER ai_feedback',
  'SELECT ''column already exists''');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
