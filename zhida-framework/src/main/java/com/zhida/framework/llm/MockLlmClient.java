package com.zhida.framework.llm;

import lombok.extern.slf4j.Slf4j;

/**
 * Mock 实现：无 API Key 时保证全流程可演示。
 * 按 scene 返回高质量样例数据，格式与真实模型约定一致。
 */
@Slf4j
public class MockLlmClient implements LlmClient {

    @Override
    public LlmResponse chat(LlmRequest request) {
        long begin = System.currentTimeMillis();
        try {
            Thread.sleep(300); // 模拟真实延迟
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        String content = switch (request.scene()) {
            case LlmScenes.RESUME_PARSE -> MOCK_PARSE;
            case LlmScenes.RESUME_OPTIMIZE -> MOCK_OPTIMIZE;
            case LlmScenes.RESUME_SCORE -> MOCK_SCORE;
            case LlmScenes.RESUME_COMMENT -> MOCK_COMMENT;
            case LlmScenes.INTERVIEW_NEXT -> MOCK_INTERVIEW_NEXT;
            case LlmScenes.INTERVIEW_REPORT -> MOCK_REPORT;
            default -> "（Mock 回复）已收到请求：" + request.scene();
        };
        long cost = System.currentTimeMillis() - begin;
        log.info("[LLM-MOCK] scene={} cost={}ms", request.scene(), cost);
        return new LlmResponse(content, 100, 200, cost, "mock", "mock-model", true);
    }

    private static final String MOCK_PARSE = """
            {
              "name": "张三",
              "phone": "13800138000",
              "email": "zhangsan@example.com",
              "intendedPosition": "Java后端开发工程师",
              "summary": "5年Java后端开发经验，深耕电商与支付领域，主导过日订单百万级系统的架构升级，熟悉高并发、分布式事务与微服务治理。",
              "skills": [
                {"name": "Java", "level": "精通"},
                {"name": "Spring Boot", "level": "精通"},
                {"name": "MySQL", "level": "熟练"},
                {"name": "Redis", "level": "熟练"},
                {"name": "RabbitMQ", "level": "熟练"},
                {"name": "微服务", "level": "熟练"}
              ],
              "educations": [
                {"school": "华中科技大学", "major": "软件工程", "degree": "本科", "startDate": "2014-09", "endDate": "2018-06"}
              ],
              "works": [
                {"company": "某电商平台", "title": "高级Java工程师", "startDate": "2020-07", "endDate": "至今",
                 "highlights": "负责订单中心微服务改造，QPS提升3倍；设计分布式事务方案，资损率下降90%。"},
                {"company": "某软件公司", "title": "Java工程师", "startDate": "2018-07", "endDate": "2020-06",
                 "highlights": "参与CRM系统开发，负责客户分群与营销自动化模块。"}
              ],
              "projects": [
                {"name": "订单中台重构", "role": "技术负责人", "startDate": "2022-03", "endDate": "2023-01",
                 "highlights": "将单体订单系统拆分为6个微服务，制定接口规范与灰度发布方案，全年无P1事故。"}
              ]
            }
            """;

    private static final String MOCK_OPTIMIZE = """
            {
              "suggestions": [
                {"module": "summary", "original": "5年Java开发经验，会SpringBoot、MySQL。",
                 "optimized": "5年Java后端开发经验，深耕电商交易链路，精通Spring Boot/MySQL/Redis，主导过日订单百万级系统的微服务化改造。",
                 "reason": "补充业务域、量化规模与核心技术栈，凸显主导角色"},
                {"module": "work", "original": "负责订单系统开发与维护。",
                 "optimized": "独立负责订单中心核心链路（下单/履约/对账），推动接口平均耗时从800ms降至200ms，年支撑GMV 12亿。",
                 "reason": "用动作动词开头+量化结果，符合STAR法则"}
              ]
            }
            """;

    private static final String MOCK_SCORE = """
            {
              "total": 72,
              "dimensions": [
                {"name": "内容完整度", "score": 80, "comment": "教育/工作/项目齐全，缺少证书与语言能力"},
                {"name": "亮点与量化", "score": 60, "comment": "仅1处量化数据，成果表述偏职责描述"},
                {"name": "关键词密度", "score": 70, "comment": "缺少'分布式事务''高并发'等目标岗位高频词"},
                {"name": "表达专业性", "score": 78, "comment": "整体通顺，个别口语化表达"},
                {"name": "格式结构", "score": 72, "comment": "模块顺序合理，建议项目经历前置"}
              ],
              "problems": [
                "工作经历中'负责''参与'开头比例过高",
                "技能清单未按掌握程度分层",
                "无量化业务结果"
              ],
              "suggestions": [
                "每段工作经历补充至少1个量化指标",
                "技能按'精通/熟练/了解'分组排列",
                "个人优势改写为3行内的亮点摘要"
              ]
            }
            """;

    private static final String MOCK_COMMENT = """
            【综合评语】
            候选人具有5年Java后端经验，技术栈（Spring Boot/MySQL/Redis/RabbitMQ）与本岗位要求高度吻合。
            亮点：有百万级日订单系统的微服务化主导经验，具备高并发场景落地能力。
            风险点：简历未体现团队管理经验；对稳定性建设（监控/预案）着墨较少。
            面试建议追问：1. 分布式事务方案选型与权衡；2. 灰度发布的具体实施；3. P1故障的复盘案例。
            结论：建议进入面试环节。
            """;

    private static final String MOCK_INTERVIEW_NEXT = """
            {
              "feedback": "回答结构清晰，提到了缓存穿透的两种解法，但未展开布隆过滤器的误判率与容量规划，属于中等偏上回答。",
              "nextQuestion": "你刚才提到用Redis做缓存，那如果数据库和缓存的数据不一致，你会怎么处理？请结合具体方案谈一谈。",
              "shouldContinue": true
            }
            """;

    private static final String MOCK_REPORT = """
            {
              "totalScore": 78,
              "dimensions": [
                {"name": "专业能力", "score": 82, "comment": "核心知识面覆盖良好，缓存/消息队列回答到位"},
                {"name": "表达逻辑", "score": 75, "comment": "整体有条理，个别回答缺少先总后分的结构"},
                {"name": "岗位匹配", "score": 80, "comment": "经验与Java后端岗位匹配度高"},
                {"name": "临场应变", "score": 70, "comment": "面对追问有短暂停顿，可加强"},
                {"name": "稳定性", "score": 83, "comment": "全程状态稳定，无明显紧张表现"}
              ],
              "strengths": "对高并发缓存方案理解扎实，能主动结合项目举例。",
              "weaknesses": "分布式一致性话题深度不足；回答缺乏量化数据支撑。",
              "suggestions": "1. 复习分布式事务主流方案并准备1个亲历案例；2. 回答采用'结论-方案-结果'三段式；3. 准备3个可量化的项目成果。"
            }
            """;
}
