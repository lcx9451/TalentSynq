# 职达·AI API 接口文档

> 统一响应体 `R{code, message, data}`：code=0 成功。认证：`Authorization: Bearer <token>`。
> 角色标注：[C]求职者 [H]HR [A]管理员 [P]公开。交互式调试：后端启动后打开 http://localhost:8080/swagger-ui.html
> 覆盖范围：认证/任务/简历（已集成验证 ✅）；job/interview 域为并行开发中，标注 ⚠️，以集成核对后的最终版为准。

## 1. 认证 [P]

| 方法 | 路径 | 参数 | 响应 data |
| --- | --- | --- | --- |
| POST | /api/auth/register | {username*, password*, role*(CANDIDATE/HR), realName?, phone?, email?} | UserVO |
| POST | /api/auth/login | {username*, password*} | {token, user: UserVO} |
| GET | /api/auth/me | — | UserVO |

UserVO：{id, username, realName, phone, email, role, status, createTime}

## 2. 公共任务 [登录角色]

| 方法 | 路径 | 响应 data |
| --- | --- | --- |
| GET | /api/common/tasks/{id} | Task{id, type, bizId, status, result, error} |

status：PENDING / RUNNING / DONE / FAILED。前端轮询间隔约 1.5s。

## 3. 求职者简历 [C] ✅

| 方法 | 路径 | 参数 | 响应 data |
| --- | --- | --- | --- |
| POST | /api/candidate/resumes | {title*, baseInfo?, summary?} | resumeId |
| GET | /api/candidate/resumes/my | — | 简历摘要列表 |
| GET | /api/candidate/resumes/{id} | — | DetailVO（含 items/skills） |
| PUT | /api/candidate/resumes/{id} | {title?, baseInfo?, summary?} | 详情 |
| DELETE | /api/candidate/resumes/{id} | — | —（逻辑删） |
| POST | /api/candidate/resumes/{id}/items | {type*(EDU/WORK/PROJECT), content*} | — |
| PUT | /api/candidate/resumes/{id}/items/{itemId} | {content*} | — |
| PUT | /api/candidate/resumes/{id}/items/{itemId}/sort | {sort*} | — |
| DELETE | /api/candidate/resumes/{id}/items/{itemId} | — | — |
| POST | /api/candidate/resumes/{id}/skills | {name*, level?} | — |
| PUT | /api/candidate/resumes/{id}/skills | [{name, level}] 数组（整包替换） | 更新后技能列表 |
| DELETE | /api/candidate/resumes/{id}/skills/{skillId} | — | — |
| POST | /api/candidate/resumes/upload | multipart file*(pdf/doc/docx ≤20MB) + title? | {resumeId, taskId} |
| POST | /api/candidate/resumes/{id}/optimize | {focusModules?} 可空 | {suggestions: [{module, original, optimized, reason}]} |
| POST | /api/candidate/resumes/{id}/apply-suggestion | {module*, original?, optimized*} | {applied, resume}（采纳前自动生成快照） |
| GET | /api/candidate/resumes/{id}/snapshots | — | 快照列表 |
| POST | /api/candidate/resumes/{id}/snapshots/{snapshotId}/restore | — | DetailVO（恢复前自动备份当前态） |
| POST | /api/candidate/resumes/snapshots/{snapshotId}/restore | — | DetailVO（无 resumeId 的兼容别名） |
| POST | /api/candidate/resumes/{id}/score | — | {total, dimensions[{name,score,comment}], problems[], suggestions[]} |
| GET | /api/candidate/resumes/{id}/export/pdf | — | PDF 流（attachment） |
| GET | /api/hr/resumes/{resumeId} [H] | — | 完整结构化简历 |

baseInfo JSON：{name, phone, email, intendedPosition}；item content 结构见 docs/04。

## 4. 求职者职位 [C] ⚠️（job-dev 开发中）

| 方法 | 路径 | 参数 | 响应 data |
| --- | --- | --- | --- |
| GET | /api/candidate/jobs | pageNum, pageSize, keyword | 分页（职位） |
| GET | /api/candidate/jobs/{id} | — | 职位详情 |
| POST | /api/candidate/jobs/{id}/apply | {resumeId*} | — |
| GET | /api/candidate/jobs/my-applications | — | MyApplicationVO[]：{applicationId, positionName, dept, salaryRange, location, status, source, filterResult(JSON字符串), aiComment, hrRemark, createTime} |

## 5. HR 职位与筛选 [H] ⚠️（job-dev 开发中）

| 方法 | 路径 | 参数 | 响应 data |
| --- | --- | --- | --- |
| GET / POST | /api/hr/positions | 分页(keyword,status) / 创建（hardRules 为结构化对象：{minEducation, minYears, mustSkills[], plusSkills[]}，与响应一致，非 JSON 字符串） | 分页 / 职位VO |
| GET / PUT / DELETE | /api/hr/positions/{id} | — | 详情 / 更新 / 删除 |
| POST | /api/hr/positions/{id}/parse-jd | — | {minEducation, minYears, mustSkills[], plusSkills[], responsibilities[], note}（预览，不落库） |
| GET | /api/hr/positions/{id}/applications | pageNum, pageSize, verdict, status, source | 分页：{id, source, status, filterResult(对象), aiComment, resumeDigest:{name, intendedPosition, highestDegree, yearsTotal, skills[]}} |
| POST | /api/hr/positions/{id}/resumes/upload | multipart files[]（pdf/doc/docx） | {taskId, applicationIds[]} |
| POST | /api/hr/positions/{positionId}/applications/{id}/ai-comment | — | 评语文本 |
| POST | /api/hr/positions/{positionId}/applications/ai-comment-batch | {applicationIds[]} | 裸 taskId（Long） |
| PUT | /api/hr/positions/{positionId}/applications/{id}/status | {status*(PASS/REJECT/INTERVIEW), hrRemark?} | — |
| GET | /api/hr/positions/{positionId}/applications/{id} | — | 详情（含完整结构化简历） |

## 6. AI 面试 [C] ⚠️（interview-dev 开发中）

| 方法 | 路径 | 参数 | 响应 data |
| --- | --- | --- | --- |
| GET | /api/candidate/questions/tags | — | 岗位方向数组 |
| POST | /api/candidate/interviews/sessions | {positionId?, direction?, resumeId?} 至少其一；resumeId 非空时开题围绕简历、direction 可省略（取简历目标岗位） | {sessionId, seq, question, source}（扁平结构，前端按 firstQuestion 兼容） |
| GET | /api/candidate/interviews/sessions | — | 我的会话列表 |
| GET | /api/candidate/interviews/sessions/{id} | — | {session, qaList, report?, resumeTitle?} |
| POST | /api/candidate/interviews/sessions/{id}/answer | {answerText*, durationSec?} | {feedback, nextQuestion?, finished?} |
| POST | /api/candidate/interviews/sessions/{id}/answer/stream | {answerText*, durationSec?, seq?} | SSE：`event:delta` 推 `{"text":"…"}` 增量；`event:done` 推与 /answer 相同的响应体；`event:error` 推 `{"message":"…"}` |
| GET | /api/candidate/interviews/sessions/{id}/qa/{seq}/points | — | 参考答案要点字符串；首次调用才生成并落库，之后直接读库 |
| POST | /api/candidate/interviews/sessions/{id}/finish | multipart file?(webm/mp4 ≤200MB) | {taskId} |
| GET | /api/candidate/interviews/sessions/{id}/report | — | 报告（未生成 code=2） |
| GET | /api/candidate/interviews/sessions/{id}/report/export | — | PDF 流 |
| POST | /api/candidate/interviews/sessions/{id}/abandon | — | — |

## 7. 管理端 [A] ✅

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | /api/admin/users | 分页 + keyword + role 过滤 |
| PUT / DELETE | /api/admin/users/{id} | 更新（含重置密码/状态/角色）/ 删除 |
| GET / POST / PUT / DELETE | /api/admin/questions | 题库 CRUD，分页 + positionTag/type 过滤 |
| GET / POST / PUT / DELETE | /api/admin/llm-configs | LLM 配置 CRUD |
| PUT | /api/admin/llm-configs/{id}/enable | 启用（唯一生效，即时切换，其余自动停用） |
| PUT | /api/admin/llm-configs/{id}/disable | 停用（全部停用回到 Mock） |
| POST | /api/admin/llm-configs/{id}/test | 连通性测试，返回消息字符串 |
| GET | /api/admin/stats/overview | 总览指标对象 |
| GET | /api/admin/ai-logs | AI 调用日志分页（pageNum/pageSize/scene/provider 过滤），apiKey 脱敏 |
| GET / PUT | /api/admin/settings | 系统设置键值读写（ai.quota.* 每日配额 / interview.max_rounds / interview.allow_video），保存即时生效 |
| GET | /api/admin/ai-logs/summary | 汇总：totalCalls/successCalls/tokensIn/tokensOut/avgCostMs |
| GET | /api/admin/stats/interview-trend | 近7日面试趋势 [{day, cnt}] |
| GET | /api/admin/stats/application-status | 投递状态分布 [{status, cnt}] |

## 8. 通用约定

- 分页参数 pageNum / pageSize；分页响应 {total, pages, pageNum, pageSize, records}。
- 错误码：401 未登录、403 无权、400 参数错误、500 系统异常；业务 code=2 表示"报告生成中"。
- ai_call_log.scene：RESUME_PARSE / RESUME_OPTIMIZE / RESUME_SCORE / RESUME_COMMENT / INTERVIEW_NEXT / INTERVIEW_REPORT。
- 上传限制：简历 ≤20MB（pdf/doc/docx）；面试录像 ≤200MB（webm/mp4）。
