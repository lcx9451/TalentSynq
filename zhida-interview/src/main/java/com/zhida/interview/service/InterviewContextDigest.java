package com.zhida.interview.service;

import com.zhida.interview.entity.InterviewQa;

import java.util.ArrayList;
import java.util.List;

/**
 * 把被挤出上下文窗口的早期轮次压成一段摘要，随 prompt 一起带上。
 *
 * <p>为什么需要它：面试默认只带最近 N 轮原文，早期轮次被直接丢掉。把窗口调到 1~2 省 token 时，
 * 模型会反复回到同一个技术点上问（实测窗口 1 时连续四轮追问 appendfsync），质量明显掉。
 * 压缩成百来字摘要后，既有"问过什么"的记忆，又不会把 token 拉回满量级。
 *
 * <p>为什么是抽取式而不是再调一次 LLM 做摘要：每轮多一次调用等于把省下的 token 又花回去，
 * 而且引入不确定性（摘要可能改写事实）。这里只取题目和答案的开头一段，成本为零、结果可单测。
 */
public final class InterviewContextDigest {

    /** 摘要总长上限（字符）：约对应 200~250 输入 token，刚好抵掉窗口从 3 降到 1 省下的量。 */
    public static final int TOTAL_LIMIT = 160;
    /** 最多保留最近几条被挤出的轮次，更旧的直接丢弃。 */
    private static final int MAX_ITEMS = 3;
    private static final int Q_LIMIT = 28;
    private static final int A_LIMIT = 36;

    private InterviewContextDigest() {
    }

    /**
     * @param dropped 已按 seq 升序排列、被挤出窗口的问答
     * @return 摘要文本；没有可用内容时返回 null（调用方据此不追加任何消息）
     */
    public static String build(List<InterviewQa> dropped) {
        if (dropped == null || dropped.isEmpty()) {
            return null;
        }
        List<String> lines = new ArrayList<>();
        int used = 0;
        for (int i = dropped.size() - 1; i >= 0 && lines.size() < MAX_ITEMS; i--) {
            InterviewQa qa = dropped.get(i);
            String line = "第" + qa.getSeq() + "问：" + clip(qa.getQuestion(), Q_LIMIT)
                    + " → 答：" + clip(qa.getAnswerText(), A_LIMIT);
            if (!lines.isEmpty() && used + line.length() > TOTAL_LIMIT) {
                break;
            }
            lines.add(0, line);
            used += line.length();
        }
        if (lines.isEmpty()) {
            return null;
        }
        return "【已考察过的点（禁止再问同一知识点）】" + String.join("；", lines);
    }

    private static String clip(String raw, int limit) {
        if (raw == null || raw.isBlank()) {
            return "（未作答）";
        }
        String s = raw.replaceAll("\\s+", " ").trim();
        if (s.length() <= limit) {
            return s;
        }
        return s.substring(0, limit) + "…";
    }
}
