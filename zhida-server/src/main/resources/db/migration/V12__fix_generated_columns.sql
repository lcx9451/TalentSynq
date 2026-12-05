-- 修正 V11 的两个问题（V11 已在本机执行过，不改它，避免 Flyway 校验和对不上）：
--
-- 1) JSON 里的 null 会变成字符串 'null'：`JSON_EXTRACT` 取到 JSON null 时，
--    `JSON_UNQUOTE` 返回的是字符串 "null" 而不是 SQL NULL，于是生成列里存了 "null"。
--    简历里 `"role": null` 的项目会显示成角色名叫 null —— 用 NULLIF(..., 'null') 收掉。
-- 2) `idx_type_degree` 没有实际用途：学历筛选还没做，多一个索引就多一份写入代价，
--    还会让优化器在小表上选错索引（实测 type='WORK' 走了它而不是 org 索引）。删掉。

ALTER TABLE resume_item DROP INDEX idx_type_org;
ALTER TABLE resume_item DROP INDEX idx_type_degree;

ALTER TABLE resume_item
  DROP COLUMN org_name,
  DROP COLUMN role_name,
  DROP COLUMN degree;

ALTER TABLE resume_item
  ADD COLUMN org_name VARCHAR(128) GENERATED ALWAYS AS (
    NULLIF(
      COALESCE(
        JSON_UNQUOTE(JSON_EXTRACT(content, '$.school')),
        JSON_UNQUOTE(JSON_EXTRACT(content, '$.company')),
        JSON_UNQUOTE(JSON_EXTRACT(content, '$.name'))
      ),
      'null'
    )
  ) STORED COMMENT '学校/公司/项目名（生成列，取自 content）',
  ADD COLUMN role_name VARCHAR(128) GENERATED ALWAYS AS (
    NULLIF(
      COALESCE(
        JSON_UNQUOTE(JSON_EXTRACT(content, '$.major')),
        JSON_UNQUOTE(JSON_EXTRACT(content, '$.title')),
        JSON_UNQUOTE(JSON_EXTRACT(content, '$.role'))
      ),
      'null'
    )
  ) STORED COMMENT '专业/职位/项目角色（生成列，取自 content）',
  ADD COLUMN degree VARCHAR(32) GENERATED ALWAYS AS (
    NULLIF(JSON_UNQUOTE(JSON_EXTRACT(content, '$.degree')), 'null')
  ) STORED COMMENT '学历（仅 EDU 有值，生成列）';

ALTER TABLE resume_item ADD KEY idx_type_org (type, org_name);
