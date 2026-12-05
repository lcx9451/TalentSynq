-- 把简历模块里最常被"按条件找人和统计"的字段，从 JSON 里抽成生成列。
--
-- 背景：resume_item.content 是 JSON，过去只能整行捞回 Java 再过滤，HR 侧无法按公司/学校做 SQL 过滤，
-- 大盘也无法做"候选人都来自哪些公司"这类聚合。生成列由 MySQL 在写入时自动维护，
-- 不改变写入方的代码，也不会与 content 不一致（它不是缓存，是同一行的派生值）。
--
-- 只抽三个真正会用到的：机构（学校/公司/项目名）、角色（专业/职位/项目角色）、学历。
-- 时间字段故意不抽：内容是 "2019-07" 这类不完整日期，STR_TO_DATE 在严格模式下会因空串报错，
-- 收益不足以承担这个风险。

ALTER TABLE resume_item
  ADD COLUMN org_name VARCHAR(128) GENERATED ALWAYS AS (
    COALESCE(
      JSON_UNQUOTE(JSON_EXTRACT(content, '$.school')),
      JSON_UNQUOTE(JSON_EXTRACT(content, '$.company')),
      JSON_UNQUOTE(JSON_EXTRACT(content, '$.name'))
    )
  ) STORED COMMENT '学校/公司/项目名（生成列，取自 content）',
  ADD COLUMN role_name VARCHAR(128) GENERATED ALWAYS AS (
    COALESCE(
      JSON_UNQUOTE(JSON_EXTRACT(content, '$.major')),
      JSON_UNQUOTE(JSON_EXTRACT(content, '$.title')),
      JSON_UNQUOTE(JSON_EXTRACT(content, '$.role'))
    )
  ) STORED COMMENT '专业/职位/项目角色（生成列，取自 content）',
  ADD COLUMN degree VARCHAR(32) GENERATED ALWAYS AS (
    JSON_UNQUOTE(JSON_EXTRACT(content, '$.degree'))
  ) STORED COMMENT '学历（仅 EDU 有值，生成列）';

-- 前缀匹配（LIKE '字节%'）能走索引；两侧通配（LIKE '%字节%'）不能，这是 B+ 树的固有约束，不假装可以
ALTER TABLE resume_item ADD KEY idx_type_org (type, org_name);
ALTER TABLE resume_item ADD KEY idx_type_degree (type, degree);
