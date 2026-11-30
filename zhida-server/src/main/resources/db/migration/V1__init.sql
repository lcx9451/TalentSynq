-- 职达·AI 初始化表结构
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS sys_user (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  username    VARCHAR(64)  NOT NULL UNIQUE,
  password    VARCHAR(100) NOT NULL COMMENT 'BCrypt',
  real_name   VARCHAR(64)  NULL,
  phone       VARCHAR(20)  NULL,
  email       VARCHAR(128) NULL,
  role        VARCHAR(20)  NOT NULL COMMENT 'CANDIDATE/HR/ADMIN',
  status      TINYINT      NOT NULL DEFAULT 0 COMMENT '0正常 1禁用',
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户';

CREATE TABLE IF NOT EXISTS resume (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id         BIGINT       NOT NULL,
  title           VARCHAR(128) NOT NULL,
  base_info       JSON         NULL COMMENT '姓名/电话/邮箱/求职意向等',
  summary         TEXT         NULL COMMENT '个人优势',
  status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/COMPLETED',
  file_object_key VARCHAR(255) NULL COMMENT '上传原件的对象key',
  deleted         TINYINT      NOT NULL DEFAULT 0,
  create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='简历';

CREATE TABLE IF NOT EXISTS resume_item (
  id        BIGINT AUTO_INCREMENT PRIMARY KEY,
  resume_id BIGINT NOT NULL,
  type      VARCHAR(20) NOT NULL COMMENT 'EDU/WORK/PROJECT',
  sort      INT        NOT NULL DEFAULT 0,
  content   JSON       NOT NULL,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_resume (resume_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='简历模块(教育/工作/项目)';

CREATE TABLE IF NOT EXISTS resume_skill (
  id        BIGINT AUTO_INCREMENT PRIMARY KEY,
  resume_id BIGINT       NOT NULL,
  name      VARCHAR(64)  NOT NULL,
  level     VARCHAR(20)  NULL COMMENT '了解/熟练/精通 或等级',
  create_time DATETIME   NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_resume (resume_id),
  KEY idx_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='规范化技能';

CREATE TABLE IF NOT EXISTS resume_snapshot (
  id        BIGINT AUTO_INCREMENT PRIMARY KEY,
  resume_id BIGINT NOT NULL,
  reason    VARCHAR(255) NULL COMMENT '快照原因，如AI采纳前自动备份',
  content   JSON         NOT NULL COMMENT '整份简历结构化快照',
  create_time DATETIME   NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_resume (resume_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='简历版本快照';

CREATE TABLE IF NOT EXISTS job_position (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  hr_id        BIGINT       NOT NULL,
  name         VARCHAR(128) NOT NULL,
  dept         VARCHAR(64)  NULL,
  jd_desc      TEXT         NULL COMMENT '职位描述',
  salary_range VARCHAR(64)  NULL,
  location     VARCHAR(128) NULL,
  status       VARCHAR(20)  NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/CLOSED',
  hard_rules   JSON         NULL COMMENT '硬性过滤规则JSON',
  deleted      TINYINT      NOT NULL DEFAULT 0,
  create_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_hr (hr_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='职位';

CREATE TABLE IF NOT EXISTS job_application (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  position_id   BIGINT NOT NULL,
  resume_id     BIGINT NOT NULL,
  candidate_id  BIGINT NOT NULL COMMENT '求职者id（批量上传时为0或上传者）',
  source        VARCHAR(20) NOT NULL DEFAULT 'APPLY' COMMENT 'APPLY/UPLOAD',
  status        VARCHAR(20) NOT NULL DEFAULT 'WAIT' COMMENT 'WAIT/PASS/REJECT/INTERVIEW',
  filter_result JSON   NULL COMMENT '硬过滤命中明细',
  ai_comment    TEXT   NULL COMMENT 'AI简历评语',
  hr_remark     VARCHAR(500) NULL,
  deleted       TINYINT NOT NULL DEFAULT 0,
  create_time   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_position (position_id),
  KEY idx_resume (resume_id),
  KEY idx_candidate (candidate_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='投递/筛选池';

CREATE TABLE IF NOT EXISTS interview_question (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  position_tag VARCHAR(64)  NOT NULL COMMENT '岗位方向，如 Java后端',
  type         VARCHAR(20)  NOT NULL COMMENT 'TECH/PROJECT/BEHAVIOR/SCENARIO',
  difficulty   TINYINT      NOT NULL DEFAULT 3 COMMENT '1-5',
  content      VARCHAR(1000) NOT NULL,
  answer_points TEXT        NULL COMMENT '参考答案要点',
  deleted      TINYINT      NOT NULL DEFAULT 0,
  create_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_tag (position_tag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='面试题库';

CREATE TABLE IF NOT EXISTS interview_session (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id     BIGINT      NOT NULL,
  position_id BIGINT      NULL COMMENT '关联职位（可空=通用方向）',
  direction   VARCHAR(64) NULL COMMENT '岗位方向',
  status      VARCHAR(20) NOT NULL DEFAULT 'ONGOING' COMMENT 'ONGOING/FINISHED',
  video_object_key VARCHAR(255) NULL COMMENT '面试录像对象key',
  video_size  BIGINT      NULL,
  max_rounds  INT         NOT NULL DEFAULT 5,
  create_time DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='面试会话';

CREATE TABLE IF NOT EXISTS interview_qa (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  session_id      BIGINT NOT NULL,
  seq             INT    NOT NULL COMMENT '第几问',
  question        VARCHAR(1000) NOT NULL,
  question_source VARCHAR(20) NOT NULL DEFAULT 'BANK' COMMENT 'BANK/LLM',
  answer_text     TEXT   NULL,
  ai_feedback     TEXT   NULL COMMENT 'AI对本回答的点评',
  duration_sec    INT    NULL COMMENT '答题用时',
  create_time     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_session (session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='逐题问答';

CREATE TABLE IF NOT EXISTS interview_report (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  session_id  BIGINT NOT NULL UNIQUE,
  total_score DECIMAL(5,1) NULL,
  dims        JSON NULL COMMENT '各维度得分JSON',
  strengths   TEXT NULL,
  weaknesses  TEXT NULL,
  suggestions TEXT NULL,
  exported    TINYINT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_session (session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='面试评估报告';

CREATE TABLE IF NOT EXISTS llm_config (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  provider    VARCHAR(32)  NOT NULL COMMENT 'deepseek/dashscope/zhipu/moonshot/ollama',
  base_url    VARCHAR(255) NOT NULL,
  api_key     VARCHAR(255) NULL,
  model       VARCHAR(64)  NOT NULL,
  temperature DECIMAL(3,1) NOT NULL DEFAULT 0.7,
  mock        TINYINT      NOT NULL DEFAULT 1,
  enabled     TINYINT      NOT NULL DEFAULT 0,
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='大模型配置';

CREATE TABLE IF NOT EXISTS ai_call_log (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  scene      VARCHAR(32)  NOT NULL COMMENT 'RESUME_PARSE/OPTIMIZE/SCORE/COMMENT/INTERVIEW/REPORT',
  provider   VARCHAR(32)  NULL,
  model      VARCHAR(64)  NULL,
  tokens_in  INT NULL,
  tokens_out INT NULL,
  cost_ms    INT NULL,
  success    TINYINT NOT NULL DEFAULT 1,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_scene (scene)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI调用日志';

CREATE TABLE IF NOT EXISTS sys_task (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  type       VARCHAR(32)  NOT NULL COMMENT 'RESUME_PARSE/RESUME_COMMENT/INTERVIEW_REPORT',
  biz_id     BIGINT       NULL COMMENT '业务id',
  status     VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/RUNNING/DONE/FAILED',
  result     JSON         NULL,
  error      VARCHAR(1000) NULL,
  create_time DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='异步任务';
