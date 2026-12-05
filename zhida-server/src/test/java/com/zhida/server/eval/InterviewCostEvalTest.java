package com.zhida.server.eval;

import com.zhida.framework.llm.ChatMessage;
import com.zhida.framework.llm.LlmClient;
import com.zhida.framework.llm.LlmRequest;
import com.zhida.framework.llm.LlmResponse;
import com.zhida.interview.entity.InterviewQa;
import com.zhida.interview.service.InterviewContextDigest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 面试成本归因对照（可选跑，默认跳过）：
 * <pre>mvn -o test -pl zhida-server -Deval=true -Dtest=InterviewCostEvalTest</pre>
 *
 * <p>三组，都产出「一句点评 + 一道下一题」，用同一批 5 轮问答、同一模型：
 * <ul>
 *   <li>A 未优化：点评、出题各调一次，两次都带 system + 全部历史；</li>
 *   <li>B 仅合并：一次调用同时产出点评与追问，仍带全部历史；</li>
 *   <li>C 现状：合并调用 + 上下文窗口 1 轮 + 窗口外轮次摘要（产品默认配置）。</li>
 * </ul>
 * A→B 是"一次调用两个产出"的贡献，B→C 是"窗口 + 摘要"的贡献，A→C 是总降幅。
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "eval", matches = "true")
class InterviewCostEvalTest {

    /** 与 InterviewService.INTERVIEWER_SYSTEM_PROMPT 同量级的真实面试官提示词（约 480 字）。 */
    private static final String INTERVIEWER = """
            你是一位资深的技术面试官，正在对候选人的一场 Java 后端面试进行追问。要求：
            1. 一次只提出一个问题；每道新题必须换一个考察维度（实现细节 → 故障排查 → 方案取舍 → 容量评估 → 边界与异常），可以顺着同一段经历深挖，但不能换个说法重复问同一个知识点；
            2. 点评要具体：指出答非所问、缺数据、缺权衡的地方，不要泛泛说"回答得不错"；
            3. 语气专业、简短，不要客套寒暄，不要重复提问；
            4. 严格只输出一个 JSON 对象，不要输出任何其他文字或代码块围栏，格式：
               {"feedback": "对候选人上一轮回答的简短点评（40字内）", "nextQuestion": "下一道面试题", "referencePoints": "nextQuestion 这道题的参考答案要点（100字内，分号分隔关键点）", "shouldContinue": true}
            """;

    /** 参考答案点懒生成版本：JSON 里不再要求 referencePoints。 */
    private static final String INTERVIEWER_LAZY_POINTS = """
            你是一位资深的技术面试官，正在对候选人的一场 Java 后端面试进行追问。要求：
            1. 一次只提出一个问题；每道新题必须换一个考察维度（实现细节 → 故障排查 → 方案取舍 → 容量评估 → 边界与异常），可以顺着同一段经历深挖，但不能换个说法重复问同一个知识点；
            2. 点评要具体：指出答非所问、缺数据、缺权衡的地方，不要泛泛说"回答得不错"；
            3. 语气专业、简短，不要客套寒暄，不要重复提问；
            4. 严格只输出一个 JSON 对象，不要输出任何其他文字或代码块围栏，格式：
               {"feedback": "对候选人上一轮回答的简短点评（40字内）", "nextQuestion": "下一道面试题", "shouldContinue": true}
            """;

    private static final String REVIEWER = """
            你是资深 Java 后端面试官，只做一件事：点评候选人刚才的回答。
            要求：指出具体问题（答非所问 / 缺数据 / 缺权衡），40 字以内，直接输出点评文字，不要 JSON、不要重复题目。""";

    private static final String QUESTIONER = """
            你是资深 Java 后端面试官，只做一件事：根据历史提出下一道题。
            要求：换一个考察维度，不要重复已问过的知识点；只输出题目本身，不要点评、不要序号、不要解释。""";

    private static final List<String[]> ROUNDS = List.of(
            new String[]{"请说说订单中心慢查询你是怎么定位和优化的？",
                    "先用慢日志定位到几条走全表的 SQL，补了联合索引，再把订单主表和明细拆开，读多写少的明细加了一层本地缓存，P99 从 800ms 降到 200ms。"},
            new String[]{"缓存一致性怎么保证？",
                    "延迟双删加 binlog 订阅兜底，删除失败进重试队列，最终一致窗口控制在 200ms 内，余额这类强一致场景直接读主库。"},
            new String[]{"微服务怎么拆的？",
                    "按领域边界拆成订单、商品、库存、支付、履约、用户六个服务，跨服务走领域事件，避免同步调用串成长链，接口超时统一 800ms 并配熔断。"},
            new String[]{"本地消息表怎么防止重复消费？",
                    "业务数据和消息同事务落库，独立投递线程扫表推送，消费端做幂等表，重复消费直接丢弃，失败按指数退避重试。"},
            new String[]{"线上 CPU 突然打满，你怎么排查？",
                    "先看监控定位到实例，再 top -Hp 找线程，jstack 抓栈对照 nid，常见是死循环或频繁 Full GC，最后用 arthas 看热点方法。"},
            new String[]{"JVM 内存溢出你遇到过哪几类？",
                    "主要是堆内存泄漏，一次是本地缓存没设上限，用 MAT 看支配树找到的；还有元空间溢出，是动态代理类加载过多。"},
            new String[]{"分布式锁你们怎么做的？",
                    "Redis SETNX 加过期时间，续期用看门狗，抢锁失败走退避重试；强一致场景改用 ZooKeeper 临时顺序节点。"},
            new String[]{"消息乱序和堆积怎么处理？",
                    "乱序按业务键做分区保证同键有序；堆积先看消费耗时，扩容消费者并调大拉取批量，实在不行临时落库再补。"},
            new String[]{"MySQL 索引为什么用 B+ 树？",
                    "B+ 树非叶子只存键，扇出大、层数低，磁盘 IO 少；叶子节点双向链表适合范围扫描，比 B 树更适合磁盘存储。"},
            new String[]{"事务隔离级别和 MVCC 什么关系？",
                    "MVCC 靠 undo log 版本链加 ReadView 实现快照读，解决可重复读下的幻读；当前读还是加锁，靠 next-key lock 兜底。"},
            new String[]{"接口幂等你怎么保证？",
                    "前端一次 token 换一次提交，后端幂等表唯一键兜底，支付这类再叠加状态机校验，重复请求直接返回上次结果。"});

    @Autowired
    private LlmClient llmClient;

    @Test
    void costAttribution() throws Exception {
        long aIn = 0, aOut = 0, aCalls = 0;
        long bIn = 0, bOut = 0, bCalls = 0;
        long cIn = 0, cOut = 0, cCalls = 0;
        long dIn = 0, dOut = 0, dCalls = 0;
        long eIn = 0, eOut = 0, eCalls = 0;
        long fIn = 0, fOut = 0, fCalls = 0;
        List<String> rows = new ArrayList<>();
        List<InterviewQa> qas = new ArrayList<>();
        StringBuilder fullHistory = new StringBuilder();

        for (int i = 0; i < ROUNDS.size(); i++) {
            String q = ROUNDS.get(i)[0];
            String a = ROUNDS.get(i)[1];
            int seq = i + 1;

            InterviewQa qa = new InterviewQa();
            qa.setSeq(seq);
            qa.setQuestion(q);
            qa.setAnswerText(a);
            qas.add(qa);

            fullHistory.append("【第").append(seq).append("问】").append(q).append('\n')
                    .append("【候选人回答】").append(a).append('\n');

            // A：拆分 + 全历史（未优化）
            LlmResponse ra = llmClient.chat(LlmRequest.of("INTERVIEW_NEXT",
                    List.of(ChatMessage.system(REVIEWER),
                            ChatMessage.user("【面试记录】\n" + fullHistory + "\n请点评第" + seq + "题的回答。")),
                    "eval:cost-a-review:" + seq));
            LlmResponse qa2 = llmClient.chat(LlmRequest.of("INTERVIEW_NEXT",
                    List.of(ChatMessage.system(QUESTIONER),
                            ChatMessage.user("【面试记录】\n" + fullHistory + "\n请提出下一道题。")),
                    "eval:cost-a-next:" + seq));
            aIn += nz(ra.tokensIn()) + nz(qa2.tokensIn());
            aOut += nz(ra.tokensOut()) + nz(qa2.tokensOut());
            aCalls += 2;

            // B：合并 + 全历史
            LlmResponse mb = llmClient.chat(LlmRequest.json("INTERVIEW_NEXT",
                    List.of(ChatMessage.system(INTERVIEWER),
                            ChatMessage.user("【面试记录】\n" + fullHistory + "\n请点评第" + seq + "题的回答，并提出下一题。")),
                    "eval:cost-b:" + seq));
            bIn += nz(mb.tokensIn());
            bOut += nz(mb.tokensOut());
            bCalls++;

            // C：合并 + 上下文窗口 5 轮 + 窗口外摘要（产品默认 interview.context_rounds=5）
            LlmResponse mc = llmClient.chat(LlmRequest.json("INTERVIEW_NEXT",
                    List.of(ChatMessage.system(INTERVIEWER),
                            ChatMessage.user("【面试记录】\n" + windowedContext(qas, 5)
                                    + "\n请点评第" + seq + "题的回答，并提出下一题。")),
                    "eval:cost-c:" + seq));
            cIn += nz(mc.tokensIn());
            cOut += nz(mc.tokensOut());
            cCalls++;

            // D：合并 + 窗口 3 + 摘要（收紧窗口的敏感度）
            LlmResponse mdResp = llmClient.chat(LlmRequest.json("INTERVIEW_NEXT",
                    List.of(ChatMessage.system(INTERVIEWER),
                            ChatMessage.user("【面试记录】\n" + windowedContext(qas, 3)
                                    + "\n请点评第" + seq + "题的回答，并提出下一题。")),
                    "eval:cost-d:" + seq));
            dIn += nz(mdResp.tokensIn());
            dOut += nz(mdResp.tokensOut());
            dCalls++;

            // E：合并 + 窗口 5 + 摘要 + 参考答案点改为按需生成（本轮不产出 referencePoints）
            LlmResponse me = llmClient.chat(LlmRequest.json("INTERVIEW_NEXT",
                    List.of(ChatMessage.system(INTERVIEWER_LAZY_POINTS),
                            ChatMessage.user("【面试记录】\n" + windowedContext(qas, 5)
                                    + "\n请点评第" + seq + "题的回答，并提出下一题。")),
                    "eval:cost-e:" + seq));
            eIn += nz(me.tokensIn());
            eOut += nz(me.tokensOut());
            eCalls++;

            // F：窗口 3 + 懒出点（两个手段叠加的上限）
            LlmResponse mf = llmClient.chat(LlmRequest.json("INTERVIEW_NEXT",
                    List.of(ChatMessage.system(INTERVIEWER_LAZY_POINTS),
                            ChatMessage.user("【面试记录】\n" + windowedContext(qas, 3)
                                    + "\n请点评第" + seq + "题的回答，并提出下一题。")),
                    "eval:cost-f:" + seq));
            fIn += nz(mf.tokensIn());
            fOut += nz(mf.tokensOut());
            fCalls++;

            rows.add("| " + seq + " | " + t(ra.tokensIn(), ra.tokensOut(), qa2.tokensIn(), qa2.tokensOut())
                    + " | " + t(mb.tokensIn(), mb.tokensOut())
                    + " | " + t(mc.tokensIn(), mc.tokensOut())
                    + " | " + t(mdResp.tokensIn(), mdResp.tokensOut())
                    + " | " + t(me.tokensIn(), me.tokensOut())
                    + " | " + t(mf.tokensIn(), mf.tokensOut()) + " |");
        }

        long aTotal = aIn + aOut, bTotal = bIn + bOut, cTotal = cIn + cOut;
        long dTotal = dIn + dOut, eTotal = eIn + eOut, fTotal = fIn + fOut;
        double abPct = pct(aTotal, bTotal);
        double bcPct = pct(bTotal, cTotal);
        double acPct = pct(aTotal, cTotal);
        double adPct = pct(aTotal, dTotal);
        double aePct = pct(aTotal, eTotal);
        double afPct = pct(aTotal, fTotal);

        StringBuilder md = new StringBuilder();
        md.append("# 面试「点评 + 追问」成本归因（真实 LLM 实测）\n\n");
        md.append("- 样本：同一批 12 轮问答（长会话）、同一模型、都产出「一句点评 + 一道下一题」\n");
        md.append("- A 未优化：点评与出题各调一次，两次都带 system + 全部历史\n");
        md.append("- B 仅合并：一次调用同时产出点评与追问，仍带全部历史\n");
        md.append("- C 现状：合并 + 上下文窗口 5 轮 + 窗口外轮次摘要（`interview.context_rounds=5`、`context_digest=1`，产品默认）\n");
        md.append("- D 收紧窗口：C 的基础上窗口改 3 轮（敏感度实验）\n");
        md.append("- E 输出侧优化：C 的基础上参考答案点改为按需生成，本轮不产出 `referencePoints`\n");
        md.append("- F 叠加：窗口 3 + 参考答案点懒生成\n\n");
        md.append("| 指标 | A 未优化 | B 仅合并 | C 现状 | D 窗口3 | E 懒出点 | F 窗口3+懒出点 |\n|---|---|---|---|---|---|---|\n");
        md.append("| 调用次数 | ").append(aCalls).append(" | ").append(bCalls).append(" | ").append(cCalls)
                .append(" | ").append(dCalls).append(" | ").append(eCalls).append(" | ").append(fCalls).append(" |\n");
        md.append("| 输入 token | ").append(aIn).append(" | ").append(bIn).append(" | ").append(cIn)
                .append(" | ").append(dIn).append(" | ").append(eIn).append(" | ").append(fIn).append(" |\n");
        md.append("| 输出 token | ").append(aOut).append(" | ").append(bOut).append(" | ").append(cOut)
                .append(" | ").append(dOut).append(" | ").append(eOut).append(" | ").append(fOut).append(" |\n");
        md.append("| 总 token | ").append(aTotal).append(" | ").append(bTotal).append(" | ").append(cTotal)
                .append(" | ").append(dTotal).append(" | ").append(eTotal).append(" | ").append(fTotal).append(" |\n");
        md.append("| 相对 A 降幅 | — | ").append(String.format("%.1f%%", abPct)).append(" | ")
                .append(String.format("%.1f%%", acPct)).append(" | ")
                .append(String.format("%.1f%%", adPct)).append(" | ")
                .append(String.format("%.1f%%", aePct)).append(" | **")
                .append(String.format("%.1f%%", afPct)).append("** |\n\n");
        md.append("- 合并调用的贡献（A→B）：").append(String.format("%.1f%%", abPct)).append('\n');
        md.append("- 窗口 5 + 摘要的贡献（B→C）：").append(String.format("%.1f%%", bcPct)).append('\n');
        md.append("- 窗口收到 3 的边际收益（C→D）：").append(String.format("%.1f%%", pct(cTotal, dTotal))).append('\n');
        md.append("- 参考答案点懒生成（C→E）：").append(String.format("%.1f%%", pct(cTotal, eTotal))).append('\n');
        md.append("- 合计降幅：现状 ").append(String.format("%.1f%%", acPct))
                .append(" / 现状+懒出点 ").append(String.format("%.1f%%", aePct))
                .append(" / 窗口3+懒出点 ").append(String.format("%.1f%%", afPct)).append("\n\n");
        md.append("| 轮次 | A | B | C | D | E | F |\n|---|---|---|---|---|---|---|\n");
        rows.forEach(r -> md.append(r).append('\n'));

        Files.writeString(Path.of("..", "docs", "bench", "interview-cost-eval.md"), md.toString(),
                StandardCharsets.UTF_8);

        System.out.println("[COST] A=" + aTotal + " B=" + bTotal + " C=" + cTotal
                + " D=" + dTotal + " E=" + eTotal + " F=" + fTotal
                + " | A->B " + String.format("%.1f%%", abPct)
                + " B->C " + String.format("%.1f%%", bcPct)
                + " C->D " + String.format("%.1f%%", pct(cTotal, dTotal))
                + " C->E " + String.format("%.1f%%", pct(cTotal, eTotal))
                + " A->C " + String.format("%.1f%%", acPct)
                + " A->E " + String.format("%.1f%%", aePct)
                + " A->F " + String.format("%.1f%%", afPct));
        assertThat(aTotal).isGreaterThan(0);
    }

    /** 窗口 N 轮 + 窗口外摘要，与 InterviewService 组装上下文的口径一致。 */
    private static String windowedContext(List<InterviewQa> qas, int window) {
        int from = Math.max(0, qas.size() - window);
        StringBuilder sb = new StringBuilder();
        String digest = InterviewContextDigest.build(qas.subList(0, from));
        if (digest != null) {
            sb.append(digest).append('\n');
        }
        for (InterviewQa w : qas.subList(from, qas.size())) {
            sb.append("【第").append(w.getSeq()).append("问】").append(w.getQuestion()).append('\n')
                    .append("【候选人回答】").append(w.getAnswerText()).append('\n');
        }
        return sb.toString();
    }

    private static long t(Integer... tokens) {
        long sum = 0;
        for (Integer v : tokens) {
            sum += nz(v);
        }
        return sum;
    }

    private static double pct(long base, long now) {
        return base == 0 ? 0 : (1 - (double) now / base) * 100;
    }

    private static long nz(Integer v) {
        return v == null ? 0 : v;
    }
}
