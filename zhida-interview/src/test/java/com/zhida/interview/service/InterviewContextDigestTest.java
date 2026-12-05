package com.zhida.interview.service;

import com.zhida.interview.entity.InterviewQa;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 窗口外上下文摘要：只验证"压缩后还剩下什么"，不碰 LLM。 */
class InterviewContextDigestTest {

    private static InterviewQa qa(int seq, String q, String a) {
        InterviewQa qa = new InterviewQa();
        qa.setSeq(seq);
        qa.setQuestion(q);
        qa.setAnswerText(a);
        return qa;
    }

    @Test
    void emptyInputReturnsNull() {
        assertThat(InterviewContextDigest.build(null)).isNull();
        assertThat(InterviewContextDigest.build(List.of())).isNull();
    }

    @Test
    void keepsChronologicalOrder() {
        String d = InterviewContextDigest.build(List.of(
                qa(1, "讲讲你的订单中心优化", "先做了慢查询分析，再拆分热点表"),
                qa(2, "缓存一致性怎么保证", "用延迟双删加 binlog 订阅兜底")));
        assertThat(d).contains("第1问").contains("第2问");
        assertThat(d.indexOf("第1问")).isLessThan(d.indexOf("第2问"));
    }

    @Test
    void keepsOnlyLatestThreeRounds() {
        List<InterviewQa> all = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            all.add(qa(i, "问题" + i, "回答" + i));
        }
        String d = InterviewContextDigest.build(all);
        assertThat(d).doesNotContain("第1问").doesNotContain("第2问");
        assertThat(d).contains("第3问").contains("第4问").contains("第5问");
    }

    @Test
    void clipsLongTextAndRespectsTotalLimit() {
        String longAnswer = "很长的回答".repeat(200);
        String longQuestion = "很长的题目".repeat(50);
        String d = InterviewContextDigest.build(List.of(qa(1, longQuestion, longAnswer)));
        assertThat(d).contains("…");
        // 前缀之外只有一段，单条允许略超上限（首条必须保留），但不能把整段原文带进来
        assertThat(d.length()).isLessThan(InterviewContextDigest.TOTAL_LIMIT + 120);
        assertThat(d).doesNotContain(longAnswer);
    }

    @Test
    void unansweredRoundIsMarked() {
        String d = InterviewContextDigest.build(List.of(qa(1, "自我介绍", null)));
        assertThat(d).contains("（未作答）");
    }
}
