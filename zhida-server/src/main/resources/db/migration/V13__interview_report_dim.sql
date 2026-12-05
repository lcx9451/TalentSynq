-- 面试报告维度分从 JSON 数组拆成关系行。
--
-- 原来的问题：`interview_report.dims` 是 `[{name,score,comment}, ...]`，想算"各维度平均分"
-- 只能把全部报告读进 Java 逐个累加；HR/管理员看不到"我们候选人普遍弱在哪一维"。
--
-- 为什么用子表而不是生成列：维度名是模型生成的文本（专业能力/表达逻辑/…），
-- 数量不固定，没法预先把每一维建成一列；拆成 (report_id, name, score) 之后
-- `GROUP BY name` 就是普通聚合，也能按维度建索引。
--
-- 历史数据用 JSON_TABLE 直接回填，不写一次性脚本：迁移本身可重复执行在同一次发布里完成。

CREATE TABLE IF NOT EXISTS interview_report_dim (
  id        BIGINT AUTO_INCREMENT PRIMARY KEY,
  report_id BIGINT        NOT NULL,
  name      VARCHAR(32)   NOT NULL COMMENT '维度名，如 专业能力/表达逻辑',
  score     DECIMAL(5,1)  NOT NULL COMMENT '该维度得分 0-100',
  KEY idx_report (report_id),
  KEY idx_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='面试报告维度得分（dims JSON 的展开行）';

INSERT INTO interview_report_dim (report_id, name, score)
SELECT r.id, jt.name, jt.score
FROM interview_report r
JOIN JSON_TABLE(
       r.dims,
       '$[*]' COLUMNS (
         name  VARCHAR(32)  PATH '$.name',
         score DECIMAL(5,1) PATH '$.score'
       )
     ) AS jt
WHERE r.dims IS NOT NULL
  AND JSON_VALID(r.dims)
  AND jt.name IS NOT NULL;
