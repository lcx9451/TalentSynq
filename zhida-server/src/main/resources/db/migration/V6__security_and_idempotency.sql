-- V6：安全与幂等（两条数据库级约束，业务层的重复提交在这里兜底）
-- 1) 同一候选人对同一职位的有效投递只允许一条：UPLOAD（HR 代传）与已删除记录不参与约束
-- 2) 同一会话的题号唯一：防止并发提交写出两条同号题目，导致答题报告错位

-- ============ 1. 投递幂等 ============
-- 历史重复数据：保留最早一条（id 最小），其余标记为已删除（软删，不物理删除）
CREATE TEMPORARY TABLE tmp_dup_apply AS
SELECT position_id, candidate_id, MIN(id) AS keep_id
FROM job_application
WHERE deleted = 0 AND source = 'APPLY'
GROUP BY position_id, candidate_id
HAVING COUNT(*) > 1;

UPDATE job_application a
JOIN tmp_dup_apply d
  ON a.position_id = d.position_id AND a.candidate_id = d.candidate_id
SET a.deleted = 1,
    a.update_time = NOW()
WHERE a.deleted = 0
  AND a.source = 'APPLY'
  AND a.id <> d.keep_id;

DROP TEMPORARY TABLE tmp_dup_apply;

-- 生成列只在"未删除的 APPLY 记录"上取值，其余为 NULL；MySQL 唯一索引允许多个 NULL，
-- 因此上传记录与历史软删记录不会互相冲突。
ALTER TABLE job_application
    ADD COLUMN apply_uniq VARCHAR(64)
        GENERATED ALWAYS AS (
            CASE WHEN deleted = 0 AND source = 'APPLY'
                 THEN CONCAT(position_id, ':', candidate_id)
            END
        ) STORED COMMENT '幂等键：职位+候选人（仅 APPLY 且未删除）',
    ADD UNIQUE KEY uk_apply_uniq (apply_uniq);

-- ============ 2. 题号唯一 ============
-- 历史重复数据：同一 (session_id, seq) 只保留一条，优先保留"已作答"的那条（含候选人答案与 AI 点评），
-- 都没有作答时保留最早一条，避免误删有效答题记录。
CREATE TEMPORARY TABLE tmp_dup_qa AS
SELECT session_id, seq,
       COALESCE(MIN(CASE WHEN answer_text IS NOT NULL THEN id END), MIN(id)) AS keep_id
FROM interview_qa
GROUP BY session_id, seq
HAVING COUNT(*) > 1;

DELETE q FROM interview_qa q
JOIN tmp_dup_qa d
  ON q.session_id = d.session_id AND q.seq = d.seq
WHERE q.id <> d.keep_id;

DROP TEMPORARY TABLE tmp_dup_qa;

ALTER TABLE interview_qa
    ADD UNIQUE KEY uk_session_seq (session_id, seq);
