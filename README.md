# 职达 · AI

> AI 驱动的招聘平台：求职者做 **AI 简历优化 + 简历评分 + 追问式模拟面试**，HR 用 **硬条件规则引擎 + AI 评语** 筛人。大模型不是点缀，评分、追问、评语、报告全链路真实调用。

Java 21 · Spring Boot 3.4 · Spring AI / Spring AI Alibaba · MySQL · Redis · Vue 3 + TypeScript

---

## 关键数据

| 指标 | 实测值 | 口径 |
| --- | --- | --- |
| 读接口压测 | 45 万请求 / **0 错误** | 5→100 并发阶梯，2 接口 × 10s × 5 档，两轮复测 |
| 峰值吞吐 | **约 6.6k QPS** | 出现在 20~50 并发档，100 并发仍零错误 |
| 单份简历初筛 | 3 分钟 → **3.4 秒** | 10 份真实简历走 DeepSeek 评分，端到端 2.4~4.7s |
| 岗位分类准确率 | **90.3%** | 60 条公开标注集，5 次复跑均值，已剔除岗位名泄漏 |
| 12 轮面试 token | 9482 → **6400（-32.5%）** | 上下文窗口 + 轮次摘要 + 参考答案按需生成 |

---

## 三个端

**求职者**
- 结构化简历编辑，支持 PDF / Word 上传后 AI 解析入库
- AI 优化建议逐条给出「原文 → 改写 → 理由」，采纳前自动快照、可回退
- 五维评分 + 问题清单 + 改进建议
- 模拟面试：深色面试间、语音提问、语音/文字作答，AI 按简历追问最多 5 轮，答题后出逐题复盘和综合评估

**HR**
- 职位管理：JD 粘贴后 AI 抽出学历/年限/必备/加分技能，确认后落库
- 筛选池：投递与批量上传的简历进同一池子，三档结论（通过/待定/淘汰）+ 命中明细
- AI 评语：单份即时生成，或勾选批量异步生成
- 决策留痕：待筛选 → 通过 / 淘汰 / 约面

**管理端**
- 数据大盘：指标卡 + 面试趋势 + 投递分布 + 人才供给分布（ECharts）
- 大模型配置：多供应商 CRUD、一键切换、连通性测试、Key 加密存储
- AI 调用日志：每次调用的 token、耗时、成败、提示词指纹
- 系统设置：配额、面试轮数、录像开关，改完即时生效

---

## 架构

Maven 多模块，依赖单向，随时可拆微服务：

```
zhida-common     通用返回体、异常、工具
zhida-framework  安全（JWT/审计）、LLM 接入、任务、存储、指标
zhida-system     用户、题库、系统配置、统计
zhida-resume     简历 CRUD、解析、AI 优化与评分
zhida-job        职位、投递、硬条件过滤、AI 评语
zhida-interview  面试会话、流式追问、报告生成
zhida-server     启动模块（Flyway 迁移、配置、打包）
```

一次 AI 评分请求的链路：

```mermaid
flowchart LR
  A[Vue 页面] -->|JWT| B[Controller]
  B --> C[Service<br/>组装简历文本]
  C --> D[DbAwareLlmClient<br/>选配置/配额/重试/记账]
  D --> E{LlmTransport}
  E -->|spring-ai| F[DashScope / OpenAI 兼容]
  E -->|native| G[自研 RestClient]
  D --> H[(ai_call_log)]
  D --> I[Redis 配额]
```

---

## 三个值得说的设计

### 1. AI 接入层：换 SDK 不动治理逻辑

传输层只有 `LlmTransport` 一个接口，两套实现：`spring-ai`（通义走 DashScope 原生，其余走 OpenAI 兼容）和 `native`（自研 RestClient）。一行配置 `zhida.llm.engine` 切换。

关键是**治理只有一份**：选哪个 `llm_config`、参数组装、1.5s 退避重试一次、`ai_call_log` 落库、token 归属、提示词指纹，全在 `DbAwareLlmClient` 里，与协议无关。

结构化输出用 JSON Schema 约束，按厂商能力分三档下发（`json_schema` / `json_object` / 仅提示注入），业务侧再校验字段完整性和数值范围，不合格抛可重试异常，不把残缺结果返给前端。

重试有边界：网络、超时、5xx 退避重试一次；4xx 不重试——Key 无效、额度耗尽，重试只是再错一次。

### 2. 筛选：规则引擎和 LLM 各干各的

- **硬条件走纯规则**：学历序列映射、年限聚合解析、技能命中率，毫秒级，不烧 token
- **LLM 只做两件事**：把 JD 解析成规则（产出预览由 HR 确认，不自动落库），以及给候选人写深度评语
- **结论可解释**：每份投递都带命中/缺失明细，HR 点开能看到"差在哪一条"

效果测得出来：公开标注集固定种子抽 60 条做岗位分类，复跑 5 次均值 90.3%，错判集中在 Python → 数据科学这类天然模糊的边界。

### 3. 面试：SSE 流式追问 + 上下文压缩

- 点评走 `SseEmitter` + 虚拟线程，`ChatModel.stream()` 每出一个 chunk 推一帧，实测一次点评 149 个 chunk、1.7s 推完
- 提示词拆两段：「自然语言点评 → `###JSON` → 结构化 JSON」，前端只渲染分隔符之前，后端只解析之后，点评逐字上屏而 JSON 不会喷到对话框
- 前端要 POST + JWT，`EventSource` 不支持，所以用 `fetch` + `ReadableStream` 手写 SSE 帧解析
- 上下文窗口可配（1~20 轮），窗口外压成 160 字的"已考察点"清单，避免调小窗口后反复问同一个知识点
- 参考答案改为按需生成——原来每题都生成，是纯浪费

A/B 数据在 `ai_call_log` 里：同一场 5 轮面试只改窗口配置，第 5 轮输入 token 分别是 787（窗口 5）/ 594（窗口 3）/ 325（窗口 1）。窗口 1 最省，但连续四轮在问同一个 `appendfsync`，所以默认 5，是显式取舍不是拍脑袋。

---

## 工程实践

- **Flyway 15 个迁移**，启动自动建表；迁移按"先探测再加列/索引"写，能重复执行
- **三角色 RBAC** + 方法级鉴权 + 归属校验，防横向越权；账号禁用后每请求即时失效
- **异步任务可自愈**：进程内虚拟线程池 + `sys_task` 表，重启把遗留 `PENDING/RUNNING` 置失败，运行期扫 30 分钟未完成的任务
- **审计**：管理端写操作走 `@Audit` 切面，记操作人/目标/IP/requestId/脱敏入参
- **上传按内容校验**：FileTypeSniffer 读 magic bytes，改扩展名的 xlsx、纯文本在上传阶段挡回
- **解析器抗攻击**：zip 炸弹、加密 PDF、超长文本都有上限
- **PII 送模型前脱敏**：手机/邮箱/身份证保形打码，返回后再本地回填
- **前端类型不糊弄**：`strict: true`，`npm run build` 先跑 `vue-tsc --noEmit`，类型不过不出包

规模：Java 148 文件 / 18 个 Controller / 78 个 REST 接口，Vue 19 个页面，186 个单元测试。

---

## 快速开始

```bash
# 后端（本机需 MySQL root/123456、Redis，首次启动自动建表并灌演示数据）
mvn -B -DskipTests install
mvn -B spring-boot:run -pl zhida-server

# 前端
cd web && npm install && npm run dev
# → http://localhost:5180
```

测试账号（密码均为 `123456`）：`candidate` / `hr` / `admin`

```bash
# 单元测试（186 个）
mvn -B test

# 一键：单测 + 前端类型检查 + 端到端主线
pwsh -File scripts\verify.ps1 -E2E

# 压测
pwsh -File scripts\bench.ps1 -Concurrency 20 -DurationSec 20
pwsh -File scripts\bench-load.ps1 -Levels 5,10,20,50,100 -DurationSec 10
```

Docker 部署、真实大模型接入见 [部署手册](docs/03-部署手册.md)。

---

## 文档

| 文档 | 内容 |
| --- | --- |
| [01 需求说明书](docs/01-需求说明书.md) | 业务背景、角色用例、范围边界 |
| [02 技术架构与详细设计](docs/02-技术架构与详细设计.md) | 架构图、选型理由、核心时序 |
| [03 部署手册](docs/03-部署手册.md) | 本机 / 容器 / 生产三种模式 + FAQ |
| [04 数据库设计](docs/04-数据库设计.md) | ER 关系、15 张表、JSON 约定 |
| [05 API 接口文档](docs/05-API接口文档.md) | 78 个接口速查 |
| [压测与评测](docs/bench/) | 压测原始数据、评测脚本、口径说明 |

---

## 已知边界

不粉饰，这些都是真实限制：

- **单机形态**：进程内任务队列，重启丢在途任务，多实例不共享。要跨实例得接 MQ（compose 里留了容器，业务没接）
- **配额是软限**：Redis 按"角色:用户:日期"计数，先校验成功后再计，并发下可能少量超额
- **认证是演示级**：JWT 存 localStorage、无刷新令牌、不支持主动吊销，生产应换 httpOnly Cookie + 短 token
- **测试有缺口**：186 个单测覆盖规则引擎、越权、脱敏、配额、流式切分等；端到端只有一条候选人 happy path，HR 侧流转靠单测兜
- **前端只做类型检查**：19 个页面过 `vue-tsc`，但没有组件测试和 E2E
- **监控只有端点**：Micrometer 指标已埋，没接 Prometheus/Grafana，也没告警
- **JSON 查询债**：`resume_item` 的机构/角色/学历已抽成生成列，`job_application.filter_result` 仍只有 verdict 冗余成列，命中理由还要解析 JSON

---

## 路线图

- [ ] 批量任务接 RabbitMQ（持久化 + 多实例消费）
- [ ] HR 侧集成测试 + GitHub Actions 跑通
- [ ] 简历 PDF 多主题
- [ ] HR 多候选人对比视图
- [ ] 移动端适配

---

*个人独立完成：需求、架构、前后端、测试、部署全链路。*
