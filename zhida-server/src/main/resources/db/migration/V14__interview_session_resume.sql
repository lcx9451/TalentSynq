-- 面试会话可绑定一份简历，让 AI 的追问围绕候选人的真实经历展开。
--
-- 之前的问题：面试只按 direction（方向）出题，问的是"通用八股"，
-- 和"简历 → 筛选 → 面试"这条产品主线是断开的——候选人刚填完的项目经历，
-- 面试官一个字都没看过。绑定简历后，开题和追问都带简历摘要。
--
-- 为什么不在 interview_session 里存快照：简历可能在面试期间被修改，
-- 但一场面试的提问应当基于"开始时的样子"；这里选择每次读取当前版本，
-- 是因为 5 轮内改动概率低，而多存一份 JSON 会让会话表继续膨胀。
-- 若以后要做"按当时简历复盘"，再加 resume_snapshot 列即可。

ALTER TABLE interview_session
    ADD COLUMN resume_id BIGINT NULL COMMENT '绑定的简历ID（空=按方向追问）' AFTER position_id;

CREATE INDEX idx_interview_session_resume ON interview_session (resume_id);
